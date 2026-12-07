package com.metrolist.android.custom

import android.util.Log
import com.metrolist.shared.api.listenbrainz.ListenBrainz
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.scrobble.ScrobbleProvider
import com.metrolist.shared.scrobble.ScrobbleSessions
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTube
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.state.SongLikeState
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AiPlaylistResult(
    val query: String,
    val songs: List<SongItem>,
)

data class InstantWaveStarter(
    val songs: List<SongItem>,
    val isFromSavedWave: Boolean,
)

data class WaveWarmupProgress(
    val done: Int,
    val total: Int,
    val currentTitle: String = "",
    val isRunning: Boolean = false,
)

private data class StructuredTasteProfile(
    val coreRecentTracks: List<String>,
    val topArtists: List<String>,
    val extraContextTracks: List<String>,
    val sessionPositiveTracks: List<String>,
    val graphNeighborHints: List<String> = emptyList(),
) {
    val isNotEmpty: Boolean
        get() =
            coreRecentTracks.isNotEmpty() ||
                topArtists.isNotEmpty() ||
                extraContextTracks.isNotEmpty() ||
                sessionPositiveTracks.isNotEmpty()
}

private data class ResolvedWaveCandidate(
    val song: SongItem,
    val isRu: Boolean,
    val isFreshSlot: Boolean,
    val verifiedFresh: Boolean,
    val knownStale: Boolean,
)

private data class LiveFreshPoolResult(
    val suggestions: List<AiTrackSuggestion>,
    val releaseDatesByKey: Map<String, Pair<Int?, Long?>>,
)

