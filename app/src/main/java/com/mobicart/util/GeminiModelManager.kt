package com.mobicart.util

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Dynamic Gemini Model Configuration & Resilience Manager.
 * Queries Google's ModelService.ListModels, scores & selects active/secondary models,
 * supports SSE streaming with google_search grounding + non-streaming fallbacks, and
 * self-heals when any model returns 404 or unsupported-method errors.
 */
object GeminiModelManager {
    private const val TAG = "GeminiModelManager"
    private const val PREFS_NAME = "mobicart_ai_prefs"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_ACTIVE_MODEL = "gemini_active_model"
    private const val KEY_SECONDARY_MODEL = "gemini_secondary_model"
    private const val KEY_AVAILABLE_MODELS = "gemini_available_models"
    private const val KEY_LAST_FETCHED = "gemini_models_last_fetched"

    const val DEFAULT_ACTIVE_MODEL = "gemini-2.0-flash"
    const val DEFAULT_SECONDARY_MODEL = "gemini-1.5-flash"
    val DEFAULT_MODELS = listOf("gemini-2.5-flash", "gemini-2.0-flash", "gemini-1.5-flash", "gemini-1.5-pro")

    private val _activeModelFlow = MutableStateFlow(DEFAULT_ACTIVE_MODEL)
    val activeModelFlow: StateFlow<String> = _activeModelFlow.asStateFlow()

    private val _secondaryModelFlow = MutableStateFlow(DEFAULT_SECONDARY_MODEL)
    val secondaryModelFlow: StateFlow<String> = _secondaryModelFlow.asStateFlow()

    private val _availableModelsFlow = MutableStateFlow(DEFAULT_MODELS)
    val availableModelsFlow: StateFlow<List<String>> = _availableModelsFlow.asStateFlow()

    private val _isFetchingFlow = MutableStateFlow(false)
    val isFetchingFlow: StateFlow<Boolean> = _isFetchingFlow.asStateFlow()

    private val _lastFetchErrorFlow = MutableStateFlow<String?>(null)
    val lastFetchErrorFlow: StateFlow<String?> = _lastFetchErrorFlow.asStateFlow()

    @Volatile
    private var isInitialized = false

