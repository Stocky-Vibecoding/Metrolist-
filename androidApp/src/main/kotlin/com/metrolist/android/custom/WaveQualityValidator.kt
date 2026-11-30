package com.metrolist.android.custom

import java.util.Calendar

data class EraCheckResult(
    val verifiedMatch: Boolean,
    val knownMismatch: Boolean,
)

/**
 * Детерминированный локальный пост-валидатор для очереди «Моей волны» и свежего пула каталогов.
 * Исправляет галлюцинации LLM по годам, языкам, ремастерам, скитам и запрещённым версиям.
 */
object WaveQualityValidator {
    private const val DAY_MS = 24L * 3600L * 1_000L
    const val FRESH_MAX_AGE_DAYS = 366
    const val ANY_FRESH_QUOTA_MAX_AGE_DAYS = 731
    const val MODERN_MAX_AGE_DAYS = 1_826

    private val REISSUE_KEYWORDS =
        listOf(
            "remaster",
            "deluxe",
            "expanded",
            "anniversary",
            "greatest hits",
            "best of",
            "the best",
            "anthology",
            "gold collection",
            "золотые хиты",
            "лучшие хиты",
            "лучшее",
            "сборник",
            "переиздан",
            "юбилейн",
        )

    private val SKIT_WORD_REGEXES =
        listOf("skit", "скит", "intro", "интро", "outro", "аутро", "interlude", "интерлюдия").map { word ->
            Regex("(?<![a-zа-яё0-9])${Regex.escape(word)}(?![a-zа-яё0-9])")
        }

    private val ALWAYS_UNWANTED_SUBSTRINGS =
        listOf(
            "slowed",
            "sped up",
            "spedup",
            "speed up",
            "nightcore",
            "reverb",
            "8d audio",
            "karaoke",
            "караоке",
            "clean version",
            "radio edit",
            "censored",
            "цензур",
            "live at",
            "acoustic",
            "акустика",
            "bass boosted",
            "snippet",
            "сниппет",
            "tiktok",
            "тикток",
            "mashup",
            "мешап",
        )

    private val ALWAYS_UNWANTED_WORDS =
        listOf("cover", "кавер", "remix", "ремикс", "live", "8d", "skit", "скит", "interlude").map { word ->
            Regex("(?<![a-zа-яё0-9])${Regex.escape(word)}(?![a-zа-яё0-9])")
        }

    private val INSTRUMENTAL_WORDS =
        listOf("instrumental", "инструментал", "минус", "minus").map { word ->
            Regex("(?<![a-zа-яё0-9])${Regex.escape(word)}(?![a-zа-яё0-9])")
        }

    private val VOCAL_INDICATORS_FOR_INSTRUMENTAL =
        listOf("feat.", "ft.", "featuring", "при уч.", "acapella", "акапелла")

    fun isReissueOrCompilationAlbum(
        albumTitle: String?,
        albumType: String? = null,
    ): Boolean {
        if (albumType?.trim().equals("compilation", ignoreCase = true)) return true
        val lower = albumTitle?.trim()?.lowercase().orEmpty()
        if (lower.isBlank()) return false
        return REISSUE_KEYWORDS.any { lower.contains(it) }
    }

    fun isAlbumPlaceholderId(externalId: String?): Boolean {
        val id = externalId?.trim().orEmpty()
        return id.startsWith("ym_alb_") || id.startsWith("dz_alb_")
    }

    fun isSkitOrNonTrack(
        title: String,
        durationSec: Long? = null,
    ): Boolean {
        val clean = title.trim()
        if (clean.isBlank()) return true
        if (durationSec != null && durationSec in 1L..54L) return true
        val lower = clean.lowercase()
        if (SKIT_WORD_REGEXES.any { it.containsMatchIn(lower) }) {
            // Длинные треки (>120с), случайно содержащие "Intro" в названии, допускаем
            if (durationSec == null || durationSec < 120L) return true
        }
        return false
    }

    fun isRealCatalogTrack(track: ExternalCatalogTrack): Boolean {
        if (isAlbumPlaceholderId(track.externalId)) return false
        if (track.artist.isBlank() || track.title.isBlank()) return false
        if (isSkitOrNonTrack(track.title, track.durationSec)) return false
        val lower = "${track.artist} ${track.title}".lowercase()
        if (hasUnwantedVersionTag(candLower = lower, targetLower = "", allowInstrumental = false)) return false
        return true
    }

    fun hasUnwantedVersionTag(
        candLower: String,
        targetLower: String,
        allowInstrumental: Boolean = false,
    ): Boolean {
        if (ALWAYS_UNWANTED_SUBSTRINGS.any { bad -> candLower.contains(bad) && !targetLower.contains(bad) }) {
            return true
        }
        if (ALWAYS_UNWANTED_WORDS.any { regex -> regex.containsMatchIn(candLower) && !regex.containsMatchIn(targetLower) }) {
            return true
        }
        if (!allowInstrumental &&
            INSTRUMENTAL_WORDS.any { regex -> regex.containsMatchIn(candLower) && !regex.containsMatchIn(targetLower) }
        ) {
            return true
        }
        return false
    }

