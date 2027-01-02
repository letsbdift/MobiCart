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

data class DeviceVariant(
    val ram: String = "",
    val storage: String = "",
    val color: String = ""
) {
    fun displayLabel(): String = listOf(ram, storage, color).filter { it.isNotBlank() }.joinToString(" / ")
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
    val variant: String = "",
    val variants: List<DeviceVariant> = emptyList(),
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
 *  4. Manual entry (ZERO hardcoded/dummy specs or prefix guesses)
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

    private val mfgPrefixRegex = Regex(
        "^(1\\+|samsung|apple|xiaomi|redmi|poco|vivo mobile|vivo|iqoo|oppo|realme chongqing|realme|oneplus|google|nothing technology|nothing|motorola|honor|huawei|lenovo|nokia|asus|sony|infinix|tecno|itel|lava|micromax|zte)\\s+",
        RegexOption.IGNORE_CASE
    )

    private val retailTokenMap = mapOf(
        "IPHONE" to "iPhone",
        "IPAD" to "iPad",
        "IQOO" to "iQOO",
        "ONEPLUS" to "OnePlus",
        "POCO" to "POCO",
        "REDMI" to "Redmi",
        "REALME" to "Realme",
        "GALAXY" to "Galaxy",
        "PIXEL" to "Pixel",
        "5G" to "5G",
        "4G" to "4G",
        "LTE" to "LTE",
        "SE" to "SE",
        "FE" to "FE",
        "GT" to "GT",
        "CE" to "CE",
        "XL" to "XL"
    )

    private fun isLikelyModelCode(token: String): Boolean {
        val t = token.trim()
        if (t.isEmpty() || t.equals("N/A", true)) return false
        if (Regex("^\\d{4}$").matches(t)) return true
        if (Regex("^(global|china|india|eu|us|na)(\\s+model)?$", RegexOption.IGNORE_CASE).matches(t)) return true
        if (Regex("^international(\\s+model)?$", RegexOption.IGNORE_CASE).matches(t)) return true
        if (Regex("^(intel|qualcomm|qc|sd|snapdragon|mediatek|mtk|dimensity|tensor|exynos|bionic)\\b", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        val withoutYear = t.replace(Regex("(20[1-2]\\d)$"), "").trim().ifEmpty { t }
        val bare = withoutYear.replace(mfgPrefixRegex, "").trim()
        val check = bare.ifEmpty { withoutYear }
        if (!check.contains(' ') && check.any(Char::isDigit) && check.any { it.isLetter() }) {
            if (Regex("^[A-Z]{1,4}-?[A-Z0-9]{2,}(/[A-Z0-9]{1,4})?$", RegexOption.IGNORE_CASE).matches(check)) return true
            if (Regex("^\\d{4,7}[A-Z0-9]{2,}(/[A-Z0-9]{1,4})?$", RegexOption.IGNORE_CASE).matches(check)) return true
        }
        return false
    }

    private fun formatMarketingName(s: String): String {
        val cleaned = s.replace(Regex("\\s+"), " ").replace(Regex("\\s*\\("), " (").trim()
        if (cleaned != cleaned.uppercase()) {
            return cleaned.replace(Regex("\\b(Iphone|Ipad|Iqoo|Oneplus|Poco)\\b")) { m ->
                retailTokenMap[m.value.uppercase()] ?: m.value
            }
        }
        return cleaned.lowercase().split(Regex("\\s+")).joinToString(" ") { w ->
            val up = w.uppercase()
            when {
                retailTokenMap.containsKey(up) -> retailTokenMap[up]!!
                Regex("^[a-z]\\d+x(\\+)?$", RegexOption.IGNORE_CASE).matches(w) -> {
                    val suffix = if (w.endsWith("+")) "+" else ""
                    val core = if (suffix.isNotEmpty()) w.dropLast(1) else w
                    core.first().uppercase() + core.substring(1, core.length - 1).uppercase() + "x" + suffix
                }
                Regex("^(pro|max|ultra|plus|mini|lite|fold|flip|note|air|edge|nord|prime|neo|ace)$", RegexOption.IGNORE_CASE).matches(w) ->
                    w.replaceFirstChar { it.uppercase() }
                w.firstOrNull()?.isDigit() == true -> up
                Regex("^[a-z]\\d+[a-z]*\\+?$", RegexOption.IGNORE_CASE).matches(w) -> up
                else -> w.replaceFirstChar { it.uppercase() }
            }
        }
    }

    private fun parseTacSpecs(rawBrand: String, rawSpecs: String): Triple<String, String, Triple<String, String, String>> {
        val brand = normalizeBrand(rawBrand)
        val specs = rawSpecs.trim()
        val parts = specs.split(",").map { it.trim() }.filter { it.isNotEmpty() && !it.equals("N/A", true) }

        var releaseYear = ""
        for (p in parts) {
            val standalone = Regex("\\b(20[0-2]\\d)\\b").find(p)
            if (standalone != null) { releaseYear = standalone.groupValues[1]; break }
            val glued = Regex("[A-Z0-9-](20[1-2]\\d)$", RegexOption.IGNORE_CASE).find(p)
            if (glued != null) { releaseYear = glued.groupValues[1]; break }
        }

        var modelCode = ""
        for (p in parts) {
            val stripped = p.replace(mfgPrefixRegex, "").trim()
            val withoutYear = if (releaseYear.isNotEmpty() && stripped.endsWith(releaseYear) && stripped.length > releaseYear.length + 3) {
                stripped.dropLast(releaseYear.length).trim()
            } else stripped
            if (!withoutYear.contains(' ') && withoutYear.any(Char::isLetter) && withoutYear.any(Char::isDigit) && withoutYear.length in 4..18) {
                modelCode = withoutYear
                break
            }
        }

        val descriptive = parts
            .filter { !isLikelyModelCode(it) }
            .map { p -> p.replace(Regex("(20[1-2]\\d)$"), "").trim().ifEmpty { p } }
            .filter { it.isNotEmpty() && !Regex("^[\\d\\s-]+$").matches(it) && !it.equals(rawBrand, true) }
            .filter { p ->
                val stripped = p.replace(mfgPrefixRegex, "").trim()
                stripped.isNotEmpty() && !isLikelyModelCode(stripped)
            }

        var picked = descriptive.firstOrNull { it != it.uppercase() && !Regex("^.+\\s+(mobile|chongqing|technology)\\s+", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            ?: descriptive.firstOrNull { !Regex("^.+\\s+(mobile|chongqing|technology)\\s+", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            ?: modelCode
        if (picked.isNotEmpty()) {
            picked = formatMarketingName(picked)
            if (brand.isNotEmpty() && picked.startsWith("$brand ", ignoreCase = true)) {
                val rest = picked.substring(brand.length).trim()
                if (rest.isNotEmpty() && !rest.startsWith("phone", ignoreCase = true) && !Regex("^\\d+[a-z]*\\+?$", RegexOption.IGNORE_CASE).matches(rest)) {
                    picked = rest
                }
            }
            if (brand.equals("Nothing", true) && !picked.startsWith("Nothing", true) && picked.startsWith("Phone", true)) {
                picked = "Nothing $picked"
            }
            if (brand.equals("iQOO", true) && picked.firstOrNull()?.isDigit() == true) {
                picked = "iQOO $picked"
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

    private val validRomGb = setOf(32, 64, 128, 256, 512)
    private val validRomTb = setOf(1, 2)
    private val ramGbValues = setOf(1, 2, 3, 4, 6, 8, 12, 16, 18, 24)

    fun normalizeStorageCapacity(raw: String?): String {
        val s = raw.orEmpty().trim()
        if (s.isEmpty()) return ""
        val hasRamLabel = Regex("\\b(ram|lpddr\\w*)\\b", RegexOption.IGNORE_CASE).containsMatchIn(s)
        val hasRomLabel = Regex("\\b(rom|storage|ufs|emmc|nvme|internal)\\b", RegexOption.IGNORE_CASE).containsMatchIn(s)
        if (hasRamLabel && !hasRomLabel) return ""
        val found = linkedSetOf<String>()
        val re = Regex("\\b(\\d{1,4})\\s?(TB|GB)\\b(?:\\s?(ROM|STORAGE|INTERNAL|UFS|EMMC|NVME|RAM|LPDDR\\w*))?", RegexOption.IGNORE_CASE)
        for (m in re.findAll(s)) {
            val value = m.groupValues[1].toIntOrNull() ?: continue
            val unit = m.groupValues[2].uppercase()
            val label = m.groupValues[3].uppercase()
            if (label == "RAM" || label.startsWith("LPDDR")) continue
            when {
                unit == "TB" && value in validRomTb -> found.add("$value TB")
                unit == "GB" && value == 1024 -> found.add("1 TB")
                unit == "GB" && value == 2048 -> found.add("2 TB")
                unit == "GB" && value in validRomGb -> found.add("$value GB")
                unit == "GB" && value in ramGbValues -> continue // Never confuse RAM with storage
            }
        }
        return if (found.size == 1) found.first() else ""
    }

    private fun normalizeRamCapacity(raw: String?): String {
        val s = raw.orEmpty().trim()
        if (s.isEmpty()) return ""
        val m = Regex("\\b(\\d{1,2})\\s?GB\\b", RegexOption.IGNORE_CASE).find(s) ?: return ""
        val value = m.groupValues[1].toIntOrNull() ?: return ""
        return if (value in ramGbValues) "$value GB" else ""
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
        val meta = listOf(if (code.isNotBlank()) "Model No: $code" else "", year).filter { it.isNotBlank() }.joinToString(" · ")
        val title = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ")
        val base = "Device details found. $title${if (meta.isNotBlank()) " ($meta)" else ""} • $source"
        val isCodeOnly = code.isNotBlank() && model.isNotBlank() &&
            model.replace(" ", "").uppercase().contains(code.uppercase()) &&
            model.length <= code.length + brand.length + 3
        if (isCodeOnly) return "$base — Technical model code only; verify marketing name manually."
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
                if (code in 200..299 && body.trimStart().startsWith("{")) {
                    val obj = JSONObject(body)
                    if (obj.optBoolean("found", false)) {
                        val b = normalizeBrand(obj.optString("brand", ""))
                        val m = obj.optString("model", "").trim()
                        val mc = obj.optString("modelCode", "").trim()
                        val yr = obj.optString("releaseYear", "").trim()
                        val parsedVariants = mutableListOf<DeviceVariant>()
                        val variantsArr = obj.optJSONArray("variants")
                        if (variantsArr != null) {
                            for (idx in 0 until variantsArr.length()) {
                                val v = variantsArr.optJSONObject(idx) ?: continue
                                val rawVRam = v.optString("ram", "").trim()
                                val vr = normalizeRamCapacity(rawVRam).ifBlank { rawVRam }
                                val vs = normalizeStorageCapacity(
                                    listOf("storage", "internalStorage", "internal_storage", "rom", "capacity")
                                        .firstNotNullOfOrNull { key -> v.optString(key, "").trim().takeIf { it.isNotEmpty() } }
                                )
                                val vc = v.optString("color", v.optString("colour", "")).trim()
                                if (vr.isNotBlank() || vs.isNotBlank() || vc.isNotBlank()) {
                                    parsedVariants.add(DeviceVariant(vr, vs, vc))
                                }
                            }
                        }
                        // Map RAM and ROM independently — NEVER auto-select variants[0] when ambiguous!
                        val ram = normalizeRamCapacity(obj.optString("ram", ""))
                        val rawStorage = listOf(
                            "internalStorage", "internal_storage", "storageCapacity", "storage_capacity",
                            "storage", "rom", "capacity"
                        ).firstNotNullOfOrNull { key -> obj.optString(key, "").trim().takeIf { it.isNotEmpty() } }
                        val distinctVariantStorages = parsedVariants.map { it.storage }.filter { it.isNotBlank() }.distinct()
                        val sto = normalizeStorageCapacity(rawStorage)
                            .ifBlank { if (distinctVariantStorages.size == 1) distinctVariantStorages.first() else "" }
                        val col = obj.optString("color", obj.optString("colour", "")).trim()
                        val variantLabel = obj.optString("variant", "").trim()
                            .ifBlank { listOf(ram, sto, col).filter { it.isNotBlank() }.joinToString(" / ") }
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
                                variant = variantLabel,
                                variants = parsedVariants,
                                missingFields = missing,
                                message = buildFoundMessage(b, m, mc, yr, src, missing)
                            )
                        }
                    } else if (obj.optString("status", "") == "api_error") {
                        backendFailed = true
                        backendWarning = "API connection failed. Switched to global TAC database."
                    }
                } else {
                    backendFailed = true
                    backendWarning = if (code == 401 || code == 403) {
                        "API connection failed. Authentication error — using TAC fallback."
                    } else if (code in 200..299) {
                        "API connection failed. Invalid JSON response — using TAC fallback."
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
        val remoteMatches = remoteTacSpecs.filter { it.tac.filter(Char::isDigit) == tac }
        if (remoteMatches.isNotEmpty()) {
            val remoteHit = remoteMatches.first()
            val variants = remoteMatches.map {
                DeviceVariant(
                    ram = normalizeRamCapacity(it.ram).ifBlank { it.ram },
                    storage = normalizeStorageCapacity(it.storage),
                    color = it.color
                )
            }
            val distinctStorages = variants.map { it.storage }.filter { it.isNotBlank() }.distinct()
            val distinctRams = variants.map { it.ram }.filter { it.isNotBlank() }.distinct()
            val distinctColors = variants.map { it.color }.filter { it.isNotBlank() }.distinct()
            val resolvedRam = if (distinctRams.size == 1) distinctRams.first() else ""
            val resolvedStorage = if (distinctStorages.size == 1) distinctStorages.first() else ""
            val resolvedColor = if (distinctColors.size == 1) distinctColors.first() else ""
            val missing = buildMissingFields(remoteHit.brand, remoteHit.model, resolvedRam, resolvedStorage, resolvedColor)
            val variantLabel = listOf(resolvedRam, resolvedStorage, resolvedColor).filter { it.isNotBlank() }.joinToString(" / ")
            return@withContext ImeiLookupResult(
                state = ImeiLookupState.VERIFIED,
                imei = digits,
                tac = tac,
                luhnValid = true,
                source = "Store TAC Catalog",
                brand = remoteHit.brand,
                model = remoteHit.model,
                ram = resolvedRam,
                storage = resolvedStorage,
                color = resolvedColor,
                variant = variantLabel,
                variants = variants,
                missingFields = missing,
                baseBuybackPrice = if (distinctStorages.size <= 1) remoteHit.baseBuybackPrice else 0.0,
                typicalRetailPrice = if (distinctStorages.size <= 1) remoteHit.typicalRetailPrice else 0.0,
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

        // 4) Not found / API error — ZERO hardcoded/dummy specs or prefix guesses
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
