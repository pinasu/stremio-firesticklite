package com.stremio.mobile.presentation.screens

import android.content.Context
import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import com.stremio.mobile.server.formatServerErrorMessage
import com.stremio.mobile.server.StreamingServerState
import androidx.activity.compose.BackHandler
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import com.stremio.mobile.presentation.tv.LocalIsTvDevice
import com.stremio.mobile.presentation.tv.TvFocusIndication
import com.stremio.mobile.presentation.tv.TvGridColumns
import com.stremio.mobile.presentation.tv.TvNavigationRail
import com.stremio.mobile.presentation.tv.TvRailWidth
import com.stremio.mobile.presentation.tv.findActivityOrNull
import com.stremio.mobile.presentation.tv.notFocusable
import com.stremio.mobile.presentation.tv.tvFocusRing
import com.stremio.mobile.presentation.tv.tvFocusTrap
import com.stremio.mobile.presentation.tv.requestFocusRetrying
import com.stremio.mobile.presentation.tv.tvDpadScroll
import com.stremio.mobile.presentation.tv.tvInitialFocus
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.stremio.mobile.presentation.components.LocalGlobalUiTheme
import com.stremio.mobile.presentation.components.GlobalUiTheme
import com.stremio.mobile.presentation.components.LocalGlassAlpha
import com.stremio.mobile.core.theme.*
import com.stremio.mobile.data.model.CatalogItem
import com.stremio.mobile.data.model.LiquidGlassTuning
import com.stremio.mobile.presentation.components.*
import com.stremio.mobile.presentation.navigation.AppView
import com.stremio.mobile.presentation.navigation.toAppView
import com.stremio.mobile.presentation.navigation.toSection
import com.stremio.mobile.presentation.state.MainSection
import com.stremio.mobile.presentation.viewmodel.MainViewModel
import com.stremio.mobile.update.UpdateInfo
import com.stremio.mobile.update.UpdateState
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun StremioMobileApp(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val streamsState by viewModel.streamsState.collectAsStateWithLifecycle()
    val isPlayerOpen by viewModel.isPlayerOpen.collectAsStateWithLifecycle()

    // ---- TV (Fire TV / Android TV) D-pad support -------------------------------------------
    val isTv = LocalIsTvDevice.current
    val appContext = LocalContext.current
    // Overlays are drawn on top of each other in this order: board < search < details <
    // addon details < streams < player. Only the top-most one traps the D-pad focus.
    val searchOpen = state.account.isAuthenticated && state.isSearchOpen
    val detailsOpen = state.selectedDetails != null
    val addonDetailsOpen = state.selectedAddonDetails != null
    val streamsOpen = streamsState.isOpen
    val streamsOnTop = streamsOpen && !isPlayerOpen
    val addonDetailsOnTop = addonDetailsOpen && !streamsOpen && !isPlayerOpen
    val detailsOnTop = detailsOpen && !addonDetailsOpen && !streamsOpen && !isPlayerOpen
    val searchOnTop = searchOpen && !detailsOpen && !addonDetailsOpen && !streamsOpen && !isPlayerOpen
    val anyOverlayOpen = isPlayerOpen || streamsOpen || detailsOpen || addonDetailsOpen || searchOpen
    val boardFocusRequester = remember { FocusRequester() }
    // Bumped when focus must go to the board content even if the rail had it (SEE ALL from search).
    var focusContentTrigger by remember { mutableStateOf(0) }
    var boardHasFocus by remember { mutableStateOf(false) }

    // Lowest-priority Back handler (registered first, so every screen/overlay handler wins):
    // on TV, Back from a secondary section returns Home, and on Home it must be pressed twice
    // to leave the app, so a stray press on the remote never closes Stremio by accident.
    var lastBackPressAt by remember { mutableLongStateOf(0L) }
    BackHandler(enabled = isTv) {
        if (state.account.isAuthenticated && state.selectedSection != MainSection.Home) {
            viewModel.selectSection(MainSection.Home)
        } else {
            val now = SystemClock.elapsedRealtime()
            if (now - lastBackPressAt < 2000L) {
                appContext.findActivityOrNull()?.finish()
            } else {
                lastBackPressAt = now
                Toast.makeText(appContext, "Press Back again to exit", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // When every overlay is closed, give the D-pad focus back to the board; focusRestorer puts
    // it back on the element that was focused before the overlay opened (e.g. the poster).
    if (isTv) {
        LaunchedEffect(anyOverlayOpen, state.account.isAuthenticated) {
            if (!anyOverlayOpen && state.account.isAuthenticated) {
                repeat(20) {
                    if (boardHasFocus) return@LaunchedEffect
                    runCatching { boardFocusRequester.requestFocus() }
                    kotlinx.coroutines.delay(50)
                }
            }
        }
    }
    val rootGlobalTheme = remember(
        state.globalUiStyle,
        state.glassEffectsMode,
        state.globalGlassAlpha,
        state.glassHapticsEnabled,
        state.hapticsIntensity,
        state.liquidGlassTuning,
        state.adaptiveGlassContrast,
    ) {
        GlobalUiTheme(
            style = state.globalUiStyle,
            glassEffectsMode = state.glassEffectsMode,
            glassAlpha = state.globalGlassAlpha,
            hapticsEnabled = state.glassHapticsEnabled,
            hapticsIntensity = state.hapticsIntensity,
            liquidGlassTuning = state.liquidGlassTuning,
            adaptiveGlassContrast = state.adaptiveGlassContrast,
        )
    }

    StremioMobileTheme(appFont = state.selectedFont) {
        CompositionLocalProvider(
            LocalGlobalUiTheme provides rootGlobalTheme,
            LocalGlassAlpha provides state.globalGlassAlpha,
            // On TV every clickable gets a strong, distance-readable focus highlight.
            LocalIndication provides (if (isTv) TvFocusIndication else LocalIndication.current),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(StremioBackgroundBrush),
            ) {
            if (state.account.isAuthenticated) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Under the (opaque) player the board stays composed, so scroll positions
                        // and the focus restore survive, but it is not drawn: no overdraw on the
                        // Fire TV Stick Lite GPU while a video plays.
                        .graphicsLayer { alpha = if (isPlayerOpen) 0f else 1f }
                        .then(
                            if (isTv) {
                                Modifier
                                    .onFocusChanged { boardHasFocus = it.hasFocus }
                                    .focusRequester(boardFocusRequester)
                                    .focusRestorer()
                                    .focusGroup()
                            } else {
                                Modifier
                            }
                        ),
                ) {
                BoardScreen(
                    state = state,
                    onRefresh = viewModel::refreshCatalogs,
                    onOpenSearch = viewModel::openSearch,
                    onSelectSection = viewModel::selectSection,
                    onOpenDetails = viewModel::openDetails,
                    onCloseDetails = viewModel::closeDetails,
                    onToggleLibrary = viewModel::toggleLibrary,
                    onOpenStreams = viewModel::openStreams,
                    onStartServer = viewModel::startServer,
                    onStopServer = viewModel::stopServer,
                    onCheckServer = viewModel::checkServerWorking,
                    onLogout = viewModel::logout,
                    onCloseDiscoverCatalog = viewModel::closeDiscoverCatalog,
                    onOpenDiscoverCatalog = viewModel::openDiscoverCatalog,
                    onShelfVisible = viewModel::onShelfVisible,
                    onSelectLibraryFilter = viewModel::selectLibraryFilter,
                    onSelectDiscoverFilter = viewModel::selectDiscoverFilter,
                    onUpdateProfileSettings = viewModel::updateProfileSettings,
                    onUpdateServerSettings = viewModel::updateStreamingServerSettings,
                    onAuthenticateTrakt = viewModel::authenticateTrakt,
                    traktAuthUrl = viewModel::traktAuthUrl,
                    onLogoutTrakt = viewModel::logoutTrakt,
                    onInstallTraktAddon = viewModel::installTraktAddon,
                    onSetAutoStartOnBoot = viewModel::setAutoStartOnBoot,
                    onSetServerInForeground = viewModel::setServerInForeground,
                    onSetMobileDataWarning = viewModel::setMobileDataWarning,
                    onSetKeepScreenOn = viewModel::setKeepScreenOn,
                    onSetSeedingEnabled = viewModel::setSeedingEnabled,
                    onSelectAddonsFilter = viewModel::selectAddonsFilter,
                    onOpenAddonDetails = viewModel::openAddonDetails,
                    onInstallAddon = viewModel::installAddon,
                    onUninstallAddon = viewModel::uninstallAddon,
                    onInstallAddonByUrl = viewModel::installAddonByUrl,
                    onSetMinSeedsThreshold = viewModel::setMinSeedsThreshold,
                    onSetMinDownloadSpeedBps = viewModel::setMinDownloadSpeedBps,
                    onSetPreferredQuality = viewModel::setPreferredQuality,
                    onSetGlobalUiStyle = viewModel::setGlobalUiStyle,
                    onSetPlayerUiStyle = viewModel::setPlayerUiStyle,
                    onSetGlassEffectsMode = viewModel::setGlassEffectsMode,
                    onSetAutoSwitchOnDeadStream = viewModel::setAutoSwitchOnDeadStream,
                    onSetGlobalGlassAlpha = viewModel::setGlobalGlassAlpha,
                    onSetAdaptiveGlassContrastEnabled = viewModel::setAdaptiveGlassContrastEnabled,
                    onSetGlassHapticsEnabled = viewModel::setGlassHapticsEnabled,
                    onSetHapticsIntensity = viewModel::setHapticsIntensity,
                    onSetLiquidGlassTuning = viewModel::setLiquidGlassTuning,
                    onResetLiquidGlassTuning = viewModel::resetLiquidGlassTuning,
                    onSetSelectedFont = viewModel::setSelectedFont,
                    onSetAnalyticsEnabled = viewModel::setAnalyticsEnabled,
                    onShowAnalyticsDisclosure = viewModel::showAnalyticsDisclosure,
                    onSetAutoUpdateEnabled = viewModel::setAutoUpdateEnabled,
                    onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                    onDownloadAndInstallUpdate = viewModel::downloadAndInstallUpdate,
                    onInstallDownloadedUpdate = viewModel::installDownloadedUpdate,
                    onIgnoreUpdate = viewModel::ignoreUpdate,
                    isTopLayer = !anyOverlayOpen,
                    focusContentTrigger = focusContentTrigger,
                    isPlayerOpen = isPlayerOpen,
                )
                }
            } else {
                AuthFlow(
                    isLoading = state.account.isLoading,
                    error = state.account.error,
                    onLogin = viewModel::login,
                    onFacebookLogin = viewModel::loginWithFacebook,
                    onFacebookLoginError = viewModel::setAccountError,
                    onSignup = viewModel::signup,
                    onClearError = viewModel::clearAccountError,
                )
            }

            if (state.account.isAuthenticated && state.isSearchOpen) {
                SearchResultsScreen(
                    query = state.searchQuery,
                    results = state.searchResults,
                    shelves = state.searchShelves,
                    onQueryChange = viewModel::search,
                    onOpenDetails = viewModel::openDetails,
                    onOpenDiscoverCatalog = { request, title ->
                        // Close the search overlay first, otherwise it keeps covering the catalog.
                        viewModel.clearSearch()
                        viewModel.openDiscoverCatalog(request, title)
                        focusContentTrigger++
                    },
                    onBack = viewModel::clearSearch,
                    modifier = Modifier
                        .fillMaxSize()
                        .tvFocusTrap(active = searchOnTop),
                )
            }

            state.selectedDetails?.let { details ->
                BackHandler(onBack = viewModel::closeDetails)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .tvFocusTrap(active = detailsOnTop)
                        .background(Color(0x99000000))
                        // The scrim stays tappable on touch screens but is skipped by the D-pad.
                        .notFocusable()
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null
                        ) { viewModel.closeDetails() }
                ) {
                    DetailSheet(
                        details = details,
                        inLibrary = state.library.items.any { it.id == details.item.id && it.type == details.item.type },
                        onBack = viewModel::closeDetails,
                        onToggleLibrary = { viewModel.toggleLibrary(details.item) },
                        onOpenStreams = { viewModel.openStreams(details.item) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(if (isTv) Modifier.widthIn(max = 820.dp) else Modifier)
                            .notFocusable()
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {} // Block click propagation
                    )
                }
            }

            state.selectedAddonDetails?.let { details ->
                BackHandler(onBack = viewModel::closeAddonDetails)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .tvFocusTrap(active = addonDetailsOnTop)
                        .background(Color(0x99000000))
                        .notFocusable()
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null
                        ) { viewModel.closeAddonDetails() }
                ) {
                    AddonDetailsSheet(
                        details = details,
                        onBack = viewModel::closeAddonDetails,
                        onInstall = viewModel::installAddon,
                        onUninstall = viewModel::uninstallAddon,
                        onUpgrade = viewModel::upgradeAddon,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(if (isTv) Modifier.widthIn(max = 820.dp) else Modifier)
                            .notFocusable()
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {} // Block click propagation
                    )
                }
            }

            if (streamsState.isOpen) {
                BackHandler {
                    if (streamsState.isSeries && streamsState.selectedVideoId != null) {
                        viewModel.backToEpisodes()
                    } else {
                        viewModel.closeStreams()
                    }
                }
                StreamsSheet(
                    state = streamsState,
                    preferredQuality = state.preferredQuality,
                    onBack = {
                        if (streamsState.isSeries && streamsState.selectedVideoId != null) {
                            viewModel.backToEpisodes()
                        } else {
                            viewModel.closeStreams()
                        }
                    },
                    onSelect = viewModel::playStream,
                    onSelectEpisode = viewModel::selectEpisode,
                    onSelectSeason = viewModel::selectSeason,
                    onSelectProvider = viewModel::selectStreamProvider,
                    onSelectSortCriterion = viewModel::selectStreamSortCriterion,
                    tvActive = streamsOnTop,
                    modifier = Modifier
                        .fillMaxSize()
                        // Re-trap focus when the sheet swaps content, so it never falls onto
                        // the board underneath.
                        .tvFocusTrap(
                            active = streamsOnTop,
                            contentKey = Triple(streamsState.showingEpisodes, streamsState.isLoading, streamsState.isResolving),
                        ),
                )
            }

            if (state.showMobileDataWarning) {
                var disableWarning by remember { mutableStateOf(false) }
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = viewModel::cancelMobileDataPlayback,
                    title = {
                        Text(
                            text = "Mobile Data Warning",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "You are currently connected to mobile data. Streaming video may consume a significant amount of data. Do you want to continue?",
                                color = MutedText,
                                fontSize = 14.sp
                            )
                            Row(
                                // One focus stop: the row toggles, the checkbox is display-only.
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .toggleable(
                                        value = disableWarning,
                                        role = Role.Checkbox,
                                        onValueChange = { disableWarning = it },
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                androidx.compose.material3.Checkbox(
                                    checked = disableWarning,
                                    onCheckedChange = null,
                                    colors = androidx.compose.material3.CheckboxDefaults.colors(
                                        checkedColor = AccentPurple,
                                        uncheckedColor = MutedText,
                                        checkmarkColor = Color.White,
                                    ),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Don't show this warning again",
                                    color = Color.White,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                            onClick = {
                                if (disableWarning) {
                                    viewModel.setMobileDataWarning(false)
                                }
                                viewModel.confirmMobileDataPlayback()
                            }
                        ) {
                            Text(text = "Stream Anyway", color = AccentPurple, fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                            onClick = viewModel::cancelMobileDataPlayback
                        ) {
                            Text(text = "Cancel", color = MutedText)
                        }
                    },
                    containerColor = Color(0xFF2A2935),
                    shape = RoundedCornerShape(20.dp),
                )
            }

            // Back (or a tap outside) only hides the error dialog; "Exit" still closes the app.
            // A new failure shows it again.
            var serverErrorDismissed by remember(state.server) { mutableStateOf(false) }
            if (state.server is StreamingServerState.Failed && !serverErrorDismissed) {
                val context = LocalContext.current
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { serverErrorDismissed = true },
                    title = {
                        Text(
                            text = "Streaming Server Error",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = formatServerErrorMessage((state.server as StreamingServerState.Failed).message),
                            color = MutedText,
                            fontSize = 14.sp
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                            onClick = viewModel::startServer
                        ) {
                            Text(text = "Retry", color = AccentPurple, fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                            onClick = {
                                (context as? Activity)?.finish()
                            }
                        ) {
                            Text(text = "Exit", color = MutedText)
                        }
                    },
                    containerColor = Color(0xFF2A2935),
                    shape = RoundedCornerShape(20.dp),
                )
            }

            when (val update = state.updateState) {
                is UpdateState.Available -> {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = viewModel::dismissUpdateDialog,
                        title = {
                            Text(
                                text = "New Update Available",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Version ${update.info.versionName} is ready to install.",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = update.info.releaseNotes.ifBlank { "A new version of Stremio is available." },
                                    color = MutedText,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    maxLines = 8,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                                onClick = { viewModel.downloadAndInstallUpdate(update.info) }
                            ) {
                                Text(text = "Install", color = AccentPurple, fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            androidx.compose.material3.TextButton(
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                                onClick = viewModel::dismissUpdateDialog
                            ) {
                                Text(text = "Not Now", color = MutedText)
                            }
                        },
                        containerColor = Color(0xFF2A2935),
                        shape = RoundedCornerShape(20.dp),
                    )
                }
                is UpdateState.Downloading -> {
                    androidx.compose.material3.AlertDialog(
                        // Back cancels the download.
                        onDismissRequest = viewModel::cancelUpdateDownload,
                        properties = androidx.compose.ui.window.DialogProperties(dismissOnClickOutside = false),
                        title = {
                            Text(
                                text = "Downloading Update...",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xFF1E1D26)),
                                ) {
                                    val progress = update.progress?.coerceIn(0f, 1f) ?: 0f
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progress)
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(AccentPurple),
                                    )
                                }
                                Text(
                                    text = if (update.progress != null) {
                                        "${(update.progress * 100f).roundToInt()}%"
                                    } else {
                                        "${update.bytesRead / (1024L * 1024L)} MB downloaded"
                                    },
                                    color = MutedText,
                                    fontSize = 12.sp
                                )
                            }
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                                onClick = viewModel::cancelUpdateDownload
                            ) {
                                Text(text = "Cancel", color = MutedText)
                            }
                        },
                        containerColor = Color(0xFF2A2935),
                        shape = RoundedCornerShape(20.dp),
                    )
                }
                is UpdateState.ReadyToInstall -> {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = viewModel::dismissUpdateDialog,
                        title = {
                            Text(
                                text = "Ready to Install",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Text(
                                text = if (update.needsUnknownSourcesPermission) {
                                    "Please allow installs from this source, then return and tap Install."
                                } else {
                                    "The update has been downloaded. Press Install to launch the system installer."
                                },
                                color = MutedText,
                                fontSize = 14.sp
                            )
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                                onClick = { viewModel.installDownloadedUpdate(update.file) }
                            ) {
                                Text(text = "Install", color = AccentPurple, fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            androidx.compose.material3.TextButton(
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(999.dp)),
                                onClick = viewModel::dismissUpdateDialog
                            ) {
                                Text(text = "Later", color = MutedText)
                            }
                        },
                        containerColor = Color(0xFF2A2935),
                        shape = RoundedCornerShape(20.dp),
                    )
                }
                else -> Unit
            }

            if (isPlayerOpen) {
                val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
                PlayerScreen(
                    player = viewModel.getPlayer(),
                    activeUri = playbackState.activeUri,
                    title = playbackState.title ?: "Stream",
                    onAttachView = viewModel::attachPlayerView,
                    onDetachView = viewModel::detachPlayerView,
                    onBack = viewModel::closePlayer,
                    getSubtitlePrefs = viewModel::getSubtitlePrefs,
                    onSubtitlePrefsChanged = viewModel::updateSubtitlePrefs,
                    profileSettings = state.profileSettings,
                    getPlayerStreamState = viewModel::getPlayerStreamState,
                    onAudioTrackSelected = viewModel::rememberAudioTrack,
                    onSubtitleTrackSelected = viewModel::rememberSubtitleTrack,
                    onSubtitlesDisabled = viewModel::rememberSubtitlesDisabled,
                    onSubtitleStyleChanged = viewModel::rememberSubtitleStyle,
                    onLocalSubtitlePicked = viewModel::importLocalSubtitle,
                    nextVideo = state.nextVideo,
                    showNextVideoPopup = state.showNextVideoPopup,
                    onDismissNextVideoPopup = viewModel::dismissNextVideoPopup,
                    onPlayNext = { state.nextVideo?.let(viewModel::playNextVideo) },
                    onTick = viewModel::onPlayerTick,
                    onSeekReported = viewModel::onPlayerSeek,
                    onPausedChanged = viewModel::onPlayerPausedChanged,
                    onEnded = viewModel::onPlaybackEnded,
                    showNoSeedsBanner = state.showNoSeedsBanner,
                    noSeedsReason = state.noSeedsReason,
                    onPlayNextBestStream = { viewModel.playNextBestStream() },
                    globalUiStyle = if (state.playerUiStyle == "global") state.globalUiStyle else state.playerUiStyle,
                    glassEffectsMode = state.glassEffectsMode,
                    globalGlassAlpha = state.globalGlassAlpha,
                    adaptiveGlassContrast = state.adaptiveGlassContrast,
                    glassHapticsEnabled = state.glassHapticsEnabled,
                    hapticsIntensity = state.hapticsIntensity,
                    liquidGlassTuning = state.liquidGlassTuning,
                )
            }

            if (state.showAnalyticsDisclosure) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { /* Block clicks outside */ },
                    title = {
                        Text(
                            text = "Privacy & Analytics Disclosure",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    },
                    text = {
                        val scrollState = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                // TV: focusable so Up/Down scroll the disclosure text.
                                .tvDpadScroll(scrollState)
                                .verticalScroll(scrollState),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "To help us improve stability and resolve errors, this open-source client collects anonymous crash reports (via Firebase Crashlytics) and usage metrics (via PostHog).",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                                Text(
                                    text = "All personally identifiable info (PII) is automatically scrubbed locally on your device, and session recordings mask all text fields and image content.",
                                    color = MutedText,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                                Text(
                                    text = "Stremio separate analytics notice:\nNote that the official Stremio backend services, addons, or streaming server core run independently and may collect separate telemetry from this app.",
                                    color = MutedText,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "You can change your consent preferences at any time in Android Settings.",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                    },
                    confirmButton = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemedButton(
                                text = "Opt Out",
                                onClick = { viewModel.acknowledgeAnalyticsDisclosure(false) },
                                containerColor = Color(0xFFD32F2F),
                                modifier = Modifier.weight(1f)
                            )
                            ThemedButton(
                                text = "Accept",
                                onClick = { viewModel.acknowledgeAnalyticsDisclosure(true) },
                                containerColor = AccentPurple,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    },
                    containerColor = Color(0xFF171A20),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }
}
}

