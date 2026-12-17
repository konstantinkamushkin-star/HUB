package com.divehub.app.ui.auth

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.localization.diverFallbackLabel
import com.divehub.app.ui.Routes
import com.divehub.app.ui.localization.ProvidePreviewLayoutDirection
import com.divehub.app.ui.localization.previewStringResource
import com.divehub.app.ui.localization.stringForLanguageTag
import com.divehub.app.ui.components.IosFormSheetScaffold
import com.divehub.app.ui.profile.DiveProfileCatalog
import com.divehub.app.ui.profile.DiveProfileCatalogLabels
import com.divehub.app.ui.theme.IosDesign
import kotlinx.coroutines.launch
import java.util.Locale

private fun suggestUsername(email: String, userId: String): String {
    val local = email.substringBefore('@')
        .replace(Regex("[^a-zA-Z0-9._-]"), "")
        .take(30)
    if (local.length >= 3) return local
    return "diver_${userId.take(8)}"
}

private fun isoCountries(displayLocale: Locale): List<Pair<String, String>> =
    Locale.getISOCountries()
        .map { code -> code to Locale("", code).getDisplayCountry(displayLocale).ifBlank { code } }
        .sortedBy { it.second.lowercase(displayLocale) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileOnboardingRoute(nav: NavHostController, graph: AppGraph) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val repo = remember { AuthRepository(graph) }
    val langTag by graph.tokenStore.appLanguageTagFlow.collectAsStateWithLifecycle(initialValue = "")
    val effectiveLang = langTag.ifBlank { "ru" }
    val displayLocale = remember(effectiveLang) {
        Locale.forLanguageTag(effectiveLang)
    }

    var step by remember { mutableIntStateOf(0) }
    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var countryCode by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var showCountrySheet by remember { mutableStateOf(false) }
    var showCertSheet by remember { mutableStateOf(false) }
    var showDivesRangeSheet by remember { mutableStateOf(false) }
    var countryQuery by remember { mutableStateOf("") }

    var certLevel by remember { mutableStateOf("") }
    var selectedAgencies by remember { mutableStateOf(setOf<String>()) }
    var divesRange by remember { mutableStateOf("") }
    var selectedInterests by remember { mutableStateOf(setOf<String>()) }
    var selectedEquipment by remember { mutableStateOf(setOf<String>()) }
    var userEmail by remember { mutableStateOf("") }
    var userId by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var aborting by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    val privacy = remember {
        mutableStateMapOf(
            "showProfilePhoto" to true,
            "showCertificationLevel" to true,
            "showNumberOfDives" to true,
            "showLocation" to true,
            "showLastDive" to false,
            "showEquipment" to false,
            "showBuddySearchStatus" to true,
            "showLogbook" to false,
            "showContactOptions" to false,
        )
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> photoUri = uri }

    LaunchedEffect(Unit) {
        val u = repo.cachedUser() ?: return@LaunchedEffect
        userEmail = u.email
        userId = u.id
        val dp = u.diverProfile
        displayName = (dp?.get("displayName") as? String)?.trim().orEmpty()
            .ifBlank { u.displayName() }
        username = u.username?.trim().orEmpty()
            .ifBlank { (dp?.get("username") as? String)?.trim().orEmpty() }
            .ifBlank { suggestUsername(u.email, u.id) }
        countryCode = u.countryCode?.trim().orEmpty()
        city = (dp?.get("city") as? String)?.trim().orEmpty()
        certLevel = (dp?.get("certificationLevel") as? String)?.trim().orEmpty()
        @Suppress("UNCHECKED_CAST")
        val agencies = (dp?.get("certifyingAgencies") as? List<String>)?.toSet()
        selectedAgencies = when {
            !agencies.isNullOrEmpty() -> agencies
            else -> {
                val legacy = (dp?.get("certifyingAgency") as? String)?.trim().orEmpty()
                if (legacy.isEmpty()) emptySet()
                else legacy.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            }
        }
        divesRange = (dp?.get("totalDivesRange") as? String)?.trim().orEmpty()
        @Suppress("UNCHECKED_CAST")
        selectedInterests = (dp?.get("diveInterests") as? List<String>)?.toSet() ?: emptySet()
        @Suppress("UNCHECKED_CAST")
        selectedEquipment = (dp?.get("ownEquipment") as? List<String>)?.toSet() ?: emptySet()
        @Suppress("UNCHECKED_CAST")
        val p = dp?.get("privacy") as? Map<String, Any?>
        p?.forEach { (k, v) ->
            when (v) {
                is Boolean -> privacy[k] = v
                is Number -> privacy[k] = v.toInt() != 0
            }
        }
    }

    fun splitName(raw: String): Pair<String, String> {
        val p = raw.trim().split(Regex("\\s+"), limit = 2).map { it.trim() }.filter { it.isNotEmpty() }
        val first = p.firstOrNull() ?: diverFallbackLabel()
        val last = p.getOrNull(1) ?: first
        return first to last
    }

    fun isValidUsername(raw: String): Boolean {
        val u = raw.trim().replace("@", "")
        return u.matches(Regex("^[a-z0-9_]{3,30}$"))
    }

    fun resolvedUsername(): String {
        val manual = username.trim().replace("@", "")
        if (manual.length >= 3) return manual.take(30)
        if (userId.isNotBlank()) return suggestUsername(userEmail, userId)
        return "diver_user"
    }

    fun abortToLogin() {
        if (saving || aborting) return
        aborting = true
        scope.launch {
            runCatching { repo.abortIncompleteSignup() }
            runCatching { repo.logout() }
            nav.navigate(Routes.Login) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
            aborting = false
        }
    }

    BackHandler(enabled = !saving && !aborting) {
        abortToLogin()
    }

    fun toggleAgency(code: String, on: Boolean) {
        selectedAgencies = when {
            code == "NONE_YET" -> if (on) setOf("NONE_YET") else selectedAgencies - "NONE_YET"
            on -> (selectedAgencies - "NONE_YET") + code
            else -> selectedAgencies - code
        }
    }

    fun countryLabel(code: String): String {
        if (code.isBlank()) return "—"
        val name = Locale("", code).getDisplayCountry(displayLocale).ifBlank { code }
        return "$name ($code)"
    }

    val countries = remember(displayLocale) { isoCountries(displayLocale) }
    val filteredCountries = remember(countryQuery, countries) {
        val q = countryQuery.trim()
        if (q.isEmpty()) countries
        else countries.filter { (code, name) ->
            name.contains(q, ignoreCase = true) || code.contains(q, ignoreCase = true)
        }
    }

    ProvidePreviewLayoutDirection(effectiveLang) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = IosDesign.Profile.pageBackground,
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { abortToLogin() },
                    enabled = !saving && !aborting,
                ) {
                    Text(previewStringResource(effectiveLang, R.string.common_cancel))
                }
                Text(
                    previewStringResource(effectiveLang, R.string.onboarding_profile_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(72.dp))
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    0 to R.string.onboarding_step_basics,
                    1 to R.string.onboarding_step_diving,
                    2 to R.string.onboarding_step_privacy,
                ).forEach { (idx, labelRes) ->
                    OnboardingStepChip(
                        title = previewStringResource(effectiveLang,labelRes),
                        selected = step == idx,
                        onClick = {
                            formError = null
                            step = idx
                        },
                    )
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (step) {
                    0 -> {
                        OnboardingFormCard {
                            OnboardingLabeledField(
                                label = previewStringResource(effectiveLang, R.string.onboarding_display_name_optional),
                                value = displayName,
                                onValueChange = { displayName = it },
                            )
                            OnboardingFormDivider()
                            OnboardingLabeledField(
                                label = previewStringResource(effectiveLang, R.string.onboarding_username),
                                value = username,
                                onValueChange = { username = it },
                                singleLine = true,
                            )
                            OnboardingFormDivider()
                            OnboardingPickerRow(
                                label = previewStringResource(effectiveLang, R.string.onboarding_country),
                                value = countryLabel(countryCode),
                                isPlaceholder = countryCode.isBlank(),
                                onClick = { showCountrySheet = true },
                            )
                            OnboardingFormDivider()
                            OnboardingLabeledField(
                                label = previewStringResource(effectiveLang, R.string.onboarding_city_optional),
                                value = city,
                                onValueChange = { city = it },
                                singleLine = true,
                            )
                            OnboardingFormDivider()
                            OnboardingPickerRow(
                                label = previewStringResource(effectiveLang, R.string.onboarding_photo),
                                value = if (photoUri != null) {
                                    previewStringResource(effectiveLang, R.string.onboarding_pick_photo)
                                } else {
                                    "—"
                                },
                                isPlaceholder = photoUri == null,
                                trailing = {
                                    if (photoUri != null) {
                                        AsyncImage(
                                            model = photoUri,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape),
                                            contentScale = ContentScale.Crop,
                                        )
                                        Spacer(Modifier.size(6.dp))
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                },
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                        }
                        Button(
                            onClick = {
                                formError = null
                                if (displayName.trim().length < 2) {
                                    formError = stringForLanguageTag(
                                        context,
                                        effectiveLang,
                                        R.string.onboarding_err_display_name_short,
                                    )
                                    return@Button
                                }
                                if (!isValidUsername(username)) {
                                    formError = stringForLanguageTag(
                                        context,
                                        effectiveLang,
                                        R.string.onboarding_username_invalid_format,
                                    )
                                    return@Button
                                }
                                if (countryCode.isBlank()) {
                                    formError = stringForLanguageTag(
                                        context,
                                        effectiveLang,
                                        R.string.onboarding_err_country_required,
                                    )
                                    return@Button
                                }
                                step = 1
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(previewStringResource(effectiveLang,R.string.onboarding_continue)) }
                        formError?.let { OnboardingInlineError(it) }
                    }
                    1 -> {
                        OnboardingFormCard {
                            OnboardingPickerRow(
                                label = previewStringResource(effectiveLang, R.string.onboarding_certification_level),
                                value = if (certLevel.isBlank()) {
                                    "—"
                                } else {
                                    onboardingCatalogLabel(effectiveLang, certLevel)
                                },
                                isPlaceholder = certLevel.isBlank(),
                                onClick = { showCertSheet = true },
                            )
                            OnboardingFormDivider()
                            OnboardingPickerRow(
                                label = previewStringResource(effectiveLang, R.string.onboarding_dive_count_range),
                                value = if (divesRange.isBlank()) {
                                    "—"
                                } else {
                                    onboardingCatalogLabel(effectiveLang, divesRange)
                                },
                                isPlaceholder = divesRange.isBlank(),
                                onClick = { showDivesRangeSheet = true },
                            )
                        }
                        OnboardingSectionHeader(previewStringResource(effectiveLang, R.string.onboarding_agency))
                        Text(
                            previewStringResource(effectiveLang, R.string.onboarding_agency_exclusive_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = IosDesign.Profile.secondaryLabel,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        OnboardingFormCard {
                            DiveProfileCatalog.certifyingAgencies.forEachIndexed { index, agency ->
                                if (index > 0) OnboardingFormDivider()
                                OnboardingToggleRow(
                                    label = onboardingCatalogLabel(effectiveLang, agency),
                                    checked = selectedAgencies.contains(agency),
                                    onCheckedChange = { toggleAgency(agency, it) },
                                )
                            }
                        }
                        OnboardingSectionHeader(previewStringResource(effectiveLang, R.string.onboarding_interests))
                        OnboardingFormCard {
                            DiveProfileCatalog.diveInterests.forEachIndexed { index, key ->
                                if (index > 0) OnboardingFormDivider()
                                OnboardingToggleRow(
                                    label = onboardingCatalogLabel(effectiveLang, key),
                                    checked = selectedInterests.contains(key),
                                    onCheckedChange = { on ->
                                        selectedInterests = if (on) selectedInterests + key else selectedInterests - key
                                    },
                                )
                            }
                        }
                        OnboardingSectionHeader(previewStringResource(effectiveLang, R.string.onboarding_equipment))
                        OnboardingFormCard {
                            DiveProfileCatalog.equipmentKeys.forEachIndexed { index, key ->
                                if (index > 0) OnboardingFormDivider()
                                OnboardingToggleRow(
                                    label = onboardingCatalogLabel(effectiveLang, key),
                                    checked = selectedEquipment.contains(key),
                                    onCheckedChange = { on ->
                                        selectedEquipment = if (on) selectedEquipment + key else selectedEquipment - key
                                    },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextFieldLikeButton(
                                label = previewStringResource(effectiveLang,R.string.common_back),
                                onClick = { step = 0 },
                            )
                            Button(
                                onClick = {
                                    formError = null
                                    when {
                                        certLevel.isBlank() -> formError = stringForLanguageTag(
                                            context,
                                            effectiveLang,
                                            R.string.onboarding_err_cert_required,
                                        )
                                        selectedAgencies.isEmpty() -> formError = stringForLanguageTag(
                                            context,
                                            effectiveLang,
                                            R.string.onboarding_err_agency_required,
                                        )
                                        divesRange.isBlank() -> formError = stringForLanguageTag(
                                            context,
                                            effectiveLang,
                                            R.string.onboarding_err_dives_range_required,
                                        )
                                        else -> step = 2
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(previewStringResource(effectiveLang,R.string.onboarding_continue)) }
                        }
                        TextButton(
                            onClick = {
                                selectedInterests = emptySet()
                                selectedEquipment = emptySet()
                                step = 2
                            },
                        ) { Text(previewStringResource(effectiveLang,R.string.onboarding_skip_optional_fields)) }
                        formError?.let { OnboardingInlineError(it) }
                    }
                    else -> {
                        OnboardingFormCard {
                            Text(
                                previewStringResource(effectiveLang, R.string.onboarding_privacy_intro),
                                style = MaterialTheme.typography.bodySmall,
                                color = IosDesign.Profile.secondaryLabel,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                        OnboardingFormCard {
                            val privacyRows = listOf(
                                R.string.onboarding_privacy_profile_photo to "showProfilePhoto",
                                R.string.onboarding_privacy_certification to "showCertificationLevel",
                                R.string.onboarding_privacy_dive_count to "showNumberOfDives",
                                R.string.onboarding_privacy_location to "showLocation",
                                R.string.onboarding_privacy_last_dive to "showLastDive",
                                R.string.onboarding_privacy_equipment to "showEquipment",
                                R.string.onboarding_privacy_buddy_status to "showBuddySearchStatus",
                                R.string.onboarding_privacy_logbook to "showLogbook",
                                R.string.onboarding_privacy_contact_options to "showContactOptions",
                            )
                            privacyRows.forEachIndexed { index, (labelRes, key) ->
                                if (index > 0) OnboardingFormDivider()
                                OnboardingToggleRow(
                                    label = previewStringResource(effectiveLang, labelRes),
                                    checked = privacy[key] == true,
                                    onCheckedChange = { privacy[key] = it },
                                )
                            }
                        }
                        Button(
                            onClick = {
                                if (saving) return@Button
                                formError = null
                                if (!isValidUsername(username)) {
                                    formError = stringForLanguageTag(
                                        context,
                                        effectiveLang,
                                        R.string.onboarding_username_invalid_format,
                                    )
                                    return@Button
                                }
                                saving = true
                                scope.launch {
                                    runCatching {
                                        var avatarUrl: String? = null
                                        photoUri?.let { uri ->
                                            avatarUrl = repo.uploadAvatar(context, uri)
                                        }
                                        val dn = displayName.trim().ifBlank { diverFallbackLabel() }
                                        val (fn, ln) = splitName(dn)
                                        val noneOnly = selectedAgencies == setOf("NONE_YET")
                                        val realAgencies = selectedAgencies.filter { it != "NONE_YET" }.sorted()
                                        val legacyAgency = when {
                                            noneOnly -> "NONE_YET"
                                            realAgencies.isEmpty() -> null
                                            else -> realAgencies.joinToString(",")
                                        }
                                        // Nested diverProfile.privacy is stripped on PATCH /auth/me —
                                        // route field-visibility through PATCH .../settings/privacy.
                                        val dp = linkedMapOf<String, Any?>(
                                            "displayName" to dn,
                                            "username" to resolvedUsername(),
                                            "city" to city.trim().takeIf { it.isNotEmpty() },
                                            "certificationLevel" to certLevel,
                                            "certifyingAgency" to legacyAgency,
                                            "certifyingAgencies" to selectedAgencies.sorted().takeIf { it.isNotEmpty() },
                                            "noCertYet" to noneOnly,
                                            "totalDivesRange" to divesRange,
                                            "diveInterests" to selectedInterests.sorted().takeIf { it.isNotEmpty() },
                                            "ownEquipment" to selectedEquipment.sorted().takeIf { it.isNotEmpty() },
                                            "onboardingCompleted" to true,
                                        )
                                        repo.updateProfile(
                                            firstName = fn,
                                            lastName = ln,
                                            avatarUrl = avatarUrl,
                                            countryCode = countryCode.trim(),
                                            diverProfile = dp,
                                        )
                                        val prefsRepo = com.divehub.app.data.ProfilePreferencesRepository(graph)
                                        val prefs = prefsRepo.loadPrivacyPrefs()
                                        val profilePrivacy = privacy
                                            .mapNotNull { (k, v) -> v?.let { k to it } }
                                            .toMap()
                                        if (profilePrivacy.isNotEmpty()) {
                                            prefsRepo.saveProfilePrivacyFlags(
                                                profilePrivacy = profilePrivacy,
                                                expectedRev = prefs.privacySettingsRev,
                                            )
                                        }
                                    }.onSuccess {
                                        nav.navigate(Routes.Main) {
                                            popUpTo(Routes.ProfileOnboarding) { inclusive = true }
                                        }
                                    }.onFailure { e ->
                                        formError = repo.parseErrorMessage(e)
                                        saving = false
                                    }
                                }
                            },
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (saving) {
                                CircularProgressIndicator(Modifier.size(22.dp))
                            } else {
                                Text(previewStringResource(effectiveLang,R.string.onboarding_save_continue))
                            }
                        }
                        formError?.let { OnboardingInlineError(it) }
                    }
                }
            }
        }
    }

    if (showCountrySheet) {
        IosFormSheetScaffold(
            title = previewStringResource(effectiveLang, R.string.onboarding_country),
            onDismiss = {
                showCountrySheet = false
                countryQuery = ""
            },
            cancelLabel = previewStringResource(effectiveLang, R.string.common_cancel),
            searchQuery = countryQuery,
            onSearchQueryChange = { countryQuery = it },
            searchPlaceholder = previewStringResource(effectiveLang, R.string.onboarding_country_search),
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                items(filteredCountries, key = { it.first }) { (code, name) ->
                    IosPickerListRow(
                        primary = name,
                        secondary = code,
                        onClick = {
                            countryCode = code
                            showCountrySheet = false
                            countryQuery = ""
                        },
                    )
                }
            }
        }
    }

    if (showCertSheet) {
        val certOptions = remember(effectiveLang, certLevel) {
            DiveProfileCatalog.certificationLevelsForPicker(certLevel).map { code ->
                code to catalogLabelForLanguage(context, effectiveLang, code)
            }
        }
        OnboardingChoiceSheet(
            title = previewStringResource(effectiveLang, R.string.onboarding_certification_level),
            cancelLabel = previewStringResource(effectiveLang, R.string.common_cancel),
            options = certOptions,
            selectedCode = certLevel,
            onSelect = { certLevel = it },
            onDismiss = { showCertSheet = false },
        )
    }

    if (showDivesRangeSheet) {
        val rangeOptions = remember(effectiveLang) {
            DiveProfileCatalog.diveCountRanges.map { code ->
                code to catalogLabelForLanguage(context, effectiveLang, code)
            }
        }
        OnboardingChoiceSheet(
            title = previewStringResource(effectiveLang, R.string.onboarding_dive_count_range),
            cancelLabel = previewStringResource(effectiveLang, R.string.common_cancel),
            options = rangeOptions,
            selectedCode = divesRange,
            onSelect = { divesRange = it },
            onDismiss = { showDivesRangeSheet = false },
        )
    }
    }
}

private fun onboardingCatalogResId(code: String): Int? = when (code) {
    "TRY_SCUBA" -> R.string.onboarding_opt_try_scuba
    "OPEN_WATER" -> R.string.onboarding_opt_open_water
    "ADVANCED_OPEN_WATER" -> R.string.onboarding_opt_advanced_open_water
    "RESCUE" -> R.string.onboarding_opt_rescue
    "DIVEMASTER" -> R.string.onboarding_opt_divemaster
    "INSTRUCTOR" -> R.string.onboarding_opt_instructor
    "NITROX" -> R.string.onboarding_opt_nitrox
    "ADVANCED_NITROX" -> R.string.onboarding_opt_advanced_nitrox
    "DECO_PROCEDURES" -> R.string.onboarding_opt_deco_procedures
    "EXTENDED_RANGE" -> R.string.onboarding_opt_extended_range
    "TRIMIX" -> R.string.onboarding_opt_trimix
    "ADVANCED_TRIMIX" -> R.string.onboarding_opt_advanced_trimix
    "DEEP_TRIMIX" -> R.string.onboarding_opt_deep_trimix
    "TECHNICAL" -> R.string.onboarding_opt_technical
    "FREEDIVER" -> R.string.onboarding_opt_freediver
    "NONE_YET" -> R.string.onboarding_opt_none_yet
    "OTHER" -> R.string.onboarding_catalog_other
    "0" -> R.string.onboarding_opt_range_0
    "1_10" -> R.string.onboarding_opt_range_1_10
    "11_25" -> R.string.onboarding_opt_range_11_25
    "26_50" -> R.string.onboarding_opt_range_26_50
    "51_100" -> R.string.onboarding_opt_range_51_100
    "100_PLUS" -> R.string.onboarding_opt_range_100_plus
    "WRECK" -> R.string.onboarding_interest_wreck
    "DRIFT" -> R.string.onboarding_interest_drift
    "NIGHT" -> R.string.onboarding_interest_night
    "CAVE" -> R.string.onboarding_interest_cave
    "PHOTOGRAPHY" -> R.string.onboarding_interest_photography
    "VIDEOGRAPHY" -> R.string.onboarding_interest_videography
    "MACRO" -> R.string.onboarding_interest_macro
    "BIG_ANIMALS" -> R.string.onboarding_interest_big_animals
    "FREEDIVING" -> R.string.onboarding_interest_freediving
    "COLD_WATER" -> R.string.onboarding_interest_cold_water
    "CORAL_REEFS" -> R.string.onboarding_interest_coral_reefs
    "BCD" -> R.string.onboarding_equip_bcd
    "REGULATOR" -> R.string.onboarding_equip_regulator
    "COMPUTER" -> R.string.onboarding_equip_computer
    "MASK_FINS_SNORKEL" -> R.string.onboarding_equip_mask_fins_snorkel
    "WETSUIT_DRY_SUIT" -> R.string.onboarding_equip_wetsuit_dry_suit
    "TORCH" -> R.string.onboarding_equip_torch
    "CAMERA" -> R.string.onboarding_equip_camera
    else -> null
}

private fun catalogLabelForLanguage(context: android.content.Context, languageTag: String, code: String): String {
    val resId = onboardingCatalogResId(code)
    return if (resId != null) {
        stringForLanguageTag(context, languageTag, resId)
    } else {
        DiveProfileCatalogLabels.englishCatalogValue(code)
    }
}

@Composable
private fun onboardingCatalogLabel(languageTag: String, code: String): String {
    val resId = onboardingCatalogResId(code)
    return if (resId != null) {
        previewStringResource(languageTag, resId)
    } else {
        DiveProfileCatalogLabels.englishCatalogValue(code)
    }
}

@Composable
private fun OnboardingInlineError(message: String) {
    Text(
        text = message,
        color = Color(0xFFFF3B30),
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, start = 4.dp, end = 4.dp),
    )
}

@Composable
private fun OnboardingSectionHeader(title: String) {
    Text(
        title.uppercase(Locale.getDefault()),
        style = MaterialTheme.typography.labelMedium,
        color = IosDesign.Profile.secondaryLabel,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp),
    )
}

@Composable
private fun OnboardingFormCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = IosDesign.CardCorner,
        colors = CardDefaults.cardColors(containerColor = IosDesign.Profile.groupedCard),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            content = content,
        )
    }
}

