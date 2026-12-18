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
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Dynamic Gemini Model Configuration & Resilience Manager.
 * Queries Google's ModelService.ListModels, scores & selects active/secondary models,
 * supports SSE streaming with google_search grounding + non-streaming v1beta/v1 fallbacks,
 * skips Gemini 2.5 thinking parts cleanly, and self-heals on 404/unsupported-method errors.
 */
object GeminiModelManager {
    private const val TAG = "GeminiModelManager"
    private const val PREFS_NAME = "mobicart_ai_prefs"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_ACTIVE_MODEL = "gemini_active_model"
    private const val KEY_SECONDARY_MODEL = "gemini_secondary_model"
    private const val KEY_AVAILABLE_MODELS = "gemini_available_models"
    private const val KEY_LAST_FETCHED = "gemini_models_last_fetched"

    const val DEFAULT_ACTIVE_MODEL = "gemini-2.5-flash"
    const val DEFAULT_SECONDARY_MODEL = "gemini-2.0-flash"
    val DEFAULT_MODELS = listOf(
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash",
        "gemini-2.0-flash-lite",
        "gemini-1.5-flash",
        "gemini-1.5-pro"
    )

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
            .putLong(KEY_LAST_FETCHED, 0L)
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
            lower.contains("2.5-flash") && !lower.contains("lite") -> 100
            lower.contains("2.5-flash-lite") -> 98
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

    fun extractFriendlyError(raw: String?): String {
        val msg = raw?.trim().orEmpty()
        if (msg.isBlank()) return "Network or service unavailable"
        return try {
            val jsonStart = msg.indexOf('{')
            if (jsonStart >= 0) {
                val obj = JSONObject(msg.substring(jsonStart))
                val apiMsg = obj.optJSONObject("error")?.optString("message").orEmpty()
                if (apiMsg.isNotBlank()) return apiMsg
                val regexMsg = Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(msg)?.groupValues?.getOrNull(1).orEmpty()
                if (regexMsg.isNotBlank()) return regexMsg
            }
            msg
        } catch (_: Exception) {
            Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(msg)?.groupValues?.getOrNull(1) ?: msg
        }
    }

    private fun isModelUnsupportedError(errMsg: String): Boolean {
        val lower = errMsg.lowercase()
        return lower.contains("404") ||
            lower.contains("is not found") ||
            lower.contains("not supported for generatecontent") ||
            lower.contains("deprecated")
    }

    private fun isFatalKeyOrAuthError(errMsg: String): Boolean {
        val lower = errMsg.lowercase()
        return lower.contains("api key not valid") ||
            lower.contains("api_key_invalid") ||
            lower.contains("permission_denied") ||
            lower.contains("http 403")
    }