@Composable
private fun BoardScreen(
    state: com.stremio.mobile.presentation.state.MainUiState,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectSection: (MainSection) -> Unit,
    onOpenDetails: (CatalogItem) -> Unit,
    onCloseDetails: () -> Unit,
    onToggleLibrary: (CatalogItem) -> Unit,
    onOpenStreams: (CatalogItem) -> Unit,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onCheckServer: () -> Unit,
    onLogout: () -> Unit,
    onCloseDiscoverCatalog: () -> Unit,
    onOpenDiscoverCatalog: (com.stremio.core.types.addon.ResourceRequest, String) -> Unit,
    onShelfVisible: (Int) -> Unit,
    onSelectLibraryFilter: (com.stremio.core.models.LibraryWithFilters.LibraryRequest) -> Unit,
    onSelectDiscoverFilter: (com.stremio.core.types.addon.ResourceRequest) -> Unit,
    onUpdateProfileSettings: (com.stremio.core.types.profile.Profile.Settings) -> Unit,
    onUpdateServerSettings: (com.stremio.core.models.StreamingServer.Settings) -> Unit,
    onAuthenticateTrakt: (Context) -> Unit,
    traktAuthUrl: () -> String?,
    onLogoutTrakt: () -> Unit,
    onInstallTraktAddon: () -> Unit,
    onSetAutoStartOnBoot: (Boolean) -> Unit,
    onSetServerInForeground: (Boolean) -> Unit,
    onSetMobileDataWarning: (Boolean) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onSetSeedingEnabled: (Boolean) -> Unit,
    onSelectAddonsFilter: (com.stremio.core.types.addon.ResourceRequest) -> Unit,
    onOpenAddonDetails: (String) -> Unit,
    onInstallAddon: (com.stremio.mobile.data.model.AddonItem) -> Unit,
    onUninstallAddon: (com.stremio.mobile.data.model.AddonItem) -> Unit,
    onInstallAddonByUrl: (String) -> Boolean,
    onSetMinSeedsThreshold: (Int) -> Unit,
    onSetMinDownloadSpeedBps: (Long) -> Unit,
    onSetPreferredQuality: (String) -> Unit,
    onSetGlobalUiStyle: (String) -> Unit,
    onSetPlayerUiStyle: (String) -> Unit,
    onSetGlassEffectsMode: (String) -> Unit,
    onSetAutoSwitchOnDeadStream: (Boolean) -> Unit,
    onSetGlobalGlassAlpha: (Float) -> Unit,
    onSetAdaptiveGlassContrastEnabled: (Boolean) -> Unit,
    onSetGlassHapticsEnabled: (Boolean) -> Unit,
    onSetHapticsIntensity: (String) -> Unit,
    onSetLiquidGlassTuning: (LiquidGlassTuning) -> Unit,
    onResetLiquidGlassTuning: () -> Unit,
    onSetSelectedFont: (AppFont) -> Unit,
    onSetAnalyticsEnabled: (Boolean) -> Unit,
    onShowAnalyticsDisclosure: () -> Unit,
    onSetAutoUpdateEnabled: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstallUpdate: (UpdateInfo) -> Unit,
    onInstallDownloadedUpdate: (File) -> Unit,
    onIgnoreUpdate: (String) -> Unit,
    isTopLayer: Boolean = true,
    focusContentTrigger: Int = 0,
    isPlayerOpen: Boolean = false,
) {
    var settingsSubScreen by rememberSaveable { mutableStateOf(SettingsSubScreen.Main) }

    LaunchedEffect(state.selectedSection) {
        if (state.selectedSection != MainSection.Settings) {
            settingsSubScreen = SettingsSubScreen.Main
        }
    }

    BackHandler(
        enabled = (state.selectedSection == MainSection.Settings && settingsSubScreen != SettingsSubScreen.Main) ||
                (state.selectedSection == MainSection.Discover && state.discoverCatalogRequest != null)
    ) {
        if (state.selectedSection == MainSection.Settings && settingsSubScreen != SettingsSubScreen.Main) {
            // Same destination as the on-screen back arrow: the Lab is opened from Interface.
            settingsSubScreen = if (settingsSubScreen == SettingsSubScreen.LiquidGlassLab) {
                SettingsSubScreen.Interface
            } else {
                SettingsSubScreen.Main
            }
        } else if (state.selectedSection == MainSection.Discover && state.discoverCatalogRequest != null) {
            onCloseDiscoverCatalog()
        }
    }

    val globalTheme = remember(
        state.globalUiStyle,
        state.glassEffectsMode,
        state.globalGlassAlpha,
        state.glassHapticsEnabled,
        state.hapticsIntensity,
        state.liquidGlassTuning,
        state.adaptiveGlassContrast,
    ) {
        GlobalUiTheme(
            style = state.globalUiStyle,
            glassEffectsMode = state.glassEffectsMode,
            glassAlpha = state.globalGlassAlpha,
            hapticsEnabled = state.glassHapticsEnabled,
            hapticsIntensity = state.hapticsIntensity,
            liquidGlassTuning = state.liquidGlassTuning,
            adaptiveGlassContrast = state.adaptiveGlassContrast,
        )
    }

    // Backdrop layers record the whole screen into extra GPU layers every frame. Blur needs
    // RenderEffect (API 31+): on older devices such as the Fire TV Stick Lite (API 28) they only
    // cost memory, so they are not created and the glass surfaces use their static fallback.
    val realGlassEnabled = state.globalUiStyle == "modern" && state.glassEffectsMode != "static" &&
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    val appBackdrop = if (realGlassEnabled) {
        rememberLayerBackdrop {
            drawContent()
        }
    } else {
        null
    }
    val contentBackdrop = if (realGlassEnabled) {
        rememberLayerBackdrop {
            drawContent()
        }
    } else {
        null
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isAddonsSettingsPage = state.selectedSection == MainSection.Settings &&
            settingsSubScreen == SettingsSubScreen.Addons
    // TV: content sits to the right of the navigation rail, with a TV-safe margin, and the
    // poster grids use more columns to fill the 16:9 screen.
    val isTv = LocalIsTvDevice.current
    val gridColumns = if (isTv) TvGridColumns else 3

    // TV: when the board content is swapped (section change, settings sub-screen, SEE ALL), the
    // focused element disappears with the old content: move focus to the first element of the
    // new content. Skipped when the user is on the navigation rail (they picked a section there
    // and keep browsing the rail) or when an overlay is on top.
    val contentFocusRequester = remember { FocusRequester() }
    var contentHasFocus by remember { mutableStateOf(false) }
    var railHasFocus by remember { mutableStateOf(false) }
    val currentIsTopLayer by androidx.compose.runtime.rememberUpdatedState(isTopLayer)
    val boardListState = androidx.compose.foundation.lazy.rememberLazyListState()
    var handledFocusTrigger by remember { mutableStateOf(focusContentTrigger) }
    if (isTv) {
        LaunchedEffect(
            state.selectedSection,
            settingsSubScreen,
            state.isDiscoverSeeAll,
            state.discoverCatalogRequest,
            focusContentTrigger,
        ) {
            // Explicit request (SEE ALL from search): the rail may hold focus only because the
            // board's focusRestorer put it back on the rail "Search" item.
            val explicit = focusContentTrigger != handledFocusTrigger
            handledFocusTrigger = focusContentTrigger
            if (!explicit && railHasFocus) return@LaunchedEffect
            // Let the new content compose and the overlay (e.g. search) close.
            kotlinx.coroutines.delay(100)
            var waited = 0
            while (!currentIsTopLayer && waited < 20) {
                kotlinx.coroutines.delay(50)
                waited++
            }
            if (!currentIsTopLayer || (!explicit && railHasFocus)) return@LaunchedEffect
            // Scroll to the top so the first content item is composed.
            runCatching { boardListState.scrollToItem(0) }
            contentFocusRequester.requestFocusRetrying { contentHasFocus || !currentIsTopLayer }
        }
    }
    CompositionLocalProvider(
        LocalGlobalUiTheme provides globalTheme,
        LocalGlassAlpha provides state.globalGlassAlpha,
        LocalGlobalBackdrop provides appBackdrop
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (appBackdrop != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(appBackdrop)
                        .background(StremioBackgroundBrush)
                )
            }

            LazyColumn(
                state = boardListState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (contentBackdrop != null) Modifier.layerBackdrop(contentBackdrop) else Modifier)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .then(if (isTv) Modifier.padding(start = TvRailWidth, end = 24.dp) else Modifier)
                    .then(
                        if (isTv) {
                            Modifier
                                .focusRequester(contentFocusRequester)
                                .onFocusChanged { contentHasFocus = it.hasFocus }
                                .focusGroup()
                        } else {
                            Modifier
                        }
                    ),
            contentPadding = if (isTv) {
                PaddingValues(top = 16.dp, bottom = 48.dp)
            } else {
                PaddingValues(bottom = BottomBarSpace + navBottom)
            },
            verticalArrangement = Arrangement.spacedBy(if (isAddonsSettingsPage) 10.dp else 27.dp),
        ) {
            item {
                BoardHeader(
                    onOpenSearch = onOpenSearch,
                    // TV: the rail already has Search; keeping the header icon out of the focus
                    // order makes "first element of the content" the real content.
                    searchFocusable = !isTv,
                )
            }
            when (state.selectedSection) {
                MainSection.Home -> {
                    val featuredItems = state.boardShelves.firstOrNull()?.items?.take(5) ?: emptyList()
                    if (featuredItems.isNotEmpty()) {
                        item(contentType = "hero") {
                            FeaturedHeroPager(
                                items = featuredItems,
                                onClick = { item -> onOpenDetails(item) },
                                // No carousel animation behind the player.
                                autoAdvance = !isPlayerOpen,
                            )
                        }
                    }
                    if (state.continueWatching.items.isNotEmpty() || state.continueWatching.isLoading) {
                        item(contentType = "shelf") {
                            PosterShelf(
                                shelf = state.continueWatching,
                                mode = ShelfMode.Continue,
                                onItemClick = onOpenDetails
                            )
                        }
                    }
                    state.boardShelves.forEachIndexed { index, shelf ->
                        item(key = shelf.seeAllRequest?.toString() ?: shelf.title, contentType = "shelf") {
                            val shelfKey = shelf.seeAllRequest ?: shelf.title
                            LaunchedEffect(shelfKey) {
                                onShelfVisible(index)
                            }
                            PosterShelf(
                                shelf = shelf,
                                mode = if (shelf.type == "series") ShelfMode.Series else ShelfMode.Movie,
                                onItemClick = onOpenDetails,
                                onSeeAllClick = {
                                    shelf.seeAllRequest?.let { req ->
                                        onOpenDiscoverCatalog(req, shelf.title)
                                    }
                                }
                            )
                        }
                    }
                }

                MainSection.Discover -> {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                        ) {
                            if (state.isDiscoverSeeAll) {
                                ThemedIconButton(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Back",
                                    onClick = { onCloseDiscoverCatalog() },
                                    modifier = Modifier
                                        .size(36.dp),
                                    containerColor = GlassSurface,
                                )
                            }
                            Text(
                                text = if (state.isDiscoverSeeAll) state.discoverCatalogTitle ?: "Discover" else "Discover",
                                color = Color.White,
                                fontSize = 22.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                    item {
                        DiscoverFiltersRow(
                            discoverCatalogWithFilters = state.discoverCatalogWithFilters,
                            backdrop = appBackdrop,
                            onSelectRequest = onSelectDiscoverFilter
                        )
                    }
                    if (state.discoverCatalog.isLoading) {
                        item { LoadingRow() }
                    } else if (state.discoverCatalog.error != null) {
                        item { EmptyState(state.discoverCatalog.error) }
                    } else {
                        val items = state.discoverCatalog.items
                        val chunks = items.chunked(gridColumns)
                        chunks.forEach { rowItems ->
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    rowItems.forEach { item ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            PosterTile(
                                                item = item,
                                                mode = if (item.type == "series") ShelfMode.Series else ShelfMode.Movie,
                                                onClick = { onOpenDetails(item) }
                                            )
                                        }
                                    }
                                    repeat(gridColumns - rowItems.size) {
                                        Box(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                MainSection.Library -> {
                    item { SectionTitle("Library") }
                    item {
                        LibraryFiltersRow(
                            libraryWithFilters = state.libraryWithFilters,
                            backdrop = appBackdrop,
                            onSelectRequest = onSelectLibraryFilter
                        )
                    }
                    val items = state.library.items
                    if (items.isEmpty()) {
                        item { EmptyState("Add movies and series from details to build your library.") }
                    } else {
                        val chunks = items.chunked(gridColumns)
                        chunks.forEach { rowItems ->
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    rowItems.forEach { item ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            PosterTile(
                                                item = item,
                                                mode = if (item.type == "series") ShelfMode.Series else ShelfMode.Movie,
                                                onClick = { onOpenDetails(item) }
                                            )
                                        }
                                    }
                                    repeat(gridColumns - rowItems.size) {
                                        Box(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                MainSection.Settings -> {
                    when (settingsSubScreen) {
                        SettingsSubScreen.Main -> {
                            item {
                                SettingsPanel(
                                    email = state.account.email,
                                    onLogout = onLogout,
                                    onNavigateTo = { settingsSubScreen = it },
                                )
                            }
                        }
                        SettingsSubScreen.Addons -> {
                            item {
                                AddonsHeaderAndControls(
                                    state = state.addons,
                                    backdrop = appBackdrop,
                                    onBack = { settingsSubScreen = SettingsSubScreen.Main },
                                    onSelectFilter = onSelectAddonsFilter,
                                    onInstallByUrl = onInstallAddonByUrl,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                            when {
                                state.addons.isLoading -> item { LoadingRow() }
                                state.addons.error != null -> item { EmptyState(state.addons.error) }
                                state.addons.items.isEmpty() -> item {
                                    EmptyState(
                                        if (state.addons.isBrowsingRemote) "No addons found in this catalog." else "No addons installed."
                                    )
                                }
                                else -> {
                                    items(
                                        items = state.addons.items,
                                        key = { addon -> addon.transportUrl },
                                        contentType = { "addon-row" },
                                    ) { addon ->
                                        AddonRow(
                                            addon = addon,
                                            onClick = { onOpenAddonDetails(addon.transportUrl) },
                                            onInstall = { onInstallAddon(addon) },
                                            onUninstall = { onUninstallAddon(addon) },
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                }
                            }
                        }
                        SettingsSubScreen.General -> {
                            item {
                                GeneralSettingsScreen(
                                    isAuthenticated = state.account.isAuthenticated,
                                    isTraktAuthenticated = state.isTraktAuthenticated,
                                    onAuthenticateTrakt = onAuthenticateTrakt,
                                    onLogoutTrakt = onLogoutTrakt,
                                    onInstallTraktAddon = onInstallTraktAddon,
                                    onBack = { settingsSubScreen = SettingsSubScreen.Main },
                                    traktAuthUrl = traktAuthUrl,
                                )
                            }
                        }
                        SettingsSubScreen.Interface -> {
                            item {
                                InterfaceSettingsScreen(
                                    settings = state.profileSettings,
                                    globalUiStyle = state.globalUiStyle,
                                    glassEffectsMode = state.glassEffectsMode,
                                    globalGlassAlpha = state.globalGlassAlpha,
                                    adaptiveGlassContrast = state.adaptiveGlassContrast,
                                    glassHapticsEnabled = state.glassHapticsEnabled,
                                    hapticsIntensity = state.hapticsIntensity,
                                    selectedFont = state.selectedFont,
                                    onUpdateSettings = onUpdateProfileSettings,
                                    onSetGlobalUiStyle = onSetGlobalUiStyle,
                                    onSetGlassEffectsMode = onSetGlassEffectsMode,
                                    onSetGlobalGlassAlpha = onSetGlobalGlassAlpha,
                                    onSetAdaptiveGlassContrastEnabled = onSetAdaptiveGlassContrastEnabled,
                                    onSetGlassHapticsEnabled = onSetGlassHapticsEnabled,
                                    onSetHapticsIntensity = onSetHapticsIntensity,
                                    onSetSelectedFont = onSetSelectedFont,
                                    onNavigateToLiquidGlassLab = { settingsSubScreen = SettingsSubScreen.LiquidGlassLab },
                                    onBack = { settingsSubScreen = SettingsSubScreen.Main }
                                )
                            }
                        }
                        SettingsSubScreen.Player -> {
                            item {
                                PlayerSettingsScreen(
                                    settings = state.profileSettings,
                                    playerUiStyle = state.playerUiStyle,
                                    onSetPlayerUiStyle = onSetPlayerUiStyle,
                                    onUpdateSettings = onUpdateProfileSettings,
                                    onBack = { settingsSubScreen = SettingsSubScreen.Main }
                                )
                            }
                        }
                        SettingsSubScreen.Streaming -> {
                            item {
                                StreamingSettingsScreen(
                                    serverState = state.server,
                                    serverSettings = state.serverSettings,
                                    isSeedingEnabled = state.isSeedingEnabled,
                                    minSeedsThreshold = state.minSeedsThreshold,
                                    minDownloadSpeedBps = state.minDownloadSpeedBps,
                                    preferredQuality = state.preferredQuality,
                                    isAutoSwitchOnDeadStream = state.isAutoSwitchOnDeadStream,
                                    onUpdateServerSettings = onUpdateServerSettings,
                                    onSetSeedingEnabled = onSetSeedingEnabled,
                                    onSetMinSeedsThreshold = onSetMinSeedsThreshold,
                                    onSetMinDownloadSpeedBps = onSetMinDownloadSpeedBps,
                                    onSetPreferredQuality = onSetPreferredQuality,
                                    onSetAutoSwitchOnDeadStream = onSetAutoSwitchOnDeadStream,
                                    onBack = { settingsSubScreen = SettingsSubScreen.Main }
                                )
                            }
                        }
                        SettingsSubScreen.Android -> {
                            item {
                                AndroidSettingsScreen(
                                    isAutoStartOnBoot = state.isAutoStartOnBoot,
                                    onSetAutoStartOnBoot = onSetAutoStartOnBoot,
                                    isServerInForeground = state.isServerInForeground,
                                    onSetServerInForeground = onSetServerInForeground,
                                    isMobileDataWarning = state.isMobileDataWarning,
                                    onSetMobileDataWarning = onSetMobileDataWarning,
                                    isKeepScreenOn = state.isKeepScreenOn,
                                    onSetKeepScreenOn = onSetKeepScreenOn,
                                    isAnalyticsEnabled = state.isAnalyticsEnabled,
                                    onSetAnalyticsEnabled = onSetAnalyticsEnabled,
                                    onShowAnalyticsDisclosure = onShowAnalyticsDisclosure,
                                    onBack = { settingsSubScreen = SettingsSubScreen.Main }
                                )
                            }
                        }
                        SettingsSubScreen.LiquidGlassLab -> {
                            item {
                                LiquidGlassDevScreen(
                                    globalUiStyle = state.globalUiStyle,
                                    glassEffectsMode = state.glassEffectsMode,
                                    globalGlassAlpha = state.globalGlassAlpha,
                                    tuning = state.liquidGlassTuning,
                                    onSetGlobalUiStyle = onSetGlobalUiStyle,
                                    onSetGlassEffectsMode = onSetGlassEffectsMode,
                                    onSetGlobalGlassAlpha = onSetGlobalGlassAlpha,
                                    onSetLiquidGlassTuning = onSetLiquidGlassTuning,
                                    onResetLiquidGlassTuning = onResetLiquidGlassTuning,
                                    onBack = { settingsSubScreen = SettingsSubScreen.Interface }
                                )
                            }
                        }
                        SettingsSubScreen.Info -> {
                            item {
                                InfoSettingsScreen(
                                    serverVersion = state.serverVersion,
                                    serverConfigPath = state.serverConfigPath,
                                    serverCachePath = state.serverCachePath,
                                    updateState = state.updateState,
                                    isAutoUpdateEnabled = state.isAutoUpdateEnabled,
                                    onSetAutoUpdateEnabled = onSetAutoUpdateEnabled,
                                    onCheckForUpdates = onCheckForUpdates,
                                    onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
                                    onInstallDownloadedUpdate = onInstallDownloadedUpdate,
                                    onIgnoreUpdate = onIgnoreUpdate,
                                    onBack = { settingsSubScreen = SettingsSubScreen.Main }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isTv) {
            TvNavigationRail(
                selectedView = state.selectedSection.toAppView(),
                onSelect = { onSelectSection(it.toSection()) },
                onOpenSearch = onOpenSearch,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .onFocusChanged { railHasFocus = it.hasFocus },
            )
        } else {
            StremioBottomBar(
                selectedView = state.selectedSection.toAppView(),
                backdrop = contentBackdrop ?: appBackdrop,
                onSelect = { onSelectSection(it.toSection()) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
}

@Composable
private fun FilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backgroundColor = if (selected) AccentPurple else GlassSurface
    val textColor = if (selected) Color.White else MutedText
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(99.dp))
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

private fun typeLabel(type: String?): String {
    return when (val t = type?.lowercase()) {
        null -> "All Types"
        "movie" -> "Movies"
        "series" -> "Series"
        "anime" -> "Anime"
        "channel" -> "Channels"
        else -> t.replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale.ROOT) else it.toString() }
    }
}

@Composable
fun DropdownFilter(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val theme = LocalGlobalUiTheme.current
    val useRealGlass = theme.style == "modern" && theme.glassEffectsMode == "full" && backdrop != null
    Box(modifier = modifier) {
        val backgroundColor = GlassSurface
        val textColor = Color.White
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(backgroundColor)
                .clickable { expanded = true }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                color = textColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Icon(
                imageVector = androidx.compose.material.icons.Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = MutedText,
                modifier = Modifier.size(16.dp)
            )
        }

        val menuModifier = if (useRealGlass) {
            Modifier
                .width(180.dp)
                .drawBackdropSafe(
                    backdrop = backdrop,
                    shape = { RoundedCornerShape(12.dp) },
                    effects = {
                        vibrancy()
                        blur(16.dp.toPx())
                        lens(
                            refractionHeight = 8.dp.toPx(),
                            refractionAmount = 16.dp.toPx(),
                            depthEffect = true,
                            chromaticAberration = true
                        )
                    },
                    highlight = { Highlight.Ambient.copy(alpha = 0.5f) },
                    shadow = {
                        Shadow(
                            radius = 16.dp,
                            offset = DpOffset(0.dp, 4.dp),
                            color = Color.Black.copy(alpha = 0.3f)
                        )
                    },
                    onDrawSurface = {
                        drawRoundRect(Color(0x85131220))
                    }
                )
        } else {
            Modifier
                .width(180.dp)
                .background(if (theme.style == "modern") Color(0xEE141422) else GlassSurface)
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = menuModifier
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = index == selectedIndex
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option,
                            color = if (isSelected) Color.White else MutedText,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 14.sp
                        )
                    },
                    onClick = {
                        onSelectIndex(index)
                        expanded = false
                    },
                    modifier = Modifier
                        .tvFocusRing()
                        // TV: open the menu with focus on the current choice.
                        .then(if (isSelected) Modifier.tvInitialFocus() else Modifier)
                        .background(if (isSelected) AccentPurple.copy(alpha = 0.15f) else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun LibraryFiltersRow(
    libraryWithFilters: com.stremio.core.models.LibraryWithFilters?,
    backdrop: LayerBackdrop?,
    onSelectRequest: (com.stremio.core.models.LibraryWithFilters.LibraryRequest) -> Unit
) {
    if (libraryWithFilters == null) return

    val selectable = libraryWithFilters.selectable
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        // Types dropdown
        if (selectable.types.isNotEmpty()) {
            item {
                val options = selectable.types.map { typeLabel(it.type) }
                val selectedIndex = selectable.types.indexOfFirst { it.selected }
                val selectedLabel = if (selectedIndex >= 0) options[selectedIndex] else "All Types"
                DropdownFilter(
                    label = selectedLabel,
                    options = options,
                    selectedIndex = selectedIndex,
                    onSelectIndex = { index -> onSelectRequest(selectable.types[index].request) },
                    backdrop = backdrop
                )
            }
        }

        // Sorts dropdown
        if (selectable.sorts.isNotEmpty()) {
            item {
                val options = selectable.sorts.map { selectableSort ->
                    when (selectableSort.sort) {
                        com.stremio.core.models.LibraryWithFilters.Sort.LAST_WATCHED -> "Last Watched"
                        com.stremio.core.models.LibraryWithFilters.Sort.NAME -> "Name (A-Z)"
                        com.stremio.core.models.LibraryWithFilters.Sort.NAME_REVERSE -> "Name (Z-A)"
                        com.stremio.core.models.LibraryWithFilters.Sort.TIMES_WATCHED -> "Times Watched"
                        com.stremio.core.models.LibraryWithFilters.Sort.WATCHED -> "Watched"
                        com.stremio.core.models.LibraryWithFilters.Sort.NOT_WATCHED -> "Not Watched"
                        else -> selectableSort.sort.name ?: "Unknown"
                    }
                }
                val selectedIndex = selectable.sorts.indexOfFirst { it.selected }
                val selectedLabel = if (selectedIndex >= 0) options[selectedIndex] else "Sort"
                DropdownFilter(
                    label = selectedLabel,
                    options = options,
                    selectedIndex = selectedIndex,
                    onSelectIndex = { index -> onSelectRequest(selectable.sorts[index].request) },
                    backdrop = backdrop
                )
            }
        }
    }
}

@Composable
private fun DiscoverFiltersRow(
    discoverCatalogWithFilters: com.stremio.core.models.CatalogWithFilters?,
    backdrop: LayerBackdrop?,
    onSelectRequest: (com.stremio.core.types.addon.ResourceRequest) -> Unit
) {
    if (discoverCatalogWithFilters == null) return

    val selectable = discoverCatalogWithFilters.selectable
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        // Types dropdown
        if (selectable.types.isNotEmpty()) {
            item {
                val options = selectable.types.map { typeLabel(it.type) }
                val selectedIndex = selectable.types.indexOfFirst { it.selected }
                val selectedLabel = if (selectedIndex >= 0) options[selectedIndex] else "Type"
                DropdownFilter(
                    label = selectedLabel,
                    options = options,
                    selectedIndex = selectedIndex,
                    onSelectIndex = { index -> onSelectRequest(selectable.types[index].request) },
                    backdrop = backdrop
                )
            }
        }

        // Catalogs dropdown
        if (selectable.catalogs.isNotEmpty()) {
            item {
                val options = selectable.catalogs.map { it.name }
                val selectedIndex = selectable.catalogs.indexOfFirst { it.selected }
                val selectedLabel = if (selectedIndex >= 0) options[selectedIndex] else "Catalog"
                DropdownFilter(
                    label = selectedLabel,
                    options = options,
                    selectedIndex = selectedIndex,
                    onSelectIndex = { index -> onSelectRequest(selectable.catalogs[index].request) },
                    backdrop = backdrop
                )
            }
        }

        // Extra Options dropdowns (usually Genre)
        selectable.extra.forEach { selectableExtra ->
            if (selectableExtra.options.isNotEmpty()) {
                item {
                    val options = selectableExtra.options.map { it.value ?: "All ${selectableExtra.name}s" }
                    val selectedIndex = selectableExtra.options.indexOfFirst { it.selected }
                    val selectedLabel = if (selectedIndex >= 0) options[selectedIndex] else "All ${selectableExtra.name}s"
                    DropdownFilter(
                        label = selectedLabel,
                        options = options,
                        selectedIndex = selectedIndex,
                        onSelectIndex = { index -> onSelectRequest(selectableExtra.options[index].request) },
                        backdrop = backdrop
                    )
                }
            }
        }
    }
}