@Composable
private fun OnboardingFormDivider() {
    HorizontalDivider(color = IosDesign.Explore.segmentTrack)
}

@Composable
private fun OnboardingLabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = false,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = IosDesign.Profile.secondaryLabel)
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = singleLine,
            textStyle = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun OnboardingPickerRow(
    label: String,
    value: String,
    isPlaceholder: Boolean,
    onClick: () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                trailing?.invoke()
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isPlaceholder) {
                        IosDesign.Profile.secondaryLabel
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = IosDesign.Profile.secondaryLabel,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun OnboardingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun IosPickerListRow(
    primary: String,
    secondary: String? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(IosDesign.Profile.groupedCard)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                primary,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            when {
                selected -> Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = IosDesign.Explore.filterActiveBlue,
                )
                secondary != null -> Text(
                    secondary,
                    color = IosDesign.Profile.secondaryLabel,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 16.dp),
            thickness = 0.5.dp,
            color = IosDesign.Explore.segmentTrack,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OnboardingChoiceSheet(
    title: String,
    cancelLabel: String,
    options: List<Pair<String, String>>,
    selectedCode: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    IosFormSheetScaffold(
        title = title,
        onDismiss = onDismiss,
        cancelLabel = cancelLabel,
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            items(options, key = { it.first }) { (code, label) ->
                IosPickerListRow(
                    primary = label,
                    selected = selectedCode == code,
                    onClick = {
                        onSelect(code)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun OnboardingStepChip(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(50)
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) primary else MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else IosDesign.Explore.segmentTrack)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun OutlinedTextFieldLikeButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label) }
}