    fun getApiKey(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_API_KEY, "")?.trim().orEmpty()
    }

    fun saveApiKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_API_KEY, key.trim())
            .apply()
    }

    fun setActiveModel(context: Context, model: String) {
        _activeModelFlow.value = model
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_MODEL, model)
            .apply()
    }

    fun init(context: Context) {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.getString(KEY_ACTIVE_MODEL, "")?.trim()?.takeIf { it.isNotBlank() }?.let {
                _activeModelFlow.value = it
            }
            prefs.getString(KEY_SECONDARY_MODEL, "")?.trim()?.takeIf { it.isNotBlank() }?.let {
                _secondaryModelFlow.value = it
            }
            val savedJson = prefs.getString(KEY_AVAILABLE_MODELS, "").orEmpty()
            if (savedJson.isNotBlank()) {
                try {
                    val arr = JSONArray(savedJson)
                    val list = (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotBlank() } }
                    if (list.isNotEmpty()) _availableModelsFlow.value = list
                } catch (_: Exception) {
                }
            }
            isInitialized = true
        }
    }

    fun syncModelsOnStartup(context: Context, scope: CoroutineScope = CoroutineScope(Dispatchers.IO)) {
        init(context)
        val key = getApiKey(context)
        if (key.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastFetched = prefs.getLong(KEY_LAST_FETCHED, 0L)
        val hours = (System.currentTimeMillis() - lastFetched) / (1000 * 60 * 60)
        if (lastFetched == 0L || hours >= 2 || prefs.getString(KEY_ACTIVE_MODEL, "").isNullOrBlank()) {
            scope.launch { refreshAvailableModels(context) }
        }
    }

    fun scoreModel(name: String): Int {
        val lower = name.lowercase()
        return when {
            lower.contains("2.5-flash") -> 100
            lower.contains("2.0-flash") && !lower.contains("lite") -> 95
            lower.contains("2.0-flash-lite") -> 90
            lower.contains("1.5-flash") && !lower.contains("8b") -> 85
            lower.contains("1.5-flash-8b") -> 82
            lower.contains("flash") -> 80
            lower.contains("2.5-pro") -> 75
            lower.contains("2.0-pro") -> 70
            lower.contains("1.5-pro") -> 65
            lower.contains("pro") -> 60
            lower.contains("gemini") -> 50
            else -> 10
        }
    }

    fun getModelsToTry(context: Context): List<String> {
        init(context)
        return (listOf(_activeModelFlow.value, _secondaryModelFlow.value) + _availableModelsFlow.value + DEFAULT_MODELS)
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun markModelFailed(context: Context, failedModel: String, error: String) {
        Log.w(TAG, "Pruning failed Gemini model '$failedModel': $error")
        _lastFetchErrorFlow.value = error
        val remaining = _availableModelsFlow.value.filterNot { it == failedModel }
        val updatedList = if (remaining.isNotEmpty()) remaining else DEFAULT_MODELS.filterNot { it == failedModel }
        _availableModelsFlow.value = updatedList
        val nextActive = updatedList.firstOrNull() ?: DEFAULT_ACTIVE_MODEL
        val nextSecondary = updatedList.getOrNull(1) ?: DEFAULT_SECONDARY_MODEL
        _activeModelFlow.value = nextActive
        _secondaryModelFlow.value = nextSecondary
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACTIVE_MODEL, nextActive)
            .putString(KEY_SECONDARY_MODEL, nextSecondary)
            .putString(KEY_AVAILABLE_MODELS, JSONArray(updatedList).toString())
            .apply()
    }

    suspend fun refreshAvailableModels(context: Context): Result<List<String>> = withContext(Dispatchers.IO) {
        val key = getApiKey(context)
        if (key.isBlank()) return@withContext Result.failure(IllegalStateException("Gemini API key not configured"))
        _isFetchingFlow.value = true
        _lastFetchErrorFlow.value = null
        try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models?key=$key")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            val code = conn.responseCode
            val body = BufferedReader(InputStreamReader(if (code in 200..299) conn.inputStream else conn.errorStream)).readText()
            if (code !in 200..299) {
                _lastFetchErrorFlow.value = "HTTP $code: $body"
                return@withContext Result.failure(Exception("ModelService error ($code): $body"))
            }
            val arr = JSONObject(body).optJSONArray("models") ?: JSONArray()
            val models = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val methods = obj.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                val name = obj.optString("name").removePrefix("models/")
                if (methods.contains("generateContent") && name.contains("gemini") && !name.contains("embedding")) {
                    models.add(name)
                }
            }
            val ranked = models.distinct().sortedByDescending { scoreModel(it) }
            if (ranked.isNotEmpty()) {
                _availableModelsFlow.value = ranked
                val active = ranked.first()
                val secondary = ranked.getOrNull(1) ?: active
                _activeModelFlow.value = active
                _secondaryModelFlow.value = secondary
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                    .putString(KEY_ACTIVE_MODEL, active)
                    .putString(KEY_SECONDARY_MODEL, secondary)
                    .putString(KEY_AVAILABLE_MODELS, JSONArray(ranked).toString())
                    .putLong(KEY_LAST_FETCHED, System.currentTimeMillis())
                    .apply()
            }
            Result.success(_availableModelsFlow.value)
        } catch (e: Exception) {
            _lastFetchErrorFlow.value = e.message
            Result.failure(e)
        } finally {
            _isFetchingFlow.value = false
        }
    }

    suspend fun generateText(
        context: Context,
        prompt: String,
        systemInstruction: String = "You are MobiCart Retail AI Assistant for a multi-branch second-hand mobile store in India (currency INR ₹). Be concise, accurate, and grounded in the supplied data.",
        onChunk: (suspend (String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val key = getApiKey(context)
        if (key.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Add your Gemini API key in My Shop & Branches to enable AI queries.")
            )
        }

        val models = getModelsToTry(context)
        var lastErr: Exception? = null

        for (model in models) {
            // 1. SSE Streaming (with search -> without search)
            for (useSearch in listOf(true, false)) {
                val streamRes = tryStreamGenerate(key, model, prompt, systemInstruction, useSearch, onChunk)
                if (streamRes.isSuccess) return@withContext streamRes
                val errMsg = streamRes.exceptionOrNull()?.message.orEmpty()
                if (errMsg.contains("404") || errMsg.contains("not found", ignoreCase = true) || errMsg.contains("not supported", ignoreCase = true)) {
                    markModelFailed(context, model, errMsg)
                    break
                }
                lastErr = streamRes.exceptionOrNull() as? Exception
            }

            // 2. Non-streaming generateContent fallback (with search -> without search)
            for (useSearch in listOf(true, false)) {
                val syncRes = trySyncGenerate(key, model, prompt, systemInstruction, useSearch)
                if (syncRes.isSuccess) return@withContext syncRes
                val errMsg = syncRes.exceptionOrNull()?.message.orEmpty()
                if (errMsg.contains("404") || errMsg.contains("not found", ignoreCase = true) || errMsg.contains("not supported", ignoreCase = true)) {
                    markModelFailed(context, model, errMsg)
                    break
                }
                lastErr = syncRes.exceptionOrNull() as? Exception
            }
        }
        Result.failure(lastErr ?: Exception("Gemini request failed across all candidate models"))
    }

    private fun buildRequestPayload(
        prompt: String,
        systemInstruction: String,
        useSearch: Boolean
    ): JSONObject {
        return JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply { put(JSONObject().put("text", systemInstruction)) })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply { put(JSONObject().put("text", prompt)) })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.1)
                put("maxOutputTokens", 8192)
            })
            if (useSearch) {
                put("tools", JSONArray().apply {
                    put(JSONObject().put("google_search", JSONObject()))
                })
            }
        }
    }

    private suspend fun tryStreamGenerate(
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String,
        useSearch: Boolean,
        onChunk: (suspend (String) -> Unit)?
    ): Result<String> {
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?key=$apiKey&alt=sse")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "text/event-stream")
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 120_000
            }
            OutputStreamWriter(conn.outputStream).use { it.write(buildRequestPayload(prompt, systemInstruction, useSearch).toString()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = BufferedReader(InputStreamReader(conn.errorStream)).readText()
                return Result.failure(Exception("HTTP $code: $err"))
            }

            val fullResponse = StringBuilder()
            val sources = linkedSetOf<String>()
            val sseBuffer = StringBuilder()

            BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line ?: continue
                    if (l.startsWith("data:")) {
                        val payloadStr = l.removePrefix("data:").trim()
                        if (payloadStr == "[DONE]") break
                        sseBuffer.append(payloadStr)
                        try {
                            val obj = JSONObject(sseBuffer.toString())
                            sseBuffer.setLength(0)
                            val candidate = obj.optJSONArray("candidates")?.optJSONObject(0)
                            val parts = candidate?.optJSONObject("content")?.optJSONArray("parts")
                            if (parts != null) {
                                for (i in 0 until parts.length()) {
                                    val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                                    if (t.isNotEmpty()) {
                                        fullResponse.append(t)
                                        if (onChunk != null) {
                                            withContext(Dispatchers.Main) { onChunk(fullResponse.toString()) }
                                        }
                                    }
                                }
                            }
                            val chunks = candidate?.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
                            if (chunks != null) {
                                for (i in 0 until chunks.length()) {
                                    val web = chunks.optJSONObject(i)?.optJSONObject("web")
                                    val title = web?.optString("title").orEmpty()
                                    val uri = web?.optString("uri").orEmpty()
                                    if (uri.isNotBlank()) sources.add("- ${title.ifBlank { uri }}: $uri")
                                }
                            }
                        } catch (_: Exception) {
                            // Incomplete JSON across SSE frames; keep buffering
                        }
                    }
                }
            }

            val resultText = buildString {
                append(fullResponse.toString().trim())
                if (sources.isNotEmpty()) {
                    append("\n\n**Sources & Citations:**\n")
                    sources.forEach { appendLine(it) }
                }
            }.trim()

            if (resultText.isBlank()) Result.failure(Exception("Empty SSE stream response"))
            else Result.success(resultText)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun trySyncGenerate(
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String,
        useSearch: Boolean
    ): Result<String> {
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 120_000
            }
            OutputStreamWriter(conn.outputStream).use { it.write(buildRequestPayload(prompt, systemInstruction, useSearch).toString()) }
            val code = conn.responseCode
            val body = BufferedReader(InputStreamReader(if (code in 200..299) conn.inputStream else conn.errorStream)).readText()
            if (code !in 200..299) return Result.failure(Exception("HTTP $code: $body"))

            val candidate = JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)
            val text = candidate?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text").orEmpty()
            if (text.isBlank()) return Result.failure(Exception("Empty Gemini response"))
            Result.success(text.trim())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
