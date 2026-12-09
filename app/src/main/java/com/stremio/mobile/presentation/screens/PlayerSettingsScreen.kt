package com.stremio.mobile.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stremio.mobile.core.theme.MutedText
import com.stremio.mobile.player.LanguageCatalog
import com.stremio.mobile.player.PlayerEngine
import com.stremio.mobile.presentation.tv.LocalIsTvDevice

@Composable
fun PlayerSettingsScreen(
    settings: com.stremio.core.types.profile.Profile.Settings?,
    playerUiStyle: String,
    onSetPlayerUiStyle: (String) -> Unit,
    onUpdateSettings: (com.stremio.core.types.profile.Profile.Settings) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsHeader(title = "Player Settings", onBack = onBack)

        if (settings != null) {
            val isTv = LocalIsTvDevice.current
            val context = LocalContext.current
            val languages = remember(context) { LanguageCatalog.options(context) }
            val subtitleLanguages = remember(languages) {
                listOf<Pair<String?, String>>(null to "None") + languages.map { (code, label) -> code to label }
            }
            val audioLanguages = remember(languages) {
                listOf<Pair<String?, String>>(null to "Default / None") + languages.map { (code, label) -> code to label }
            }
            val subtitleSizes = LanguageCatalog.subtitleSizes.map { it to "$it%" }

            val seekDurations = listOf(
                5000L to "5 seconds",
                10000L to "10 seconds",
                15000L to "15 seconds",
                30000L to "30 seconds",
                60000L to "1 minute"
            )

            val frameRates = listOfNotNull(
                com.stremio.core.types.profile.Profile.FrameRateMatchingStrategy.DISABLED to "Disabled",
                com.stremio.core.types.profile.Profile.FrameRateMatchingStrategy.FRAME_RATE_ONLY to "Frame Rate Only",
                // TV: the resolution is never changed (the player treats it as Frame Rate Only).
                (com.stremio.core.types.profile.Profile.FrameRateMatchingStrategy.FRAME_RATE_AND_RESOLUTION to "Frame Rate & Resolution")
                    .takeIf { !isTv }
            )

            // Values stay 7-digit (opaque) for compatibility with other Stremio clients; the
            // current value is matched through its 8-digit #AARRGGBB form (see matchColor).
            val colors = listOf(
                "#FFFFFF" to "White",
                "#FFFF00" to "Yellow",
                "#00FFFF" to "Cyan",
                "#FF00FF" to "Magenta",
                "#00FF00" to "Green",
                "#FF0000" to "Red",
                "#000000" to "Black"
            )
            val backgroundColors = listOf("#00000000" to "None") + colors

            val nextVideoDurations = listOf(
                0L to "Disabled",
                5000L to "5 seconds",
                10000L to "10 seconds",
                15000L to "15 seconds",
                30000L to "30 seconds"
            )
            val durationLabel: (Long) -> String = { ms ->
                if (ms <= 0L) "Disabled" else "${ms / 1000} seconds"
            }

            val playerEngines = listOf(
                PlayerEngine.EXO.profileValue to "ExoPlayer",
                PlayerEngine.MPV.profileValue to "MPV",
            )

            val playerUiStyles = listOf(
                "global" to "Follow Global Theme",
                "classic" to "Classic",
                "modern" to "Modern (Liquid Glass)",
            )

            SettingsDropdownRow(
                title = "Internal Player",
                selectedValue = PlayerEngine.fromProfileValue(settings.playerType).profileValue,
                options = playerEngines,
                onSelect = { onUpdateSettings(settings.copy(playerType = it)) },
                description = "Applies to the next stream."
            )

            // TV: always the classic player style.
            if (!isTv) {
                SettingsDropdownRow(
                    title = "Player UI Style",
                    selectedValue = playerUiStyle,
                    options = playerUiStyles,
                    onSelect = onSetPlayerUiStyle,
                    description = "Choose the theme style specifically for the video player"
                )
            }

            Text(
                text = "SUBTITLES",
                color = MutedText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp)
            )

            SettingsToggleRow(
                title = "Auto-select Subtitles",
                checked = settings.subtitlesAutoSelect,
                onCheckedChange = { onUpdateSettings(settings.copy(subtitlesAutoSelect = it)) },
                description = "Automatically select subtitles during playback"
            )

            SettingsDropdownRow(
                title = "Default Subtitle Language",
                selectedValue = settings.subtitlesLanguage,
                options = subtitleLanguages,
                onSelect = { onUpdateSettings(settings.copy(subtitlesLanguage = it)) }
            )

            SettingsDropdownRow(
                title = "Subtitle Font Size",
                selectedValue = settings.subtitlesSize,
                options = subtitleSizes,
                onSelect = { onUpdateSettings(settings.copy(subtitlesSize = it)) }
            )

            SettingsDropdownRow(
                title = "Subtitle Text Color",
                selectedValue = matchColor(settings.subtitlesTextColor, colors),
                options = colors,
                onSelect = { onUpdateSettings(settings.copy(subtitlesTextColor = it)) }
            )

            SettingsDropdownRow(
                title = "Subtitle Background Color",
                selectedValue = matchColor(settings.subtitlesBackgroundColor, backgroundColors),
                options = backgroundColors,
                onSelect = { onUpdateSettings(settings.copy(subtitlesBackgroundColor = it)) }
            )

            SettingsDropdownRow(
                title = "Subtitle Outline Color",
                selectedValue = matchColor(settings.subtitlesOutlineColor, colors),
                options = colors,
                onSelect = { onUpdateSettings(settings.copy(subtitlesOutlineColor = it)) }
            )

            SettingsToggleRow(
                title = "ASS subtitles styling",
                checked = settings.assSubtitlesStyling,
                onCheckedChange = { onUpdateSettings(settings.copy(assSubtitlesStyling = it)) },
                description = "Use subtitle-provided ASS styling when available"
            )

            Text(
                text = "AUDIO",
                color = MutedText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp)
            )

            SettingsDropdownRow(
                title = "Default Audio Language",
                selectedValue = settings.audioLanguage,
                options = audioLanguages,
                onSelect = { onUpdateSettings(settings.copy(audioLanguage = it)) }
            )

            SettingsToggleRow(
                title = "Audio Passthrough",
                checked = settings.audioPassthrough,
                onCheckedChange = { onUpdateSettings(settings.copy(audioPassthrough = it)) },
                description = "Passthrough raw audio stream (AC3/DTS) directly to receiver"
            )

            SettingsToggleRow(
                title = "Surround Sound Support",
                checked = settings.surroundSound,
                onCheckedChange = { onUpdateSettings(settings.copy(surroundSound = it)) },
                description = "Enable multi-channel output for 5.1/7.1 home audio systems"
            )

            Text(
                text = "PLAYBACK CONTROLS",
                color = MutedText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp)
            )

            // TV: the player always pauses in background and always uses hardware decoding.
            if (!isTv) {
                SettingsToggleRow(
                    title = "Play in Background",
                    checked = settings.playInBackground,
                    onCheckedChange = { onUpdateSettings(settings.copy(playInBackground = it)) },
                    description = "Continue playing audio when app is minimized"
                )

                SettingsToggleRow(
                    title = "Hardware Decoding",
                    checked = settings.hardwareDecoding,
                    onCheckedChange = { onUpdateSettings(settings.copy(hardwareDecoding = it)) },
                    description = "Use hardware acceleration for video decoding (ExoPlayer)"
                )
            }

            SettingsDropdownRow(
                title = "Frame Rate Matching",
                selectedValue = settings.frameRateMatchingStrategy,
                options = frameRates,
                onSelect = { onUpdateSettings(settings.copy(frameRateMatchingStrategy = it)) },
                description = "Matches refresh rate of TV with video frame rate (for TV setups)",
                fallbackLabel = { if (isTv) "Frame Rate Only" else it.name ?: "Disabled" }
            )

            SettingsDropdownRow(
                title = "Seek Duration",
                selectedValue = settings.seekTimeDuration,
                options = seekDurations,
                onSelect = { onUpdateSettings(settings.copy(seekTimeDuration = it)) },
                description = "Time to seek forward/backward on skip buttons",
                fallbackLabel = durationLabel
            )

            SettingsToggleRow(
                title = "Auto Play Next Episode",
                checked = settings.bingeWatching,
                onCheckedChange = { onUpdateSettings(settings.copy(bingeWatching = it)) }
            )

            SettingsDropdownRow(
                title = "Next Video Notification",
                selectedValue = settings.nextVideoNotificationDuration,
                options = nextVideoDurations,
                onSelect = { onUpdateSettings(settings.copy(nextVideoNotificationDuration = it)) },
                description = "Overlay duration prompting you to play next episode",
                fallbackLabel = durationLabel
            )

        }
    }
}

/** "#RRGGBB" -> "#FFRRGGBB" (opaque), uppercase: the 8-digit #AARRGGBB form the player uses. */
private fun normalizeColor(value: String?): String? = value?.trim()?.uppercase()?.let {
    if (it.length == 7 && it.startsWith("#")) "#FF" + it.substring(1) else it
}

/** The option equal to [current] once both are normalized, so e.g. "#FFFFFFFF" selects White. */
private fun matchColor(current: String, options: List<Pair<String, String>>): String {
    val normalized = normalizeColor(current)
    return options.firstOrNull { normalizeColor(it.first) == normalized }?.first ?: current
}
