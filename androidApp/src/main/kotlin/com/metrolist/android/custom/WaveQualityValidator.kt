package com.metrolist.android.custom

import com.metrolist.shared.model.SongItem
import java.util.Calendar

data class EraValidationResult(
    val verifiedMatch: Boolean,
    val knownMismatch: Boolean,
)

/**
 * Детерминированный пост-валидатор качества и фильтров «Моей волны»:
 * - Защита от мусорных версий (slowed, sped up, nightcore, remix, cover, live, clean, snippet, skit);
 * - Защита от ремастеров и сборников (Remastered / Deluxe / Greatest Hits / Best Of);
 * - Строгая пост-валидация фильтров «Язык» (включая «Без слов») и «Эпоха» (включая 90-е / 2000-е / Ретро).
 */
object WaveQualityValidator {
    private const val DAY_MS = 24L * 3600L * 1_000L
    const val FRESH_MAX_AGE_DAYS = 366
    const val ANY_FRESH_QUOTA_MAX_AGE_DAYS = 731
    const val MODERN_MAX_AGE_DAYS = 1_826

    private val ALWAYS_UNWANTED_SUBSTRINGS =
        listOf(
            "slowed",
            "sped up",
            "spedup",
            "speed up",
            "nightcore",
            "reverb",
            "8d audio",
            "8d ",
            "clean version",
            "radio edit",
            "censored",
            "цензур",
            "live at",
            "live from",
            "live session",
            "unplugged",
            "acoustic",
            "акустика",
            "bass boosted",
            "snippet",
            "сниппет",
            "tiktok",
            "тикток",
            "mashup",
            "мешап",
            "pitch",
            "interlude",
            "интерлюд",
            "ringtone",
            "рингтон",
        )

    private val VOCAL_ONLY_UNWANTED_SUBSTRINGS =
        listOf(
            "karaoke",
            "караоке",
            "instrumental",
            "инструментал",
        )

    private val ALWAYS_UNWANTED_WORD_REGEXES =
        listOf(
            "cover",
            "кавер",
            "remix",
            "ремикс",
            "live",
            "лайв",
            "skit",
            "скит",
            "intro",
            "интро",
            "outro",
            "аутро",
            "8d",
        ).map { word ->
            word to Regex("(?<![a-zа-яё0-9])${Regex.escape(word)}(?![a-zа-яё0-9])")
        }

    private val VOCAL_ONLY_UNWANTED_WORD_REGEXES =
        listOf("минус", "minus", "instrumental").map { word ->
            word to Regex("(?<![a-zа-яё0-9])${Regex.escape(word)}(?![a-zа-яё0-9])")
        }

    private val REISSUE_ALBUM_MARKERS =
        listOf(
            "remaster",
            "deluxe",
            "anniversary",
            "greatest hits",
            "best of",
            "anthology",
            "collection",
            "the essential",
            "expanded edition",
            "special edition",
            "collector's edition",
            "сборник",
            "лучшее",
            "лучшие хиты",
            "юбилейн",
            "переиздан",
        )

    private val INSTRUMENTAL_POSITIVE_MARKERS =
        listOf(
            "instrumental",
            "инструментал",
            "beat",
            "бит",
            "phonk",
            "фонк",
            "lo-fi",
            "lofi",
            "ambient",
            "synthwave",
            "retrowave",
            "ost",
            "soundtrack",
            "theme",
            "overture",
            "nocturne",
            "prelude",
            "techno",
            "house",
            "dnb",
            "drum and bass",
            "dubstep",
        )

    private val INSTRUMENTAL_NEGATIVE_MARKERS =
        listOf(
            "feat.",
            "ft.",
            "featuring",
            "acapella",
            "a cappella",
            "vocal",
            "lyrics",
            "при уч.",
        )

    fun hasUnwantedVersionTag(
        candLower: String,
        targetLower: String,
        allowInstrumental: Boolean = false,
    ): Boolean {
        if (ALWAYS_UNWANTED_SUBSTRINGS.any { badTag -> candLower.contains(badTag) && !targetLower.contains(badTag) }) {
            return true
        }
        if (ALWAYS_UNWANTED_WORD_REGEXES.any { (_, regex) ->
                regex.containsMatchIn(candLower) && !regex.containsMatchIn(targetLower)
            }
        ) {
            return true
        }
        if (!allowInstrumental) {
            if (VOCAL_ONLY_UNWANTED_SUBSTRINGS.any { badTag -> candLower.contains(badTag) && !targetLower.contains(badTag) }) {
                return true
            }
            if (VOCAL_ONLY_UNWANTED_WORD_REGEXES.any { (_, regex) ->
                    regex.containsMatchIn(candLower) && !regex.containsMatchIn(targetLower)
                }
            ) {
                return true
            }
        }
        return false
    }

    /** Отсекает переиздания и сборники при определении реального года выхода трека. */
    fun isReissueOrCompilationAlbum(
        albumTitle: String?,
        albumType: String? = null,
    ): Boolean {
        if (albumType != null && albumType.trim().equals("compilation", ignoreCase = true)) {
            return true
        }
        val lower = albumTitle?.trim()?.lowercase().orEmpty()
        if (lower.isBlank()) return false
        return REISSUE_ALBUM_MARKERS.any { lower.contains(it) }
    }

