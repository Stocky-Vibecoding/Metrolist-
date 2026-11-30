package com.metrolist.android.custom

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

enum class MascotEventType(
    val cooldownMs: Long,
) {
    VK_CENSORSHIP_BYPASS(50_000L),
    AUTO_PIVOT_SKIPS(15_000L),
    MANUAL_PIVOT(4_000L),
    OFFLINE_WAVE_FALLBACK(60_000L),
    LATE_NIGHT_START(4 * 60 * 60 * 1_000L),
    WAVE_WARMED_OFFLINE(5_000L),
}

data class MascotEventMessage(
    val id: Long,
    val type: MascotEventType,
    val text: String,
    val timestampMs: Long,
)

/**
 * Бесплатные (0 запросов к Gemini) живые реакции маскота на события плеера и резолвера.
 */
object MascotEventPhrases {
    private val seq = AtomicLong(0L)
    private val lastEmittedAtMs = ConcurrentHashMap<MascotEventType, Long>()
    private val lastLineByType = ConcurrentHashMap<MascotEventType, String>()

    private val _latestEvent = MutableStateFlow<MascotEventMessage?>(null)
    val latestEvent: StateFlow<MascotEventMessage?> = _latestEvent.asStateFlow()

    fun emit(
        type: MascotEventType,
        customText: String? = null,
    ) {
        val now = System.currentTimeMillis()
        val prevAt = lastEmittedAtMs[type] ?: 0L
        if (customText == null && now - prevAt < type.cooldownMs) return
        lastEmittedAtMs[type] = now

        val text = customText?.takeIf { it.isNotBlank() } ?: pickLine(type)
        lastLineByType[type] = text
        _latestEvent.value =
            MascotEventMessage(
                id = seq.incrementAndGet(),
                type = type,
                text = text,
                timestampMs = now,
            )
    }

    fun emitLateNightIfApplicable() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour >= 23 || hour <= 4) {
            emit(MascotEventType.LATE_NIGHT_START)
        }
    }

    fun consume(eventId: Long) {
        val current = _latestEvent.value
        if (current != null && current.id == eventId) {
            _latestEvent.value = null
        }
    }

    private fun pickLine(type: MascotEventType): String {
        val pool =
            when (type) {
                MascotEventType.VK_CENSORSHIP_BYPASS ->
                    listOf(
                        "Обошли цензуру через VK — слушаем оригинал!",
                        "Яндекс порезал, но VK спас полную версию.",
                        "Чистый оригинал из VK, без запикиваний.",
                        "Забрала полную версию из VK, так намного лучше.",
                    )

                MascotEventType.AUTO_PIVOT_SKIPS ->
                    listOf(
                        "Поняла, не тот вайб — разворачиваю волну!",
                        "Пять скипов подряд? Сейчас сменю подачу.",
                        "Окей, перестраиваю поток под другой настрой.",
                        "Меняю ритм волны — сейчас попадём в точку.",
                    )

                MascotEventType.MANUAL_PIVOT ->
                    listOf(
                        "Поймала двойной тап — разворачиваю волну!",
                        "Кручу руль волны в другую сторону!",
                        "Окей, меняю курс — сейчас поймаем новый вайб!",
                        "Разворот принят, подбираю другой срез вкуса.",
                    )

                MascotEventType.OFFLINE_WAVE_FALLBACK ->
                    listOf(
                        "Сети нет, но кэш на месте — крутим офлайн-волну.",
                        "Автономный режим: достала треки из локального кэша.",
                        "Без интернета не заглохнем — играем из запасов!",
                    )

                MascotEventType.LATE_NIGHT_START ->
                    listOf(
                        "Поздняя ночь — идеальное время для глубокого звука.",
                        "Ночной эфир открыт, погнали под фонари.",
                        "Не спится? Тогда держи правильный ночной вайб.",
                    )

                MascotEventType.WAVE_WARMED_OFFLINE ->
                    listOf(
                        "Волна прогрета в дорогу — хватит без связи!",
                        "Запас треков в кэше готов, можно ехать.",
                    )
            }
        val prev = lastLineByType[type]
        return pool.filterNot { it == prev }.ifEmpty { pool }.random()
    }
}
