package com.metrolist.android.custom

import java.util.concurrent.ConcurrentHashMap

enum class MascotEventType(
    val cooldownMs: Long,
) {
    CENSORSHIP_BYPASS_VK(3 * 60 * 1_000L),
    AUTO_PIVOT(90 * 1_000L),
    OFFLINE_WAVE(5 * 60 * 1_000L),
    LATE_NIGHT(20 * 60 * 1_000L),
}

/**
 * Бесплатные (0 запросов к Gemini API) короткие реплики-триггеры маскота
 * на заметные события плеера и резолвера.
 */
object MascotEventPhrases {
    private val lastShownAtMs = ConcurrentHashMap<MascotEventType, Long>()
    private val lastPhraseByType = ConcurrentHashMap<MascotEventType, String>()

    @Volatile
    private var pendingEvent: Pair<MascotEventType, Long>? = null

    fun postEvent(type: MascotEventType) {
        pendingEvent = type to System.currentTimeMillis()
    }

    fun consumePendingPhrase(): String? {
        val (type, postedAt) = pendingEvent ?: return null
        pendingEvent = null
        if (System.currentTimeMillis() - postedAt > 45_000L) return null
        return tryPickPhrase(type)
    }

    fun tryPickPhrase(type: MascotEventType): String? {
        val now = System.currentTimeMillis()
        val last = lastShownAtMs[type] ?: 0L
        if (now - last < type.cooldownMs) return null

        val pool = phrasesFor(type)
        if (pool.isEmpty()) return null
        val prev = lastPhraseByType[type]
        val chosen = pool.filterNot { it == prev }.ifEmpty { pool }.random()
        lastShownAtMs[type] = now
        lastPhraseByType[type] = chosen
        return chosen
    }

    private fun phrasesFor(type: MascotEventType): List<String> =
        when (type) {
            MascotEventType.CENSORSHIP_BYPASS_VK ->
                listOf(
                    "Яндекс порезал трек — достала чистый оригинал из VK.",
                    "Антицензура сработала: слушаем без запикиваний и вырезок.",
                    "Обошла цензуру через VK — так звучит честнее.",
                    "Оригинал из VK на месте, куплеты целы.",
                )

            MascotEventType.AUTO_PIVOT ->
                listOf(
                    "Поняла намёк — резко меняю вайб волны!",
                    "Три скипа подряд? Перестраиваю поток под другой настрой.",
                    "Окей, это мимо — захожу с другой стороны твоего вкуса.",
                )

            MascotEventType.OFFLINE_WAVE ->
                listOf(
                    "Сети нет, но наш 4 ГБ кэш всё держит.",
                    "Офлайн-режим: достаю лучшее из локального кэша.",
                    "Без интернета не пропадём — кручу сохранённую волну.",
                )

            MascotEventType.LATE_NIGHT ->
                listOf(
                    "Ночной режим: держу атмосферу поглубже и поровнее.",
                    "За окном ночь — самое время для правильного бита.",
                    "Поздний заезд? Подстраиваю волну под ночной вайб.",
                )
        }
}
