package com.mobicart.data.repository

import com.mobicart.BuildConfig
import com.mobicart.data.model.TacCatalog
import com.mobicart.data.model.TacSpec
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class ImeiLookupState {
    IDLE,
    INCOMPLETE,
    INVALID,
    LOADING,
    VERIFIED,
    NOT_FOUND,
    ERROR
}

data class ImeiLookupResult(
    val state: ImeiLookupState,
    val imei: String,
    val tac: String = "",
    val luhnValid: Boolean = false,
    val source: String = "",
    val brand: String = "",
    val model: String = "",
    val modelCode: String = "",
    val releaseYear: String = "",
    val ram: String = "",
    val storage: String = "",
    val color: String = "",
    val missingFields: List<String> = emptyList(),
    val baseBuybackPrice: Double = 0.0,
    val typicalRetailPrice: Double = 0.0,
    val warning: String = "",
    val message: String = ""
)

/**
 * Shared IMEI lookup service mirroring Web `src/services/imeiLookupService.ts`.
 * Priority:
 *  1. Shared backend proxy (`BuildConfig.IMEI_API_URL`, API keys strictly server-side)
 *  2. Firestore `tac_catalog` exact 8-digit match
 *  3. Real 270,644-entry worldwide open TAC DB (`mkcommunication-pos.web.app/tac-db/<prefix3>.json`)
 *  4. Exact 8-digit built-in TacCatalog fallback (never guesses or invents specs)
 */
@Singleton
class ImeiLookupService @Inject constructor() {

    private val tacShardCache = ConcurrentHashMap<String, JSONObject>()
    private val inflightBackend = ConcurrentHashMap<String, Deferred<Pair<Int, String>>>()

    private val tacMirrors = listOf(
        "https://mkcommunication-pos.web.app/tac-db",
        "https://letsbdift.github.io/mobicart-web/tac-db"
    )

    private val brandCasing = mapOf(
        "APPLE" to "Apple",
        "SAMSUNG" to "Samsung",
        "ONEPLUS" to "OnePlus",
        "1+" to "OnePlus",
        "XIAOMI" to "Xiaomi",
        "REDMI" to "Redmi",
        "POCO" to "POCO",
        "VIVO" to "Vivo",
        "IQOO" to "iQOO",
        "OPPO" to "Oppo",
        "REALME" to "Realme",
        "GOOGLE" to "Google",
        "NOTHING" to "Nothing",
        "CMF" to "CMF",
        "MOTOROLA" to "Motorola",
        "NOKIA" to "Nokia",
        "HONOR" to "Honor",
        "HUAWEI" to "Huawei",
        "ASUS" to "Asus",
        "SONY" to "Sony",
        "INFINIX" to "Infinix",
        "TECNO" to "Tecno",
        "ITEL" to "Itel",
        "LAVA" to "Lava",
        "MICROMAX" to "Micromax",
        "LENOVO" to "Lenovo"
    )

    private fun normalizeBrand(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return ""
        brandCasing[clean.uppercase()]?.let { return it }
        return clean.lowercase().split(Regex("\\s+")).joinToString(" ") { w ->
            if (w.length <= 2) w.uppercase() else w.replaceFirstChar { it.uppercase() }
        }
    }

    private fun isLikelyModelCode(token: String): Boolean {
        val t = token.trim()
        if (t.isEmpty() || t.equals("N/A", true)) return false
        if (Regex("^\\d{4}$").matches(t)) return true
        if (Regex("^[A-Z]{1,4}-?[A-Z0-9]{3,}$", RegexOption.IGNORE_CASE).matches(t) && t.any(Char::isDigit) && !t.contains(' ')) return true
        if (Regex("^(global|china|india|eu|us|na)\\s+model$", RegexOption.IGNORE_CASE).matches(t)) return true
        return false
    }

    private fun titleCaseIfAllCaps(s: String): String {
        if (s != s.uppercase()) return s
        val upperTokens = setOf("5G", "4G", "LTE", "SE", "XL", "GT", "FE", "CE")
        return s.lowercase().split(Regex("\\s+")).joinToString(" ") { w ->
            when {
                upperTokens.contains(w.uppercase()) -> w.uppercase()
                w.firstOrNull()?.isDigit() == true -> w.uppercase()
                else -> w.replaceFirstChar { it.uppercase() }
            }
        }
    }

