package com.divehub.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ScubaDiving
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.ui.Routes
import com.divehub.app.ui.components.DiveHubUserAvatar
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosInlineNavTitle
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.components.IosSettingsRow
import com.divehub.app.ui.main.SessionViewModel
import com.divehub.app.ui.main.diveHubIosScrollTabBarBottomInset
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.absoluteMediaUrl
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
private fun ProfileDivingInfoRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = iosSecondaryMutedTextColor(),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            color = iosLabelPrimaryColor(),
        )
    }
}

@Composable
private fun ProfileHeaderCard(user: UserDto, apiRoot: String) {
    val context = LocalContext.current
    val certCode = user.certificationLevel?.trim().orEmpty()
        .ifBlank { profileMapString(user.diverProfile, "certificationLevel") }
    val certLabel = certCode.takeIf { it.isNotBlank() }?.let {
        DiveProfileCatalogLabels.localizedCatalogLabel(context, it)
    }
    val isDiver = isDiverRole(user.role)

    IosGroupedSection {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DiveHubUserAvatar(
                avatarUrl = user.avatarUrl,
                apiRoot = apiRoot,
                size = IosDesign.AvatarSizeLarge,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    user.displayName(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                )
                Text(
                    profileRoleLabel(user.role),
                    style = MaterialTheme.typography.bodyMedium,
                    color = iosSecondaryMutedTextColor(),
                )
                if (isDiver && !certLabel.isNullOrBlank()) {
                    Text(
                        certLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = iosAccentLinkColor(),
                    )
                }
            }
        }
    }
}

@Composable
private fun profileRoleLabel(role: String?): String {
    val r = role?.trim()?.uppercase(Locale.ROOT).orEmpty()
    return when (r) {
        "DIVER_PRO", "DIVERPRO" -> stringResource(R.string.profile_role_diver_pro)
        "DIVER_BASIC", "DIVER", "" -> stringResource(R.string.profile_role_diver_basic)
        "INSTRUCTOR" -> stringResource(R.string.profile_role_instructor)
        "DIVE_CENTER_ADMIN" -> stringResource(R.string.profile_role_dive_center_admin)
        "SHOP_ADMIN" -> stringResource(R.string.profile_role_shop_admin)
        "SUPER_ADMIN" -> stringResource(R.string.profile_role_super_admin)
        else -> role?.trim().orEmpty().ifBlank { stringResource(R.string.profile_role_diver_basic) }
    }
}

private fun isDiverRole(role: String?): Boolean {
    val r = role?.trim()?.uppercase(Locale.ROOT).orEmpty()
    return r.isEmpty() || r == "DIVER" || r == "DIVER_BASIC" || r == "DIVER_PRO" || r == "DIVERPRO"
}

private fun profileMapString(map: Map<String, Any?>?, key: String): String {
    val raw = map?.get(key) ?: return ""
    return when (raw) {
        is String -> raw.trim()
        is Number -> raw.toString()
        else -> raw.toString().trim()
    }
}

private fun profileMapStringList(map: Map<String, Any?>?, key: String): List<String> {
    val raw = map?.get(key) ?: return emptyList()
    return when (raw) {
        is List<*> -> raw.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
        is String -> raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }
}

