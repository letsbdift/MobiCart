package com.mobicart.util

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Direct REST integration with Google Gemini API for buyback price estimates
 * and multi-branch store analytics queries.
 */
object GeminiModelManager {
    private const val PREFS_NAME = "mobicart_ai_prefs"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_ACTIVE_MODEL = "gemini_active_model"
    private const val DEFAULT_MODEL = "gemini-2.0-flash"
    private const val FALLBACK_MODEL = "gemini-1.5-flash"

    private val _activeModelFlow = MutableStateFlow(DEFAULT_MODEL)
    val activeModelFlow: StateFlow<String> = _activeModelFlow.asStateFlow()

    private val _availableModelsFlow = MutableStateFlow(
        listOf("gemini-2.5-flash", "gemini-2.0-flash", "gemini-1.5-flash", "gemini-1.5-pro")
    )
    val availableModelsFlow: StateFlow<List<String>> = _availableModelsFlow.asStateFlow()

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
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_MODEL, "")?.trim().orEmpty()
        if (saved.isNotBlank()) {
            _activeModelFlow.value = saved
        }
    }

    suspend fun refreshAvailableModels(context: Context): Result<List<String>> = withContext(Dispatchers.IO) {
        val key = getApiKey(context)
        if (key.isBlank()) return@withContext Result.failure(IllegalStateException("Gemini API key not configured"))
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
                return@withContext Result.failure(Exception("ModelService error ($code): $body"))
            }
            val arr = JSONObject(body).optJSONArray("models") ?: JSONArray()
            val models = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val methods = obj.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                if (methods.contains("generateContent")) {
                    val name = obj.optString("name").removePrefix("models/")
                    if (name.contains("gemini")) models.add(name)
                }
            }
            if (models.isNotEmpty()) {
                _availableModelsFlow.value = models
                val best = models.firstOrNull { it.contains("2.5-flash") }
                    ?: models.firstOrNull { it.contains("2.0-flash") }
                    ?: models.first()
                setActiveModel(context, best)
            }
            Result.success(_availableModelsFlow.value)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateText(context: Context, prompt: String): Result<String> = withContext(Dispatchers.IO) {
        val key = getApiKey(context)
        if (key.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Add your Gemini API key in My Shop & Branches to enable AI queries.")
            )
        }
        val candidates = listOf(_activeModelFlow.value, FALLBACK_MODEL).distinct()
        var lastErr: Exception? = null
        for (model in candidates) {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    connectTimeout = 15_000
                    readTimeout = 25_000
                }
                val payload = JSONObject().apply {
                    put("contents", JSONArray().apply {
                        put(JSONObject().apply {
                            put("parts", JSONArray().apply {
                                put(JSONObject().put("text", prompt))
                            })
                        })
                    })
                }
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val code = conn.responseCode
                val body = BufferedReader(InputStreamReader(if (code in 200..299) conn.inputStream else conn.errorStream)).readText()
                if (code in 200..299) {
                    val text = JSONObject(body)
                        .optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text")
                        .orEmpty()
                    if (text.isNotBlank()) return@withContext Result.success(text.trim())
                }
                lastErr = Exception("Gemini ($model) HTTP $code: $body")
            } catch (e: Exception) {
                lastErr = e
            }
        }
        Result.failure(lastErr ?: Exception("Gemini request failed"))
    }
}