    /** Отсекает альбомные записи (`ym_alb_` / `dz_alb_`), скиты и слишком короткие треки для свежего пула. */
    fun isRealTrackForFreshPool(track: ExternalCatalogTrack): Boolean {
        val extId = track.externalId.trim().lowercase()
        if (extId.startsWith("ym_alb_") || extId.startsWith("dz_alb_")) return false
        if (track.artist.isBlank() || track.title.isBlank()) return false
        if (track.durationSec != null && track.durationSec in 1L..54L) return false
        val lower = "${track.artist} ${track.title}".lowercase()
        if (hasUnwantedVersionTag(candLower = lower, targetLower = "", allowInstrumental = false)) return false
        return true
    }

    /** Детерминированная пост-проверка языка после резолва. */
    fun matchesLanguageFilter(
        artist: String,
        title: String,
        language: WaveLanguage,
    ): Boolean =
        when (language) {
            WaveLanguage.ANY -> true
            WaveLanguage.RUSSIAN -> LocalCensorshipAdvisor.isRussianTrack(artist, title)
            WaveLanguage.FOREIGN -> !LocalCensorshipAdvisor.isRussianTrack(artist, title)
            WaveLanguage.INSTRUMENTAL -> {
                val combined = "$artist $title".lowercase()
                val hasVocalMarkers = INSTRUMENTAL_NEGATIVE_MARKERS.any { combined.contains(it) }
                !hasVocalMarkers
            }
        }

    fun isLikelyInstrumentalTrack(
        artist: String,
        title: String,
    ): Boolean {
        val combined = "$artist $title".lowercase()
        return INSTRUMENTAL_POSITIVE_MARKERS.any { combined.contains(it) }
    }

    /**
     * Строгая проверка соответствия трека выбранной «Эпохе» по самой ранней известной дате/году выхода.
     */
    fun evaluateEraMatch(
        earliestDateMs: Long?,
        earliestYear: Int?,
        era: WaveEra,
        maxAgeDays: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): EraValidationResult {
        val validYear = earliestYear?.takeIf { it in 1900..2100 }
        val validDateMs = earliestDateMs?.takeIf { it > 0L }
        val resolvedYear =
            validYear ?: validDateMs?.let { ms ->
                Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.YEAR)
            }

        return when (era) {
            WaveEra.Y90S -> {
                when {
                    resolvedYear == null -> EraValidationResult(verifiedMatch = false, knownMismatch = false)
                    resolvedYear in 1990..1999 -> EraValidationResult(verifiedMatch = true, knownMismatch = false)
                    else -> EraValidationResult(verifiedMatch = false, knownMismatch = true)
                }
            }

            WaveEra.Y2000S -> {
                when {
                    resolvedYear == null -> EraValidationResult(verifiedMatch = false, knownMismatch = false)
                    resolvedYear in 2000..2009 -> EraValidationResult(verifiedMatch = true, knownMismatch = false)
                    else -> EraValidationResult(verifiedMatch = false, knownMismatch = true)
                }
            }

            WaveEra.RETRO -> {
                when {
                    resolvedYear == null -> EraValidationResult(verifiedMatch = false, knownMismatch = false)
                    resolvedYear <= 2005 -> EraValidationResult(verifiedMatch = true, knownMismatch = false)
                    else -> EraValidationResult(verifiedMatch = false, knownMismatch = true)
                }
            }

            WaveEra.FRESH, WaveEra.MODERN, WaveEra.ANY -> {
                val cutoffMs = nowMs - maxAgeDays.toLong() * DAY_MS
                val cutoffYear = Calendar.getInstance().apply { timeInMillis = cutoffMs }.get(Calendar.YEAR)

                if (validYear != null && validYear < cutoffYear) {
                    return EraValidationResult(verifiedMatch = false, knownMismatch = true)
                }
                if (validDateMs != null) {
                    return if (validDateMs >= cutoffMs) {
                        EraValidationResult(verifiedMatch = true, knownMismatch = false)
                    } else {
                        EraValidationResult(verifiedMatch = false, knownMismatch = true)
                    }
                }
                if (validYear != null) {
                    val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
                    val currentYear = cal.get(Calendar.YEAR)
                    val currentMonth = cal.get(Calendar.MONTH) + 1
                    return when {
                        validYear >= currentYear -> EraValidationResult(verifiedMatch = true, knownMismatch = false)
                        validYear > cutoffYear -> EraValidationResult(verifiedMatch = true, knownMismatch = false)
                        maxAgeDays <= FRESH_MAX_AGE_DAYS && currentMonth >= 10 ->
                            EraValidationResult(verifiedMatch = false, knownMismatch = true)
                        else -> EraValidationResult(verifiedMatch = true, knownMismatch = false)
                    }
                }
                EraValidationResult(verifiedMatch = false, knownMismatch = false)
            }
        }
    }

    /** Проверяет, принадлежит ли трек ядру знакомых артистов (для отсева в режиме «Незнакомое»). */
    fun isFamiliarCoreArtist(
        song: SongItem,
        coreArtistKeys: Set<String>,
    ): Boolean {
        if (coreArtistKeys.isEmpty()) return false
        val raw = song.artists.joinToString(", ") { it.name }.trim()
        return CustomConfigStore.splitArtistNames(raw).any { single ->
            val key = CustomConfigStore.buildArtistKey(single)
            key.isNotBlank() && key in coreArtistKeys
        }
    }
}