@Composable
private fun diverProfileInfoRows(user: UserDto): List<Pair<String, String>> {
    val context = LocalContext.current
    val dp = user.diverProfile
    val rows = mutableListOf<Pair<String, String>>()

    val handle = user.username?.trim().orEmpty()
        .ifBlank { profileMapString(dp, "username") }
    if (handle.isNotBlank()) {
        val display = if (handle.startsWith("@")) handle else "@$handle"
        rows += stringResource(R.string.onboarding_username) to display
    }

    val city = profileMapString(dp, "city")
    if (city.isNotBlank()) {
        rows += stringResource(R.string.profile_field_city) to city
    }

    val countryCode = user.countryCode?.trim().orEmpty()
        .ifBlank { profileMapString(dp, "countryCode") }
    if (countryCode.isNotBlank()) {
        val name = Locale.Builder()
            .setRegion(countryCode.uppercase(Locale.ROOT))
            .build()
            .displayCountry
            .ifBlank { countryCode }
        rows += stringResource(R.string.onboarding_country) to name
    }

    val certCode = user.certificationLevel?.trim().orEmpty()
        .ifBlank { profileMapString(dp, "certificationLevel") }
    if (certCode.isNotBlank()) {
        rows += stringResource(R.string.onboarding_certification_level) to
            DiveProfileCatalogLabels.localizedCatalogLabel(context, certCode)
    }

    val agencies = profileMapStringList(dp, "certifyingAgencies").ifEmpty {
        profileMapString(dp, "certifyingAgency")
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
    if (agencies.isNotEmpty()) {
        val text = agencies.joinToString(", ") { DiveProfileCatalogLabels.localizedCatalogLabel(context, it) }
        rows += stringResource(R.string.onboarding_agency) to text
    }

    val divesRange = profileMapString(dp, "totalDivesRange")
    if (divesRange.isNotBlank()) {
        rows += stringResource(R.string.profile_estimated_dives) to
            DiveProfileCatalogLabels.localizedCatalogLabel(context, divesRange)
    }

    val interests = profileMapStringList(dp, "diveInterests")
    if (interests.isNotEmpty()) {
        val text = interests.joinToString(", ") { DiveProfileCatalogLabels.localizedCatalogLabel(context, it) }
        rows += stringResource(R.string.onboarding_interests) to text
    }

    return rows
}

@Composable
private fun languageSummaryLabel(tag: String): String {
    val t = tag.trim().lowercase(Locale.ROOT)
    return when (t) {
        "", "system" -> stringResource(R.string.profile_language_system)
        "en" -> stringResource(R.string.onboarding_language_en)
        "ru" -> stringResource(R.string.onboarding_language_ru)
        "de" -> stringResource(R.string.onboarding_language_de)
        "es" -> stringResource(R.string.onboarding_language_es)
        "fr" -> stringResource(R.string.onboarding_language_fr)
        "zh" -> stringResource(R.string.onboarding_language_zh)
        "ar" -> stringResource(R.string.onboarding_language_ar)
        else -> t
    }
}

@Composable
private fun appearanceSummaryLabel(theme: String): String {
    return when (theme.trim().lowercase(Locale.ROOT)) {
        "light" -> stringResource(R.string.profile_appearance_light)
        "dark" -> stringResource(R.string.profile_appearance_dark)
        else -> stringResource(R.string.profile_appearance_system)
    }
}

@Composable
fun ProfileScreen(
    graph: AppGraph,
    sessionVm: SessionViewModel,
    user: UserDto?,
    innerNav: NavController,
    rootNav: NavController,
    onLoggedOut: () -> Unit,
) {
    val profileEntity = user.toProfileEntity()
    val scope = rememberCoroutineScope()
    val authRepo = remember { AuthRepository(graph) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleteConfirmInput by remember { mutableStateOf("") }
    var deleteCurrentPassword by remember { mutableStateOf("") }
    var deleteEmailCode by remember { mutableStateOf("") }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var unlinkProvider by remember { mutableStateOf<String?>(null) }
    var unlinkPassword by remember { mutableStateOf("") }
    var unlinkError by remember { mutableStateOf<String?>(null) }
    var unlinking by remember { mutableStateOf(false) }
    var apiRoot by remember { mutableStateOf("") }
    val languageTag by graph.tokenStore.appLanguageTagFlow.collectAsState(initial = "")
    val themeMode by graph.tokenStore.appThemeFlow.collectAsState(initial = "")

    LaunchedEffect(Unit) {
        apiRoot = graph.tokenStore.getRootBaseUrl()
    }

    val title = when (profileEntity) {
        is ProfileEntity.DiveCenter -> stringResource(R.string.dive_center_admin_title)
        is ProfileEntity.Diver -> stringResource(R.string.profile_title)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(iosChromePageBackground())
            .verticalScroll(rememberScrollState())
            .padding(bottom = diveHubIosScrollTabBarBottomInset()),
    ) {
        IosInlineNavTitle(title = title)

        if (user != null) {
            ProfileHeaderCard(user = user, apiRoot = apiRoot)
        } else {
            Text(
                stringResource(R.string.profile_loading),
                modifier = Modifier.padding(IosDesign.ScreenPadding),
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        if (user != null && isDiverRole(user.role)) {
            val divingRows = diverProfileInfoRows(user)
            if (divingRows.isNotEmpty()) {
                IosSectionHeader(stringResource(R.string.profile_section_diving))
                IosGroupedSection {
                    divingRows.forEachIndexed { index, (label, value) ->
                        if (index > 0) IosGroupedDivider()
                        ProfileDivingInfoRow(label = label, value = value)
                    }
                }
            }
        }

        val roleUpper = profileEntity.user?.role?.trim()?.uppercase(Locale.ROOT).orEmpty()
        val canOpenPartnerPortal = roleUpper == "DIVE_CENTER_ADMIN" ||
            roleUpper == "SUPER_ADMIN" ||
            roleUpper == "SHOP_ADMIN" ||
            roleUpper == "INSTRUCTOR"
        val canOpenDiveCenterAdmin = profileEntity is ProfileEntity.DiveCenter &&
            !profileEntity.diveCenterId.isNullOrBlank()

        if (canOpenDiveCenterAdmin || canOpenPartnerPortal) {
            IosSectionHeader(stringResource(R.string.profile_section_center))
            IosGroupedSection {
                if (canOpenDiveCenterAdmin) {
                    IosSettingsRow(
                        title = stringResource(R.string.profile_open_dive_center_admin),
                        onClick = { innerNav.navigate(InnerRoutes.DiveCenterAdminProfile) },
                    )
                    if (canOpenPartnerPortal) IosGroupedDivider()
                }
                if (canOpenPartnerPortal) {
                    IosSettingsRow(
                        title = stringResource(R.string.profile_open_partner_portal),
                        onClick = {
                            sessionVm.setPreferDiverShell(false)
                            innerNav.navigate(InnerRoutes.Home) { launchSingleTop = true }
                        },
                    )
                }
            }
        } else {
            IosSectionHeader(stringResource(R.string.profile_section_account))
            IosGroupedSection {
                IosSettingsRow(
                    title = stringResource(R.string.profile_edit_title),
                    leadingIcon = Icons.Default.Edit,
                    onClick = { innerNav.navigate(InnerRoutes.EditProfile) },
                )
                if (profileEntity is ProfileEntity.Diver) {
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.screen_certifications),
                        leadingIcon = Icons.Default.Description,
                        onClick = { innerNav.navigate(InnerRoutes.Certifications) },
                    )
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.screen_gear_profiles),
                        leadingIcon = Icons.Default.ScubaDiving,
                        onClick = { innerNav.navigate(InnerRoutes.GearProfiles) },
                    )
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.screen_my_bookings),
                        leadingIcon = Icons.Default.CalendarMonth,
                        onClick = { innerNav.navigate(InnerRoutes.MyBookings) },
                    )
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.screen_my_dive_site_contributions),
                        leadingIcon = Icons.Default.Place,
                        onClick = { innerNav.navigate(InnerRoutes.MyDiveSiteContributions) },
                    )
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.screen_achievements),
                        leadingIcon = Icons.Default.EmojiEvents,
                        onClick = { innerNav.navigate(InnerRoutes.Achievements) },
                    )
                }
            }
        }

        IosSectionHeader(stringResource(R.string.profile_section_settings))
        IosGroupedSection {
            IosSettingsRow(
                title = stringResource(R.string.profile_language_label),
                leadingIcon = Icons.Default.Language,
                trailingValue = languageSummaryLabel(languageTag),
                onClick = { innerNav.navigate(InnerRoutes.LanguageSettings) },
            )
            IosGroupedDivider()
            IosSettingsRow(
                title = stringResource(R.string.settings_appearance_section),
                leadingIcon = Icons.Default.BrightnessMedium,
                trailingValue = appearanceSummaryLabel(themeMode),
                onClick = { innerNav.navigate(InnerRoutes.AppearanceSettings) },
            )
            IosGroupedDivider()
            IosSettingsRow(
                title = stringResource(R.string.screen_notification_settings),
                leadingIcon = Icons.Default.NotificationsActive,
                onClick = { innerNav.navigate(InnerRoutes.NotificationSettings) },
            )
            IosGroupedDivider()
            IosSettingsRow(
                title = stringResource(R.string.screen_privacy_settings),
                leadingIcon = Icons.Default.Lock,
                onClick = { innerNav.navigate(InnerRoutes.PrivacySettings) },
            )
            IosGroupedDivider()
            IosSettingsRow(
                title = stringResource(R.string.screen_measurement_units),
                leadingIcon = Icons.Default.Straighten,
                onClick = { innerNav.navigate(InnerRoutes.MeasurementUnits) },
            )
            IosGroupedDivider()
            IosSettingsRow(
                title = stringResource(R.string.screen_help),
                leadingIcon = Icons.AutoMirrored.Filled.Help,
                onClick = { innerNav.navigate(InnerRoutes.Help) },
            )
        }

        Spacer(Modifier.height(12.dp))
        IosGroupedSection {
            IosSettingsRow(
                title = stringResource(R.string.profile_change_password),
                onClick = { rootNav.navigate(Routes.ChangePasswordVoluntary) },
            )
            if (user?.appleLinked == true) {
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.auth_oauth_unlink_apple),
                    tint = IosDesign.destructiveRed,
                    onClick = {
                        if (user.hasPassword != true) {
                            unlinkError = graph.application.getString(
                                R.string.auth_oauth_unlink_set_password_first,
                            )
                        } else {
                            unlinkProvider = "apple"
                            unlinkPassword = ""
                            unlinkError = null
                        }
                    },
                )
            }
            if (user?.googleLinked == true) {
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.auth_oauth_unlink_google),
                    tint = IosDesign.destructiveRed,
                    onClick = {
                        if (user.hasPassword != true) {
                            unlinkError = graph.application.getString(
                                R.string.auth_oauth_unlink_set_password_first,
                            )
                        } else {
                            unlinkProvider = "google"
                            unlinkPassword = ""
                            unlinkError = null
                        }
                    },
                )
            }
            IosGroupedDivider()
            IosSettingsRow(
                title = stringResource(R.string.profile_delete_account),
                tint = IosDesign.destructiveRed,
                onClick = {
                    deleteConfirmInput = ""
                    deleteCurrentPassword = ""
                    deleteEmailCode = ""
                    deleteError = null
                    showDeleteDialog = true
                },
            )
        }

        if (!unlinkError.isNullOrBlank() && unlinkProvider == null) {
            Text(
                text = unlinkError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
            )
        }

        if (!deleteError.isNullOrBlank()) {
            Text(
                text = deleteError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
            )
        }

        Spacer(Modifier.height(16.dp))
        IosGroupedSection {
            IosSettingsRow(
                title = stringResource(R.string.profile_logout),
                tint = IosDesign.destructiveRed,
                showChevron = false,
                onClick = {
                    scope.launch {
                        sessionVm.logout()
                        onLoggedOut()
                    }
                },
            )
        }
        Spacer(Modifier.height(32.dp))
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!deleting) showDeleteDialog = false
            },
            title = { Text(stringResource(R.string.profile_delete_dialog_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.profile_delete_dialog_message),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = deleteConfirmInput,
                        onValueChange = { deleteConfirmInput = it },
                        label = { Text(stringResource(R.string.profile_delete_dialog_confirm_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = deleteCurrentPassword,
                        onValueChange = { deleteCurrentPassword = it },
                        label = { Text(stringResource(R.string.profile_delete_dialog_password_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = deleteEmailCode,
                        onValueChange = { deleteEmailCode = it },
                        label = { Text(stringResource(R.string.profile_delete_dialog_email_code_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        enabled = !deleting,
                        onClick = {
                            scope.launch {
                                deleting = true
                                deleteError = null
                                try {
                                    authRepo.sendAccountDeleteCode()
                                    deleteError = null
                                } catch (e: Throwable) {
                                    deleteError = authRepo.parseErrorMessage(e)
                                } finally {
                                    deleting = false
                                }
                            }
                        },
                    ) {
                        Text(stringResource(R.string.profile_delete_dialog_send_code))
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.profile_delete_dialog_reauth_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !deleting &&
                        deleteConfirmInput.trim().uppercase() == "DELETE" &&
                        (deleteCurrentPassword.isNotBlank() || deleteEmailCode.isNotBlank()),
                    onClick = {
                        scope.launch {
                            deleting = true
                            deleteError = null
                            try {
                                authRepo.deleteMyAccount(
                                    currentPassword = deleteCurrentPassword,
                                    emailCode = deleteEmailCode,
                                )
                                sessionVm.logout()
                                showDeleteDialog = false
                                onLoggedOut()
                            } catch (e: Throwable) {
                                deleteError = authRepo.parseErrorMessage(e)
                            } finally {
                                deleting = false
                            }
                        }
                    },
                ) {
                    if (deleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.common_delete))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = { showDeleteDialog = false },
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    val pendingUnlink = unlinkProvider
    if (pendingUnlink != null) {
        val providerLabel = when (pendingUnlink) {
            "apple" -> "Apple"
            "google" -> "Google"
            else -> pendingUnlink
        }
        AlertDialog(
            onDismissRequest = {
                if (!unlinking) {
                    unlinkProvider = null
                    unlinkPassword = ""
                    unlinkError = null
                }
            },
            title = { Text(stringResource(R.string.auth_oauth_unlink_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(
                            R.string.auth_oauth_unlink_message,
                            providerLabel,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = unlinkPassword,
                        onValueChange = { unlinkPassword = it },
                        label = { Text(stringResource(R.string.profile_delete_dialog_password_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!unlinkError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = unlinkError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !unlinking && unlinkPassword.isNotBlank(),
                    onClick = {
                        scope.launch {
                            unlinking = true
                            unlinkError = null
                            try {
                                val updated = authRepo.unlinkOAuthProvider(
                                    provider = pendingUnlink,
                                    password = unlinkPassword,
                                )
                                sessionVm.onUserUpdated(updated)
                                unlinkProvider = null
                                unlinkPassword = ""
                            } catch (e: Throwable) {
                                unlinkError = authRepo.parseErrorMessage(e)
                            } finally {
                                unlinking = false
                            }
                        }
                    },
                ) {
                    if (unlinking) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.auth_oauth_unlink_confirm))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !unlinking,
                    onClick = {
                        unlinkProvider = null
                        unlinkPassword = ""
                        unlinkError = null
                    },
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