    fun matchesLanguageFilter(
        artist: String,
        title: String,
        filter: WaveLanguage,
    ): Boolean {
        val isRu = LocalCensorshipAdvisor.isRussianTrack(artist, title)
        return when (filter) {
            WaveLanguage.ANY -> true
            WaveLanguage.RUSSIAN -> isRu
            WaveLanguage.FOREIGN -> !isRu
            WaveLanguage.INSTRUMENTAL -> {
                val lower = "$artist $title".lowercase()
                VOCAL_INDICATORS_FOR_INSTRUMENTAL.none { lower.contains(it) }
            }
        }
    }

    fun evaluateEra(
        earliestDateMs: Long?,
        earliestYear: Int?,
        era: WaveEra,
        maxAgeDays: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): EraCheckResult {
        val resolvedYear =
            earliestYear?.takeIf { it in 1900..2100 }
                ?: earliestDateMs?.takeIf { it > 0L }?.let { ms ->
                    Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.YEAR)
                }

        return when (era) {
            WaveEra.Y90S -> {
                if (resolvedYear == null) {
                    EraCheckResult(verifiedMatch = false, knownMismatch = false)
                } else if (resolvedYear in 1990..1999) {
                    EraCheckResult(verifiedMatch = true, knownMismatch = false)
                } else {
                    EraCheckResult(verifiedMatch = false, knownMismatch = true)
                }
            }

            WaveEra.Y2000S -> {
                if (resolvedYear == null) {
                    EraCheckResult(verifiedMatch = false, knownMismatch = false)
                } else if (resolvedYear in 2000..2009) {
                    EraCheckResult(verifiedMatch = true, knownMismatch = false)
                } else {
                    EraCheckResult(verifiedMatch = false, knownMismatch = true)
                }
            }

            WaveEra.RETRO -> {
                if (resolvedYear == null) {
                    EraCheckResult(verifiedMatch = false, knownMismatch = false)
                } else if (resolvedYear in 1960..2004) {
                    EraCheckResult(verifiedMatch = true, knownMismatch = false)
                } else {
                    EraCheckResult(verifiedMatch = false, knownMismatch = true)
                }
            }

            WaveEra.FRESH, WaveEra.MODERN, WaveEra.ANY -> {
                val effectiveDays =
                    when (era) {
                        WaveEra.FRESH -> FRESH_MAX_AGE_DAYS
                        WaveEra.MODERN -> MODERN_MAX_AGE_DAYS
                        else -> maxAgeDays
                    }
                val cutoffMs = nowMs - effectiveDays.toLong() * DAY_MS
                val cutoffCal = Calendar.getInstance().apply { timeInMillis = cutoffMs }
                val cutoffYear = cutoffCal.get(Calendar.YEAR)

                if (resolvedYear != null && resolvedYear < cutoffYear) {
                    return EraCheckResult(verifiedMatch = false, knownMismatch = true)
                }
                if (earliestDateMs != null && earliestDateMs > 0L) {
                    return if (earliestDateMs >= cutoffMs) {
                        EraCheckResult(verifiedMatch = true, knownMismatch = false)
                    } else {
                        EraCheckResult(verifiedMatch = false, knownMismatch = true)
                    }
                }
                if (resolvedYear != null) {
                    val cal = Calendar.getInstance()
                    val currentYear = cal.get(Calendar.YEAR)
                    val currentMonth = cal.get(Calendar.MONTH) + 1
                    return when {
                        resolvedYear >= currentYear -> EraCheckResult(verifiedMatch = true, knownMismatch = false)
                        resolvedYear > cutoffYear -> EraCheckResult(verifiedMatch = true, knownMismatch = false)
                        effectiveDays <= FRESH_MAX_AGE_DAYS && currentMonth >= 10 ->
                            EraCheckResult(verifiedMatch = false, knownMismatch = true)
                        else -> EraCheckResult(verifiedMatch = true, knownMismatch = false)
                    }
                }
                EraCheckResult(verifiedMatch = false, knownMismatch = false)
            }
        }
    }

    fun isCoreKnownArtist(
        artist: String,
        coreArtistKeys: Set<String>,
    ): Boolean {
        if (coreArtistKeys.isEmpty() || artist.isBlank()) return false
        return CustomConfigStore.splitArtistNames(artist).any { single ->
            val key = CustomConfigStore.buildArtistKey(single)
            key.isNotBlank() && key in coreArtistKeys
        }
    }
}
