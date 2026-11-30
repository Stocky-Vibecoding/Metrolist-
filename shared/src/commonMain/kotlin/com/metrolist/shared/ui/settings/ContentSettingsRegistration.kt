/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@file:Suppress("FunctionName", "ktlint:standard:no-wildcard-imports")

package com.metrolist.shared.ui.settings

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import com.metrolist.shared.generated.resources.*
import com.metrolist.shared.settings.AiSlopBlocklist
import com.metrolist.shared.settings.BlockedContent
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
internal fun SettingsUiRegistryBuilder.registerContentSettings(host: SharedSettingsHost) {
    val settings = Settings.shared
    val scope = rememberCoroutineScope()
    val blocklistDescription = stringResource(Res.string.block_ai_slop_artists_desc)
    val blocklistLink =
        buildAnnotatedString {
            append(blocklistDescription)
            val sourceName = AiSlopBlocklist.CONTRIBUTION_URL.substringAfterLast('/')
            val sourceIndex = blocklistDescription.indexOf(sourceName)
            val start = if (sourceIndex >= 0) sourceIndex else length.also { append(" ") } + 1
            if (sourceIndex < 0) append(AiSlopBlocklist.CONTRIBUTION_URL)
            addLink(
                LinkAnnotation.Url(
                    AiSlopBlocklist.CONTRIBUTION_URL,
                    TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)),
                ),
                start,
                if (sourceIndex >= 0) start + sourceName.length else length,
            )
        }
    page(
        id = SettingsPageId.CONTENT,
        title = stringResource(Res.string.settings_content_title),
        subtitle = stringResource(Res.string.settings_content_description),
        icon = MetrolistIcons.Outlined.Language,
        tone = SettingsTone.ROSE,
    ) {
        host.onSwitchYouTubeChannel?.let { switchChannel ->
            group("youtubeAccount", stringResource(Res.string.account)) {
                action(
                    id = "switchYouTubeChannel",
                    title = stringResource(Res.string.switch_youtube_channel),
                    description = settings.accountChannelHandle.ifBlank { settings.accountName },
                    onClick = switchChannel,
                )
            }
        }
        val appLanguageChoices = host.hostChoices[SettingsHostChoice.APP_LANGUAGE].orEmpty()
        if (appLanguageChoices.isNotEmpty()) {
            group("localization", stringResource(Res.string.settings_localization)) {
                choice(
                    id = "appLanguage",
                    title = stringResource(Res.string.app_language),
                    valueLabel = appLanguageChoices.firstOrNull { it.id == settings.appLanguage }?.label ?: settings.appLanguage,
                    choices = appLanguageChoices,
                    selectedChoiceId = settings.appLanguage,
                ) { host.onHostChoiceSelected(SettingsHostChoice.APP_LANGUAGE, it) }
            }
        }
        val artistIconSourceChoices = host.hostChoices[SettingsHostChoice.ARTIST_ICON_SOURCE].orEmpty()
        val artistBannerSourceChoices = host.hostChoices[SettingsHostChoice.ARTIST_BANNER_SOURCE].orEmpty()
        if (artistIconSourceChoices.isNotEmpty() || artistBannerSourceChoices.isNotEmpty()) {
            group("artistSources", stringResource(Res.string.settings_artist_sources)) {
                if (artistIconSourceChoices.isNotEmpty()) {
                    choice(
                        id = "artistIconSource",
                        title = stringResource(Res.string.settings_artist_icon_source),
                        valueLabel = artistIconSourceChoices.firstOrNull { it.id == settings.artistIconSource }?.label,
                        choices = artistIconSourceChoices,
                        selectedChoiceId = settings.artistIconSource,
                        description = stringResource(Res.string.settings_artist_icon_summary),
                    ) { host.onHostChoiceSelected(SettingsHostChoice.ARTIST_ICON_SOURCE, it) }
                }
                if (artistBannerSourceChoices.isNotEmpty()) {
                    choice(
                        id = "artistBannerSource",
                        title = stringResource(Res.string.settings_artist_banner_source),
                        valueLabel = artistBannerSourceChoices.firstOrNull { it.id == settings.artistBannerSource }?.label,
                        choices = artistBannerSourceChoices,
                        selectedChoiceId = settings.artistBannerSource,
                        description = stringResource(Res.string.settings_artist_banner_summary),
                    ) { host.onHostChoiceSelected(SettingsHostChoice.ARTIST_BANNER_SOURCE, it) }
                }
            }
        }
        group(
            "autoPlaylists",
            stringResource(Res.string.appearance_auto_playlists),
            footer = stringResource(Res.string.settings_auto_playlist_summary),
        ) {
            switch(
                "showLiked",
                stringResource(Res.string.appearance_show_liked_playlist),
                checked = settings.showLikedPlaylist,
            ) {
                settings.showLikedPlaylist = it
            }
            switch(
                "showTop",
                stringResource(Res.string.appearance_show_top_playlist),
                checked = settings.showTopPlaylist,
            ) {
                settings.showTopPlaylist = it
            }
            switch(
                "showCached",
                stringResource(Res.string.appearance_show_cached_playlist),
                checked = settings.showCachedPlaylist,
            ) {
                settings.showCachedPlaylist = it
            }
        }
    }
}
