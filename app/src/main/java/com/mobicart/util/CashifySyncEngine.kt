package com.mobicart.util

import com.mobicart.BuildConfig
import com.mobicart.data.model.BuybackDeductionChecklist
import com.mobicart.data.model.CashifyMarketRate
import com.mobicart.data.model.CashifySourceMode
import com.mobicart.data.model.DeviceGrade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

data class CashifyVariance(
    val deltaAmount: Double,
    val deltaPercent: Double,
    val badgeText: String
)

object CashifySyncEngine {
    const val CASHIFY_BASE_URL = "https://www.cashify.in/sell-old-mobile-phone"
    const val CACHE_TTL_MS = 6 * 3_600_000L
    const val STALE_THRESHOLD_MS = 24 * 3_600_000L

    private val userAgents = listOf(
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    )

    @Volatile
    private var consecutiveFailures = 0

    @Volatile
    private var circuitOpenUntilMillis = 0L

    fun isAllowedCashifyUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase() ?: return false
            (scheme == "https" || scheme == "http") &&
                (host == "cashify.in" || host.endsWith(".cashify.in"))
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeSkuId(brand: String, model: String, storage: String): String {
        return "${brand}_${model}_${storage}"
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
    }

    fun normalizeCashifySlug(brand: String, model: String, storage: String): String {
        return "${brand}-${model}-${storage}"
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
    }

    fun cacheKey(brand: String, model: String, storage: String, grade: String): String {
        val gradeTag = grade.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")
        return "${normalizeSkuId(brand, model, storage)}_$gradeTag"
    }

    fun buildCashifyUrl(brand: String, model: String = ""): String {
        val b = brand.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-')
        return if (b.isBlank()) CASHIFY_BASE_URL else "$CASHIFY_BASE_URL/used-$b"
    }

    fun sha256(payload: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun formatIsoTimestamp(millis: Long): String {
        if (millis <= 0L) return ""
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(millis))
    }

    fun gradeMultiplier(grade: String): Double = when (grade) {
        DeviceGrade.A -> 1.00
        DeviceGrade.B -> 0.88
        else -> 0.74
    }

    fun calculateInternalOffer(
        baseValue: Double,
        ageFactor: Double,
        grade: String,
        checklist: BuybackDeductionChecklist
    ): Double {
        if (baseValue <= 0.0) return 0.0
        var offer = baseValue * ageFactor * gradeMultiplier(grade)
        if (!checklist.screenOk) offer -= baseValue * 0.18
        if (!checklist.bodyOk) offer -= baseValue * 0.08
        if (!checklist.cameraOk) offer -= baseValue * 0.10
        if (!checklist.batteryOk) offer -= baseValue * 0.08
        if (!checklist.hasBox) offer -= baseValue * 0.04
        if (!checklist.hasCharger) offer -= baseValue * 0.03
        if (checklist.hasBill) offer += baseValue * 0.02
        return offer.coerceAtLeast(1000.0)
    }

    fun recommendedAdminFloorPrice(offerAmount: Double, typicalRetail: Double): Double {
        val minMarginFloor = (offerAmount * 1.12).coerceAtLeast(offerAmount + 1200.0)
        return maxOf(minMarginFloor, typicalRetail * 0.92)
    }

    fun computeVariance(internalOffer: Double, cashifyRate: Double?): CashifyVariance? {
        if (cashifyRate == null || cashifyRate <= 0.0) return null
        val delta = internalOffer - cashifyRate
        val pct = (delta / cashifyRate) * 100.0
        val sign = if (delta >= 0) "+" else "-"
        val badge = "${sign}₹${abs(delta).roundToInt()} (${sign}${String.format(Locale.US, "%.1f", abs(pct))}%)"
        return CashifyVariance(deltaAmount = delta, deltaPercent = pct, badgeText = badge)
    }

    fun formatFreshnessLabel(rate: CashifyMarketRate?, nowMillis: Long = System.currentTimeMillis()): String {
        if (rate == null || rate.sourceMode == CashifySourceMode.UNAVAILABLE || rate.rateAmount <= 0.0) {
            return "Unavailable"
        }
        val ageMs = (nowMillis - rate.fetchedAt).coerceAtLeast(0L)
        val mins = ageMs / 60_000L
        val ageText = when {
            mins < 1 -> "Just now"
            mins < 60 -> "${mins}m ago"
            mins < 1440 -> "${mins / 60}h ago"
            else -> "${mins / 1440}d ago"
        }
        return when {
            rate.sourceMode == CashifySourceMode.MANUAL_WEBVIEW -> "Manual Capture ($ageText)"
            ageMs > STALE_THRESHOLD_MS -> "STALE (>24h)"
            rate.isStale(nowMillis) -> "STALE ($ageText)"
            else -> "Synced $ageText"
        }
    }

