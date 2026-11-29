package com.metrolist.android.custom

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

data class GeminiModelUsage(
    val model: String,
    val requestsToday: Int,
    val rateLimitedToday: Int,
    val estimatedRpdLimit: Int,
    val cooldownUntilMs: Long,
)

data class GeminiUsageSnapshot(
    val utcDay: String = "",
    val totalRequestsToday: Int = 0,
    val models: List<GeminiModelUsage> = emptyList(),
)

/**
 * Локальный суточный трекер расхода квот Gemini API (сброс в 00:00 UTC)
 * для диагностики расхода RPD и активных кулдаунов в настройках.
 */
object GeminiUsageTracker {
    private const val PREFS_NAME = "metrolist_gemini_usage_v1"
    private const val KEY_DAY = "utc_day"
    private const val KEY_COUNTS = "model_counts_json"
    private const val KEY_429 = "model_429_json"

    private val lock = Any()
    private val countsByModel = ConcurrentHashMap<String, Int>()
    private val rateLimitedByModel = ConcurrentHashMap<String, Int>()
    private val cooldownsByModel = ConcurrentHashMap<String, Long>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var currentUtcDay: String = todayUtc()

    private val _snapshot = MutableStateFlow(GeminiUsageSnapshot(utcDay = currentUtcDay))
    val snapshot: StateFlow<GeminiUsageSnapshot> = _snapshot.asStateFlow()

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        synchronized(lock) {
            loadFromPrefsLocked()
            publishLocked()
        }
    }

    fun recordRequest(
        model: String,
        httpCode: Int,
    ) {
        if (model.isBlank()) return
        synchronized(lock) {
            rolloverIfNeededLocked()
            countsByModel[model] = (countsByModel[model] ?: 0) + 1
            if (httpCode == 429) {
                rateLimitedByModel[model] = (rateLimitedByModel[model] ?: 0) + 1
            }
            saveToPrefsLocked()
            publishLocked()
        }
    }

    fun updateCooldown(
        model: String,
        cooldownUntilMs: Long,
    ) {
        if (model.isBlank()) return
        synchronized(lock) {
            if (cooldownUntilMs <= System.currentTimeMillis()) {
                cooldownsByModel.remove(model)
            } else {
                cooldownsByModel[model] = cooldownUntilMs
            }
            publishLocked()
        }
    }

    fun clearCooldowns() {
        synchronized(lock) {
            cooldownsByModel.clear()
            publishLocked()
        }
    }

    fun estimatedRpdLimit(model: String): Int {
        val lower = model.lowercase()
        return when {
            lower.contains("flash-lite") -> 500
            lower.contains("flash") -> 20
            lower.contains("pro") -> 25
            lower.startsWith("gemma") -> 14_400
            else -> 50
        }
    }

    private fun rolloverIfNeededLocked() {
        val today = todayUtc()
        if (today != currentUtcDay) {
            currentUtcDay = today
            countsByModel.clear()
            rateLimitedByModel.clear()
            cooldownsByModel.clear()
        }
    }

    private fun loadFromPrefsLocked() {
        val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
        val today = todayUtc()
        val storedDay = prefs.getString(KEY_DAY, "") ?: ""
        currentUtcDay = today
        countsByModel.clear()
        rateLimitedByModel.clear()
        if (storedDay != today) {
            prefs.edit().putString(KEY_DAY, today).remove(KEY_COUNTS).remove(KEY_429).apply()
            return
        }
        runCatching {
            val cObj = JSONObject(prefs.getString(KEY_COUNTS, "{}").orEmpty())
            val keys = cObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = cObj.optInt(k, 0)
                if (v > 0) countsByModel[k] = v
            }
        }
        runCatching {
            val rObj = JSONObject(prefs.getString(KEY_429, "{}").orEmpty())
            val keys = rObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = rObj.optInt(k, 0)
                if (v > 0) rateLimitedByModel[k] = v
            }
        }
    }

    private fun saveToPrefsLocked() {
        val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
        runCatching {
            val cObj = JSONObject()
            countsByModel.forEach { (k, v) -> cObj.put(k, v) }
            val rObj = JSONObject()
            rateLimitedByModel.forEach { (k, v) -> rObj.put(k, v) }
            prefs
                .edit()
                .putString(KEY_DAY, currentUtcDay)
                .putString(KEY_COUNTS, cObj.toString())
                .putString(KEY_429, rObj.toString())
                .apply()
        }
    }

    private fun publishLocked() {
        val now = System.currentTimeMillis()
        val allNames = (countsByModel.keys + rateLimitedByModel.keys + cooldownsByModel.keys).distinct()
        val items =
            allNames
                .map { model ->
                    val cd = cooldownsByModel[model]?.takeIf { it > now } ?: 0L
                    GeminiModelUsage(
                        model = model,
                        requestsToday = countsByModel[model] ?: 0,
                        rateLimitedToday = rateLimitedByModel[model] ?: 0,
                        estimatedRpdLimit = estimatedRpdLimit(model),
                        cooldownUntilMs = cd,
                    )
                }.sortedWith(
                    compareByDescending<GeminiModelUsage> { it.requestsToday }
                        .thenByDescending { it.cooldownUntilMs },
                )
        _snapshot.value =
            GeminiUsageSnapshot(
                utcDay = currentUtcDay,
                totalRequestsToday = items.sumOf { it.requestsToday },
                models = items,
            )
    }

    private fun todayUtc(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date())
    }
}
