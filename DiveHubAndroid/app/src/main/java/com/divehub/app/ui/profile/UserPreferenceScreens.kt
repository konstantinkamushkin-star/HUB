package com.divehub.app.ui.profile

import android.app.Activity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ShareCompat
import androidx.core.content.FileProvider
import androidx.core.os.LocaleListCompat
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.ProfilePreferencesRepository
import com.divehub.app.data.remote.dto.MeasurementPrefs
import com.divehub.app.data.remote.dto.NotificationPrefs
import com.divehub.app.data.remote.dto.PrivacyPrefs
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.components.IosCheckmarkRow
import com.divehub.app.ui.components.IosFormToggleRow
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.main.SessionViewModel
import com.divehub.app.ui.theme.IosDesign
import java.io.File
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.userFacingErrorMessage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSettingsRoute(
    graph: AppGraph,
    sessionVm: SessionViewModel,
    innerNav: NavController,
) {
    val user by sessionVm.user.collectAsState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val authRepo = remember { AuthRepository(graph) }
    val languageTag by graph.tokenStore.appLanguageTagFlow.collectAsState(initial = "")
    val snackbar = remember { SnackbarHostState() }
    var syncing by remember { mutableStateOf(false) }

    fun applyAppLanguage(tag: String?) {
        if (syncing) return
        scope.launch {
            syncing = true
            try {
                // When signed in, persist to server first so a failed sync cannot look like
                // a successful cross-platform language change.
                if (user != null && !tag.isNullOrBlank()) {
                    val result = runCatching { authRepo.updateProfile(language = tag) }
                    result.onFailure { e ->
                        snackbar.showSnackbar(ctx.userFacingErrorMessage(e))
                        return@launch
                    }
                    result.onSuccess { sessionVm.onUserUpdated(it) }
                }
                graph.tokenStore.setAppLanguageTag(tag)
                val syncLang = tag?.trim()?.ifBlank { null } ?: "ru"
                graph.localizationRepository.sync(syncLang)
                AppLocale.apply(syncLang)
                when (tag) {
                    null -> AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
                    else -> AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                }
                (ctx as? Activity)?.recreate()
            } finally {
                syncing = false
            }
        }
    }

    val options = listOf(
        null to R.string.profile_language_system,
        "en" to R.string.onboarding_language_en,
        "ru" to R.string.onboarding_language_ru,
        "de" to R.string.onboarding_language_de,
        "es" to R.string.onboarding_language_es,
        "fr" to R.string.onboarding_language_fr,
        "zh" to R.string.onboarding_language_zh,
        "ar" to R.string.onboarding_language_ar,
    )
    val current = languageTag.trim().lowercase()

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.profile_language_label),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                IosSectionHeader(stringResource(R.string.settings_select_language))
                IosGroupedSection {
                    options.forEachIndexed { index, (tag, labelRes) ->
                        val selected = if (tag == null) {
                            current.isEmpty()
                        } else {
                            current == tag
                        }
                        IosCheckmarkRow(
                            title = stringResource(labelRes),
                            selected = selected,
                            onClick = { applyAppLanguage(tag) },
                            showDivider = index < options.lastIndex,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsRoute(
    graph: AppGraph,
    innerNav: NavController,
) {
    val scope = rememberCoroutineScope()
    val themeMode by graph.tokenStore.appThemeFlow.collectAsState(initial = "")
    val scale by graph.tokenStore.interfaceScaleFlow.collectAsState(initial = "standard")

    val themes = listOf(
        "system" to R.string.profile_appearance_system,
        "light" to R.string.profile_appearance_light,
        "dark" to R.string.profile_appearance_dark,
    )
    val scales = listOf(
        "compact" to R.string.settings_interface_scale_compact,
        "standard" to R.string.settings_interface_scale_standard,
        "comfortable" to R.string.settings_interface_scale_comfortable,
        "large" to R.string.settings_interface_scale_large,
    )
    val themeKey = themeMode.ifBlank { "system" }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.settings_appearance_section),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                // iOS AppearanceSettingsView: footer → theme section → scale footer → scale section
                Text(
                    stringResource(R.string.settings_appearance_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                    modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
                )
                IosSectionHeader(stringResource(R.string.settings_appearance_section))
                IosGroupedSection {
                    themes.forEachIndexed { index, (key, labelRes) ->
                        IosCheckmarkRow(
                            title = stringResource(labelRes),
                            selected = themeKey == key,
                            onClick = {
                                scope.launch { graph.tokenStore.setAppTheme(if (key == "system") null else key) }
                            },
                            showDivider = index < themes.lastIndex,
                        )
                    }
                }

                Text(
                    stringResource(R.string.settings_interface_scale_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                    modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
                )
                IosSectionHeader(stringResource(R.string.settings_interface_scale))
                IosGroupedSection {
                    scales.forEachIndexed { index, (key, labelRes) ->
                        IosCheckmarkRow(
                            title = stringResource(labelRes),
                            selected = scale == key,
                            onClick = { scope.launch { graph.tokenStore.setInterfaceScalePreset(key) } },
                            showDivider = index < scales.lastIndex,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsRoute(
    graph: AppGraph,
    innerNav: NavController,
) {
    val context = LocalContext.current
    val repo = remember { ProfilePreferencesRepository(graph) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var prefs by remember { mutableStateOf(NotificationPrefs()) }
    var pushRegisterError by remember { mutableStateOf<String?>(null) }
    var pushRetryBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        prefs = repo.loadNotificationPrefs()
        pushRegisterError = graph.tokenStore.getFcmRegisterLastError()
    }

    fun save(next: NotificationPrefs) {
        val previous = prefs
        prefs = next
        scope.launch {
            runCatching { repo.saveNotificationPrefs(next) }
                .onFailure { e ->
                    prefs = previous
                    snackbar.showSnackbar(context.userFacingErrorMessage(e))
                }
        }
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.screen_notification_settings),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                IosGroupedSection {
                    IosFormToggleRow(
                        label = stringResource(R.string.settings_notif_push),
                        checked = prefs.pushNotifications,
                        onCheckedChange = { save(prefs.copy(pushNotifications = it)) },
                    )
                    IosFormToggleRow(
                        label = stringResource(R.string.settings_notif_booking),
                        checked = prefs.bookingReminders,
                        onCheckedChange = { save(prefs.copy(bookingReminders = it)) },
                    )
                    IosFormToggleRow(
                        label = stringResource(R.string.settings_notif_friends),
                        checked = prefs.friendActivity,
                        onCheckedChange = { save(prefs.copy(friendActivity = it)) },
                    )
                    IosFormToggleRow(
                        label = stringResource(R.string.settings_notif_messages),
                        checked = prefs.newMessages,
                        onCheckedChange = { save(prefs.copy(newMessages = it)) },
                        showDivider = false,
                    )
                }
                pushRegisterError?.takeIf { it.isNotBlank() }?.let { err ->
                    Spacer(Modifier.height(16.dp))
                    IosGroupedSection {
                        Text(
                            stringResource(R.string.settings_push_register_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                        Text(
                            err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        TextButton(
                            onClick = {
                                if (pushRetryBusy) return@TextButton
                                pushRetryBusy = true
                                scope.launch {
                                    runCatching {
                                        com.divehub.app.push.PushTokenRegistrar.syncCurrentTokenIfNeeded(graph)
                                    }
                                    pushRegisterError = graph.tokenStore.getFcmRegisterLastError()
                                    pushRetryBusy = false
                                }
                            },
                            enabled = !pushRetryBusy,
                            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                        ) {
                            Text(stringResource(R.string.settings_push_register_retry))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySettingsRoute(
    graph: AppGraph,
    innerNav: NavController,
) {
    val context = LocalContext.current
    val repo = remember { ProfilePreferencesRepository(graph) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var prefs by remember { mutableStateOf(PrivacyPrefs()) }
    var exporting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        prefs = repo.loadPrivacyPrefs()
    }

    fun save(next: PrivacyPrefs) {
        prefs = next
        scope.launch {
            runCatching { repo.savePrivacyPrefs(next) }
                .onFailure { e ->
                    // Reload token-store prefs — may still be ON after a location-upload
                    // failure (server share stays enabled; do not fake a rollback).
                    prefs = repo.loadPrivacyPrefs()
                    snackbar.showSnackbar(context.userFacingErrorMessage(e))
                }
                .onSuccess {
                    prefs = repo.loadPrivacyPrefs()
                }
        }
    }

    fun exportMyData() {
        if (exporting) return
        exporting = true
        scope.launch {
            runCatching {
                val body = graph.usersApi().exportMyData()
                val bytes = body.bytes()
                val file = File(context.cacheDir, "divehub-gdpr-export.json")
                file.writeBytes(bytes)
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
                ShareCompat.IntentBuilder(context)
                    .setType("application/json")
                    .setStream(uri)
                    .setChooserTitle(context.getString(R.string.settings_privacy_export_data))
                    .startChooser()
            }.onFailure { e ->
                snackbar.showSnackbar(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.settings_privacy_export_failed),
                )
            }
            exporting = false
        }
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.screen_privacy_settings),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                IosGroupedSection {
                    IosFormToggleRow(
                        label = stringResource(R.string.settings_privacy_location),
                        checked = prefs.shareLocation,
                        onCheckedChange = { save(prefs.copy(shareLocation = it)) },
                    )
                    IosFormToggleRow(
                        label = stringResource(R.string.settings_privacy_public_profile),
                        checked = prefs.publicProfile,
                        onCheckedChange = { save(prefs.copy(publicProfile = it)) },
                    )
                    IosFormToggleRow(
                        label = stringResource(R.string.settings_privacy_friend_search),
                        checked = prefs.showInFriendSearch,
                        onCheckedChange = { save(prefs.copy(showInFriendSearch = it)) },
                    )
                    IosFormToggleRow(
                        label = stringResource(R.string.settings_privacy_logbook),
                        checked = prefs.shareLogbook,
                        onCheckedChange = { save(prefs.copy(shareLogbook = it)) },
                        showDivider = false,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.settings_privacy_export_data_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))
                IosBorderedButton(
                    onClick = { exportMyData() },
                    enabled = !exporting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Text(stringResource(R.string.settings_privacy_export_data))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasurementUnitsRoute(
    graph: AppGraph,
    innerNav: NavController,
) {
    val repo = remember { ProfilePreferencesRepository(graph) }
    val scope = rememberCoroutineScope()
    var metric by remember { mutableStateOf(true) }
    var showUnitsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        metric = repo.loadMeasurementPrefs().metric
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.screen_measurement_units),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    stringResource(R.string.settings_units_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                    modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
                )
                IosGroupedSection {
                    IosCheckmarkRow(
                        title = stringResource(R.string.settings_units_metric),
                        selected = metric,
                        onClick = {
                            if (!metric) {
                                metric = true
                                scope.launch {
                                    repo.saveMeasurementPrefs(MeasurementPrefs(metric = true))
                                    showUnitsDialog = true
                                }
                            }
                        },
                    )
                    IosCheckmarkRow(
                        title = stringResource(R.string.settings_units_imperial),
                        selected = !metric,
                        onClick = {
                            if (metric) {
                                metric = false
                                scope.launch {
                                    repo.saveMeasurementPrefs(MeasurementPrefs(metric = false))
                                    showUnitsDialog = true
                                }
                            }
                        },
                        showDivider = false,
                    )
                }
            }
        }
    }

    if (showUnitsDialog) {
        AlertDialog(
            onDismissRequest = { showUnitsDialog = false },
            title = { Text(stringResource(R.string.settings_units_changed_title)) },
            text = { Text(stringResource(R.string.settings_units_changed_body)) },
            confirmButton = {
                TextButton(onClick = { showUnitsDialog = false }) {
                    Text(stringResource(R.string.common_ok))
                }
            },
        )
    }
}
