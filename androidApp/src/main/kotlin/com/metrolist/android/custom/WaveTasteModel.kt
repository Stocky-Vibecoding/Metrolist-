package com.metrolist.android.custom

import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp
import kotlin.math.ln

/**
 * Градиентная модель вкуса для «Моей волны»:
 * - Взвешенные реакции вместо бинарного «скип / лайк»;
 * - Time Decay (свежие 14 дней весят выше старых прослушиваний 90+ дней);
 * - Session Drift (скользящий микро-вайб последних 4–5 треков сессии);
 * - Мягкая поправка на время суток при фильтре «Любое» настроение;
 * - Промпт-слоты «Лестницы открытий» (60% граф соседей / 25% deep cuts / 15% джокеры).
 */
object WaveTasteModel {
    const val WEIGHT_FAST_SKIP_UNDER_10S = -2.0
    const val WEIGHT_QUICK_SKIP_10_28S = -0.8
    const val WEIGHT_COMPLETION_75 = 1.0
    const val WEIGHT_REPLAY_OR_BACK = 2.5
    const val WEIGHT_ARTIST_VISIT = 1.5
    const val WEIGHT_LIKE = 4.0

    private const val HALF_LIFE_DAYS = 21.0
    private const val DAY_MS = 24.0 * 3600.0 * 1000.0
    private val LN2 = ln(2.0)

    private val sessionArtistDelta = ConcurrentHashMap<String, Double>()
    private val sessionDriftLock = Any()
    private val sessionDriftTracks = ArrayDeque<String>()

    /** Экспоненциальное затухание: события 0–14 дней весят 0.63–1.0, старше 90 дней — 0.15. */
    fun timeDecayFactor(
        lastEventMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Double {
        if (lastEventMs <= 0L) return 0.35
        val ageDays = ((nowMs - lastEventMs).coerceAtLeast(0L)).toDouble() / DAY_MS
        return exp(-LN2 * ageDays / HALF_LIFE_DAYS).coerceIn(0.15, 1.0)
    }

    /** Итоговый взвешенный балл артиста с учётом Time Decay и градиентных реакций. */
    fun computeArtistRankScore(
        stat: LocalArtistStat,
        nowMs: Long = System.currentTimeMillis(),
    ): Double {
        val decay = timeDecayFactor(stat.lastPlayedMs, nowMs)
        val base =
            stat.plays * 0.8 +
                stat.completes * 2.4 +
                stat.likes * 4.0 +
                stat.weightedScore * 1.2
        val recencyBonus =
            when {
                stat.lastPlayedMs <= 0L -> 0.0
                (nowMs - stat.lastPlayedMs) <= 7L * 24L * 3600L * 1000L -> 7.5
                (nowMs - stat.lastPlayedMs) <= 14L * 24L * 3600L * 1000L -> 5.0
                (nowMs - stat.lastPlayedMs) <= 30L * 24L * 3600L * 1000L -> 2.5
                else -> 0.5
            }
        val sessionBonus = sessionDeltaForArtist(stat.displayName)
        return (base * decay + recencyBonus + sessionBonus).coerceAtLeast(0.0)
    }

    fun recordSessionArtistSignal(
        rawArtist: String,
        weightDelta: Double,
        trackLabel: String? = null,
    ) {
        if (rawArtist.isNotBlank()) {
            CustomConfigStore.splitArtistNames(rawArtist).forEach { single ->
                val norm = CustomConfigStore.buildArtistKey(single)
                if (norm.isNotBlank()) {
                    val prev = sessionArtistDelta[norm] ?: 0.0
                    sessionArtistDelta[norm] = (prev + weightDelta).coerceIn(-6.0, 8.0)
                }
            }
        }
        if (weightDelta >= 1.0 && !trackLabel.isNullOrBlank()) {
            synchronized(sessionDriftLock) {
                sessionDriftTracks.remove(trackLabel)
                sessionDriftTracks.addFirst(trackLabel)
                while (sessionDriftTracks.size > 5) {
                    sessionDriftTracks.removeLast()
                }
            }
        }
    }

    fun sessionDeltaForArtist(rawArtist: String): Double {
        if (rawArtist.isBlank() || sessionArtistDelta.isEmpty()) return 0.0
        var sum = 0.0
        CustomConfigStore.splitArtistNames(rawArtist).forEach { single ->
            val norm = CustomConfigStore.buildArtistKey(single)
            sum += sessionArtistDelta[norm] ?: 0.0
        }
        return sum
    }

    fun currentSessionDriftTracks(): List<String> =
        synchronized(sessionDriftLock) { sessionDriftTracks.toList() }

    fun resetSessionDrift() {
        sessionArtistDelta.clear()
        synchronized(sessionDriftLock) { sessionDriftTracks.clear() }
    }

    /** Мягкая поправка на время суток — активна только при фильтре «Любое» настроение. */
    fun daypartVibeHint(
        cfg: CustomAppConfig,
        nowMs: Long = System.currentTimeMillis(),
    ): String? {
        if (cfg.waveMood != WaveMood.ANY) return null
        val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 6..11 -> "Сейчас утро — держи чистый, живой и собранный ритм без тяжёлого перегруза."
            in 12..17 -> "Сейчас день — можно давать более плотный бит, драйв и уверенную энергию."
            in 18..22 -> "Сейчас вечер — делай упор на насыщенную атмосферу и выразительный продакшн."
            else -> "Сейчас поздняя ночь — смещай подачу в более ровный, глубокий и атмосферный ночной вайб."
        }
    }

    fun isLateNight(nowMs: Long = System.currentTimeMillis()): Boolean {
        val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        return hour >= 23 || hour < 5
    }

    /**
     * Формирует инструкцию «Лестницы открытий» для промпта Gemini:
     * даёт ощущение свежих находок без ухода в случайный мусор.
     */
    fun discoveryLadderPromptInstruction(character: WaveCharacter): String =
        when (character) {
            WaveCharacter.FAVORITE ->
                "ЛЕСТНИЦА ОТКРЫТИЙ (Любимое): ~45% сильных и редких альбомных треков (deep cuts, не только топ-3 хита) от артистов ядра + ~55% прямых соседей по сцене и общим фитам."
            WaveCharacter.DISCOVERY ->
                "ЛЕСТНИЦА ОТКРЫТИЙ (Незнакомое): 100% новых открытий — ~70% прямые соседи по сцене/продюсерам/фитам (БЕЗ главных артистов из ядра) + ~30% смелые свежие джокеры из смежных микрожанров."
            WaveCharacter.POPULAR ->
                "ЛЕСТНИЦА ОТКРЫТИЙ (Популярное): ~70% громких хитов и чартовых бэнгеров нужной сцены + ~30% ярких свежих треков близкого звучания."
            WaveCharacter.DEFAULT ->
                "ЛЕСТНИЦА ОТКРЫТИЙ (ОБЯЗАТЕЛЬНАЯ СТРУКТУРА ПАЧКИ): ~60% прямые соседи по музыкальной сцене (общие фиты, продюсеры, близкие артисты к дослушанным трекам) + ~25% глубокие треки знакомых артистов (deep cuts, НЕ их 3 самых заезженных хита) + ~15% свежие «джокеры» из смежных микрожанров, которые органично расширяют вкус."
        }
}
