package com.metrolist.android.custom

import android.content.Context
import android.content.SharedPreferences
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
    val rpdLimit: Int,
    val hits429Today: Int,
    val lastUsedMs: Long,
)

/**
 * Локальный суточный трекер запросов Gemini по моделям (сброс в 00:00 UTC),
 * чтобы наглядно контролировать расход квот Flash Lite (500 RPD) и Flash (20 RPD).
 */
object GeminiUsageTracker {
    private const val PREFS_NAME = "stocky_gemini_usage_prefs"
    private const val KEY_DAY = "utc_day"
    private const val KEY_DATA = "usage_json"

    private val lock = Any()
    private val usageByModel = ConcurrentHashMap<String, GeminiModelUsage>()

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var currentUtcDay: String = utcDayString()

    private val _usage = MutableStateFlow<List<GeminiModelUsage>>(emptyList())
    val usage: StateFlow<List<GeminiModelUsage>> = _usage.asStateFlow()

    fun init(appContext: Context) {
        synchronized(lock) {
            if (prefs != null) return
            prefs = appContext.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            loadLocked()
            publishLocked()
        }
    }

    fun rpdLimitFor(model: String): Int {
        val lower = model.lowercase()
        return when {
            lower.startsWith("gemma-") -> 14_400
            lower.contains("flash-lite") -> 500
            lower.contains("flash") -> 20
            lower.contains("pro") -> 20
            else -> 50
        }
    }

    fun recordRequest(
        model: String,
        httpCode: Int,
    ) {
        if (model.isBlank()) return
        synchronized(lock) {
            rolloverIfNeededLocked()
            val prev =
                usageByModel[model]
                    ?: GeminiModelUsage(
                        model = model,
                        requestsToday = 0,
                        rpdLimit = rpdLimitFor(model),
                        hits429Today = 0,
                        lastUsedMs = 0L,
                    )
            val updated =
                prev.copy(
                    requestsToday = prev.requestsToday + 1,
                    rpdLimit = rpdLimitFor(model),
                    hits429Today = prev.hits429Today + if (httpCode == 429) 1 else 0,
                    lastUsedMs = System.currentTimeMillis(),
                )
            usageByModel[model] = updated
            persistLocked()
            publishLocked()
        }
    }

    fun totalRequestsToday(): Int =
        synchronized(lock) {
            rolloverIfNeededLocked()
            usageByModel.values.sumOf { it.requestsToday }
        }

    fun resetToday() {
        synchronized(lock) {
            currentUtcDay = utcDayString()
            usageByModel.clear()
            persistLocked()
            publishLocked()
        }
    }

    private fun rolloverIfNeededLocked() {
        val today = utcDayString()
        if (today != currentUtcDay) {
            currentUtcDay = today
            usageByModel.clear()
            persistLocked()
        }
    }

    private fun loadLocked() {
        val p = prefs ?: return
        val today = utcDayString()
        val savedDay = p.getString(KEY_DAY, "")
        if (savedDay != today) {
            currentUtcDay = today
            usageByModel.clear()
            persistLocked()
            return
        }
        currentUtcDay = today
        val raw = p.getString(KEY_DATA, null) ?: return
        runCatching {
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val model = keys.next()
                val o = root.optJSONObject(model) ?: continue
                usageByModel[model] =
                    GeminiModelUsage(
                        model = model,
                        requestsToday = o.optInt("req", 0).coerceAtLeast(0),
                        rpdLimit = rpdLimitFor(model),
                        hits429Today = o.optInt("r429", 0).coerceAtLeast(0),
                        lastUsedMs = o.optLong("ts", 0L).coerceAtLeast(0L),
                    )
            }
        }
    }

    private fun persistLocked() {
        val p = prefs ?: return
        runCatching {
            val root = JSONObject()
            usageByModel.forEach { (model, stat) ->
                root.put(
                    model,
                    JSONObject()
                        .put("req", stat.requestsToday)
                        .put("r429", stat.hits429Today)
                        .put("ts", stat.lastUsedMs),
                )
            }
            p.edit()
                .putString(KEY_DAY, currentUtcDay)
                .putString(KEY_DATA, root.toString())
                .apply()
        }
    }

    private fun publishLocked() {
        _usage.value =
            usageByModel.values
                .sortedWith(compareByDescending<GeminiModelUsage> { it.requestsToday }.thenByDescending { it.lastUsedMs })
    }

    private fun utcDayString(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date())
}
