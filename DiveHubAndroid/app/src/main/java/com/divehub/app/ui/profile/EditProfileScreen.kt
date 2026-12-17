package com.divehub.app.ui.profile

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.divehub.app.ui.components.YmdDateField
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.ui.components.DiveHubUserAvatar
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.ProfileAvatarPresets
import com.divehub.app.ui.main.SessionViewModel
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.ui.util.fileProviderImageUri
import java.io.File
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileRoute(
    graph: AppGraph,
    innerNav: NavController,
    sessionVm: SessionViewModel,
) {
    val user by sessionVm.user.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { AuthRepository(graph) }
    val snackbar = remember { SnackbarHostState() }
    var saving by remember { mutableStateOf(false) }
    var apiRoot by remember { mutableStateOf("") }
    var showAvatarSheet by remember { mutableStateOf(false) }

    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("en") }
    var avatarUrl by remember { mutableStateOf("") }
    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingEmailVerification by remember { mutableStateOf<String?>(null) }
    var emailVerificationCode by remember { mutableStateOf("") }

    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var countryCode by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var certLevel by remember { mutableStateOf("") }
    var divesRange by remember { mutableStateOf("") }
    var selectedAgencies by remember { mutableStateOf(setOf<String>()) }
    var selectedInterests by remember { mutableStateOf(setOf<String>()) }
    var selectedEquipment by remember { mutableStateOf(setOf<String>()) }

    var emergencyName by remember { mutableStateOf("") }
    var emergencyPhone by remember { mutableStateOf("") }
    var medicalNotes by remember { mutableStateOf("") }
    var insuranceStatus by remember { mutableStateOf("") }
    var insuranceExpiry by remember { mutableStateOf("") }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var cropSource by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            cropSource = uri
            showAvatarSheet = false
        }
    }

    val takePicture = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { ok ->
        if (ok) {
            pendingCameraUri?.let {
                cropSource = it
                showAvatarSheet = false
            }
        }
        pendingCameraUri = null
    }

    val cameraPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            val f = File(ctx.cacheDir, "avatar_camera_${System.currentTimeMillis()}.jpg")
            val u = fileProviderImageUri(ctx, f)
            pendingCameraUri = u
            takePicture.launch(u)
        }
    }

    fun launchCamera() {
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            val f = File(ctx.cacheDir, "avatar_camera_${System.currentTimeMillis()}.jpg")
            val u = fileProviderImageUri(ctx, f)
            pendingCameraUri = u
            takePicture.launch(u)
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(Unit) {
        apiRoot = graph.tokenStore.getRootBaseUrl()
    }

    LaunchedEffect(user) {
        val u = user ?: return@LaunchedEffect
        first = u.firstName.orEmpty()
        last = u.lastName.orEmpty()
        email = u.email
        phone = u.phone.orEmpty()
        bio = u.bio.orEmpty()
        language = u.language?.trim()?.ifBlank { null } ?: "en"
        avatarUrl = u.avatarUrl.orEmpty()
        pickedPhotoUri = null
        val pending = u.pendingEmail?.trim().orEmpty()
        pendingEmailVerification = pending.takeIf {
            it.isNotEmpty() && !it.equals(u.email, ignoreCase = true)
        }
        if (pendingEmailVerification == null) {
            emailVerificationCode = ""
        }
        val dp = u.diverProfile
        displayName = (dp?.get("displayName") as? String)?.trim().orEmpty()
        // Username lives on UserDto; diverProfile copy is often missing after older clients.
        username = u.username?.trim().orEmpty()
            .ifBlank { (dp?.get("username") as? String)?.trim().orEmpty() }
        countryCode = u.countryCode?.trim().orEmpty()
            .ifBlank { (dp?.get("countryCode") as? String).orEmpty() }
        city = (dp?.get("city") as? String)?.trim().orEmpty()
        certLevel = (dp?.get("certificationLevel") as? String)?.trim().orEmpty()
        divesRange = (dp?.get("totalDivesRange") as? String)?.trim().orEmpty()
        selectedAgencies = ((dp?.get("certifyingAgencies") as? List<*>)?.mapNotNull { it as? String }?.toSet()
            ?: (dp?.get("certifyingAgency") as? String)?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
            ?: emptySet())
        selectedInterests = ((dp?.get("diveInterests") as? List<*>)?.mapNotNull { it as? String }?.toSet() ?: emptySet())
        selectedEquipment = ((dp?.get("ownEquipment") as? List<*>)?.mapNotNull { it as? String }?.toSet() ?: emptySet())
        @Suppress("UNCHECKED_CAST")
        val emergency = dp?.get("emergency") as? Map<String, Any?>
        emergencyName = (emergency?.get("emergencyContactName") as? String)?.trim().orEmpty()
        emergencyPhone = (emergency?.get("emergencyContactPhone") as? String)?.trim().orEmpty()
        medicalNotes = (emergency?.get("medicalNotes") as? String)?.trim().orEmpty()
        insuranceStatus = (emergency?.get("insuranceStatus") as? String)?.trim().orEmpty()
        insuranceExpiry = (emergency?.get("insuranceExpiryDate") as? String)?.trim().orEmpty()
    }

    cropSource?.let { source ->
        AvatarCropDialog(
            sourceUri = source,
            onCancel = { cropSource = null },
            onCropped = { cropped ->
                cropSource = null
                pickedPhotoUri = cropped
            },
        )
    }

    if (showAvatarSheet) {
        ProfileAvatarPickerSheet(
            selectedPresetUrl = if (pickedPhotoUri == null) avatarUrl else null,
            onSelectPreset = { item ->
                pickedPhotoUri = null
                avatarUrl = item.avatarUrlValue
                showAvatarSheet = false
            },
            onPickPhoto = {
                photoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onTakePhoto = { launchCamera() },
            onDismiss = { showAvatarSheet = false },
        )
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.profile_edit_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
            )
            if (user == null) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(48.dp))
                    CircularProgressIndicator()
                }
                return@Scaffold
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
            Text(stringResource(R.string.onboarding_step_basics), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(16.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .clickable { showAvatarSheet = true },
                ) {
                    if (pickedPhotoUri != null) {
                        AsyncImage(
                            model = pickedPhotoUri,
                            contentDescription = stringResource(R.string.profile_edit_avatar_accessibility),
                            modifier = Modifier
                                .size(108.dp)
                                .align(Alignment.TopStart)
                                .clip(CircleShape)
                                .border(2.5.dp, IosDesign.Explore.filterActiveBlue, CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        DiveHubUserAvatar(
                            avatarUrl = avatarUrl,
                            apiRoot = apiRoot,
                            size = 108.dp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .border(2.5.dp, IosDesign.Explore.filterActiveBlue, CircleShape),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(IosDesign.Explore.filterActiveBlue),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.PhotoCamera,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.profile_edit_change_photo),
                    color = iosAccentLinkColor(),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.clickable { showAvatarSheet = true },
                )
            }

            Spacer(Modifier.height(20.dp))
            OutlinedTextField(value = first, onValueChange = { first = it }, label = { Text(stringResource(R.string.profile_edit_first_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = last, onValueChange = { last = it }, label = { Text(stringResource(R.string.profile_edit_last_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text(stringResource(R.string.profile_edit_email)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(stringResource(R.string.profile_edit_phone)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = bio, onValueChange = { bio = it }, label = { Text(stringResource(R.string.profile_edit_bio)) }, minLines = 2, modifier = Modifier.fillMaxWidth())

            val pendingEmail = pendingEmailVerification
            if (pendingEmail != null) {
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.profile_edit_email_change_verify_header),
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.profile_edit_email_change_verify_footer, pendingEmail),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = emailVerificationCode,
                    onValueChange = { emailVerificationCode = it },
                    label = { Text(stringResource(R.string.profile_edit_email_change_code_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val code = emailVerificationCode.trim()
                        if (code.isEmpty()) {
                            scope.launch {
                                snackbar.showSnackbar(ctx.getString(R.string.profile_edit_email_change_code_label))
                            }
                            return@Button
                        }
                        scope.launch {
                            saving = true
                            try {
                                runCatching { repo.confirmEmailChange(code) }
                                    .onSuccess { updated ->
                                        sessionVm.onUserUpdated(updated)
                                        email = updated.email
                                        pendingEmailVerification = null
                                        emailVerificationCode = ""
                                        snackbar.showSnackbar(ctx.getString(R.string.profile_edit_saved))
                                    }
                                    .onFailure { e ->
                                        snackbar.showSnackbar(repo.parseErrorMessage(e))
                                    }
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = !saving && emailVerificationCode.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.profile_edit_email_change_confirm))
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            UnifiedDiverProfileSection(
                displayName = displayName,
                onDisplayNameChange = { displayName = it },
                username = username,
                onUsernameChange = { username = it },
                countryCode = countryCode,
                onCountryCodeChange = { countryCode = it },
                city = city,
                onCityChange = { city = it },
                certLevel = certLevel,
                onCertLevelChange = { certLevel = it },
                divesRange = divesRange,
                onDivesRangeChange = { divesRange = it },
                selectedAgencies = selectedAgencies,
                onToggleAgency = { a ->
                    selectedAgencies = if (selectedAgencies.contains(a)) selectedAgencies - a else selectedAgencies + a
                },
                selectedInterests = selectedInterests,
                onToggleInterest = { k ->
                    selectedInterests = if (selectedInterests.contains(k)) selectedInterests - k else selectedInterests + k
                },
                selectedEquipment = selectedEquipment,
                onToggleEquipment = { k ->
                    selectedEquipment = if (selectedEquipment.contains(k)) selectedEquipment - k else selectedEquipment + k
                },
            )

            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            Text(stringResource(R.string.profile_edit_emergency_section), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = emergencyName,
                onValueChange = { emergencyName = it },
                label = { Text(stringResource(R.string.profile_edit_emergency_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = emergencyPhone,
                onValueChange = { emergencyPhone = it },
                label = { Text(stringResource(R.string.profile_edit_emergency_phone)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = medicalNotes,
                onValueChange = { medicalNotes = it },
                label = { Text(stringResource(R.string.profile_edit_emergency_medical_notes)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = insuranceStatus,
                onValueChange = { insuranceStatus = it },
                label = { Text(stringResource(R.string.profile_edit_emergency_insurance_status)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                YmdDateField(
                    label = stringResource(R.string.profile_edit_emergency_insurance_expiry),
                    value = insuranceExpiry,
                    onChange = { insuranceExpiry = it },
                    modifier = Modifier.weight(1f),
                )
                if (insuranceExpiry.isNotBlank()) {
                    TextButton(onClick = { insuranceExpiry = "" }) {
                        Text(stringResource(R.string.trip_book_clear_date))
                    }
                }
            }

            Button(
                onClick = {
                    if (first.isBlank() || last.isBlank()) {
                        scope.launch { snackbar.showSnackbar(ctx.getString(R.string.profile_edit_names_required)) }
                        return@Button
                    }
                    val trimmedEmail = email.trim()
                    if (trimmedEmail.isEmpty() || !trimmedEmail.contains("@")) {
                        scope.launch {
                            snackbar.showSnackbar(ctx.getString(R.string.profile_edit_email_invalid))
                        }
                        return@Button
                    }
                    val trimmedUsername = username.trim().replace("@", "").lowercase()
                    if (trimmedUsername.isNotEmpty() &&
                        !trimmedUsername.matches(Regex("^[a-z0-9_]{3,30}$"))
                    ) {
                        scope.launch {
                            snackbar.showSnackbar(ctx.getString(R.string.onboarding_username_invalid_format))
                        }
                        return@Button
                    }
                    scope.launch {
                        saving = true
                        try {
                            var resolvedAvatar = avatarUrl.trim().ifBlank { null }
                            val photo = pickedPhotoUri
                            if (photo != null) {
                                val uploaded = runCatching { repo.uploadAvatar(ctx, photo) }
                                val url = uploaded.getOrElse { e ->
                                    snackbar.showSnackbar(repo.parseErrorMessage(e))
                                    return@launch
                                }
                                resolvedAvatar = url
                            }
                            val noneOnly = selectedAgencies == setOf("NONE_YET")
                            val realAgencies = selectedAgencies.filter { it != "NONE_YET" }.sorted()
                            val legacyAgency = when {
                                noneOnly -> "NONE_YET"
                                realAgencies.isEmpty() -> null
                                else -> realAgencies.joinToString(",")
                            }
                            val existing = user?.diverProfile?.toMutableMap() ?: linkedMapOf()
                            // Do not echo concurrency-protected blobs without their expected*Rev.
                            repo.stripConcurrencyProtectedDiverProfileKeys(existing)
                            existing["displayName"] = displayName.trim().ifBlank { "$first $last".trim() }
                            // Never send blank username — backend rejects clearing an existing handle.
                            val keepUsername = user?.username?.trim()?.takeIf { it.isNotEmpty() }
                                ?: (existing["username"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                            when {
                                trimmedUsername.isNotEmpty() -> existing["username"] = trimmedUsername
                                keepUsername != null -> existing["username"] = keepUsername
                                else -> existing.remove("username")
                            }
                            existing["city"] = city.trim().takeIf { it.isNotEmpty() }
                            existing["certificationLevel"] = certLevel.takeIf { it.isNotBlank() }
                            existing["certifyingAgency"] = legacyAgency
                            existing["certifyingAgencies"] = selectedAgencies.sorted().takeIf { it.isNotEmpty() }
                            existing["noCertYet"] = noneOnly
                            existing["totalDivesRange"] = divesRange.takeIf { it.isNotBlank() }
                            existing["diveInterests"] = selectedInterests.sorted().takeIf { it.isNotEmpty() }
                            existing["ownEquipment"] = selectedEquipment.sorted().takeIf { it.isNotEmpty() }
                            val emergencyMap = linkedMapOf<String, Any?>(
                                "emergencyContactName" to emergencyName.trim().takeIf { it.isNotEmpty() },
                                "emergencyContactPhone" to emergencyPhone.trim().takeIf { it.isNotEmpty() },
                                "medicalNotes" to medicalNotes.trim().takeIf { it.isNotEmpty() },
                                "insuranceStatus" to insuranceStatus.trim().takeIf { it.isNotEmpty() },
                                "insuranceExpiryDate" to insuranceExpiry.trim().takeIf { it.isNotEmpty() },
                            )
                            emergencyMap.keys.filter { emergencyMap[it] == null }.forEach { emergencyMap.remove(it) }
                            existing["emergency"] = emergencyMap
                            repo.attachEmergencyExpectedRev(existing, user?.diverProfile)
                            // Privacy stays in Конфиденциальность — do not overwrite here.
                            // Drop null map values so Gson does not clear optional diverProfile keys.
                            existing.keys.filter { existing[it] == null }.forEach { existing.remove(it) }
                            runCatching {
                                repo.updateProfile(
                                    firstName = first,
                                    lastName = last,
                                    phone = phone.ifBlank { null },
                                    bio = bio.ifBlank { null },
                                    language = language.ifBlank { "en" },
                                    avatarUrl = resolvedAvatar,
                                    countryCode = countryCode.ifBlank { null },
                                    diverProfile = existing,
                                    email = trimmedEmail,
                                )
                            }.onSuccess { updated ->
                                sessionVm.onUserUpdated(updated)
                                val pending = updated.pendingEmail?.trim().orEmpty()
                                if (pending.isNotEmpty() &&
                                    !pending.equals(updated.email, ignoreCase = true)
                                ) {
                                    pendingEmailVerification = pending
                                    emailVerificationCode = ""
                                    snackbar.showSnackbar(
                                        ctx.getString(R.string.profile_edit_email_change_sent),
                                    )
                                } else {
                                    pendingEmailVerification = null
                                    snackbar.showSnackbar(ctx.getString(R.string.profile_edit_saved))
                                    innerNav.popBackStack()
                                }
                            }.onFailure { e ->
                                val msg = repo.parseErrorMessage(e)
                                if (
                                    e is retrofit2.HttpException &&
                                    e.code() == 409 &&
                                    msg == ctx.getString(R.string.profile_edit_emergency_stale)
                                ) {
                                    runCatching { repo.refreshProfile() }.onSuccess { refreshed ->
                                        sessionVm.onUserUpdated(refreshed)
                                    }
                                }
                                snackbar.showSnackbar(msg)
                            }
                        } finally {
                            saving = false
                        }
                    }
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text(stringResource(R.string.profile_edit_save))
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileAvatarPickerSheet(
    selectedPresetUrl: String?,
    onSelectPreset: (ProfileAvatarPresets.Item) -> Unit,
    onPickPhoto: () -> Unit,
    onTakePhoto: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val link = iosAccentLinkColor()
    val card = iosGroupedCardColor()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        dragHandle = null,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(card),
            ) {
                Text(
                    stringResource(R.string.profile_edit_avatar_source_title),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ProfileAvatarPresets.all.forEach { item ->
                        val selected = selectedPresetUrl == item.avatarUrlValue
                        Image(
                            painter = painterResource(id = item.drawableRes),
                            contentDescription = item.id,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .then(
                                    if (selected) {
                                        Modifier.border(3.dp, IosDesign.Explore.filterActiveBlue, RoundedCornerShape(16.dp))
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable { onSelectPreset(item) },
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
                HorizontalDivider()
                TextButton(
                    onClick = onPickPhoto,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text(
                        stringResource(R.string.profile_edit_avatar_photo),
                        color = link,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                HorizontalDivider()
                TextButton(
                    onClick = onTakePhoto,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text(
                        stringResource(R.string.profile_edit_avatar_camera),
                        color = link,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(card)
                    .height(52.dp),
            ) {
                Text(
                    stringResource(R.string.common_cancel),
                    color = link,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}