    fun parsePublicQuoteFromHtml(html: String): Double? {
        val lower = html.lowercase(Locale.US)
        // Respect anti-bot/CAPTCHA gates cleanly without trying to parse or bypass them
        if (lower.contains("cf-turnstile") || lower.contains("captcha") || lower.contains("verify you are human")) {
            return null
        }
        val jsonLdMatch = Regex("\"price\"\\s*:\\s*\"?(\\d{4,6})(?:\\.\\d+)?\"?").find(html)
        val amount = jsonLdMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        return amount?.takeIf { it in 1000.0..250000.0 }
    }

    suspend fun syncRate(
        brand: String,
        model: String,
        storage: String,
        grade: String,
        baseValue: Double,
        existingCached: CashifyMarketRate?
    ): CashifyMarketRate = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val key = cacheKey(brand, model, storage, grade)
        val slug = normalizeCashifySlug(brand, model, storage)
        val url = buildCashifyUrl(brand, model)

        // Preserve valid cached manual or non-expired rate if circuit breaker is open
        if (now < circuitOpenUntilMillis && existingCached != null && existingCached.rateAmount > 0.0) {
            return@withContext existingCached.copy(ttlExpiresAt = now - 1L)
        }

        // Attempt live public HTTP quote fetch with exponential backoff + jitter + UA rotation
        var parsedPrice: Double? = null
        var rawPayload = ""
        if (!BuildConfig.IS_DEMO) {
            val delaysMs = listOf(250L, 750L)
            for (attempt in delaysMs.indices) {
                try {
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 5000
                        readTimeout = 6000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", userAgents[(attempt + Random.nextInt(userAgents.size)) % userAgents.size])
                        setRequestProperty("Accept", "text/html,application/xhtml+xml")
                    }
                    val code = conn.responseCode
                    if (code in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText().take(65_536) }
                        conn.disconnect()
                        val detected = parsePublicQuoteFromHtml(body)
                        if (detected != null) {
                            parsedPrice = detected
                            rawPayload = body.take(1024)
                            consecutiveFailures = 0
                            break
                        }
                    } else {
                        conn.disconnect()
                    }
                } catch (_: Exception) {
                    // Network unreachable or rate-limited; retry with jitter
                }
                delay(delaysMs[attempt] + Random.nextLong(50L, 200L))
            }
        }

        if (parsedPrice != null) {
            val adjusted = (parsedPrice * gradeMultiplier(grade)).coerceAtLeast(1000.0)
            return@withContext CashifyMarketRate(
                id = key,
                skuId = normalizeSkuId(brand, model, storage),
                brand = brand,
                model = model,
                storage = storage,
                conditionGrade = grade,
                cashifySlug = slug,
                rateAmount = adjusted,
                sourceMode = CashifySourceMode.AUTO_SYNC,
                fetchedAt = now,
                ttlExpiresAt = now + CACHE_TTL_MS,
                rawPayloadHash = sha256(rawPayload),
                quoteReferenceUrl = url
            )
        }

        consecutiveFailures++
        if (consecutiveFailures >= 3) {
            circuitOpenUntilMillis = now + 15 * 60_000L
        }

        // If a last-known-good cached quote exists (Auto-Sync or Manual WebView), preserve it marked STALE
        if (existingCached != null && existingCached.rateAmount > 0.0) {
            return@withContext existingCached.copy(ttlExpiresAt = now - 1L)
        }

        // In Demo mode, synthesize realistic Cashify benchmark quotes for offline testing
        if (BuildConfig.IS_DEMO && baseValue > 0.0) {
            val demoBenchmark = (baseValue * gradeMultiplier(grade) * 1.04).coerceAtLeast(1000.0)
            return@withContext CashifyMarketRate(
                id = key,
                skuId = normalizeSkuId(brand, model, storage),
                brand = brand,
                model = model,
                storage = storage,
                conditionGrade = grade,
                cashifySlug = slug,
                rateAmount = demoBenchmark,
                sourceMode = CashifySourceMode.AUTO_SYNC,
                fetchedAt = now,
                ttlExpiresAt = now + CACHE_TTL_MS,
                rawPayloadHash = sha256("demo:$key:${demoBenchmark.toLong()}"),
                quoteReferenceUrl = url
            )
        }

        CashifyMarketRate(
            id = key,
            skuId = normalizeSkuId(brand, model, storage),
            brand = brand,
            model = model,
            storage = storage,
            conditionGrade = grade,
            cashifySlug = slug,
            rateAmount = 0.0,
            sourceMode = CashifySourceMode.UNAVAILABLE,
            fetchedAt = now,
            ttlExpiresAt = now - 1L,
            rawPayloadHash = "",
            quoteReferenceUrl = url
        )
    }
}