class AiWaveEngine(
    private val configStore: CustomConfigStore,
    private val geminiClient: GeminiClient,
) {
    private val waveMutex = Mutex()
    private val sessionSkippedUntilMs = ConcurrentHashMap<String, Long>()
    private val sessionSkippedLabels = ConcurrentHashMap<String, String>()
    private val recentDislikedSongIds = ConcurrentHashMap<String, Long>()
    private val sessionPositiveLabels = ArrayDeque<String>()
    private val sessionLock = Any()

    @Volatile
    private var consecutiveQuickSkips: Int = 0

    @Volatile
    private var lastAutoPivotMs: Long = 0L

    @Volatile
    var isEarlyBatchPending: Boolean = false
        private set

    private val _isWaveRequestInFlight = MutableStateFlow(false)
    val isWaveRequestInFlightFlow: StateFlow<Boolean> = _isWaveRequestInFlight.asStateFlow()
    val isWaveRequestInFlight: Boolean
        get() = _isWaveRequestInFlight.value

    private val _isGeneratingWave = MutableStateFlow(false)
    val isGeneratingWave: StateFlow<Boolean> = _isGeneratingWave.asStateFlow()

    private val _statusText = MutableStateFlow<String?>(null)
    val statusText: StateFlow<String?> = _statusText.asStateFlow()

    init {
        sharedInstance = this
    }

    /**
     * Мгновенный старт волны с честным флагом источника (`isFromSavedWave`):
     * - `true`: реальная сохранённая очередь волны (`lastWaveTracks`)
     * - `false`: аварийный фолбэк из локального кэша 4 ГБ или лайков (хвост нужно сразу обновить свежей волной)
     */
    private fun orderedLikedSongsByRecency(): List<SongItem> {
        val raw = SongLikeState.likedSongs
        val recency = SongLikeState.likedSongRecency
        if (recency.isEmpty()) return raw
        val positions = recency.withIndex().associate { it.value to it.index }
        return raw.sortedBy { positions[it.id] ?: Int.MAX_VALUE }
    }

    /**
     * Подбирает рабочую офлайн-волну из локального кэша (3 ГБ кэш волны + 1 ГБ защищённые лайки).
     * Сначала учитывает текущий вайб/язык, но при нехватке мягко добирает из всего локального кэша,
     * чтобы в деревне или при обрыве связи волна никогда не молчала.
     */
    fun buildOfflineWaveSongs(
        excludeIds: Set<String> = emptySet(),
        limit: Int = DEFAULT_WAVE_BATCH_SIZE,
        relaxFiltersIfEmpty: Boolean = true,
    ): List<SongItem> {
        val cfg = configStore.current
        val rawPool =
            CustomMediaCacheManager.getOfflineCachedSongs(
                preferredVibe = currentVibeTag(cfg),
                preferredArtists = configStore.getLocalTopArtists(15).toSet(),
                excludeIds = excludeIds,
                limit = (limit * 3).coerceAtLeast(36),
            )
        val unplayedClean =
            filterSongsByFeedback(
                rawPool,
                respectSessionSkips = true,
                respectPlayedCooldown = true,
            ).distinctBy { it.id }
        val feedbackClean =
            filterSongsByFeedback(
                rawPool,
                respectSessionSkips = true,
                respectPlayedCooldown = false,
            ).distinctBy { it.id }

        val langMatchedUnplayed =
            unplayedClean.filter { song ->
                val art = song.artists.joinToString(", ") { it.name }.trim()
                WaveQualityValidator.matchesLanguageFilter(art, song.title, cfg.waveLanguage)
            }
        val langMatchedAll =
            feedbackClean.filter { song ->
                val art = song.artists.joinToString(", ") { it.name }.trim()
                WaveQualityValidator.matchesLanguageFilter(art, song.title, cfg.waveLanguage)
            }

        val combined = LinkedHashMap<String, SongItem>()
        langMatchedUnplayed.forEach { combined[it.id] = withFallbackCover(it) }
        if (relaxFiltersIfEmpty && combined.size < limit) {
            unplayedClean.forEach { song ->
                if (combined.size < limit) {
                    combined.putIfAbsent(song.id, withFallbackCover(song))
                }
            }
        }
        if (relaxFiltersIfEmpty && combined.size < limit) {
            langMatchedAll.forEach { song ->
                if (combined.size < limit) {
                    combined.putIfAbsent(song.id, withFallbackCover(song))
                }
            }
        }
        if (relaxFiltersIfEmpty && combined.size < limit) {
            feedbackClean.forEach { song ->
                if (combined.size < limit) {
                    combined.putIfAbsent(song.id, withFallbackCover(song))
                }
            }
        }
        if (relaxFiltersIfEmpty && combined.isEmpty() && rawPool.isNotEmpty()) {
            rawPool.take(limit).forEach { song ->
                combined.putIfAbsent(song.id, withFallbackCover(song))
            }
        }
        if (relaxFiltersIfEmpty && combined.isEmpty() && excludeIds.isNotEmpty()) {
            val recycled =
                CustomMediaCacheManager.getOfflineCachedSongs(
                    preferredVibe = currentVibeTag(cfg),
                    preferredArtists = configStore.getLocalTopArtists(15).toSet(),
                    excludeIds = emptySet(),
                    limit = limit,
                )
            recycled.forEach { song ->
                combined.putIfAbsent(song.id, withFallbackCover(song))
            }
        }
        return combined.values.take(limit)
    }

    fun buildInstantStarterDetailed(
        excludeIds: Set<String> = emptySet(),
        limit: Int = 12,
    ): InstantWaveStarter {
        val cfg = configStore.current
        val isOnline = PlaybackNetworkStateStore.current.connected

        if (!isOnline) {
            val savedWaveOffline =
                filterSongsByFeedback(
                    cfg.lastWaveTracks.mapNotNull { it.toStarterSongItem() },
                    respectSessionSkips = true,
                    respectPlayedCooldown = false,
                ).filter {
                    it.id.isNotBlank() &&
                        it.id !in excludeIds &&
                        (CustomMediaCacheManager.hasLocalFileFast(it.id) || CustomMediaCacheManager.hasLocalFile(it.id))
                }.distinctBy { it.id }

            val offlinePool =
                buildOfflineWaveSongs(
                    excludeIds = excludeIds + savedWaveOffline.mapTo(HashSet()) { it.id },
                    limit = limit,
                )
            val combinedOffline = (savedWaveOffline + offlinePool).distinctBy { it.id }
            if (combinedOffline.isNotEmpty()) {
                return InstantWaveStarter(
                    songs = combinedOffline.take(limit),
                    isFromSavedWave = false,
                )
            }
        }

        val savedWave =
            filterSongsByFeedback(
                cfg.lastWaveTracks.mapNotNull { it.toStarterSongItem() },
                respectSessionSkips = true,
                respectPlayedCooldown = false,
            ).filter { it.id.isNotBlank() && it.id !in excludeIds }
                .distinctBy { it.id }

        if (savedWave.isNotEmpty() && isOnline) {
            return InstantWaveStarter(
                songs = savedWave.take(limit),
                isFromSavedWave = true,
            )
        }

        val offlinePool = buildOfflineWaveSongs(excludeIds = excludeIds, limit = limit)
        if (offlinePool.isNotEmpty()) {
            return InstantWaveStarter(
                songs = offlinePool.take(limit),
                isFromSavedWave = false,
            )
        }

        val rawLikedSeed =
            (
                orderedLikedSongsByRecency().take(36) +
                    cfg.likedTracksBackup.take(36).mapNotNull { it.toStarterSongItem() }
            ).filter { it.id.isNotBlank() && it.id !in excludeIds }
                .distinctBy { it.id }
        val unplayedLikedPool =
            filterSongsByFeedback(
                rawLikedSeed,
                respectSessionSkips = true,
                respectPlayedCooldown = true,
            ).shuffled()
        val recentLikedPool =
            unplayedLikedPool.ifEmpty {
                filterSongsByFeedback(
                    rawLikedSeed,
                    respectSessionSkips = true,
                    respectPlayedCooldown = false,
                ).shuffled()
            }

        return InstantWaveStarter(
            songs = recentLikedPool.take(limit),
            isFromSavedWave = false,
        )
    }

    fun buildInstantStarterSongs(
        excludeIds: Set<String> = emptySet(),
        limit: Int = 12,
    ): List<SongItem> = buildInstantStarterDetailed(excludeIds = excludeIds, limit = limit).songs

    /**
     * Подбирает 1–2 мгновенных трека-затравки строго под НОВЫЕ фильтры волны
     * (кэш 4 ГБ + свежие каталоги/лайки), чтобы при смене направления волны музыка
     * стартовала сразу, пока Gemini строит основную пачку.
     */
    fun buildFilterMatchedStarter(
        excludeIds: Set<String> = emptySet(),
        limit: Int = 2,
    ): List<SongItem> {
        val cfg = configStore.current
        if (cfg.waveCharacter == WaveCharacter.DISCOVERY) return emptyList()
        val hasStrictOldEra = cfg.waveEra in setOf(WaveEra.RETRO, WaveEra.Y2000S, WaveEra.Y90S)
        if (hasStrictOldEra) return emptyList()

        val targetVibe = currentVibeTag(cfg)
        val pool = mutableListOf<SongItem>()
        val seenIds = HashSet<String>(excludeIds)

        fun tryAdd(
            candidates: List<SongItem>,
            respectCooldown: Boolean,
        ) {
            val clean =
                filterSongsByFeedback(
                    candidates,
                    respectSessionSkips = true,
                    respectPlayedCooldown = respectCooldown,
                )
            for (song in clean) {
                if (pool.size >= limit) return
                if (song.id.isBlank() || song.id in seenIds) continue
                val art = song.artists.joinToString(", ") { it.name }.trim()
                if (!WaveQualityValidator.matchesLanguageFilter(art, song.title, cfg.waveLanguage)) continue
                if (WaveQualityValidator.isSkitOrNonTrack(song.title, song.duration)) continue
                if (seenIds.add(song.id)) {
                    pool.add(withFallbackCover(song))
                }
            }
        }

        // 1. В режиме «Свежее» берём строго датированные новинки (<= 1 года) из Яндекса и Deezer, сбалансированно РУ/зарубежка
        if (cfg.waveEra == WaveEra.FRESH) {
            val snap = CustomCatalogProvider.homeSnapshot.value
            val allFreshVerified =
                (
                    snap.deezerNewReleases +
                        snap.yandexNewReleases +
                        snap.releaseRadar +
                        snap.yandexPremiereTracks +
                        snap.deezerChart +
                        snap.yandexChart
                ).filter { track ->
                    WaveQualityValidator.isRealCatalogTrack(track) &&
                        WaveQualityValidator.evaluateEra(
                            earliestDateMs = track.releaseDateMs,
                            earliestYear = track.releaseYear,
                            era = WaveEra.FRESH,
                            maxAgeDays = FRESH_MAX_AGE_DAYS,
                        ).verifiedMatch
                }
            if (cfg.waveLanguage == WaveLanguage.ANY && limit >= 2) {
                val ruSeed =
                    allFreshVerified
                        .filter { LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
                        .shuffled()
                        .map { it.toSongItem() }
                val foreignSeed =
                    allFreshVerified
                        .filterNot { LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
                        .shuffled()
                        .map { it.toSongItem() }
                val interleaved =
                    buildList {
                        val maxLen = maxOf(ruSeed.size, foreignSeed.size)
                        for (i in 0 until maxLen) {
                            if (i < ruSeed.size) add(ruSeed[i])
                            if (i < foreignSeed.size) add(foreignSeed[i])
                        }
                    }
                tryAdd(interleaved, respectCooldown = true)
            } else {
                tryAdd(allFreshVerified.shuffled().map { it.toSongItem() }, respectCooldown = true)
            }
            return pool
        }

        // 2. Если задано конкретное настроение — берём из кэша 4 ГБ треки с совпадающим vibeTag
        val cached =
            CustomMediaCacheManager.getOfflineCachedSongs(
                preferredVibe = targetVibe,
                preferredArtists = configStore.getLocalTopArtists(15).toSet(),
                excludeIds = excludeIds,
                limit = 20,
            )
        if (cfg.waveMood == WaveMood.ANY) {
            tryAdd(cached.shuffled(), respectCooldown = true)
            if (pool.size < limit) {
                val snap = CustomCatalogProvider.homeSnapshot.value
                val catalogSeed =
                    when (cfg.waveLanguage) {
                        WaveLanguage.RUSSIAN -> snap.yandexChart + snap.yandexDailyTracks
                        WaveLanguage.FOREIGN -> snap.deezerChart
                        else -> snap.yandexDailyTracks + snap.yandexChart + snap.deezerChart
                    }.filter { WaveQualityValidator.isRealCatalogTrack(it) }
                        .shuffled()
                        .map { it.toSongItem() }
                tryAdd(catalogSeed, respectCooldown = true)
            }
            if (pool.size < limit) {
                val likes =
                    (SongLikeState.likedSongs.take(40) + cfg.likedTracksBackup.take(40).mapNotNull { it.toStarterSongItem() })
                        .shuffled()
                tryAdd(likes, respectCooldown = true)
            }
        } else {
            // При выбранном настроении не подсовываем случайные треки из другой атмосферы — только если уже кэшировали под этот же вайб
            val exactVibeCached =
                CustomMediaCacheManager.getOfflineCachedSongs(
                    preferredVibe = targetVibe,
                    preferredArtists = emptySet(),
                    excludeIds = excludeIds,
                    limit = 8,
                )
            if (exactVibeCached.isNotEmpty() && cfg.waveEra == WaveEra.ANY) {
                tryAdd(exactVibeCached, respectCooldown = true)
            }
        }
        return pool
    }

    fun currentVibeTag(cfg: CustomAppConfig = configStore.current): String =
        listOfNotNull(
            cfg.waveMood.takeIf { it != WaveMood.ANY }?.name,
            cfg.waveLanguage.takeIf { it != WaveLanguage.ANY }?.name,
            cfg.waveEra.takeIf { it != WaveEra.ANY }?.name,
        ).joinToString("_").ifBlank { "DEFAULT" }

    fun isRecentlyDisliked(songId: String): Boolean {
        if (songId.isBlank()) return false
        val now = System.currentTimeMillis()
        val ts = recentDislikedSongIds[songId] ?: return false
        if (now - ts > DISLIKE_SKIP_DEDUP_WINDOW_MS) {
            recentDislikedSongIds.remove(songId)
            return false
        }
        return true
    }

    /** Записывает трек в постоянный 12ч антиповтор после >=4с реального прослушивания. */
    fun recordTrackHeard(song: SongItem) {
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        if (song.title.isNotBlank()) {
            configStore.markTrackHeard(artist = artist, title = song.title)
        }
    }

    fun recordSessionSkip(
        song: SongItem,
        isQuickSkip: Boolean = true,
        playedMs: Long = -1L,
    ) {
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        val key = CustomConfigStore.buildCanonicalTrackKey(artist, song.title)
        val now = System.currentTimeMillis()
        if (song.title.isNotBlank()) {
            configStore.markTrackHeard(artist = artist, title = song.title)
        }
        if (key.isNotBlank()) {
            if (sessionSkippedUntilMs.size > 60) {
                val expired = sessionSkippedUntilMs.filterValues { it <= now }.keys
                expired.forEach {
                    sessionSkippedUntilMs.remove(it)
                    sessionSkippedLabels.remove(it)
                }
            }
            sessionSkippedUntilMs[key] = now + SESSION_SKIP_COOLDOWN_MS
            sessionSkippedLabels[key] = if (artist.isNotBlank()) "$artist — ${song.title}" else song.title
            if (sessionSkippedLabels.size > 20) {
                val firstKey = sessionSkippedLabels.keys.firstOrNull()
                if (firstKey != null) sessionSkippedLabels.remove(firstKey)
            }
        }
        // Не дублируем быстрый скип, если трек только что дизлайкнули (окно 15с)
        if (isQuickSkip && !isRecentlyDisliked(song.id)) {
            consecutiveQuickSkips += 1
            val reaction =
                if (playedMs in 0L..9_999L) {
                    TrackReactionType.QUICK_SKIP_INSTANT
                } else {
                    TrackReactionType.QUICK_SKIP_EARLY
                }
            configStore.recordArtistReaction(artist = artist, reaction = reaction)
        }
    }

    /** Вызывается при дослушивании >75% трека или частичном (>28с) — градиентная оценка + сигнал сессии. */
    fun recordTrackCompletion(
        song: SongItem,
        completed: Boolean = true,
    ) {
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        configStore.recordTrackPlayed(artist = artist, title = song.title, completed = completed)
        configStore.recordArtistReaction(
            artist = artist,
            reaction = if (completed) TrackReactionType.COMPLETED else TrackReactionType.PARTIAL_LISTEN,
        )
        // Даже частичное прослушивание (>28с) прерывает серию быстрых скипов
        consecutiveQuickSkips = 0
        if (completed) {
            val label = if (artist.isNotBlank()) "$artist — ${song.title}" else song.title
            if (label.isNotBlank()) {
                synchronized(sessionLock) {
                    sessionPositiveLabels.remove(label)
                    sessionPositiveLabels.addFirst(label)
                    while (sessionPositiveLabels.size > 8) {
                        sessionPositiveLabels.removeLast()
                    }
                }
            }
        }
    }

    /** Повтор трека или возврат «Назад» — сильный позитивный сигнал (+2.5). */
    fun recordReplayOrBack(song: SongItem) {
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        if (artist.isNotBlank()) {
            configStore.recordArtistReaction(artist = artist, reaction = TrackReactionType.REPLAY_OR_BACK)
        }
        consecutiveQuickSkips = 0
        val label = if (artist.isNotBlank()) "$artist — ${song.title}" else song.title
        if (label.isNotBlank()) {
            synchronized(sessionLock) {
                sessionPositiveLabels.remove(label)
                sessionPositiveLabels.addFirst(label)
                while (sessionPositiveLabels.size > 8) {
                    sessionPositiveLabels.removeLast()
                }
            }
        }
    }

    fun shouldTriggerAutoPivot(): Boolean {
        if (!configStore.current.waveAutoPivotEnabled) return false
        if (consecutiveQuickSkips < AUTO_PIVOT_SKIP_THRESHOLD) return false
        val now = System.currentTimeMillis()
        return (now - lastAutoPivotMs) >= AUTO_PIVOT_COOLDOWN_MS
    }

    fun markAutoPivotTriggered(emitAutoEvent: Boolean = true) {
        consecutiveQuickSkips = 0
        lastAutoPivotMs = System.currentTimeMillis()
        if (emitAutoEvent) {
            MascotEventPhrases.emit(MascotEventType.AUTO_PIVOT_SKIPS)
        }
    }

    fun recordDislike(song: SongItem) {
        val now = System.currentTimeMillis()
        if (song.id.isNotBlank()) {
            recentDislikedSongIds[song.id] = now
            if (recentDislikedSongIds.size > 32) {
                recentDislikedSongIds.entries.removeIf { now - it.value > DISLIKE_SKIP_DEDUP_WINDOW_MS }
            }
        }
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        configStore.dislikeTrack(artist = artist, title = song.title)
        configStore.recordArtistReaction(artist = artist, reaction = TrackReactionType.DISLIKE)
        recordSessionSkip(song, isQuickSkip = false)
    }

    fun recordLike(song: SongItem) {
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        val realThumb = song.thumbnail?.takeUnless { it == CustomMascotAssets.fallbackCoverUri }
        configStore.likeTrack(artist = artist, title = song.title, songId = song.id, thumbnail = realThumb)
        configStore.recordArtistReaction(artist = artist, reaction = TrackReactionType.LIKE)
        consecutiveQuickSkips = 0
        val key = CustomConfigStore.buildTrackKey(artist, song.title)
        sessionSkippedUntilMs.remove(key)
        sessionSkippedLabels.remove(key)
        val label = if (artist.isNotBlank()) "$artist — ${song.title}" else song.title
        if (label.isNotBlank()) {
            synchronized(sessionLock) {
                sessionPositiveLabels.remove(label)
                sessionPositiveLabels.addFirst(label)
                while (sessionPositiveLabels.size > 8) {
                    sessionPositiveLabels.removeLast()
                }
            }
        }
    }

    private fun isSessionSkipped(
        artist: String,
        title: String,
    ): Boolean {
        val key = CustomConfigStore.buildCanonicalTrackKey(artist, title)
        val until = sessionSkippedUntilMs[key] ?: return false
        if (System.currentTimeMillis() > until) {
            sessionSkippedUntilMs.remove(key)
            sessionSkippedLabels.remove(key)
            return false
        }
        return true
    }

    /**
     * Быстрая адаптивная генерация волны:
     * - Запускает плеер через `onEarlyBatchReady` сразу после готовности первых 3–4 треков;
     * - Эпоха «Свежее» — до 1 года с кросс-проверкой дат в Яндексе и Deezer + живой пул каталога;
     * - Эпоха «Современное» — до 5 лет с проверкой и отсевом старых хитов;
     * - Эпоха «Любая» — 50/50 (РУ/зарубежка), из которых 25% РУ + 25% зарубежка не старше 2 лет.
     */
    suspend fun generateWaveSongs(
        seedSong: SongItem? = null,
        count: Int = DEFAULT_WAVE_BATCH_SIZE,
        backgroundLabel: Boolean = false,
        pivotVibe: Boolean = false,
        isManualPivot: Boolean = false,
        excludeIds: Set<String> = emptySet(),
        excludeTrackKeys: Set<String> = emptySet(),
        recentQueueLabels: List<String> = emptyList(),
        onEarlyBatchReady: ((List<SongItem>) -> Unit)? = null,
    ): Result<List<SongItem>> =
        waveMutex.withLock {
            var keepErrorStatus = false
            val showUiProgress = !backgroundLabel || pivotVibe
            _isWaveRequestInFlight.value = true
            if (showUiProgress) {
                _isGeneratingWave.value = true
                _statusText.value =
                    when {
                        pivotVibe -> "Меняю настрой волны…"
                        seedSong != null -> "Собираю волну от «${seedSong.title}»…"
                        else -> "Подбираю волну…"
                    }
            }
            try {
                val cfg = configStore.current
                val targetCount = count.coerceIn(MIN_WAVE_BATCH_SIZE, MAX_WAVE_BATCH_SIZE)
                if (!PlaybackNetworkStateStore.current.connected) {
                    val offlineSongs = buildOfflineWaveSongs(excludeIds = excludeIds, limit = targetCount)
                    if (offlineSongs.isNotEmpty()) {
                        if (!backgroundLabel) {
                            MascotEventPhrases.emit(MascotEventType.OFFLINE_WAVE_FALLBACK)
                        }
                        return@withLock Result.success(offlineSongs)
                    }
                    val err = IllegalStateException("Нет интернета и локальный кэш волны пуст")
                    if (!backgroundLabel) {
                        _statusText.value = err.message
                        keepErrorStatus = true
                    }
                    return@withLock Result.failure(err)
                }

                val profile = collectStructuredTasteProfile(cfg)
                val effectiveEra = if (seedSong == null) cfg.waveEra else WaveEra.ANY
                val wantsStrictFresh = effectiveEra == WaveEra.FRESH
                val wantsStrictModern = effectiveEra == WaveEra.MODERN
                val wantsFreshQuota = effectiveEra == WaveEra.ANY
                val includeFreshTag = wantsStrictFresh || wantsFreshQuota
                val balanceLanguages = seedSong == null && cfg.waveLanguage == WaveLanguage.ANY

                val maxAgeDaysForFresh =
                    when (effectiveEra) {
                        WaveEra.FRESH -> FRESH_MAX_AGE_DAYS
                        WaveEra.MODERN -> MODERN_MAX_AGE_DAYS
                        else -> ANY_FRESH_QUOTA_MAX_AGE_DAYS
                    }

                // Берём запас на строгий отсев старья, дизлайков и кулдауна (чётный при 50/50)
                val rawRequestCount =
                    when (effectiveEra) {
                        WaveEra.FRESH -> (targetCount + 10).coerceAtMost(30)
                        WaveEra.MODERN -> (targetCount + 8).coerceAtMost(28)
                        WaveEra.ANY -> (targetCount + 8).coerceAtMost(28)
                        else -> (targetCount + 6).coerceAtMost(26)
                    }
                val requestCount =
                    if (balanceLanguages && rawRequestCount % 2 != 0) rawRequestCount + 1 else rawRequestCount

                // В режиме «Свежее» сначала за <=2.4с берём сбалансированный живой пул свежих релизов (Яндекс, Deezer, VK, YTM),
                // чтобы подсказать их Gemini (обходя срез знаний модели) и иметь проверенный 50/50 запас.
                val preloadedFreshPool: LiveFreshPoolResult? =
                    if (wantsStrictFresh) {
                        collectRealFreshPool(
                            cfg = cfg,
                            seedSong = seedSong,
                            maxAgeDays = FRESH_MAX_AGE_DAYS,
                            maxCount = 24,
                            timeoutMs = 2_400L,
                        )
                    } else {
                        null
                    }

                val prompt =
                    buildWavePrompt(
                        cfg = cfg,
                        seedSong = seedSong,
                        profile = profile,
                        pivotVibe = pivotVibe,
                        isManualPivot = isManualPivot,
                        requestCount = requestCount,
                        liveFreshHints = preloadedFreshPool?.suggestions.orEmpty().take(18),
                        recentQueueLabels = recentQueueLabels,
                    )

                val (geminiResult, liveFreshResult) =
                    coroutineScope {
                        val geminiTimeoutMs =
                            if (CustomMediaCacheManager.isNetworkUnstable()) 5_500L else 14_000L
                        val geminiTask =
                            async {
                                if (cfg.geminiApiKey.isNotBlank()) {
                                    withTimeoutOrNull(geminiTimeoutMs) {
                                        geminiClient.generateTrackList(
                                            prompt = prompt,
                                            count = requestCount,
                                            includeFreshTag = includeFreshTag,
                                        )
                                    } ?: run {
                                        CustomMediaCacheManager.recordNetworkFailure()
                                        Result.failure(IllegalStateException("Слабый интернет — переключаюсь на кэш"))
                                    }
                                } else {
                                    Result.failure(IllegalStateException("Gemini API ключ не указан"))
                                }
                            }
                        val freshPoolTask =
                            async(Dispatchers.IO) {
                                preloadedFreshPool
                                    ?: collectRealFreshPool(
                                        cfg = cfg,
                                        seedSong = seedSong,
                                        maxAgeDays = maxAgeDaysForFresh,
                                        maxCount = if (wantsFreshQuota) 8 else 6,
                                        timeoutMs = 2_000L,
                                    )
                            }
                        geminiTask.await() to freshPoolTask.await()
                    }

                val knownReleaseDates = liveFreshResult.releaseDatesByKey
                val directMixFreshPool =
                    if (cfg.waveMood == WaveMood.ANY && cfg.waveCharacter != WaveCharacter.DISCOVERY) {
                        liveFreshResult.suggestions.take(if (wantsStrictFresh) 10 else 4)
                    } else {
                        emptyList()
                    }

                var earlyEmittedSongs: List<SongItem> = emptyList()

                val resolvedOnline: List<SongItem> =
                    geminiResult.fold(
                        onSuccess = { rawSuggestions ->
                            val mergedSuggestions =
                                mergeSuggestionsWithFreshPool(
                                    geminiList = rawSuggestions,
                                    realFreshPool = directMixFreshPool,
                                    forceAllFresh = wantsStrictFresh,
                                )
                            val feedbackClean =
                                filterSuggestionsByFeedback(mergedSuggestions, respectPlayedCooldown = true)
                                    .filter { sug ->
                                        val k = CustomConfigStore.buildCanonicalTrackKey(sug.artist, sug.title)
                                        k.isBlank() || k !in excludeTrackKeys
                                    }
                            val filtered =
                                if (balanceLanguages) {
                                    interleaveSuggestionsByLanguage(feedbackClean)
                                } else {
                                    feedbackClean
                                }

                            if (onEarlyBatchReady != null && filtered.size >= EARLY_BATCH_TRIGGER_MIN) {
                                val (starterBatch, rawTailBatch) = splitStarterAndTailSuggestions(filtered, cfg)
                                val tailBatch =
                                    if (balanceLanguages) {
                                        interleaveSuggestionsByLanguage(rawTailBatch)
                                    } else {
                                        rawTailBatch
                                    }
                                val starterResolved =
                                    resolveWaveCandidates(
                                        suggestions = starterBatch,
                                        maxResults = EARLY_STARTER_COUNT + 2,
                                        strictEra = effectiveEra,
                                        maxAgeDays = maxAgeDaysForFresh,
                                        knownReleaseDates = knownReleaseDates,
                                        balanceLanguages = balanceLanguages,
                                    ).filter { cand ->
                                        val art = cand.song.artists.joinToString(", ") { it.name }.trim()
                                        val k = CustomConfigStore.buildCanonicalTrackKey(art, cand.song.title)
                                        cand.song.id !in excludeIds && (k.isBlank() || k !in excludeTrackKeys)
                                    }.filter { isCandidateFeedbackClean(it.song, respectPlayedCooldown = true) }

                                val earlyPicked =
                                    selectEarlyStarterSongs(
                                        candidates = starterResolved,
                                        cfg = cfg,
                                        strictEra = effectiveEra,
                                        limit = EARLY_STARTER_COUNT,
                                        enforceStrictLanguageBalance = balanceLanguages,
                                    ).map(::withFallbackCover)

                                if (earlyPicked.size >= 2) {
                                    earlyEmittedSongs = earlyPicked
                                    isEarlyBatchPending = true
                                    if (showUiProgress) {
                                        _statusText.value = null
                                        _isGeneratingWave.value = false
                                    }
                                    onEarlyBatchReady(earlyPicked)
                                }

                                val earlyIds = earlyEmittedSongs.mapTo(HashSet()) { it.id }
                                val earlyKeys =
                                    earlyEmittedSongs.mapTo(HashSet(excludeTrackKeys)) { s ->
                                        val art = s.artists.joinToString(", ") { it.name }.trim()
                                        CustomConfigStore.buildCanonicalTrackKey(art, s.title)
                                    }
                                val earlyRuCount =
                                    earlyEmittedSongs.count { s ->
                                        val art = s.artists.joinToString(", ") { it.name }.trim()
                                        LocalCensorshipAdvisor.isRussianTrack(art, s.title)
                                    }
                                val earlyForeignCount = earlyEmittedSongs.size - earlyRuCount

                                val tailResolved =
                                    if (tailBatch.isNotEmpty()) {
                                        resolveWaveCandidates(
                                            suggestions = tailBatch,
                                            maxResults = (targetCount - earlyEmittedSongs.size + 4).coerceAtLeast(6),
                                            strictEra = effectiveEra,
                                            maxAgeDays = maxAgeDaysForFresh,
                                            knownReleaseDates = knownReleaseDates,
                                            balanceLanguages = balanceLanguages,
                                        ).filter { it.song.id !in excludeIds && it.song.id !in earlyIds }
                                            .filter { cand ->
                                                val art = cand.song.artists.joinToString(", ") { it.name }.trim()
                                                val k = CustomConfigStore.buildCanonicalTrackKey(art, cand.song.title)
                                                (k.isBlank() || k !in earlyKeys) &&
                                                    isCandidateFeedbackClean(cand.song, respectPlayedCooldown = true)
                                            }
                                    } else {
                                        emptyList()
                                    }

                                val remainingStarter =
                                    starterResolved.filter { it.song.id !in earlyIds }
                                val allTailCandidates = (remainingStarter + tailResolved).distinctBy { it.song.id }
                                val diversifiedTail =
                                    diversifyWaveCandidates(
                                        candidates = allTailCandidates,
                                        cfg = cfg,
                                        strictEra = effectiveEra,
                                        previousArtistKey = earlyEmittedSongs.lastOrNull()?.primaryArtistKey(),
                                        enforceStrictLanguageBalance = balanceLanguages,
                                        initialRuCount = earlyRuCount,
                                        initialForeignCount = earlyForeignCount,
                                        targetTotalCount = targetCount,
                                    ).map(::withFallbackCover)

                                (earlyEmittedSongs + diversifiedTail)
                                    .distinctBy { it.id }
                                    .take(targetCount)
                            } else {
                                val resolved =
                                    resolveWaveCandidates(
                                        suggestions = filtered,
                                        maxResults = targetCount + 2,
                                        strictEra = effectiveEra,
                                        maxAgeDays = maxAgeDaysForFresh,
                                        knownReleaseDates = knownReleaseDates,
                                        balanceLanguages = balanceLanguages,
                                    ).filter { cand ->
                                        val art = cand.song.artists.joinToString(", ") { it.name }.trim()
                                        val k = CustomConfigStore.buildCanonicalTrackKey(art, cand.song.title)
                                        cand.song.id !in excludeIds && (k.isBlank() || k !in excludeTrackKeys)
                                    }.filter { isCandidateFeedbackClean(it.song, respectPlayedCooldown = true) }

                                diversifyWaveCandidates(
                                    candidates = resolved,
                                    cfg = cfg,
                                    strictEra = effectiveEra,
                                    enforceStrictLanguageBalance = balanceLanguages,
                                    targetTotalCount = targetCount,
                                ).map(::withFallbackCover)
                                    .take(targetCount)
                            }
                        },
                        onFailure = { err ->
                            Log.w(TAG, "Gemini wave generation failed (${err.message}), trying fallback")
                            // Если Gemini упал (429/сеть), но в «Свежем» уже есть живой пул каталога — пробуем его
                            if (wantsStrictFresh && liveFreshResult.suggestions.isNotEmpty()) {
                                val freshFallback =
                                    resolveWaveCandidates(
                                        suggestions = filterSuggestionsByFeedback(liveFreshResult.suggestions, respectPlayedCooldown = true),
                                        maxResults = targetCount,
                                        strictEra = WaveEra.FRESH,
                                        maxAgeDays = FRESH_MAX_AGE_DAYS,
                                        knownReleaseDates = knownReleaseDates,
                                        balanceLanguages = balanceLanguages,
                                    ).filter { cand ->
                                        val art = cand.song.artists.joinToString(", ") { it.name }.trim()
                                        val k = CustomConfigStore.buildCanonicalTrackKey(art, cand.song.title)
                                        cand.song.id !in excludeIds && (k.isBlank() || k !in excludeTrackKeys)
                                    }.filter { isCandidateFeedbackClean(it.song, respectPlayedCooldown = true) }
                                diversifyWaveCandidates(
                                    candidates = freshFallback,
                                    cfg = cfg,
                                    strictEra = WaveEra.FRESH,
                                    enforceStrictLanguageBalance = balanceLanguages,
                                ).map(::withFallbackCover)
                                    .take(targetCount)
                            } else {
                                emptyList()
                            }
                        },
                    )

                var usedOfflineFallback = false
                val finalSongs =
                    when {
                        resolvedOnline.isNotEmpty() -> resolvedOnline
                        else -> {
                            val canTryLastFm =
                                PlaybackNetworkStateStore.current.connected &&
                                    !CustomMediaCacheManager.isNetworkUnstable()
                            val lastFmSongs =
                                if (canTryLastFm) {
                                    withTimeoutOrNull(5_000L) {
                                        generateLastFmFallbackSongs(
                                            cfg = cfg,
                                            seedSong = seedSong,
                                            profile = profile,
                                            excludeIds = excludeIds,
                                            limit = targetCount,
                                        )
                                    }.orEmpty()
                                } else {
                                    emptyList()
                                }
                            if (lastFmSongs.isNotEmpty()) {
                                lastFmSongs
                            } else {
                                val offlineSongs = buildOfflineWaveSongs(excludeIds = excludeIds, limit = targetCount)
                                if (offlineSongs.isNotEmpty()) {
                                    usedOfflineFallback = true
                                    MascotEventPhrases.emit(MascotEventType.OFFLINE_WAVE_FALLBACK)
                                }
                                offlineSongs
                            }
                        }
                    }

                if (finalSongs.isEmpty()) {
                    val err = geminiResult.exceptionOrNull() ?: IllegalStateException("Не удалось подобрать треки")
                    if (!backgroundLabel) {
                        _statusText.value = err.message ?: "Ошибка генерации волны"
                        keepErrorStatus = true
                    }
                    return@withLock Result.failure(err)
                }

                if (pivotVibe) {
                    markAutoPivotTriggered(emitAutoEvent = !isManualPivot)
                }

                if (seedSong == null && !usedOfflineFallback) {
                    val savedWave =
                        finalSongs.map { song ->
                            LikedTrackBackup(
                                id = song.id,
                                artist = song.artists.joinToString(", ") { it.name }.trim(),
                                title = song.title,
                                thumbnail = song.thumbnail?.takeUnless { it == CustomMascotAssets.fallbackCoverUri },
                            )
                        }
                    configStore.saveLastWaveTracks(savedWave)
                }

                if (!usedOfflineFallback && PlaybackNetworkStateStore.current.connected) {
                    CustomMediaCacheManager.preloadUpcomingTracks(
                        songs = finalSongs,
                        vibeTag = currentVibeTag(cfg),
                    )
                }

                Result.success(finalSongs)
            } finally {
                if (showUiProgress && !keepErrorStatus) {
                    _statusText.value = null
                }
                isEarlyBatchPending = false
                _isWaveRequestInFlight.value = false
                if (showUiProgress) {
                    _isGeneratingWave.value = false
                }
            }
        }

    /**
     * «Прогреть волну в дорогу»: генерирует 25–30 треков под текущие фильтры
     * и последовательно скачивает их в 4 ГБ FIFO-кэш с прогрессом и поддержкой отмены.
     */
    suspend fun warmWaveForRoad(
        targetCount: Int = 28,
        onProgress: (WaveWarmupProgress) -> Unit,
    ): Result<Int> {
        val safeTarget = targetCount.coerceIn(15, 30)
        val cfg = configStore.current
        val vibeTag = currentVibeTag(cfg)
        val collected = mutableListOf<SongItem>()
        val seenIds = HashSet<String>()

        onProgress(WaveWarmupProgress(done = 0, total = safeTarget, currentTitle = "Подбираю треки…", isRunning = true))

        val batches = 2
        for (b in 0 until batches) {
            currentCoroutineContext().ensureActive()
            val need = (safeTarget - collected.size).coerceAtLeast(0)
            if (need <= 0) break
            val res =
                generateWaveSongs(
                    seedSong = null,
                    count = minOf(MAX_WAVE_BATCH_SIZE, need),
                    backgroundLabel = true,
                    pivotVibe = false,
                    excludeIds = seenIds,
                )
            res.getOrNull().orEmpty().forEach { song ->
                if (song.id.isNotBlank() && seenIds.add(song.id)) {
                    collected.add(song)
                }
            }
        }

        if (collected.isEmpty()) {
            onProgress(WaveWarmupProgress(done = 0, total = safeTarget, isRunning = false))
            return Result.failure(IllegalStateException("Не удалось подобрать треки для прогрева"))
        }

        val queue = collected.take(safeTarget)
        val total = queue.size
        var cachedCount = 0

        for (song in queue) {
            currentCoroutineContext().ensureActive()
            val label =
                song.artists
                    .joinToString(", ") { it.name }
                    .trim()
                    .let { art -> if (art.isNotBlank()) "$art — ${song.title}" else song.title }
            onProgress(
                WaveWarmupProgress(
                    done = cachedCount,
                    total = total,
                    currentTitle = label,
                    isRunning = true,
                ),
            )
            val ok =
                withContext(Dispatchers.IO) {
                    CustomMediaCacheManager.cacheWaveTrackSuspend(song = song, resource = null, vibeTag = vibeTag)
                }
            if (ok) cachedCount += 1
        }

        onProgress(WaveWarmupProgress(done = cachedCount, total = total, currentTitle = "", isRunning = false))
        if (cachedCount > 0) {
            MascotEventPhrases.emit(MascotEventType.WAVE_WARMED_OFFLINE)
        }
        return Result.success(cachedCount)
    }

    suspend fun generateCustomPlaylist(
        requestText: String,
        count: Int = configStore.current.aiPlaylistSize,
        onPartialReady: ((List<SongItem>) -> Unit)? = null,
    ): Result<AiPlaylistResult> {
        val cleanRequest = requestText.trim()
        if (cleanRequest.isBlank()) {
            return Result.failure(IllegalArgumentException("Пустой запрос"))
        }
        val cfg = configStore.current
        val profile = collectStructuredTasteProfile(cfg)
        val targetCount = count.coerceIn(10, 100)

        val seenSuggestionKeys = HashSet<String>()
        val resolvedSongs = mutableListOf<SongItem>()
        val resolvedIds = HashSet<String>()
        val resolvedKeys = HashSet<String>()

        val batchSizes =
            if (targetCount > 50) {
                listOf(50, targetCount - 50)
            } else {
                listOf(targetCount)
            }

        var lastError: Throwable? = null
        val allSuggestedLabels = mutableListOf<String>()

        for ((index, batchCount) in batchSizes.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (resolvedSongs.size >= targetCount) break

            val prompt =
                buildString {
                    appendLine("Пользователь хочет подобрать музыку по запросу: \"$cleanRequest\".")
                    if (cfg.waveLanguage != WaveLanguage.ANY) {
                        appendLine("Языковое предпочтение: ${cfg.waveLanguage.promptHint}.")
                    }
                    if (profile.topArtists.isNotEmpty()) {
                        appendLine("Любимые артисты пользователя (ориентир по уровню и вкусу): ${profile.topArtists.joinToString(", ")}.")
                    }
                    if (profile.coreRecentTracks.isNotEmpty()) {
                        appendLine("Недавние треки пользователя: ${profile.coreRecentTracks.take(10).joinToString("; ")}.")
                    }
                    if (index > 0 && allSuggestedLabels.isNotEmpty()) {
                        val exclude = allSuggestedLabels.takeLast(30).joinToString("; ")
                        appendLine("НЕ повторяй уже предложенные треки: $exclude.")
                    }
                    appendFeedbackHints(cfg, includeSessionSkips = false)
                    appendLine("Подбирай только реальные оригинальные студийные треки (без slowed, sped up, nightcore, каверов и караоке), которые точно попадают в этот запрос.")
                }

            val batchResult = geminiClient.generateTrackList(prompt = prompt, count = batchCount)
            val batchSuggestions =
                batchResult.fold(
                    onSuccess = { list ->
                        buildList {
                            list.forEach { item ->
                                val k = CustomConfigStore.buildTrackKey(item.artist, item.title)
                                if (k.isNotBlank() && seenSuggestionKeys.add(k)) {
                                    add(item)
                                    allSuggestedLabels.add("${item.artist} - ${item.title}")
                                }
                            }
                        }
                    },
                    onFailure = { err ->
                        lastError = err
                        emptyList()
                    },
                )

            if (batchSuggestions.isEmpty()) continue

            val filteredBatch = filterSuggestionsByFeedback(batchSuggestions, respectSessionSkips = false, respectPlayedCooldown = false)
            val needNow = (targetCount - resolvedSongs.size).coerceAtLeast(0)
            if (needNow <= 0) break

            resolveWaveCandidates(
                suggestions = filteredBatch,
                maxResults = needNow,
                strictEra = WaveEra.ANY,
                maxAgeDays = ANY_FRESH_QUOTA_MAX_AGE_DAYS,
                knownReleaseDates = emptyMap(),
                balanceLanguages = false,
                fastMode = true,
                onChunkResolved = { chunkCandidates ->
                    var added = 0
                    for (cand in chunkCandidates) {
                        if (resolvedSongs.size >= targetCount) break
                        if (!isCandidateFeedbackClean(cand.song, respectSessionSkips = false, respectPlayedCooldown = false)) continue
                        val art = cand.song.artists.joinToString(", ") { it.name }.trim()
                        val k = CustomConfigStore.buildTrackKey(art, cand.song.title).ifBlank { cand.song.id }
                        if (resolvedIds.add(cand.song.id) && resolvedKeys.add(k)) {
                            resolvedSongs.add(withFallbackCover(cand.song))
                            added += 1
                        }
                    }
                    if (added > 0 && onPartialReady != null) {
                        onPartialReady(resolvedSongs.toList())
                    }
                },
            )
        }

        if (resolvedSongs.isEmpty()) {
            return Result.failure(lastError ?: IllegalStateException("Не удалось подобрать треки по запросу"))
        }
        return Result.success(AiPlaylistResult(query = cleanRequest, songs = resolvedSongs.take(targetCount)))
    }

    suspend fun generateMascotPhrase(song: SongItem): String? {
        val cfg = configStore.current
        val artist = song.artists.joinToString(", ") { it.name }.trim().ifBlank { "Неизвестный" }
        val moodHint =
            listOfNotNull(
                cfg.waveMood.takeIf { it != WaveMood.ANY }?.label,
                cfg.waveEra.takeIf { it != WaveEra.ANY }?.label,
                cfg.waveCharacter.takeIf { it != WaveCharacter.DEFAULT }?.label,
            ).joinToString(", ").takeIf { it.isNotBlank() }
        return geminiClient.generateMascotLine(
            artist = artist,
            title = song.title,
            moodHint = moodHint,
        )
    }

    /** Собирает реальные свежие релизы из каталогов (Премьера, Новинки, Радар артистов, свежие чарты). */
    private suspend fun collectRealFreshPool(
        cfg: CustomAppConfig,
        seedSong: SongItem?,
        maxAgeDays: Int,
        maxCount: Int,
        timeoutMs: Long,
    ): LiveFreshPoolResult {
        if (seedSong != null || maxCount <= 0) {
            return LiveFreshPoolResult(emptyList(), emptyMap())
        }
        if (cfg.waveEra !in setOf(WaveEra.ANY, WaveEra.FRESH, WaveEra.MODERN)) {
            return LiveFreshPoolResult(emptyList(), emptyMap())
        }
        if (cfg.waveLanguage == WaveLanguage.INSTRUMENTAL) {
            return LiveFreshPoolResult(emptyList(), emptyMap())
        }

        val raw =
            try {
                withTimeoutOrNull(timeoutMs) {
                    if (cfg.waveEra == WaveEra.FRESH) {
                        CustomCatalogProvider.getLiveFreshCatalogPool(
                            configStore = configStore,
                            maxAgeDays = maxAgeDays,
                            limit = 42,
                        )
                    } else {
                        CustomCatalogProvider.getCachedFreshArtistReleases(
                            configStore = configStore,
                            maxAgeDays = maxAgeDays,
                            limit = 20,
                        )
                    }
                }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

        if (raw.isEmpty()) return LiveFreshPoolResult(emptyList(), emptyMap())

        val langFiltered =
            raw.filter { track ->
                val isRu = LocalCensorshipAdvisor.isRussianTrack(track.artist, track.title)
                when (cfg.waveLanguage) {
                    WaveLanguage.RUSSIAN -> isRu
                    WaveLanguage.FOREIGN -> !isRu
                    else -> true
                }
            }

        val dateMap = HashMap<String, Pair<Int?, Long?>>(langFiltered.size)
        langFiltered.forEach { t ->
            if (t.releaseYear != null || t.releaseDateMs != null) {
                val key = CustomConfigStore.buildTrackKey(t.artist, t.title)
                if (key.isNotBlank()) {
                    dateMap[key] = t.releaseYear to t.releaseDateMs
                }
            }
        }

        val suggestions =
            if (cfg.waveLanguage == WaveLanguage.ANY) {
                val ruPool =
                    langFiltered
                        .filter { LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
                        .shuffled()
                        .map { AiTrackSuggestion(artist = it.artist, title = it.title, isFreshSlot = true) }
                        .let { filterSuggestionsByFeedback(it, respectSessionSkips = true, respectPlayedCooldown = true) }
                val foreignPool =
                    langFiltered
                        .filterNot { LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
                        .shuffled()
                        .map { AiTrackSuggestion(artist = it.artist, title = it.title, isFreshSlot = true) }
                        .let { filterSuggestionsByFeedback(it, respectSessionSkips = true, respectPlayedCooldown = true) }
                buildList {
                    val maxLen = maxOf(ruPool.size, foreignPool.size)
                    for (i in 0 until maxLen) {
                        if (size >= maxCount) break
                        if (i < ruPool.size) add(ruPool[i])
                        if (size >= maxCount) break
                        if (i < foreignPool.size) add(foreignPool[i])
                    }
                }
            } else {
                langFiltered
                    .shuffled()
                    .map { AiTrackSuggestion(artist = it.artist, title = it.title, isFreshSlot = true) }
                    .let { filterSuggestionsByFeedback(it, respectSessionSkips = true, respectPlayedCooldown = true) }
                    .take(maxCount)
            }

        return LiveFreshPoolResult(
            suggestions = suggestions,
            releaseDatesByKey = dateMap,
        )
    }

    private fun interleaveSuggestionsByLanguage(suggestions: List<AiTrackSuggestion>): List<AiTrackSuggestion> {
        if (suggestions.size <= 2) return suggestions
        val ru = suggestions.filter { LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
        val foreign = suggestions.filterNot { LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
        if (ru.isEmpty() || foreign.isEmpty()) return suggestions
        return buildList(suggestions.size) {
            val maxLen = maxOf(ru.size, foreign.size)
            for (i in 0 until maxLen) {
                if (i < ru.size) add(ru[i])
                if (i < foreign.size) add(foreign[i])
            }
        }
    }

    private fun mergeSuggestionsWithFreshPool(
        geminiList: List<AiTrackSuggestion>,
        realFreshPool: List<AiTrackSuggestion>,
        forceAllFresh: Boolean,
    ): List<AiTrackSuggestion> {
        val seen = HashSet<String>()
        val result = mutableListOf<AiTrackSuggestion>()

        fun addItem(item: AiTrackSuggestion) {
            val k = CustomConfigStore.buildTrackKey(item.artist, item.title)
            if (k.isNotBlank() && seen.add(k)) {
                result.add(if (forceAllFresh) item.copy(isFreshSlot = true) else item)
            }
        }

        // Чередуем гарантированно свежие релизы ближе к началу списка
        var freshIdx = 0
        geminiList.forEachIndexed { idx, item ->
            if (freshIdx < realFreshPool.size && idx % 3 == 1) {
                addItem(realFreshPool[freshIdx++])
            }
            addItem(item)
        }
        while (freshIdx < realFreshPool.size) {
            addItem(realFreshPool[freshIdx++])
        }
        return result
    }

    /** Отбирает сбалансированную стартовую шестёрку, чтобы первые треки сразу отражали нужные квоты 50/50. */
    private fun splitStarterAndTailSuggestions(
        suggestions: List<AiTrackSuggestion>,
        cfg: CustomAppConfig,
    ): Pair<List<AiTrackSuggestion>, List<AiTrackSuggestion>> {
        if (suggestions.size <= EARLY_BATCH_CANDIDATES) {
            return suggestions to emptyList()
        }
        val starter = ArrayList<AiTrackSuggestion>(EARLY_BATCH_CANDIDATES)
        val usedIndices = HashSet<Int>()

        fun takeMatching(
            limit: Int,
            predicate: (AiTrackSuggestion) -> Boolean,
        ) {
            var taken = 0
            for (i in suggestions.indices) {
                if (taken >= limit || starter.size >= EARLY_BATCH_CANDIDATES) break
                if (i in usedIndices) continue
                val item = suggestions[i]
                if (predicate(item)) {
                    usedIndices.add(i)
                    starter.add(item)
                    taken++
                }
            }
        }

        if (cfg.waveLanguage == WaveLanguage.ANY) {
            takeMatching(1) { it.isFreshSlot && LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
            takeMatching(1) { it.isFreshSlot && !LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
            takeMatching(1) { !it.isFreshSlot && LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
            takeMatching(1) { !it.isFreshSlot && !LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
            takeMatching(1) { LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
            takeMatching(1) { !LocalCensorshipAdvisor.isRussianTrack(it.artist, it.title) }
        } else {
            takeMatching(3) { it.isFreshSlot }
            takeMatching(3) { !it.isFreshSlot }
        }

        for (i in suggestions.indices) {
            if (starter.size >= EARLY_BATCH_CANDIDATES) break
            if (usedIndices.add(i)) starter.add(suggestions[i])
        }

        val tail = suggestions.filterIndexed { idx, _ -> idx !in usedIndices }
        return starter to tail
    }

    private fun selectEarlyStarterSongs(
        candidates: List<ResolvedWaveCandidate>,
        cfg: CustomAppConfig,
        strictEra: WaveEra,
        limit: Int,
        enforceStrictLanguageBalance: Boolean = cfg.waveLanguage == WaveLanguage.ANY,
    ): List<SongItem> {
        val eligible = filterByEraFreshness(candidates, strictEra)
        if (eligible.isEmpty()) return emptyList()
        return diversifyWaveCandidates(
            candidates = eligible,
            cfg = cfg,
            strictEra = strictEra,
            enforceStrictLanguageBalance = enforceStrictLanguageBalance,
        ).take(limit)
    }

    /** Резервная дозагрузка похожих треков через Last.fm (при 429 от Gemini). */
    private suspend fun generateLastFmFallbackSongs(
        cfg: CustomAppConfig,
        seedSong: SongItem?,
        profile: StructuredTasteProfile,
        excludeIds: Set<String>,
        limit: Int,
    ): List<SongItem> =
        withContext(Dispatchers.IO) {
            val apiKey = cfg.lastFmApiKey.trim()
            if (apiKey.isBlank()) return@withContext emptyList()

            val suggestions = mutableListOf<AiTrackSuggestion>()
            val seen = HashSet<String>()

            fun addSuggestion(
                artist: String,
                title: String,
            ) {
                val a = artist.trim()
                val t = title.trim()
                if (a.isBlank() || t.isBlank()) return
                val k = CustomConfigStore.buildTrackKey(a, t)
                if (k.isNotBlank() && seen.add(k)) {
                    suggestions.add(AiTrackSuggestion(artist = a, title = t))
                }
            }

            if (seedSong != null) {
                val seedArtist = seedSong.artists.joinToString(", ") { it.name }.trim()
                fetchLastFmSimilarTracks(apiKey, seedArtist, seedSong.title, limit = 16).forEach {
                    addSuggestion(it.artist, it.title)
                }
            }

            val anchorArtists =
                buildList {
                    seedSong?.artists?.firstOrNull()?.name?.takeIf { it.isNotBlank() }?.let(::add)
                    addAll(profile.topArtists.shuffled().take(4))
                }.distinct().take(4)

            for (artist in anchorArtists) {
                if (suggestions.size >= limit + 6) break
                val similarArtists = fetchLastFmSimilarArtists(apiKey, artist, limit = 4)
                for (sim in similarArtists.shuffled().take(3)) {
                    fetchLastFmArtistTopTracks(apiKey, sim, limit = 3).forEach {
                        addSuggestion(it.artist, it.title)
                    }
                    if (suggestions.size >= limit + 6) break
                }
            }

            if (suggestions.isEmpty()) return@withContext emptyList()
            val filtered = filterSuggestionsByFeedback(suggestions.shuffled(), respectPlayedCooldown = true)
            val resolved = resolveSuggestionsToSongs(filtered, maxResults = limit)
            diversifyWaveSongs(
                songs =
                    filterSongsByFeedback(resolved, respectSessionSkips = true, respectPlayedCooldown = true)
                        .filter { it.id !in excludeIds }
                        .map(::withFallbackCover),
                cfg = cfg,
            )
        }

    private suspend fun fetchLastFmSimilarTracks(
        apiKey: String,
        artist: String,
        title: String,
        limit: Int,
    ): List<AiTrackSuggestion> =
        try {
            val url =
                "https://ws.audioscrobbler.com/2.0/?method=track.getsimilar" +
                    "&artist=${CustomHttp.urlEncode(artist)}" +
                    "&track=${CustomHttp.urlEncode(title)}" +
                    "&limit=$limit&api_key=${CustomHttp.urlEncode(apiKey)}&format=json"
            val resp = CustomHttp.get(url, timeoutMs = 6_000)
            if (!resp.isSuccess) {
                emptyList()
            } else {
                val arr = JSONObject(resp.body).optJSONObject("similartracks")?.optJSONArray("track")
                if (arr == null) {
                    emptyList()
                } else {
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val t = o.optString("name").trim()
                            val a = o.optJSONObject("artist")?.optString("name").orEmpty().trim()
                            if (a.isNotBlank() && t.isNotBlank()) add(AiTrackSuggestion(a, t))
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    private suspend fun fetchLastFmSimilarArtists(
        apiKey: String,
        artist: String,
        limit: Int,
    ): List<String> =
        try {
            val url =
                "https://ws.audioscrobbler.com/2.0/?method=artist.getsimilar" +
                    "&artist=${CustomHttp.urlEncode(artist)}" +
                    "&limit=$limit&api_key=${CustomHttp.urlEncode(apiKey)}&format=json"
            val resp = CustomHttp.get(url, timeoutMs = 6_000)
            if (!resp.isSuccess) {
                emptyList()
            } else {
                val arr = JSONObject(resp.body).optJSONObject("similarartists")?.optJSONArray("artist")
                if (arr == null) {
                    emptyList()
                } else {
                    buildList {
                        for (i in 0 until arr.length()) {
                            val name = arr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                            if (name.isNotBlank()) add(name)
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    private suspend fun fetchLastFmArtistTopTracks(
        apiKey: String,
        artist: String,
        limit: Int,
    ): List<AiTrackSuggestion> =
        try {
            val url =
                "https://ws.audioscrobbler.com/2.0/?method=artist.gettoptracks" +
                    "&artist=${CustomHttp.urlEncode(artist)}" +
                    "&limit=$limit&api_key=${CustomHttp.urlEncode(apiKey)}&format=json"
            val resp = CustomHttp.get(url, timeoutMs = 6_000)
            if (!resp.isSuccess) {
                emptyList()
            } else {
                val arr = JSONObject(resp.body).optJSONObject("toptracks")?.optJSONArray("track")
                if (arr == null) {
                    emptyList()
                } else {
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val t = o.optString("name").trim()
                            val a = o.optJSONObject("artist")?.optString("name").orEmpty().trim().ifBlank { artist }
                            if (t.isNotBlank()) add(AiTrackSuggestion(a, t))
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    private fun SongItem.primaryArtistKey(): String =
        CustomConfigStore.buildArtistKey(artists.joinToString(", ") { it.name }.trim())

    private fun filterByEraFreshness(
        candidates: List<ResolvedWaveCandidate>,
        strictEra: WaveEra,
    ): List<ResolvedWaveCandidate> {
        if (strictEra == WaveEra.ANY) {
            return candidates
        }
        // Для FRESH / MODERN / RETRO / Y2000S / Y90S никогда не возвращаем knownStale
        val nonStale = candidates.filterNot { it.knownStale }
        val verified = nonStale.filter { it.verifiedFresh }
        val unknown = nonStale.filterNot { it.verifiedFresh }
        return if (strictEra == WaveEra.FRESH) {
            // В «Свежем» (<= 1 года) не подмешиваем треки без подтверждённой даты, пока есть хоть один проверенный свежий
            verified.ifEmpty { unknown }
        } else {
            verified + unknown
        }
    }

    /**
     * Разнообразит очередь с учётом:
     * - Пост-валидации языка (RUSSIAN / FOREIGN / INSTRUMENTAL);
     * - Исключения частых/ядровых артистов при WaveCharacter.DISCOVERY;
     * - Баланса ~50/50 РУ / зарубежка при `WaveLanguage.ANY`;
     * - Квот свежести (25% РУ до 2 лет + 25% зарубежка до 2 лет при `WaveEra.ANY`, 100% до 1 года при `FRESH`, до 5 лет при `MODERN`, 90-е/2000-е/Ретро);
     * - Ограничения на повторы одного артиста подряд и максимум 2 трека артиста в окне из 8.
     */
    private fun diversifyWaveCandidates(
        candidates: List<ResolvedWaveCandidate>,
        cfg: CustomAppConfig,
        strictEra: WaveEra,
        previousArtistKey: String? = null,
        enforceStrictLanguageBalance: Boolean = cfg.waveLanguage == WaveLanguage.ANY,
        initialRuCount: Int = 0,
        initialForeignCount: Int = 0,
        targetTotalCount: Int? = null,
    ): List<SongItem> {
        val langFiltered =
            candidates.filter { cand ->
                val art = cand.song.artists.joinToString(", ") { it.name }.trim()
                WaveQualityValidator.matchesLanguageFilter(art, cand.song.title, cfg.waveLanguage)
            }
        if (langFiltered.isEmpty()) return emptyList()

        val eraFiltered = filterByEraFreshness(langFiltered, strictEra)
        if (eraFiltered.isEmpty()) return emptyList()
        if (eraFiltered.size <= 2) return eraFiltered.map { it.song }

        val likedIds = SongLikeState.likedSongIds
        val likedKeys =
            cfg.likedTracksBackup
                .mapTo(HashSet()) { CustomConfigStore.buildTrackKey(it.artist, it.title) }

        val coreKnownArtistKeys: Set<String> =
            if (cfg.waveCharacter == WaveCharacter.DISCOVERY) {
                buildSet {
                    cfg.localArtistStats.entries
                        .filter { it.value.plays >= 2 || it.value.likes >= 1 || it.value.completes >= 1 }
                        .forEach { add(it.key) }
                    val extCounts = HashMap<String, Int>()
                    (cfg.likedTracksBackup + cfg.externalTasteProfile).forEach { item ->
                        CustomConfigStore.splitArtistNames(item.artist).forEach { single ->
                            val k = CustomConfigStore.buildArtistKey(single)
                            if (k.isNotBlank()) extCounts[k] = (extCounts[k] ?: 0) + 1
                        }
                    }
                    extCounts.filterValues { it >= 2 }.keys.forEach(::add)
                }
            } else {
                emptySet()
            }

        val maxFamiliar =
            when (cfg.waveCharacter) {
                WaveCharacter.FAVORITE -> maxOf(3, eraFiltered.size / 2)
                WaveCharacter.DISCOVERY -> 0
                else -> maxOf(1, eraFiltered.size / 5)
            }

        var familiarKept = 0
        val usable =
            eraFiltered.filter { cand ->
                val art = cand.song.artists.joinToString(", ") { it.name }.trim()
                if (cfg.waveCharacter == WaveCharacter.DISCOVERY &&
                    WaveQualityValidator.isCoreKnownArtist(art, coreKnownArtistKeys)
                ) {
                    return@filter false
                }
                val tKey = CustomConfigStore.buildTrackKey(art, cand.song.title)
                val isLiked = cand.song.id in likedIds || (tKey.isNotBlank() && tKey in likedKeys)
                if (!isLiked) {
                    true
                } else if (familiarKept < maxFamiliar) {
                    familiarKept += 1
                    true
                } else {
                    false
                }
            }.ifEmpty { eraFiltered }

        val freshRu =
            usable
                .filter { it.isRu && (it.verifiedFresh || (it.isFreshSlot && !it.knownStale)) }
                .shuffled()
                .toMutableList()
        val freshForeign =
            usable
                .filter { !it.isRu && (it.verifiedFresh || (it.isFreshSlot && !it.knownStale)) }
                .shuffled()
                .toMutableList()
        val usedIds = (freshRu + freshForeign).mapTo(HashSet()) { it.song.id }
        val otherRu = usable.filter { it.isRu && it.song.id !in usedIds }.shuffled().toMutableList()
        val otherForeign = usable.filter { !it.isRu && it.song.id !in usedIds }.shuffled().toMutableList()

        val result = mutableListOf<SongItem>()

        fun lastArtistKey(): String? =
            result.lastOrNull()?.primaryArtistKey()?.takeIf { it.isNotBlank() } ?: previousArtistKey

        fun canAddRespectingWindow(
            song: SongItem,
            forbidConsecutive: Boolean,
        ): Boolean {
            val key = song.primaryArtistKey()
            if (key.isBlank()) return true
            if (forbidConsecutive && lastArtistKey() == key) return false
            val recentWindow = result.takeLast(8)
            return recentWindow.count { it.primaryArtistKey() == key } < 2
        }

        fun pickFrom(pool: MutableList<ResolvedWaveCandidate>): SongItem? {
            if (pool.isEmpty()) return null
            val strictIdx = pool.indexOfFirst { canAddRespectingWindow(it.song, forbidConsecutive = true) }
            if (strictIdx >= 0) return pool.removeAt(strictIdx).song
            val windowIdx = pool.indexOfFirst { canAddRespectingWindow(it.song, forbidConsecutive = false) }
            if (windowIdx >= 0) return pool.removeAt(windowIdx).song
            return null
        }

        fun pickFromAny(vararg pools: MutableList<ResolvedWaveCandidate>): SongItem? {
            for (p in pools) {
                pickFrom(p)?.let { return it }
            }
            return null
        }

        val balanceBothLanguages = enforceStrictLanguageBalance && cfg.waveLanguage == WaveLanguage.ANY
        val availRu = freshRu.size + otherRu.size
        val availForeign = freshForeign.size + otherForeign.size
        val hasBothSides = (availRu + initialRuCount > 0) && (availForeign + initialForeignCount > 0)

        if (balanceBothLanguages && hasBothSides) {
            // Гарантируем ровную долю 50/50 по объёму выборки, но без искусственного чередования «через один»
            val maxBalancedTotal = minOf(initialRuCount + availRu, initialForeignCount + availForeign)
            val desiredEach =
                targetTotalCount?.let { total ->
                    minOf(maxBalancedTotal, (total + 1) / 2)
                } ?: maxBalancedTotal
            var ruRemaining = (desiredEach - initialRuCount).coerceIn(0, availRu)
            var foreignRemaining = (desiredEach - initialForeignCount).coerceIn(0, availForeign)
            if (targetTotalCount != null && targetTotalCount % 2 != 0 &&
                (initialRuCount + initialForeignCount + ruRemaining + foreignRemaining) > targetTotalCount
            ) {
                if (foreignRemaining > ruRemaining) {
                    foreignRemaining -= 1
                } else if (ruRemaining > 0) {
                    ruRemaining -= 1
                }
            }

            var ruFreshTurn = true
            var foreignFreshTurn = true
            var lastWasRu: Boolean? = null
            var consecutiveSameLang = 0

            fun takeRu(): SongItem? {
                if (ruRemaining <= 0) return null
                val picked =
                    if (ruFreshTurn) {
                        pickFromAny(freshRu, otherRu)
                    } else {
                        pickFromAny(otherRu, freshRu)
                    }
                if (picked != null) {
                    ruRemaining -= 1
                    ruFreshTurn = !ruFreshTurn
                }
                return picked
            }

            fun takeForeign(): SongItem? {
                if (foreignRemaining <= 0) return null
                val picked =
                    if (foreignFreshTurn) {
                        pickFromAny(freshForeign, otherForeign)
                    } else {
                        pickFromAny(otherForeign, freshForeign)
                    }
                if (picked != null) {
                    foreignRemaining -= 1
                    foreignFreshTurn = !foreignFreshTurn
                }
                return picked
            }

            while (ruRemaining > 0 || foreignRemaining > 0) {
                val pickRuSide =
                    when {
                        ruRemaining <= 0 -> false
                        foreignRemaining <= 0 -> true
                        consecutiveSameLang >= 2 && lastWasRu == true -> false
                        consecutiveSameLang >= 2 && lastWasRu == false -> true
                        else -> kotlin.random.Random.nextInt(ruRemaining + foreignRemaining) < ruRemaining
                    }
                val chosen =
                    if (pickRuSide) {
                        takeRu()?.let { it to true } ?: takeForeign()?.let { it to false }
                    } else {
                        takeForeign()?.let { it to false } ?: takeRu()?.let { it to true }
                    } ?: break

                result.add(chosen.first)
                if (lastWasRu == chosen.second) {
                    consecutiveSameLang += 1
                } else {
                    lastWasRu = chosen.second
                    consecutiveSameLang = 1
                }
            }
        } else {
            while (freshRu.isNotEmpty() || freshForeign.isNotEmpty() || otherRu.isNotEmpty() || otherForeign.isNotEmpty()) {
                var addedAny = false
                // Один язык: чередуем 50% свежего и 50% остального
                pickFromAny(freshRu, freshForeign, otherRu, otherForeign)?.let {
                    result.add(it)
                    addedAny = true
                }
                pickFromAny(otherRu, otherForeign, freshRu, freshForeign)?.let {
                    result.add(it)
                    addedAny = true
                }
                if (!addedAny) break
            }
        }

        val desiredKeep =
            (targetTotalCount?.minus(initialRuCount + initialForeignCount) ?: DEFAULT_WAVE_BATCH_SIZE)
                .coerceAtLeast(10)
        val minKeep = minOf(usable.size, desiredKeep)
        val leftovers = (freshRu + freshForeign + otherRu + otherForeign).toMutableList()
        while (result.size < minKeep && leftovers.isNotEmpty()) {
            val nonConsecIdx = leftovers.indexOfFirst { it.song.primaryArtistKey() != lastArtistKey() }
            val picked = if (nonConsecIdx >= 0) leftovers.removeAt(nonConsecIdx) else leftovers.removeAt(0)
            result.add(picked.song)
        }

        return if (result.isNotEmpty()) result else usable.map { it.song }.shuffled()
    }

    private fun diversifyWaveSongs(
        songs: List<SongItem>,
        cfg: CustomAppConfig,
    ): List<SongItem> {
        val candidates =
            songs.map { song ->
                val art = song.artists.joinToString(", ") { it.name }.trim()
                ResolvedWaveCandidate(
                    song = song,
                    isRu = LocalCensorshipAdvisor.isRussianTrack(art, song.title),
                    isFreshSlot = false,
                    verifiedFresh = false,
                    knownStale = false,
                )
            }
        return diversifyWaveCandidates(candidates = candidates, cfg = cfg, strictEra = WaveEra.ANY)
    }

    private fun youtubeFallbackThumbnail(videoId: String): String? {
        if (videoId.length != 11) return null
        if (videoId.startsWith("ym_") || videoId.startsWith("vk_") || videoId.startsWith("dz_") || videoId.startsWith("local_")) return null
        if (!videoId.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return null
        return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    }

    private fun withFallbackCover(song: SongItem): SongItem {
        val cachedHd = ResolverDiagnostics.hdCoverFor(song.id)
        if (!cachedHd.isNullOrBlank()) return song.copy(thumbnail = cachedHd)
        if (!song.thumbnail.isNullOrBlank() && song.thumbnail != CustomMascotAssets.fallbackCoverUri) return song
        val ytThumb = youtubeFallbackThumbnail(song.id)
        if (!ytThumb.isNullOrBlank()) return song.copy(thumbnail = ytThumb)
        val fallback = CustomMascotAssets.fallbackCoverUri ?: return song
        return song.copy(thumbnail = fallback)
    }

    private fun LikedTrackBackup.toStarterSongItem(): SongItem? {
        if (title.isBlank() || id.isBlank()) return null
        SongLikeState.likedSongs
            .firstOrNull { it.id == id && !it.thumbnail.isNullOrBlank() && it.thumbnail != CustomMascotAssets.fallbackCoverUri }
            ?.let { return it }
        val parsedArtists =
            CustomConfigStore
                .splitArtistNames(artist)
                .map { ArtistTiny(id = null, name = it) }
                .ifEmpty {
                    artist
                        .trim()
                        .takeIf { it.isNotBlank() }
                        ?.let { listOf(ArtistTiny(id = null, name = it)) }
                        ?: listOf(ArtistTiny(id = null, name = "Неизвестный"))
                }
        val resolvedThumbnail =
            thumbnail?.takeIf { it.isNotBlank() && it != CustomMascotAssets.fallbackCoverUri }
                ?: ResolverDiagnostics.hdCoverFor(id)
                ?: youtubeFallbackThumbnail(id)
                ?: CustomMascotAssets.fallbackCoverUri
        return SongItem(
            id = id,
            title = title,
            thumbnail = resolvedThumbnail,
            artists = parsedArtists,
            album = null,
        )
    }

    private fun buildWavePrompt(
        cfg: CustomAppConfig,
        seedSong: SongItem?,
        profile: StructuredTasteProfile,
        pivotVibe: Boolean,
        isManualPivot: Boolean = false,
        requestCount: Int = DEFAULT_WAVE_BATCH_SIZE,
        liveFreshHints: List<AiTrackSuggestion> = emptyList(),
        recentQueueLabels: List<String> = emptyList(),
    ): String {
        val nowMs = System.currentTimeMillis()
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val todayStr = fmt.format(Date(nowMs))
        val oneYearAgoStr = fmt.format(Date(nowMs - FRESH_MAX_AGE_DAYS * DAY_MS))
        val twoYearsAgoStr = fmt.format(Date(nowMs - ANY_FRESH_QUOTA_MAX_AGE_DAYS * DAY_MS))
        val fiveYearsAgoStr = fmt.format(Date(nowMs - MODERN_MAX_AGE_DAYS * DAY_MS))
        val ruTarget = requestCount / 2
        val foreignTarget = requestCount - ruTarget

        return buildString {
            appendLine("Текущая дата: $todayStr.")
            if (seedSong != null) {
                val seedArtist = seedSong.artists.joinToString(", ") { it.name }.trim()
                appendLine("Собери радио-волну, развивающую трек: \"$seedArtist — ${seedSong.title}\".")
                appendLine("Сохраняй то же звучание, темп (BPM), бас, подачу вокала и настроение, но добавляй органичные свежие треки.")
            } else {
                appendLine("Ты — точный музыкальный куратор. Собери персональную волну, которая звучит как единый цельный плейлист по актуальному вкусу пользователя.")
                appendLine("Характер волны: ${cfg.waveCharacter.promptHint}.")
                appendLine("Эпоха: ${cfg.waveEra.promptHint}.")
                appendLine("Язык: ${cfg.waveLanguage.promptHint}.")
                appendLine("Настроение: ${cfg.waveMood.promptHint}.")
            }

            if (pivotVibe) {
                appendLine()
                if (isManualPivot) {
                    appendLine("ВАЖНЫЙ ПОВОРОТ НАСТРОЕНИЯ: пользователь вручную развернул волну. Смени темп, энергетику и поджанр на ДРУГОЙ заметно отличающийся срез вкуса пользователя из его профиля (сохраняя заданные фильтры языка/настроения/эпохи).")
                } else {
                    appendLine("ВАЖНЫЙ ПОВОРОТ НАСТРОЕНИЯ: пользователь пропустил несколько треков подряд. Смени темп, энергетику и поджанр на ДРУГОЙ срез вкуса пользователя из его профиля (сохраняя заданные фильтры языка/настроения/эпохи).")
                }
            }

            if (seedSong == null && cfg.waveMood == WaveMood.ANY) {
                appendLine("Контекст времени суток: ${WaveTasteModel.timeOfDayVibeHint()}.")
            }

            val recentSkipsForDrift =
                sessionSkippedUntilMs
                    .filterValues { it > nowMs }
                    .keys
                    .mapNotNull { sessionSkippedLabels[it] }
                    .take(4)
            WaveTasteModel
                .buildSessionDriftHint(
                    recentPositives = profile.sessionPositiveTracks,
                    recentQuickSkips = recentSkipsForDrift,
                    pivotVibe = pivotVibe,
                )?.let { driftHint ->
                    appendLine()
                    appendLine("SESSION DRIFT (микро-вайб текущей сессии): $driftHint.")
                }

            if (profile.isNotEmpty) {
                appendLine()
                appendLine("АКТУАЛЬНЫЙ ПРОФИЛЬ ВКУСА (используй как точный эталон поджанра, продакшена и энергии, НЕ копируй эти треки обратно):")
                if (profile.coreRecentTracks.isNotEmpty()) {
                    appendLine("• Свежие любимые и недавние треки: ${profile.coreRecentTracks.joinToString("; ")}.")
                }
                if (profile.topArtists.isNotEmpty()) {
                    appendLine("• Ядро любимых артистов: ${profile.topArtists.joinToString(", ")}.")
                }
                if (profile.graphNeighborHints.isNotEmpty()) {
                    appendLine("• Соседи по графу сцены (Last.fm similar / фиты — используй как ориентир по сцене, НЕ нарушая квоту языка): ${profile.graphNeighborHints.joinToString(", ")}.")
                }
                if (profile.extraContextTracks.isNotEmpty()) {
                    appendLine("• Дополнительный контекст вкуса: ${profile.extraContextTracks.joinToString("; ")}.")
                }
            }

            if (seedSong == null && cfg.waveEra == WaveEra.FRESH && liveFreshHints.isNotEmpty()) {
                val hintLine = liveFreshHints.joinToString("; ") { "${it.artist} - ${it.title}" }
                appendLine()
                appendLine("АКТУАЛЬНЫЕ СВЕЖИЕ РЕЛИЗЫ КАТАЛОГА ЗА ПОСЛЕДНИЙ ГОД (отбери из них самые подходящие по вкусу/настроению/характеру и дополни другими реальными релизами строго с $oneYearAgoStr по $todayStr): $hintLine.")
            }

            appendLine()
            appendLine(WaveTasteModel.buildDiscoveryLadderDirective(cfg.waveCharacter))

            if (seedSong == null) {
                when (cfg.waveEra) {
                    WaveEra.FRESH -> {
                        appendLine("СТРОГАЯ СВЕЖЕСТЬ (до 1 года): 100% треков должны быть выпущены строго в период с $oneYearAgoStr по $todayStr. Ставь \"fresh\":true. НИКАКИХ хитов старше 12 месяцев!")
                    }
                    WaveEra.MODERN -> {
                        appendLine("СОВРЕМЕННОЕ (до 5 лет): 100% треков должны быть выпущены в период с $fiveYearsAgoStr по $todayStr. НЕ добавляй треки старше 5 лет!")
                    }
                    WaveEra.ANY -> {
                        if (cfg.waveLanguage == WaveLanguage.ANY) {
                            val freshRuTarget = ruTarget / 2
                            val freshForeignTarget = foreignTarget / 2
                            val otherRuTarget = ruTarget - freshRuTarget
                            val otherForeignTarget = foreignTarget - freshForeignTarget
                            appendLine("КВОТЫ БАЛАНСА И СВЕЖЕСТИ (СТРОГО ОБЯЗАТЕЛЬНО): из $requestCount треков выдай РОВНО $ruTarget русскоязычных и $foreignTarget зарубежных треков (в естественном перемешанном порядке, без искусственного чередования через один) ТОГО ЖЕ поджанра, энергии и звучания:")
                            appendLine("• $freshRuTarget — свежие русские релизы не старше 2 лет (с $twoYearsAgoStr по $todayStr, ставь \"fresh\":true);")
                            appendLine("• $freshForeignTarget — свежие зарубежные релизы не старше 2 лет (с $twoYearsAgoStr по $todayStr, ставь \"fresh\":true);")
                            appendLine("• $otherRuTarget — русские треки любых годов под вкус (\"fresh\":false);")
                            appendLine("• $otherForeignTarget — зарубежные треки любых годов под вкус (\"fresh\":false).")
                            appendLine("НЕ заменяй русские слоты зарубежными, даже если в графе соседей больше западных артистов.")
                        } else {
                            appendLine("КВОТА СВЕЖЕСТИ: 50% треков должны быть релизами не старше 2 лет (с $twoYearsAgoStr по $todayStr, ставь \"fresh\":true), остальные 50% — любых годов (\"fresh\":false).")
                        }
                    }
                    else -> Unit
                }

                if (cfg.waveLanguage == WaveLanguage.ANY && cfg.waveEra != WaveEra.ANY) {
                    appendLine("По языку (СТРОГО ОБЯЗАТЕЛЬНО): из $requestCount треков выдай РОВНО $ruTarget русскоязычных и $foreignTarget зарубежных (в естественном перемешанном порядке) ТОЛЬКО того же поджанра, энергии и звучания (если в ядре рэп/трэп/фонк/клуб — давай близкий зарубежный рэп/трэп/фонк/электронику, а не случайный поп, рок или инди). НЕ заменяй русские слоты зарубежными.")
                }
            }

            appendLine("Не добавляй случайную попсу или треки из несовместимых жанров. Каждый трек должен органично переходить в следующий.")
            appendLine("Только реальные существующие студийные треки — БЕЗ slowed/reverb, sped up, nightcore, сниппетов, tiktok-ремиксов, 8D, каверов и караоке.")
            appendLine("Не ставь одного артиста подряд и максимум 2 трека одного артиста в пачке.")
            val recentPlayedHints =
                (recentQueueLabels + configStore.getRecentPlayedTrackHints(limit = 30))
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(35)
            if (recentPlayedHints.isNotEmpty()) {
                appendLine("НЕ ПОВТОРЯЙ (уже играло за последние 12 часов или уже в очереди): ${recentPlayedHints.joinToString("; ")}.")
            }
            appendFeedbackHints(cfg, includeSessionSkips = true)
        }
    }

    private fun StringBuilder.appendFeedbackHints(
        cfg: CustomAppConfig,
        includeSessionSkips: Boolean,
    ) {
        val mutedArtists = cfg.artistReputation.filterValues { it.isAutoMuted }.keys.take(15)
        if (mutedArtists.isNotEmpty()) {
            appendLine("Исключи артистов, которых пользователь системно дизлайкал: ${mutedArtists.joinToString(", ")}.")
        }
        val lowWeightArtists = cfg.artistReputation.filterValues { it.isLowWeight }.keys.take(12)
        if (lowWeightArtists.isNotEmpty()) {
            appendLine("Добавляй редко (не больше 1 трека и только лучшие хиты): ${lowWeightArtists.joinToString(", ")}.")
        }
        if (includeSessionSkips) {
            val now = System.currentTimeMillis()
            val recentSkips =
                sessionSkippedUntilMs
                    .filterValues { it > now }
                    .keys
                    .mapNotNull { sessionSkippedLabels[it] }
                    .take(8)
            if (recentSkips.isNotEmpty()) {
                appendLine("Недавние пропуски в этой сессии (сейчас не под настроение, избегай такого звучания): ${recentSkips.joinToString("; ")}.")
            }
        }
    }

    private fun isCandidateFeedbackClean(
        song: SongItem,
        respectSessionSkips: Boolean = true,
        respectPlayedCooldown: Boolean = false,
    ): Boolean {
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        return !configStore.isTrackDisliked(artist, song.title) &&
            !configStore.isArtistAutoMuted(artist) &&
            (!respectSessionSkips || !isSessionSkipped(artist, song.title)) &&
            (!respectPlayedCooldown || !configStore.isTrackInRecentCooldown(artist, song.title))
    }

    private fun filterSuggestionsByFeedback(
        suggestions: List<AiTrackSuggestion>,
        respectSessionSkips: Boolean = true,
        respectPlayedCooldown: Boolean = true,
    ): List<AiTrackSuggestion> =
        suggestions.filter { item ->
            !configStore.isTrackDisliked(item.artist, item.title) &&
                !configStore.isArtistAutoMuted(item.artist) &&
                (!respectSessionSkips || !isSessionSkipped(item.artist, item.title)) &&
                (!respectPlayedCooldown || !configStore.isTrackInRecentCooldown(item.artist, item.title))
        }

    private fun filterSongsByFeedback(
        songs: List<SongItem>,
        respectSessionSkips: Boolean = true,
        respectPlayedCooldown: Boolean = false,
    ): List<SongItem> =
        songs.filter { isCandidateFeedbackClean(it, respectSessionSkips, respectPlayedCooldown) }

    /**
     * Единая модель вкуса строго на локальной базе (без истории YouTube):
     * локальные лайки + локальный топ артистов + сигналы текущей сессии + фоновый externalTasteProfile + Last.fm.
     */
    private suspend fun collectStructuredTasteProfile(cfg: CustomAppConfig): StructuredTasteProfile =
        withContext(Dispatchers.IO) {
            val coreRecent = LinkedHashSet<String>()
            val artistScores = HashMap<String, Double>()
            val artistDisplayNames = HashMap<String, String>()

            fun bumpArtist(
                rawArtist: String,
                weight: Double,
            ) {
                CustomConfigStore.splitArtistNames(rawArtist).forEach { single ->
                    val norm = CustomConfigStore.buildArtistKey(single)
                    if (norm.isBlank()) return@forEach
                    val rep = cfg.artistReputation[norm]
                    if (rep?.isAutoMuted == true || rep?.isLowWeight == true) return@forEach
                    artistScores[norm] = (artistScores[norm] ?: 0.0) + weight
                    artistDisplayNames.putIfAbsent(norm, single)
                }
            }

            fun addCore(
                artist: String,
                title: String,
                artistWeight: Double,
            ) {
                val cleanTitle = title.trim()
                val cleanArtist = artist.trim()
                if (cleanTitle.isBlank()) return
                if (configStore.isTrackDisliked(cleanArtist, cleanTitle)) return
                if (cleanArtist.isNotBlank() && configStore.isArtistAutoMuted(cleanArtist)) return
                val label = if (cleanArtist.isNotBlank()) "$cleanArtist - $cleanTitle" else cleanTitle
                if (coreRecent.size < 14) coreRecent.add(label)
                if (cleanArtist.isNotBlank()) bumpArtist(cleanArtist, artistWeight)
            }

            val now = System.currentTimeMillis()
            cfg.localArtistStats.forEach { (norm, stat) ->
                val rep = cfg.artistReputation[norm]
                if (rep?.isAutoMuted == true || rep?.isLowWeight == true) return@forEach
                artistScores[norm] = (artistScores[norm] ?: 0.0) + WaveTasteModel.computeArtistScore(stat, rep, now)
                artistDisplayNames.putIfAbsent(norm, stat.displayName)
            }

            val recentLocalLikes = orderedLikedSongsByRecency()
            recentLocalLikes.take(12).forEach { song ->
                val art = song.artists.joinToString(", ") { it.name }.trim()
                addCore(art, song.title, artistWeight = 5.0)
            }
            recentLocalLikes.drop(12).take(80).forEach { song ->
                val art = song.artists.joinToString(", ") { it.name }.trim()
                if (art.isNotBlank()) bumpArtist(art, weight = 2.0)
            }

            if (cfg.lastFmUsername.isNotBlank() && LastFM.apiKeyConfigured()) {
                try {
                    withTimeoutOrNull(3_000L) {
                        val recent = LastFM.getRecentTracks(GlobalYouTube.client, cfg.lastFmUsername.trim(), limit = 10).getOrNull()
                        if (recent != null) {
                            val root = JSONObject(recent.toString())
                            val trackArr = root.optJSONObject("recenttracks")?.optJSONArray("track") ?: root.optJSONArray("track")
                            if (trackArr != null) {
                                for (i in 0 until trackArr.length()) {
                                    val obj = trackArr.optJSONObject(i) ?: continue
                                    val name = obj.optString("name").trim()
                                    val art = obj.optJSONObject("artist")?.optString("#text").orEmpty().trim()
                                    addCore(art, name, artistWeight = 4.0)
                                }
                            }
                        }
                        val top = LastFM.getTopTracks(GlobalYouTube.client, cfg.lastFmUsername.trim(), period = "1month", limit = 10).getOrNull()
                        top?.forEach { t ->
                            val art = t.artist?.name?.trim().orEmpty()
                            val name = t.name.trim()
                            if (art.isNotBlank()) bumpArtist(art, weight = 4.0)
                            if (coreRecent.size < 14) addCore(art, name, artistWeight = 2.0)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }

            cfg.likedTracksBackup.take(15).forEach { liked ->
                addCore(liked.artist, liked.title, artistWeight = 3.0)
            }
            cfg.likedTracksBackup.take(220).forEach { liked ->
                if (liked.artist.isNotBlank()) bumpArtist(liked.artist, weight = 1.0)
            }

            cfg.externalTasteProfile.take(250).forEach { ext ->
                if (ext.artist.isNotBlank()) bumpArtist(ext.artist, weight = 0.8)
                if (coreRecent.size < 10) addCore(ext.artist, ext.title, artistWeight = 0.5)
            }

            cfg.artistReputation.forEach { (normArtist, rep) ->
                if (!rep.isAutoMuted && !rep.isLowWeight && rep.likes > 0) {
                    val delta = (rep.likes * 3.0 - rep.dislikes * 2.0).coerceAtLeast(0.0)
                    if (delta > 0.0) {
                        artistScores[normArtist] = (artistScores[normArtist] ?: 0.0) + delta
                        artistDisplayNames.putIfAbsent(normArtist, normArtist)
                    }
                }
            }

            val topArtists =
                artistScores.entries
                    .sortedByDescending { it.value }
                    .take(14)
                    .mapNotNull { artistDisplayNames[it.key] }

            val extraContextPool =
                (cfg.likedTracksBackup.drop(15) + cfg.externalTasteProfile)
                    .shuffled()
                    .asSequence()
                    .filter { it.title.isNotBlank() && !configStore.isTrackDisliked(it.artist, it.title) }
                    .map { if (it.artist.isNotBlank()) "${it.artist} - ${it.title}" else it.title }
                    .filter { it !in coreRecent }
                    .distinct()
                    .take(6)
                    .toList()

            val sessionPositives = synchronized(sessionLock) { sessionPositiveLabels.take(5) }

            // «Лестница открытий»: собираем соседей по графу из Last.fm similar + фитов дослушанных треков
            val graphNeighbors = LinkedHashSet<String>()
            val coreNormSet = topArtists.mapTo(HashSet()) { CustomConfigStore.buildArtistKey(it) }
            sessionPositives.forEach { label ->
                val rawArtistPart = label.substringBefore(" — ", "").trim()
                val split = CustomConfigStore.splitArtistNames(rawArtistPart)
                if (split.size > 1) {
                    split.drop(1).forEach { featArtist ->
                        val k = CustomConfigStore.buildArtistKey(featArtist)
                        if (k.isNotBlank() && k !in coreNormSet && !configStore.isArtistAutoMuted(featArtist)) {
                            graphNeighbors.add(featArtist)
                        }
                    }
                }
            }
            val lastFmKey = cfg.lastFmApiKey.trim()
            if (lastFmKey.isNotBlank()) {
                val ruAnchors = topArtists.filter { LocalCensorshipAdvisor.isRussianTrack(it, "") }.shuffled().take(2)
                val foreignAnchors = topArtists.filterNot { LocalCensorshipAdvisor.isRussianTrack(it, "") }.shuffled().take(2)
                val seedForGraph =
                    (
                        sessionPositives.mapNotNull { it.substringBefore(" — ", "").trim().takeIf(String::isNotBlank) }.take(1) +
                            ruAnchors +
                            foreignAnchors +
                            topArtists.shuffled().take(3)
                    ).distinct().take(4)
                try {
                    withTimeoutOrNull(1_800L) {
                        coroutineScope {
                            seedForGraph
                                .map { anchor ->
                                    async(Dispatchers.IO) { fetchLastFmSimilarArtists(lastFmKey, anchor, limit = 5) }
                                }.awaitAll()
                                .flatten()
                                .forEach { sim ->
                                    val k = CustomConfigStore.buildArtistKey(sim)
                                    if (k.isNotBlank() && k !in coreNormSet && !configStore.isArtistAutoMuted(sim)) {
                                        graphNeighbors.add(sim)
                                    }
                                }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }

            val balancedGraphNeighbors =
                if (cfg.waveLanguage == WaveLanguage.ANY) {
                    val ruN = graphNeighbors.filter { LocalCensorshipAdvisor.isRussianTrack(it, "") }.take(6)
                    val enN = graphNeighbors.filterNot { LocalCensorshipAdvisor.isRussianTrack(it, "") }.take(6)
                    buildList {
                        val maxN = maxOf(ruN.size, enN.size)
                        for (i in 0 until maxN) {
                            if (i < ruN.size) add(ruN[i])
                            if (i < enN.size) add(enN[i])
                        }
                    }
                } else {
                    graphNeighbors.take(12)
                }

            StructuredTasteProfile(
                coreRecentTracks = coreRecent.take(14),
                topArtists = topArtists,
                extraContextTracks = extraContextPool,
                sessionPositiveTracks = sessionPositives,
                graphNeighborHints = balancedGraphNeighbors,
            )
        }

    /** Параллельный резолв для плейлистов и Last.fm фолбэка (пачки по 8). */
    private suspend fun resolveSuggestionsToSongs(
        suggestions: List<AiTrackSuggestion>,
        maxResults: Int = DEFAULT_WAVE_BATCH_SIZE,
    ): List<SongItem> =
        resolveWaveCandidates(
            suggestions = suggestions,
            maxResults = maxResults,
            strictEra = WaveEra.ANY,
            maxAgeDays = ANY_FRESH_QUOTA_MAX_AGE_DAYS,
            knownReleaseDates = emptyMap(),
        ).map { it.song }.take(maxResults)

    private suspend fun resolveWaveCandidates(
        suggestions: List<AiTrackSuggestion>,
        maxResults: Int,
        strictEra: WaveEra,
        maxAgeDays: Int,
        knownReleaseDates: Map<String, Pair<Int?, Long?>> = emptyMap(),
        balanceLanguages: Boolean = false,
        fastMode: Boolean = false,
        onChunkResolved: ((List<ResolvedWaveCandidate>) -> Unit)? = null,
    ): List<ResolvedWaveCandidate> =
        coroutineScope {
            val found = mutableListOf<ResolvedWaveCandidate>()
            val seenKeys = HashSet<String>()
            val cap = suggestions.take(maxResults + if (balanceLanguages) 16 else 10)

            for (batch in cap.chunked(RESOLVE_CONCURRENCY)) {
                currentCoroutineContext().ensureActive()
                val batchResults =
                    batch.map { item ->
                        async(Dispatchers.IO) {
                            resolveSingleSuggestionCascade(
                                item = item,
                                strictEra = strictEra,
                                maxAgeDays = maxAgeDays,
                                knownReleaseDates = knownReleaseDates,
                                fastMode = fastMode,
                            )
                        }
                    }.awaitAll()

                val newlyAdded = mutableListOf<ResolvedWaveCandidate>()
                for (cand in batchResults) {
                    if (cand == null) continue
                    val art = cand.song.artists.joinToString(", ") { it.name }.trim()
                    val key = CustomConfigStore.buildTrackKey(art, cand.song.title).ifBlank { cand.song.id }
                    if (seenKeys.add(key)) {
                        found.add(cand)
                        newlyAdded.add(cand)
                    }
                }

                if (newlyAdded.isNotEmpty() && onChunkResolved != null) {
                    onChunkResolved(newlyAdded)
                }

                // Не тратим лишние сетевые запросы, если уже набрали нужный запас (с учётом баланса РУ/зарубежки и реальной свежести)
                val validFound =
                    when (strictEra) {
                        WaveEra.FRESH -> found.filter { it.verifiedFresh && !it.knownStale }
                        WaveEra.MODERN -> found.filter { !it.knownStale }
                        else -> found
                    }
                val hasEnough =
                    if (balanceLanguages) {
                        val needEach = (maxResults / 2).coerceAtLeast(2)
                        validFound.size >= maxResults &&
                            validFound.count { it.isRu } >= needEach &&
                            validFound.count { !it.isRu } >= needEach
                    } else {
                        validFound.size >= maxResults
                    }
                if (hasEnough) break
            }
            found
        }

    /**
     * Ускоренный каскадный резолв одного трека:
     * Deezer и основной источник (YTM / Яндекс / VK) запускаются ПАРАЛЛЕЛЬНО,
     * после чего проверяются антицензура и кросс-источниковая дата релиза (Яндекс + Deezer).
     */
    private suspend fun resolveSingleSuggestionCascade(
        item: AiTrackSuggestion,
        strictEra: WaveEra = WaveEra.ANY,
        maxAgeDays: Int = ANY_FRESH_QUOTA_MAX_AGE_DAYS,
        knownReleaseDates: Map<String, Pair<Int?, Long?>> = emptyMap(),
        fastMode: Boolean = false,
    ): ResolvedWaveCandidate? =
        coroutineScope {
            val artist = item.artist.trim()
            val title = item.title.trim()
            if (title.isBlank()) return@coroutineScope null

            val cfg = configStore.current
            val deezer = HybridStreamResolver.getDeezerClient()
            val yandex = HybridStreamResolver.getYandexProvider()
            val vk = HybridStreamResolver.getVkProvider()

            val isRu = LocalCensorshipAdvisor.isRussianTrack(artist, title)
            val isCensored =
                cfg.preferVkForExplicit &&
                    (
                        configStore.getCachedCensorship(artist, title) == true ||
                            configStore.isArtistLearnedCensored(artist) ||
                            LocalCensorshipAdvisor.isLikelyCensoredOnYandex(artist, title)
                    )

            val needFreshnessCheck =
                !fastMode && (strictEra != WaveEra.ANY || item.isFreshSlot)
            val deezerTimeout = if (fastMode) 1_400L else 2_200L
            val primaryTimeout = if (fastMode) 2_600L else 4_500L
            val fallbackTimeout = if (fastMode) 2_200L else 4_000L

            // Запускаем Deezer и первичный источник ОДНОВРЕМЕННО
            val deezerTask =
                async(Dispatchers.IO) {
                    try {
                        withTimeoutOrNull(deezerTimeout) { deezer?.searchCatalogTrack(artist, title) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }

            val primarySource =
                when {
                    isRu && isCensored && cfg.vkToken.isNotBlank() && vk != null -> "vk"
                    isRu && cfg.yandexToken.isNotBlank() && yandex != null -> "yandex"
                    !isRu -> "ytm"
                    cfg.yandexToken.isNotBlank() && yandex != null -> "yandex"
                    cfg.vkToken.isNotBlank() && vk != null -> "vk"
                    else -> "ytm"
                }

            var prefetchedYandex: ExternalCatalogTrack? = null
            var prefetchedVk: ExternalCatalogTrack? = null
            var prefetchedYtm: SongItem? = null

            val primaryTask =
                async(Dispatchers.IO) {
                    when (primarySource) {
                        "yandex" -> {
                            try {
                                withTimeoutOrNull(primaryTimeout) {
                                    yandex?.searchCatalogTrack(
                                        artist = artist,
                                        title = title,
                                        targetDurationSec = null,
                                        rejectSuspectedCensored = !isCensored && cfg.vkToken.isNotBlank(),
                                    )
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }
                        "vk" -> {
                            try {
                                withTimeoutOrNull(primaryTimeout) {
                                    vk?.searchCatalogTrack(artist = artist, title = title, targetDurationSec = null)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }
                        "ytm" -> {
                            withTimeoutOrNull(primaryTimeout) { searchYouTubeStrict(item, targetDurationSec = null) }
                        }
                        else -> null
                    }
                }

            val deezerTrack = deezerTask.await()
            val primaryRaw = primaryTask.await()
            when (primarySource) {
                "yandex" -> prefetchedYandex = primaryRaw as? ExternalCatalogTrack
                "vk" -> prefetchedVk = primaryRaw as? ExternalCatalogTrack
                "ytm" -> prefetchedYtm = primaryRaw as? SongItem
            }

            val targetDur = deezerTrack?.durationSec ?: prefetchedYandex?.durationSec
            val hdCover = deezerTrack?.coverUrl

            // Сохраняем метаданные Яндекса (год/дату) до возможного отклонения по цензуре
            val initialYandexRelease = prefetchedYandex?.let { it.releaseYear to it.releaseDateMs }

            // Перекрёстная проверка антицензуры для уже найденного Яндекса против Deezer:
            // уводим в VK ТОЛЬКО при реальной цензуре (иноагент/ЧС или обрезка >=4с), без ложного lostExplicit
            var detectedCut = false
            val ymCheck = prefetchedYandex
            if (ymCheck != null && isRu && cfg.preferVkForExplicit && cfg.vkToken.isNotBlank()) {
                val cutOnYandex =
                    deezerTrack?.durationSec != null &&
                        ymCheck.durationSec != null &&
                        (deezerTrack.durationSec - ymCheck.durationSec) >= 4L
                if (isCensored || cutOnYandex) {
                    detectedCut = true
                    prefetchedYandex = null
                }
            }
            val effectiveRuCensored = isCensored || detectedCut
            // Проверка длительности для предзагруженного YTM против эталона Deezer
            val ytmCheck = prefetchedYtm
            if (ytmCheck != null && targetDur != null && ytmCheck.duration != null &&
                !TrackMatcher.isDurationAcceptable(targetDur, ytmCheck.duration, toleranceSec = 8L)
            ) {
                prefetchedYtm = null
            }

            val cascade: List<String> =
                when {
                    isRu && effectiveRuCensored -> listOf("vk", "yandex", "deezer", "ytm")
                    isRu -> listOf("yandex", "vk", "deezer", "ytm")
                    else -> listOf("ytm", "deezer", "vk", "yandex")
                }

            var resolvedSong: SongItem? = null
            var resolvedYandexTrack: ExternalCatalogTrack? = prefetchedYandex

            for (source in cascade) {
                val song: SongItem? =
                    when (source) {
                        "deezer" -> deezerTrack?.toSongItem()
                        "yandex" -> {
                            val ymReady = prefetchedYandex
                            if (ymReady != null) {
                                ymReady.toSongItem()
                            } else if (primarySource == "yandex" || cfg.yandexToken.isBlank() || yandex == null) {
                                null
                            } else {
                                val ym =
                                    try {
                                        withTimeoutOrNull(fallbackTimeout) {
                                            yandex.searchCatalogTrack(
                                                artist = artist,
                                                title = title,
                                                targetDurationSec = targetDur,
                                                rejectSuspectedCensored = !effectiveRuCensored && cfg.vkToken.isNotBlank(),
                                            )
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        null
                                    }
                                if (ym != null) resolvedYandexTrack = ym
                                ym?.toSongItem()
                            }
                        }
                        "vk" -> {
                            val vkReady = prefetchedVk
                            if (vkReady != null) {
                                vkReady.toSongItem()
                            } else if (primarySource == "vk" || cfg.vkToken.isBlank() || vk == null) {
                                null
                            } else {
                                try {
                                    withTimeoutOrNull(fallbackTimeout) {
                                        vk.searchCatalogTrack(
                                            artist = artist,
                                            title = title,
                                            targetDurationSec = targetDur,
                                        )
                                    }?.toSongItem()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        }
                        "ytm" -> {
                            val ytmReady = prefetchedYtm
                            if (ytmReady != null) {
                                ytmReady
                            } else if (primarySource == "ytm") {
                                null
                            } else {
                                withTimeoutOrNull(fallbackTimeout) { searchYouTubeStrict(item, targetDurationSec = targetDur) }
                            }
                        }
                        else -> null
                    }

                if (song != null) {
                    resolvedSong = song
                    break
                }
            }

            val finalSong = resolvedSong ?: return@coroutineScope null

            // Кросс-проверка реальной даты релиза (Яндекс + Deezer + каталог)
            val trackKey = CustomConfigStore.buildTrackKey(artist, title)
            val catalogRelease = if (trackKey.isNotBlank()) knownReleaseDates[trackKey] else null
            val years = mutableListOf<Int>()
            val datesMs = mutableListOf<Long>()

            fun collectRelease(
                year: Int?,
                dateMs: Long?,
            ) {
                if (year != null && year in 1900..2100) years.add(year)
                if (dateMs != null && dateMs > 0L) datesMs.add(dateMs)
            }

            collectRelease(catalogRelease?.first, catalogRelease?.second)
            collectRelease(initialYandexRelease?.first, initialYandexRelease?.second)
            val ymFinal = resolvedYandexTrack
            collectRelease(ymFinal?.releaseYear, ymFinal?.releaseDateMs)
            collectRelease(deezerTrack?.releaseYear, deezerTrack?.releaseDateMs)

            if (needFreshnessCheck) {
                val needYandexCrossLookup =
                    yandex != null &&
                        initialYandexRelease == null &&
                        ymFinal == null &&
                        (years.isEmpty() || (strictEra == WaveEra.FRESH && datesMs.isEmpty()))
                val needDeezerDateLookup =
                    deezer != null &&
                        deezerTrack != null &&
                        datesMs.isEmpty()

                if (needYandexCrossLookup || needDeezerDateLookup) {
                    val ymLookupTask =
                        if (needYandexCrossLookup) {
                            async(Dispatchers.IO) {
                                try {
                                    withTimeoutOrNull(2_200L) { yandex!!.lookupTrackReleaseInfo(artist, title) }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        } else {
                            null
                        }
                    val dzDateTask =
                        if (needDeezerDateLookup) {
                            async(Dispatchers.IO) {
                                try {
                                    withTimeoutOrNull(1_800L) { deezer!!.fetchTrackReleaseDateMs(deezerTrack!!.externalId) }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        } else {
                            null
                        }

                    ymLookupTask?.await()?.let { (y, d) -> collectRelease(y, d) }
                    dzDateTask?.await()?.let { d -> collectRelease(null, d) }
                }
            }

            val eraCheck =
                if (years.isNotEmpty() || datesMs.isNotEmpty()) {
                    WaveQualityValidator.evaluateEra(
                        earliestDateMs = datesMs.minOrNull(),
                        earliestYear = years.minOrNull(),
                        era = strictEra,
                        maxAgeDays = maxAgeDays,
                    )
                } else {
                    EraCheckResult(verifiedMatch = false, knownMismatch = false)
                }

            val bestCover = hdCover ?: finalSong.thumbnail?.takeUnless { it == CustomMascotAssets.fallbackCoverUri }
            TrackBindingCache.put(finalSong.id, artist, title) { prev ->
                prev.copy(
                    deezerId = deezerTrack?.externalId?.removePrefix("dz_") ?: prev.deezerId,
                    yandexId = if (finalSong.id.startsWith("ym_")) finalSong.id.removePrefix("ym_") else prev.yandexId,
                    vkAudioKey = if (finalSong.id.startsWith("vk_")) finalSong.id.removePrefix("vk_") else prev.vkAudioKey,
                    youtubeId = if (!finalSong.id.startsWith("ym_") && !finalSong.id.startsWith("vk_") && !finalSong.id.startsWith("dz_")) finalSong.id else prev.youtubeId,
                    hdCoverUrl = bestCover ?: prev.hdCoverUrl,
                    durationSec = targetDur ?: finalSong.duration?.toLong() ?: prev.durationSec,
                    isExplicit = (deezerTrack?.isExplicit == true) || finalSong.isExplicit || prev.isExplicit,
                )
            }
            val decoratedSong = if (!bestCover.isNullOrBlank()) finalSong.copy(thumbnail = bestCover) else finalSong

            ResolvedWaveCandidate(
                song = decoratedSong,
                isRu = isRu,
                isFreshSlot = item.isFreshSlot,
                verifiedFresh = eraCheck.verifiedMatch,
                knownStale = eraCheck.knownMismatch,
            )
        }

    private suspend fun searchYouTubeStrict(
        suggestion: AiTrackSuggestion,
        targetDurationSec: Long? = null,
    ): SongItem? =
        try {
            val q = "${suggestion.artist} ${suggestion.title}".trim()
            val page =
                GlobalYouTubeRepository.instance.searchFiltered(
                    query = q,
                    filter = SearchFilter.SONG,
                    allowOfflineFallback = false,
                )
            pickBestSongStrict(page.items.filterIsInstance<SongItem>(), suggestion, targetDurationSec)
        } catch (e: CancellationException) {
            throw e
        } catch (err: Exception) {
            Log.d(TAG, "YTM search failed for ${suggestion.artist} - ${suggestion.title}: ${err.message}")
            null
        }

    /** Строгий отбор без `firstOrNull()` — если трек не совпал, отбрасываем его. */
    private fun pickBestSongStrict(
        candidates: List<SongItem>,
        suggestion: AiTrackSuggestion,
        targetDurationSec: Long? = null,
    ): SongItem? {
        val playable = candidates.filter { !it.isUnavailable && it.id.isNotBlank() }
        if (playable.isEmpty()) return null
        val targetLower = "${suggestion.artist} ${suggestion.title}".lowercase()
        val allowInstrumental = configStore.current.waveLanguage == WaveLanguage.INSTRUMENTAL

        return playable
            .mapNotNull { song ->
                val art = song.artists.joinToString(", ") { it.name }
                val candLower = "$art ${song.title}".lowercase()
                val durationSec = song.duration?.toLong()
                if (WaveQualityValidator.isSkitOrNonTrack(song.title, durationSec)) {
                    return@mapNotNull null
                }
                if (WaveQualityValidator.hasUnwantedVersionTag(candLower, targetLower, allowInstrumental = allowInstrumental)) {
                    return@mapNotNull null
                }
                if (targetDurationSec != null && durationSec != null &&
                    !TrackMatcher.isDurationAcceptable(targetDurationSec, durationSec, toleranceSec = 8L)
                ) {
                    return@mapNotNull null
                }

                val score =
                    TrackMatcher.matchScore(
                        targetArtist = suggestion.artist,
                        targetTitle = suggestion.title,
                        targetDurationSec = targetDurationSec,
                        candidateArtist = art,
                        candidateTitle = song.title,
                        candidateDurationSec = durationSec,
                    )
                if (score >= 54) song to score else null
            }.maxByOrNull { it.second }
            ?.first
    }

    companion object {
        private const val TAG = "AiWaveEngine"
        const val DEFAULT_WAVE_BATCH_SIZE = 18
        private const val MIN_WAVE_BATCH_SIZE = 12
        private const val MAX_WAVE_BATCH_SIZE = 22
        private const val RESOLVE_CONCURRENCY = 8
        private const val EARLY_BATCH_TRIGGER_MIN = 4
        private const val EARLY_BATCH_CANDIDATES = 8
        private const val EARLY_STARTER_COUNT = 4
        private const val FRESH_MAX_AGE_DAYS = 366 // до 1 года (фильтр «Свежее»)
        private const val ANY_FRESH_QUOTA_MAX_AGE_DAYS = 731 // до 2 лет (квота 25/25 в «Любой»)
        private const val MODERN_MAX_AGE_DAYS = 1_826 // до 5 лет (фильтр «Современное»)
        private const val DAY_MS = 24L * 3600L * 1_000L
        private const val SESSION_SKIP_COOLDOWN_MS = 210 * 60 * 1_000L // 3.5 часа
        private const val DISLIKE_SKIP_DEDUP_WINDOW_MS = 15_000L
        private const val AUTO_PIVOT_SKIP_THRESHOLD = 5
        private const val AUTO_PIVOT_COOLDOWN_MS = 75_000L

        @Volatile
        var sharedInstance: AiWaveEngine? = null
            private set

        private val PLAYLIST_KEYWORD_REGEX =
            Regex(
                "(?<![\\p{L}\\p{N}])(плейлист|подборк|микс|радио|вайб|атмосфер|настроен|тренировк|ночной|ночная|ночное|playlist|vibe)",
                RegexOption.IGNORE_CASE,
            )

        private val PLAYLIST_PHRASES =
            listOf(
                "в машину",
                "для машины",
                "в дорогу",
                "под ночь",
                "на тренировку",
                "для тренировок",
                "для бега",
                "под дождь",
                "для работы",
                "для учебы",
                "для учёбы",
                "для сна",
                "похожие на",
                "в стиле",
                "моя волна",
            )

        fun isPlaylistLikeQuery(rawQuery: String): Boolean {
            val q = rawQuery.trim().lowercase()
            if (q.isBlank()) return false
            if (PLAYLIST_PHRASES.any { q.contains(it) }) return true
            return PLAYLIST_KEYWORD_REGEX.containsMatchIn(q)
        }
    }
}