    private fun readStreamText(stream: InputStream?): String {
        return try {
            stream?.let { BufferedReader(InputStreamReader(it)).use { br -> br.readText() } }.orEmpty()
        } catch (_: Exception) {
            ""
        }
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
            val body = readStreamText(if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream))
            conn.disconnect()
            if (code !in 200..299) {
                val friendly = "HTTP $code: ${extractFriendlyError(body)}"
                _lastFetchErrorFlow.value = friendly
                return@withContext Result.failure(Exception(friendly))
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
            val friendly = extractFriendlyError(e.message)
            _lastFetchErrorFlow.value = friendly
            Result.failure(Exception(friendly))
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
                IllegalStateException("Gemini API key not set in My Shop & Branches")
            )
        }

        // Sync live models for this key if not fetched yet
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_LAST_FETCHED, 0L) == 0L) {
            refreshAvailableModels(context).onFailure { syncErr ->
                val msg = syncErr.message.orEmpty()
                if (isFatalKeyOrAuthError(msg)) {
                    return@withContext Result.failure(Exception(msg))
                }
            }
        }

        val models = getModelsToTry(context)
        var lastErr: Exception? = null

        for (model in models) {
            var modelInvalidated = false

            // 1. SSE Streaming (with search -> without search)
            for (useSearch in listOf(true, false)) {
                val streamRes = tryStreamGenerate(key, model, prompt, systemInstruction, useSearch, onChunk)
                if (streamRes.isSuccess) return@withContext streamRes
                val errMsg = streamRes.exceptionOrNull()?.message.orEmpty()
                if (isFatalKeyOrAuthError(errMsg)) {
                    return@withContext Result.failure(Exception(extractFriendlyError(errMsg)))
                }
                if (isModelUnsupportedError(errMsg)) {
                    markModelFailed(context, model, errMsg)
                    modelInvalidated = true
                    break
                }
                lastErr = Exception(extractFriendlyError(errMsg))
            }
            if (modelInvalidated) continue

            // 2. Non-streaming generateContent fallback (v1beta -> v1 plain)
            val syncModes = listOf(
                Triple("v1beta", true, false),
                Triple("v1", false, false)
            )
            for ((apiVer, includeSystem, useSearch) in syncModes) {
                val syncRes = trySyncGenerate(key, model, prompt, systemInstruction, apiVer, includeSystem, useSearch)
                if (syncRes.isSuccess) return@withContext syncRes
                val errMsg = syncRes.exceptionOrNull()?.message.orEmpty()
                if (isFatalKeyOrAuthError(errMsg)) {
                    return@withContext Result.failure(Exception(extractFriendlyError(errMsg)))
                }
                if (isModelUnsupportedError(errMsg)) {
                    markModelFailed(context, model, errMsg)
                    break
                }
                lastErr = Exception(extractFriendlyError(errMsg))
            }
        }
        Result.failure(lastErr ?: Exception("Unable to fetch response across candidate models"))
    }

    private fun buildRequestPayload(
        prompt: String,
        systemInstruction: String,
        includeSystemInstruction: Boolean,
        useSearch: Boolean
    ): JSONObject {
        val effectivePrompt = if (includeSystemInstruction || systemInstruction.isBlank()) {
            prompt
        } else {
            "$systemInstruction\n\n$prompt"
        }
        return JSONObject().apply {
            if (includeSystemInstruction && systemInstruction.isNotBlank()) {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().apply { put(JSONObject().put("text", systemInstruction)) })
                })
            }
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply { put(JSONObject().put("text", effectivePrompt)) })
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
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?key=$apiKey&alt=sse")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "text/event-stream")
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 120_000
            }
            OutputStreamWriter(conn.outputStream).use {
                it.write(buildRequestPayload(prompt, systemInstruction, includeSystemInstruction = true, useSearch = useSearch).toString())
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = readStreamText(conn.errorStream ?: conn.inputStream)
                return Result.failure(Exception("HTTP $code: ${extractFriendlyError(err)}"))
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
                                    val part = parts.optJSONObject(i) ?: continue
                                    if (part.optBoolean("thought", false)) continue
                                    val t = part.optString("text").orEmpty()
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
            Result.failure(Exception(extractFriendlyError(e.message ?: e.javaClass.simpleName)))
        } finally {
            conn?.disconnect()
        }
    }

    private fun trySyncGenerate(
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String,
        apiVersion: String,
        includeSystemInstruction: Boolean,
        useSearch: Boolean
    ): Result<String> {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://generativelanguage.googleapis.com/$apiVersion/models/$model:generateContent?key=$apiKey")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 120_000
            }
            OutputStreamWriter(conn.outputStream).use {
                it.write(buildRequestPayload(prompt, systemInstruction, includeSystemInstruction, useSearch).toString())
            }
            val code = conn.responseCode
            val body = readStreamText(if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream))
            if (code !in 200..299) return Result.failure(Exception("HTTP $code: ${extractFriendlyError(body)}"))

            val candidate = JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)
            val parts = candidate?.optJSONObject("content")?.optJSONArray("parts")
            val textBuilder = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    textBuilder.append(part.optString("text").orEmpty())
                }
            }
            val text = textBuilder.toString().trim()
            if (text.isBlank()) return Result.failure(Exception("Empty Gemini response"))
            Result.success(text)
        } catch (e: Exception) {
            Result.failure(Exception(extractFriendlyError(e.message ?: e.javaClass.simpleName)))
        } finally {
            conn?.disconnect()
        }
    }
}