    private fun parseTacSpecs(rawBrand: String, rawSpecs: String): Triple<String, String, Triple<String, String, String>> {
        val brand = normalizeBrand(rawBrand)
        val specs = rawSpecs.trim()
        val parts = specs.split(",").map { it.trim() }.filter { it.isNotEmpty() && !it.equals("N/A", true) }

        val yearRegex = Regex("\\b(20[0-2]\\d)\\b")
        val releaseYear = parts.firstNotNullOfOrNull { yearRegex.find(it)?.groupValues?.get(1) }.orEmpty()

        val candidates = parts.filter { !isLikelyModelCode(it) }.map { p ->
            val stripped = p.replace(Regex("(20[1-2]\\d)$"), "").trim()
            stripped.ifEmpty { p }
        }.filter { it.isNotEmpty() && !Regex("^[\\d\\s-]+$").matches(it) && !it.equals(rawBrand, true) }

        val modelCode = parts.firstOrNull { isLikelyModelCode(it) && !Regex("^\\d{4}$").matches(it) }.orEmpty()

        var picked = candidates.firstOrNull { it != it.uppercase() }
            ?: candidates.firstOrNull()
            ?: modelCode
        if (picked.isNotEmpty()) {
            picked = titleCaseIfAllCaps(picked).replace(Regex("\\s+"), " ").trim()
            if (brand.isNotEmpty() && picked.startsWith("$brand ", ignoreCase = true)) {
                val rest = picked.substring(brand.length).trim()
                if (rest.isNotEmpty() && !rest.startsWith("phone", ignoreCase = true)) picked = rest
            }
        }
        return Triple(brand, picked, Triple(modelCode, releaseYear, ""))
    }

