/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * Interactive Search Screen - Complete stuff/app implementation with navigation and actions
 */

package com.metrolist.android.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.LocalPlayerExpanded
import com.metrolist.android.LocalPlaylistAdder
import com.metrolist.android.custom.AiWaveEngine
import com.metrolist.android.custom.SearchAiPlaylistCard
import com.metrolist.android.extensions.findActivity
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.ui.component.AdaptiveModalBottomSheet
import com.metrolist.android.ui.component.Material3MenuGroup
import com.metrolist.android.ui.component.Material3MenuItemData
import com.metrolist.android.ui.component.SwipeGestureHandler
import com.metrolist.android.ui.menu.AlbumMenu
import com.metrolist.android.ui.menu.ArtistMenu
import com.metrolist.android.ui.menu.PodcastMenu
import com.metrolist.android.ui.menu.SongMenu
import com.metrolist.android.ui.menu.rememberSpeedDialToggle
import com.metrolist.android.ui.utils.playSong
import com.metrolist.android.utils.startActivitySafely
import com.metrolist.android.viewmodels.SearchViewModel
import com.metrolist.innertubex.utils.YouTubeUrlParser
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.album_link
import com.metrolist.shared.generated.resources.artist_link
import com.metrolist.shared.generated.resources.error_unknown
import com.metrolist.shared.generated.resources.pin_to_speed_dial
import com.metrolist.shared.generated.resources.play_playlist
import com.metrolist.shared.generated.resources.playlist_link
import com.metrolist.shared.generated.resources.recognize_music
import com.metrolist.shared.generated.resources.remove_from_speed_dial
import com.metrolist.shared.generated.resources.search_history_removal_failed
import com.metrolist.shared.generated.resources.share
import com.metrolist.shared.generated.resources.share_podcast
import com.metrolist.shared.generated.resources.share_song
import com.metrolist.shared.generated.resources.shuffle_playlist
import com.metrolist.shared.generated.resources.unable_to_load_podcast
import com.metrolist.shared.generated.resources.voice_search_prompt
import com.metrolist.shared.generated.resources.voice_search_unavailable
import com.metrolist.shared.generated.resources.youtube_music
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.EpisodeItem
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.PodcastItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.model.toSongItem
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.state.SongLikeState
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.CollectionPreviews
import com.metrolist.shared.ui.components.PopupContent
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.menu.loadMediaItemSongs
import com.metrolist.shared.ui.menu.rememberSongWithAlbum
import com.metrolist.shared.ui.navigation.Navigator
import com.metrolist.shared.ui.navigation.PredictiveNavigationContent
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.screens.SearchBar as SharedSearchBar
import com.metrolist.shared.ui.screens.SearchScreen
import com.metrolist.shared.ui.screens.searchScreenText
import com.metrolist.shared.utils.ShareUrls
import com.metrolist.shared.utils.parseYouTubeUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    navigator: Navigator,
    floatingActionsBottomInset: State<Dp>,
    initialQuery: String? = null,
    onInitialQueryConsumed: () -> Unit = {},
    onSearchResultsVisible: (Boolean) -> Unit = {},
    searchViewModel: SearchViewModel = koinViewModel(),
) {
    val voiceSearchPromptText = stringResource(Res.string.voice_search_prompt)
    val voiceSearchUnavailableText = stringResource(Res.string.voice_search_unavailable)
    val shareSongText = stringResource(Res.string.share_song)
    val albumLinkText = stringResource(Res.string.album_link)
    val artistLinkText = stringResource(Res.string.artist_link)
    val playlistLinkText = stringResource(Res.string.playlist_link)

    val aiWaveEngine: AiWaveEngine = koinInject()
    var dismissedAiQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var manualAiQuery by rememberSaveable { mutableStateOf<String?>(null) }

    val searchUiState by searchViewModel.shared.uiState.collectAsState()
    val query = searchUiState.query
    val isQuerySubmitted = searchUiState.isQuerySubmitted
    var isResultsPage by rememberSaveable { mutableStateOf(isQuerySubmitted) }
    // Editing a submitted query clears isQuerySubmitted; only explicit Back leaves the results page.
    LaunchedEffect(isQuerySubmitted) { if (isQuerySubmitted) isResultsPage = true }
    val selectedFilterState = searchUiState.selectedFilter

    LaunchedEffect(isResultsPage) {
        onSearchResultsVisible(isResultsPage)
    }

    val playerConnection = LocalPlayerConnection.current
    val currentSong by playerConnection?.currentSong?.collectAsState() ?: remember { mutableStateOf(null) }
    val isPlaying by playerConnection?.isPlaying?.collectAsState() ?: remember { mutableStateOf(false) }
    val itemContainer: @Composable (YTItem, @Composable () -> Unit) -> Unit = { item, content ->
        if (item is SongItem) {
            SwipeGestureHandler(
                onSwipeLeft = { playerConnection?.addToQueue(item) },
                onSwipeRight = { playerConnection?.addToQueue(item, playNext = true) },
                enabled = playerConnection != null && Settings.shared.swipeToSong,
                content = content,
            )
        } else {
            content()
        }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val historyRemovalFailed = stringResource(Res.string.search_history_removal_failed)
    LaunchedEffect(searchUiState.historyMutationFailures) {
        if (searchUiState.historyMutationFailures > 0) Toast.makeText(context, historyRemovalFailed, Toast.LENGTH_LONG).show()
    }

    val addToPlaylist = LocalPlaylistAdder.current
    var showSongMenu by remember { mutableStateOf<SongItem?>(null) }
    var showAlbumMenu by remember { mutableStateOf<AlbumItem?>(null) }
    var showArtistMenu by remember { mutableStateOf<ArtistItem?>(null) }
    var showPlaylistMenu by remember { mutableStateOf<PlaylistItem?>(null) }
    var showPodcastMenu by remember { mutableStateOf<PodcastItem?>(null) }

    fun withPodcastSongs(
        podcast: PodcastItem,
        action: (List<SongItem>) -> Unit,
    ) {
        scope.launch {
            try {
                val songs = loadMediaItemSongs(podcast)
                if (songs.isEmpty()) {
                    Toast.makeText(context, getString(Res.string.unable_to_load_podcast), Toast.LENGTH_SHORT).show()
                } else {
                    action(songs)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, getString(Res.string.unable_to_load_podcast), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun launchSafeAction(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, getString(Res.string.error_unknown), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val miniPlayerInset = LocalMiniPlayerBottomInset.current
    val isTv = LocalIsTv.current
    val density = LocalDensity.current
    val fullWindowWidth =
        with(density) {
            LocalWindowInfo.current.containerSize.width
                .toDp()
        }
    val safeStartPadding =
        WindowInsets.safeDrawing
            .asPaddingValues()
            .calculateStartPadding(LocalLayoutDirection.current)
    val imeBottomInset = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    val isImeVisible = imeBottomInset > 0.dp
    val bottomOverlayInset = maxOf(imeBottomInset, miniPlayerInset)
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val voiceSearchEnabled = Settings.shared.voiceSearchEnabled
    val isPlayerExpanded = LocalPlayerExpanded.current
    var showFloatingAction by remember { mutableStateOf(true) }

    val dismissKeyboardAndFocus = {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    DisposableEffect(searchViewModel, context) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                searchViewModel.hasRequestedInitialFocus = false
            }
            dismissKeyboardAndFocus()
            onSearchResultsVisible(false)
        }
    }

    val fabNestedScrollConnection =
        remember {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source == NestedScrollSource.UserInput) {
                        when {
                            available.y < -1f -> showFloatingAction = false
                            available.y > 1f -> showFloatingAction = true
                        }
                    }
                    return Offset.Zero
                }
            }
        }

    val returnToMainSearch = {
        dismissKeyboardAndFocus()
        isResultsPage = false
        dismissedAiQuery = null
        manualAiQuery = null
        searchViewModel.hasRequestedInitialFocus = false
        selectedFilterState?.let { searchViewModel.shared.clearFilter() }
        searchViewModel.shared.resetSearch()
    }

    LaunchedEffect(Unit) {
        searchViewModel.shared.refreshSearchHistory()
    }

    val routeYouTubeUrl: (String) -> Boolean = { text ->
        dismissKeyboardAndFocus()
        when (val parsed = parseYouTubeUrl(text)) {
            null -> {
                false
            }

            is YouTubeUrlParser.ParsedUrl.Video -> {
                scope.launch {
                    val info =
                        try {
                            withContext(Dispatchers.IO) {
                                GlobalYouTubeRepository.instance.getSongPlayerInformation(parsed.id)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                    val song =
                        SongItem(
                            id = parsed.id,
                            title = info?.title ?: parsed.id,
                            thumbnail = info?.thumbnail,
                            artists = listOf(ArtistTiny(id = null, name = info?.artist ?: getString(Res.string.youtube_music))),
                            album = null,
                            duration = info?.durationSeconds,
                        )
                    playerConnection?.playSong(song, "")
                }
                searchViewModel.shared.resetSearch()
                true
            }

            is YouTubeUrlParser.ParsedUrl.Playlist -> {
                searchViewModel.shared.resetSearch()
                navigator.navigate(Screen.Playlist(parsed.id))
                true
            }

            is YouTubeUrlParser.ParsedUrl.Album -> {
                searchViewModel.shared.resetSearch()
                navigator.navigate(Screen.Album(parsed.id))
                true
            }

            is YouTubeUrlParser.ParsedUrl.Artist -> {
                searchViewModel.shared.resetSearch()
                navigator.navigate(Screen.Artist(parsed.id))
                true
            }
        }
    }

    val submitSearch: (String) -> Unit = { searchText ->
        val normalized = searchText.trim()
        if (normalized.isNotEmpty()) {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
            if (!routeYouTubeUrl(normalized)) {
                dismissedAiQuery = null
                if (manualAiQuery != normalized) {
                    manualAiQuery = null
                }
                isResultsPage = true
                searchViewModel.shared.onQueryChange(normalized)
                searchViewModel.shared.searchQuery(normalized)
            }
        }
    }

    val voiceSearchLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data
                    ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    ?.firstOrNull()
                    ?.let(submitSearch)
            }
        }

    val launchVoiceSearch = {
        val intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, voiceSearchPromptText)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
        if (intent.resolveActivity(context.packageManager) != null) {
            voiceSearchLauncher.launch(intent)
        } else {
            Toast.makeText(context, voiceSearchUnavailableText, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(initialQuery) {
        val queryFromIntent = initialQuery?.trim().orEmpty()
        if (queryFromIntent.isNotEmpty() && queryFromIntent != query) {
            submitSearch(queryFromIntent)
        }
        // Clearing the request lets the same link search again after the query changes.
        if (initialQuery != null) onInitialQueryConsumed()
    }

    LaunchedEffect(isQuerySubmitted, initialQuery, isTv, isPlayerExpanded) {
        if (isTv || isPlayerExpanded) {
            keyboardController?.hide()
        } else if (!isQuerySubmitted && initialQuery.isNullOrBlank()) {
            if (!searchViewModel.hasRequestedInitialFocus && query.isEmpty()) {
                searchViewModel.hasRequestedInitialFocus = true
                focusRequester.requestFocus()
            }
        }
    }

    LaunchedEffect(isQuerySubmitted) {
        if (isQuerySubmitted) {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = WindowInsets(0),
    ) { paddingValues ->
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .nestedScroll(fabNestedScrollConnection),
            contentAlignment = Alignment.TopCenter,
        ) {
            val searchBarEndPadding =
                if (isResultsPage) {
                    safeStartPadding
                } else {
                    (fullWindowWidth - maxWidth).coerceAtLeast(0.dp)
                }
            val screenText = searchScreenText()
            val microphoneAction: () -> Unit =
                if (voiceSearchEnabled) {
                    launchVoiceSearch
                } else {
                    { navigator.navigate(Screen.Recognition) }
                }

            PredictiveNavigationContent(
                targetState = isResultsPage,
                previousState = false,
                backEnabled = isResultsPage,
                onBack = returnToMainSearch,
                modifier = Modifier.fillMaxSize(),
            ) { submitted ->
                val effectiveUiState =
                    if (submitted || !isResultsPage) {
                        searchUiState
                    } else {
                        searchUiState.copy(
                            query = "",
                            isQuerySubmitted = false,
                            hasSearched = false,
                            searchSuggestions = null,
                        )
                    }
                val trimmedQuery = effectiveUiState.query.trim()
                val isPlaylistLike = AiWaveEngine.isPlaylistLikeQuery(trimmedQuery)
                val isAiActiveForQuery =
                    (isPlaylistLike || manualAiQuery == trimmedQuery) && dismissedAiQuery != trimmedQuery
                val showAiPlaylistPanel =
                    submitted && isResultsPage && trimmedQuery.isNotBlank() && isAiActiveForQuery
                val showAiQuickTrigger =
                    !showAiPlaylistPanel && !isResultsPage && isPlaylistLike && trimmedQuery.isNotBlank() && dismissedAiQuery != trimmedQuery
                val showAiManualButton =
                    !showAiPlaylistPanel && submitted && isResultsPage && trimmedQuery.isNotBlank()

                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .widthIn(max = 1400.dp)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .then(
                                if (isResultsPage) {
                                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                } else {
                                    Modifier
                                },
                            ),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(end = searchBarEndPadding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(modifier = Modifier.widthIn(max = 1400.dp).fillMaxWidth()) {
                            SharedSearchBar(
                                query = effectiveUiState.query,
                                onQueryChange = { newText ->
                                    val nextTrimmed = newText.trim()
                                    if (dismissedAiQuery != null && dismissedAiQuery != nextTrimmed) {
                                        dismissedAiQuery = null
                                    }
                                    if (manualAiQuery != null && manualAiQuery != nextTrimmed) {
                                        manualAiQuery = null
                                    }
                                    searchViewModel.shared.onQueryChange(newText)
                                },
                                onSearch = submitSearch,
                                onClear = {
                                    dismissedAiQuery = null
                                    manualAiQuery = null
                                    searchViewModel.shared.onQueryChange("")
                                },
                                onBack = returnToMainSearch,
                                onMicrophoneClick = microphoneAction,
                                microphoneContentDescription = screenText.microphoneContentDescription,
                                isQuerySubmitted = effectiveUiState.isQuerySubmitted,
                                focusRequester = focusRequester,
                                placeholder = screenText.searchPlaceholder,
                                backLabel = screenText.back,
                                clearLabel = screenText.clear,
                            )
                        }
                    }

                    if (showAiQuickTrigger) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = MetrolistIcons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "ИИ-плейлист по запросу",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "«$trimmedQuery»",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Button(
                                    onClick = {
                                        dismissedAiQuery = null
                                        manualAiQuery = trimmedQuery
                                        submitSearch(trimmedQuery)
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text("Собрать")
                                }
                            }
                        }
                    }

                    if (showAiManualButton) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Surface(
                                onClick = {
                                    dismissKeyboardAndFocus()
                                    dismissedAiQuery = null
                                    manualAiQuery = trimmedQuery
                                },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = MetrolistIcons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "ИИ-подборка",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    if (showAiPlaylistPanel) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.End,
                        ) {
                            TextButton(
                                onClick = {
                                    dismissedAiQuery = trimmedQuery
                                    manualAiQuery = null
                                },
                                modifier = Modifier.padding(end = 16.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            ) {
                                Text("Скрыть подборку")
                            }
                            SearchAiPlaylistCard(
                                query = trimmedQuery,
                                aiWaveEngine = aiWaveEngine,
                                onPlaySongs = { songs, startIndex, title ->
                                    dismissKeyboardAndFocus()
                                    playerConnection?.playQueue(
                                        songs = songs,
                                        startIndex = startIndex,
                                        queueTitle = title,
                                        finite = true,
                                        forceStartPlaying = true,
                                    )
                                },
                                onEnqueueSongs = { songs ->
                                    playerConnection?.addToQueue(songs)
                                    Toast.makeText(context, "Добавлено в очередь (${songs.size})", Toast.LENGTH_SHORT).show()
                                },
                                onSaveToLibrary = { _, songs ->
                                    addToPlaylist(songs)
                                },
                            )
                        }
                    }

                    SearchScreen(
                        uiState = effectiveUiState,
                        text = screenText,
                        onQueryChange = searchViewModel.shared::onQueryChange,
                        onSearch = submitSearch,
                        onBack = returnToMainSearch,
                        onVideoItemClick = { item ->
                            dismissKeyboardAndFocus()
                            if (item is SongItem) {
                                searchViewModel.shared.addPlayedSearchSong(item)
                                playSong(item, playerConnection, scope, startVideo = true)
                            }
                        },
                        onItemClick = { item ->
                            dismissKeyboardAndFocus()
                            when (item) {
                                is SongItem -> {
                                    searchViewModel.shared.addPlayedSearchSong(item)
                                    playSong(item, playerConnection, scope)
                                }

                                is AlbumItem -> {
                                    navigator.navigate(Screen.Album(item.id))
                                }

                                is ArtistItem -> {
                                    CollectionPreviews.record(item)
                                    navigator.navigate(Screen.Artist(item.id))
                                }

                                is PlaylistItem -> {
                                    navigator.navigate(Screen.Playlist(item.id, thumbnailHint = item.thumbnail))
                                }

                                is PodcastItem -> {
                                    navigator.navigate(Screen.Podcast(item.id))
                                }

                                is EpisodeItem -> {
                                    playSong(item.toSongItem(), playerConnection, scope)
                                }

                                else -> {}
                            }
                        },
                        onAlbumPlay = { album ->
                            dismissKeyboardAndFocus()
                            playerConnection?.playAlbum(album.id, album.title)
                        },
                        onItemLongClick = { item ->
                            when (item) {
                                is SongItem -> showSongMenu = item
                                is AlbumItem -> showAlbumMenu = item
                                is ArtistItem -> showArtistMenu = item
                                is PlaylistItem -> showPlaylistMenu = item
                                is PodcastItem -> showPodcastMenu = item
                                else -> Unit
                            }
                        },
                        onSongSave = { addToPlaylist(listOf(it)) },
                        onHistoryItemClick = submitSearch,
                        onHistoryItemInsert = { historyItem ->
                            searchViewModel.shared.onQueryChange(historyItem)
                            focusRequester.requestFocus()
                            keyboardController?.show()
                        },
                        onRemoveHistoryItem = searchViewModel.shared::removeSearchHistoryItem,
                        onClearHistory = searchViewModel.shared::clearSearchHistory,
                        onRemoveRecentItem = searchViewModel.shared::removeRecentPlayedSearchSong,
                        onClearRecentItems = searchViewModel.shared::clearRecentPlayedSearchSongs,
                        onFilterSelected = { filter ->
                            if (filter == null) searchViewModel.shared.clearFilter() else searchViewModel.shared.searchFiltered(filter)
                        },
                        onLoadMore = searchViewModel.shared::loadMoreFilteredResults,
                        onRetryLoadMore = searchViewModel.shared::retryLoadMoreFilteredResults,
                        currentSongId = currentSong?.id,
                        isPlaying = isPlaying,
                        contentPadding = PaddingValues(bottom = bottomOverlayInset + 24.dp),
                        onArtistClick = { artistId ->
                            dismissKeyboardAndFocus()
                            navigator.navigate(Screen.Artist(artistId))
                        },
                        onAlbumClick = { albumId ->
                            dismissKeyboardAndFocus()
                            navigator.navigate(Screen.Album(albumId))
                        },
                        onShuffleClick = { item ->
                            dismissKeyboardAndFocus()
                            if (item is ArtistItem) {
                                launchSafeAction {
                                    val songs =
                                        withContext(Dispatchers.IO) {
                                            GlobalYouTubeRepository.instance.getArtistSongs(item.id)
                                        }
                                    if (songs.isNotEmpty()) {
                                        playerConnection?.shuffleQueue(songs, item.title, songsOnly = true)
                                    }
                                }
                            }
                        },
                        onMixClick = { item ->
                            dismissKeyboardAndFocus()
                            if (item is ArtistItem) {
                                launchSafeAction {
                                    val songs =
                                        withContext(Dispatchers.IO) {
                                            GlobalYouTubeRepository.instance.startArtistRadio(item.id)
                                        }
                                    if (songs.isNotEmpty()) {
                                        playerConnection?.playQueue(songs, 0, "${item.title} Radio")
                                    }
                                }
                            }
                        },
                        itemContainer = itemContainer,
                        onMicrophoneClick = microphoneAction,
                        focusRequester = focusRequester,
                        showSearchBar = false,
                        searchBarEndPadding = searchBarEndPadding,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }

            AnimatedVisibility(
                visible = !isQuerySubmitted && (isTv || showFloatingAction) && !isImeVisible,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = maxOf(imeBottomInset, floatingActionsBottomInset.value) + 16.dp),
            ) {
                FloatingActionButton(
                    onClick = { navigator.navigate(Screen.Recognition) },
                    shape = RoundedCornerShape(12.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(
                        imageVector = MetrolistIcons.Outlined.AudioCapture,
                        contentDescription = stringResource(Res.string.recognize_music),
                    )
                }
            }
        }
    }

    PopupContent(showSongMenu) { selectedSong ->
        val song = rememberSongWithAlbum(selectedSong)
        SongMenu(
            song = song,
            isLiked = SongLikeState.isLiked(song.id),
            onDismiss = { showSongMenu = null },
            onStartRadio = { playerConnection?.startRadio(song) },
            onPlayNext = { playerConnection?.addToQueue(song, playNext = true) },
            onAddToQueue = { playerConnection?.addToQueue(song) },
            onLike = { SongLikeState.toggleLike(song) },
            onShare = {
                val shareText =
                    if (song.id.startsWith("ym_") || song.id.startsWith("vk_") || song.id.startsWith("dz_")) {
                        val artist = song.artists.joinToString(", ") { it.name }.trim()
                        if (artist.isNotBlank()) "$artist — ${song.title}" else song.title
                    } else {
                        ShareUrls.song(song.id)
                    }
                val shareIntent =
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                val chooser = Intent.createChooser(shareIntent, shareSongText)
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivitySafely(chooser)
            },
            onGoToAlbum = song.album?.id?.let { albumId -> { navigator.navigate(Screen.Album(albumId)) } },
            onGoToArtist = { navigator.navigate(Screen.Artist(it)) },
        )
    }

    PopupContent(showAlbumMenu) { album ->
        AlbumMenu(
            album = album,
            onDismiss = { showAlbumMenu = null },
            onPlay = {
                showAlbumMenu = null
                playerConnection?.playAlbum(album.id, album.title)
            },
            onAddToQueue = {
                showAlbumMenu = null
                launchSafeAction {
                    val songs =
                        withContext(Dispatchers.IO) {
                            GlobalYouTubeRepository.instance
                                .getAlbum(album.id)
                                ?.songs
                                .orEmpty()
                        }
                    if (songs.isNotEmpty()) playerConnection?.addToQueue(songs)
                }
            },
            onShare = {
                showAlbumMenu = null
                context.copyTextToClipboard(albumLinkText, ShareUrls.album(album.id))
            },
        )
    }

    showArtistMenu?.let { artist ->
        ArtistContextMenu(
            artist = artist,
            onDismiss = { showArtistMenu = null },
            onShuffleArtist = {
                showArtistMenu = null
                launchSafeAction {
                    val songs =
                        withContext(Dispatchers.IO) {
                            GlobalYouTubeRepository.instance.getArtistSongs(artist.id)
                        }
                    if (songs.isNotEmpty()) {
                        playerConnection?.shuffleQueue(songs, artist.title, songsOnly = true)
                    }
                }
            },
            onShare = {
                showArtistMenu = null
                context.copyTextToClipboard(artistLinkText, ShareUrls.artist(artist.id))
            },
        )
    }

    showPodcastMenu?.let { podcast ->
        val sharePodcastText = stringResource(Res.string.share_podcast)
        PodcastMenu(
            podcast = podcast,
            onDismiss = { showPodcastMenu = null },
            onPlay = { withPodcastSongs(podcast) { playerConnection?.playQueue(it, queueTitle = podcast.title, finite = true) } },
            onShuffle = { withPodcastSongs(podcast) { playerConnection?.shuffleQueue(it, podcast.title, finite = true) } },
            onPlayNext = { withPodcastSongs(podcast) { playerConnection?.addToQueue(it, playNext = true) } },
            onAddToQueue = { withPodcastSongs(podcast) { playerConnection?.addToQueue(it) } },
            onShare = {
                context.startActivitySafely(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, ShareUrls.podcast(podcast.id))
                        },
                        sharePodcastText,
                    ),
                )
            },
        )
    }

    showPlaylistMenu?.let { playlist ->
        PlaylistContextMenu(
            playlist = playlist,
            onDismiss = { showPlaylistMenu = null },
            onPlayPlaylist = {
                showPlaylistMenu = null
                playerConnection?.playPlaylist(playlist.id, playlist.title)
            },
            onShufflePlaylist = {
                showPlaylistMenu = null
                playerConnection?.playPlaylist(playlist.id, playlist.title, shuffle = true)
            },
            onShare = {
                showPlaylistMenu = null
                context.copyTextToClipboard(
                    playlistLinkText,
                    ShareUrls.playlist(playlist.id),
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArtistContextMenu(
    artist: ArtistItem,
    onDismiss: () -> Unit,
    onShuffleArtist: () -> Unit,
    onShare: () -> Unit,
) {
    ArtistMenu(
        artist = artist,
        onDismiss = onDismiss,
        onShuffle = onShuffleArtist,
        onShare = onShare,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistContextMenu(
    playlist: PlaylistItem,
    onDismiss: () -> Unit,
    onPlayPlaylist: () -> Unit,
    onShufflePlaylist: () -> Unit,
    onShare: () -> Unit,
) {
    val speedDialToggle = rememberSpeedDialToggle(playlist)
    AdaptiveModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = playlist.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))

            Material3MenuGroup(
                items =
                    listOf(
                        Material3MenuItemData(
                            icon = { Icon(MetrolistIcons.Filled.PlayArrow, contentDescription = null) },
                            title = { Text(stringResource(Res.string.play_playlist)) },
                            onClick = onPlayPlaylist,
                        ),
                        Material3MenuItemData(
                            icon = { Icon(MetrolistIcons.Rounded.Shuffle, contentDescription = null) },
                            title = { Text(stringResource(Res.string.shuffle_playlist)) },
                            onClick = onShufflePlaylist,
                        ),
                        Material3MenuItemData(
                            icon = { Icon(MetrolistIcons.Outlined.Share, contentDescription = null) },
                            title = { Text(stringResource(Res.string.share)) },
                            onClick = onShare,
                        ),
                        Material3MenuItemData(
                            icon = {
                                Icon(
                                    if (speedDialToggle.isPinned) MetrolistIcons.Outlined.KeepOff else MetrolistIcons.Filled.PushPin,
                                    contentDescription = null,
                                )
                            },
                            title = {
                                Text(
                                    stringResource(
                                        if (speedDialToggle.isPinned) {
                                            Res.string.remove_from_speed_dial
                                        } else {
                                            Res.string.pin_to_speed_dial
                                        },
                                    ),
                                )
                            },
                            onClick = {
                                speedDialToggle.toggle()
                                onDismiss()
                            },
                        ),
                    ),
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private fun Context.copyTextToClipboard(
    label: String,
    text: String,
) {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}