    private fun httpGet(urlStr: String, timeoutMs: Int = 8000): Pair<Int, String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            conn?.disconnect()
        }
    }

    private suspend fun fetchBackendWithRetry(url: String): Pair<Int, String> {
        var lastErr: Exception? = null
        for (attempt in 0..1) {
            try {
                val (code, body) = httpGet(url, 8000)
                if (code >= 500 && attempt == 0) {
                    delay(350)
                    continue
                }
                return code to body
            } catch (e: Exception) {
                lastErr = e
                if (attempt == 0) delay(350)
            }
        }
        throw lastErr ?: IOException("API connection failed")
    }

    private fun fetchGlobalTacShard(prefix3: String): JSONObject? {
        if (!Regex("^\\d{3}$").matches(prefix3)) return null
        tacShardCache[prefix3]?.let { return it }
        for (base in tacMirrors) {
            try {
                val (code, body) = httpGet("$base/$prefix3.json", 8000)
                if (code in 200..299 && body.trimStart().startsWith("{")) {
                    val json = JSONObject(body)
                    tacShardCache[prefix3] = json
                    return json
                }
            } catch (_: Exception) {
                // try next mirror
            }
        }
        return null
    }

    private fun buildMissingFields(brand: String, model: String, ram: String, storage: String, color: String): List<String> {
        val list = mutableListOf<String>()
        if (brand.isBlank()) list.add("Brand")
        if (model.isBlank()) list.add("Model Name")
        if (ram.isBlank()) list.add("RAM")
        if (storage.isBlank()) list.add("Storage")
        if (color.isBlank()) list.add("Colour")
        return list
    }

    private fun buildFoundMessage(brand: String, model: String, code: String, year: String, source: String, missing: List<String>): String {
        val meta = listOf(code, year).filter { it.isNotBlank() }.joinToString(" · ")
        val title = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ")
        val base = "Device details found. $title${if (meta.isNotBlank()) " ($meta)" else ""} • $source"
        return if (missing.isNotEmpty()) "$base — Select ${missing.joinToString(", ")} manually." else base
    }

    suspend fun verifyAndLookup(rawImei: String, remoteTacSpecs: List<TacSpec>): ImeiLookupResult = withContext(Dispatchers.IO) {
        val digits = rawImei.filter(Char::isDigit).take(15)
        val tac = digits.take(8)
        if (digits.isEmpty()) return@withContext ImeiLookupResult(ImeiLookupState.IDLE, "")
        if (digits.length < 15) {
            return@withContext ImeiLookupResult(
                state = ImeiLookupState.INCOMPLETE,
                imei = digits,
                tac = tac,
                message = "Checking IMEI... (${digits.length}/15 digits)"
            )
        }
        if (!TacCatalog.isValidLuhnImei(digits)) {
            return@withContext ImeiLookupResult(
                state = ImeiLookupState.INVALID,
                imei = digits,
                tac = tac,
                luhnValid = false,
                message = "INVALID IMEI — Luhn checksum failed. Please check or re-scan."
            )
        }

        // 1) Shared backend API proxy (configured via -PIMEI_API_URL at build time; keys stay server-side)
        var backendWarning = ""
        var backendFailed = false
        val apiUrl = BuildConfig.IMEI_API_URL.trim()
        if (apiUrl.isNotEmpty()) {
            val sep = if (apiUrl.contains("?")) "&" else "?"
            val fullUrl = "${apiUrl}${sep}imei=${URLEncoder.encode(digits, "UTF-8")}"
            try {
                val (code, body) = coroutineScope {
                    val existing = inflightBackend[digits]
                    if (existing != null) existing.await()
                    else {
                        val deferred = async { fetchBackendWithRetry(fullUrl) }
                        inflightBackend[digits] = deferred
                        try { deferred.await() } finally { inflightBackend.remove(digits) }
                    }
                }
                if (code in 200..299 && body.isNotBlank()) {
                    val obj = JSONObject(body)
                    if (obj.optBoolean("found", false)) {
                        val b = normalizeBrand(obj.optString("brand", ""))
                        val m = obj.optString("model", "").trim()
                        val mc = obj.optString("modelCode", "").trim()
                        val yr = obj.optString("releaseYear", "").trim()
                        val ram = obj.optString("ram", "").trim()
                        val sto = obj.optString("storage", "").trim()
                        val col = obj.optString("color", "").trim()
                        val src = obj.optString("source", "Live IMEI API").ifBlank { "Live IMEI API" }
                        if (b.isNotBlank() || m.isNotBlank()) {
                            val missing = buildMissingFields(b, m, ram, sto, col)
                            return@withContext ImeiLookupResult(
                                state = ImeiLookupState.VERIFIED,
                                imei = digits,
                                tac = tac,
                                luhnValid = true,
                                source = src,
                                brand = b,
                                model = m,
                                modelCode = mc,
                                releaseYear = yr,
                                ram = ram,
                                storage = sto,
                                color = col,
                                missingFields = missing,
                                message = buildFoundMessage(b, m, mc, yr, src, missing)
                            )
                        }
                    }
                } else {
                    backendFailed = true
                    backendWarning = if (code == 401 || code == 403) {
                        "API connection failed. Authentication error — using TAC fallback."
                    } else {
                        "API connection failed (HTTP $code) — using TAC fallback."
                    }
                }
            } catch (e: SocketTimeoutException) {
                backendFailed = true
                backendWarning = "API connection failed. Request timed out — using TAC fallback."
            } catch (_: Exception) {
                backendFailed = true
                backendWarning = "API connection failed. Switched to global TAC database."
            }
        }

        // 2) Firestore `tac_catalog` exact 8-digit match
        val remoteHit = remoteTacSpecs.firstOrNull { it.tac.filter(Char::isDigit) == tac }
        if (remoteHit != null) {
            val missing = buildMissingFields(remoteHit.brand, remoteHit.model, remoteHit.ram, remoteHit.storage, remoteHit.color)
            return@withContext ImeiLookupResult(
                state = ImeiLookupState.VERIFIED,
                imei = digits,
                tac = tac,
                luhnValid = true,
                source = "Store TAC Catalog",
                brand = remoteHit.brand,
                model = remoteHit.model,
                ram = remoteHit.ram,
                storage = remoteHit.storage,
                color = remoteHit.color,
                missingFields = missing,
                baseBuybackPrice = remoteHit.baseBuybackPrice,
                typicalRetailPrice = remoteHit.typicalRetailPrice,
                warning = backendWarning,
                message = buildFoundMessage(remoteHit.brand, remoteHit.model, "", "", "Store TAC Catalog", missing)
            )
        }

        // 3) Live 270,644-entry worldwide open TAC DB (same host as Web App)
        val shard = fetchGlobalTacShard(tac.take(3))
        val entryArr = shard?.optJSONArray(tac.substring(3))
        if (entryArr != null && entryArr.length() >= 2) {
            val rawBrand = entryArr.optString(0, "")
            val rawSpecs = entryArr.optString(1, "")
            val (b, m, extra) = parseTacSpecs(rawBrand, rawSpecs)
            val (mc, yr, _) = extra
            if (b.isNotBlank() || m.isNotBlank()) {
                val missing = buildMissingFields(b, m, "", "", "")
                return@withContext ImeiLookupResult(
                    state = ImeiLookupState.VERIFIED,
                    imei = digits,
                    tac = tac,
                    luhnValid = true,
                    source = "Global TAC DB",
                    brand = b,
                    model = m,
                    modelCode = mc,
                    releaseYear = yr,
                    missingFields = missing,
                    warning = backendWarning,
                    message = buildFoundMessage(b, m, mc, yr, "Global TAC DB", missing)
                )
            }
        }

        // 4) Exact 8-digit built-in TacCatalog (zero guessing!)
        val builtInHit = TacCatalog.lookupByImei(digits, emptyList())
        if (builtInHit != null) {
            val missing = buildMissingFields(builtInHit.brand, builtInHit.model, builtInHit.ram, builtInHit.storage, builtInHit.color)
            return@withContext ImeiLookupResult(
                state = ImeiLookupState.VERIFIED,
                imei = digits,
                tac = tac,
                luhnValid = true,
                source = "Built-in TAC",
                brand = builtInHit.brand,
                model = builtInHit.model,
                ram = builtInHit.ram,
                storage = builtInHit.storage,
                color = builtInHit.color,
                missingFields = missing,
                baseBuybackPrice = builtInHit.baseBuybackPrice,
                typicalRetailPrice = builtInHit.typicalRetailPrice,
                warning = backendWarning,
                message = buildFoundMessage(builtInHit.brand, builtInHit.model, "", "", "Built-in TAC", missing)
            )
        }

        // 5) Not found / API error — never fabricate specs
        ImeiLookupResult(
            state = if (backendFailed) ImeiLookupState.ERROR else ImeiLookupState.NOT_FOUND,
            imei = digits,
            tac = tac,
            luhnValid = true,
            missingFields = listOf("Brand", "Model Name", "RAM", "Storage", "Colour"),
            warning = backendWarning,
            message = if (backendFailed) {
                "API connection failed. Manual entry required."
            } else {
                "Device not found. TAC $tac not in database — Manual entry required."
            }
        )
    }
}
