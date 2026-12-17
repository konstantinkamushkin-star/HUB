package com.divehub.app.ui.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.divehub.app.R
import com.divehub.app.ui.components.FullscreenImageViewer
import com.divehub.app.ui.components.IosFormRouteHeader
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.util.fileProviderImageUri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

const val AgOther = "___OTHER___"

val AgencyPresets: List<String> = listOf(
    "PADI", "SSI", "NAUI", "CMAS", "BSAC", "SDI", "TDI", "GUE", "ADAS", AgOther,
)

data class AddCertificationForm(
    val agency: String,
    val level: String,
    val certificateNumber: String,
    val instructorName: String,
    val instructorNumber: String,
    val issueDateMillis: Long,
    val cardImageUri: String?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCertificationScreen(
    onDismiss: () -> Unit,
    onSave: (AddCertificationForm) -> Unit,
    saving: Boolean,
) {
    val ctx = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val dark = isSystemInDarkTheme()
    val pageBg = iosChromePageBackground()
    val grouped = iosGroupedCardColor()
    val secondary = if (dark) IosDesign.DarkChrome.secondaryLabel else IosDesign.Profile.secondaryLabel
    val link = iosAccentLinkColor()

    var level by remember { mutableStateOf("") }
    var certificateNumber by remember { mutableStateOf("") }
    var instructorName by remember { mutableStateOf("") }
    var instructorNumber by remember { mutableStateOf("") }
    var cardUri by remember { mutableStateOf<String?>(null) }
    var agencyKey by remember { mutableStateOf<String?>(null) }
    var customAgency by remember { mutableStateOf("") }
    var issueDateMillis by remember {
        mutableStateOf(Instant.now().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }

    var ocrLoading by remember { mutableStateOf(false) }
    var cropLoading by remember { mutableStateOf(false) }
    var showDetailsWithoutPhoto by remember { mutableStateOf(false) }
    var showPhotoPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var agencyMenuExpanded by remember { mutableStateOf(false) }
    var processGeneration by remember { mutableStateOf(0) }
    var pendingSourceUri by remember { mutableStateOf<Uri?>(null) }

    val pick = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { u ->
        if (u != null) {
            pendingSourceUri = u
            cardUri = u.toString()
            processGeneration += 1
            showPhotoPicker = false
        }
    }
    var certCameraTarget: Uri? by remember { mutableStateOf(null) }
    val takeCertPhoto = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        if (success) {
            certCameraTarget?.let {
                pendingSourceUri = it
                cardUri = it.toString()
                processGeneration += 1
            }
            showPhotoPicker = false
        }
    }

    val effectiveAgency = remember(agencyKey, customAgency) {
        when (val key = agencyKey) {
            null -> ""
            AgOther -> customAgency.trim()
            else -> key.trim()
        }
    }
    val showDetailsSection = cardUri != null || cropLoading || ocrLoading || showDetailsWithoutPhoto
    val canSave = !saving && !cropLoading && !ocrLoading &&
        effectiveAgency.isNotBlank() && level.isNotBlank()

    fun applyOcr(ocr: CertificateOcrResult) {
        ocr.organization?.let { o ->
            val match = AgencyPresets.find { it.equals(o, ignoreCase = true) && it != AgOther }
            if (match != null) {
                agencyKey = match
                customAgency = ""
            } else {
                agencyKey = AgOther
                customAgency = o
            }
        }
        ocr.level?.let { level = it }
        ocr.issueDateMillis?.let { issueDateMillis = it }
        ocr.instructorName?.let { instructorName = it }
        ocr.instructorNumber?.let { instructorNumber = it }
        ocr.certificateNumber?.let { certificateNumber = it }
    }

    LaunchedEffect(processGeneration) {
        if (processGeneration == 0) return@LaunchedEffect
        val source = pendingSourceUri ?: return@LaunchedEffect
        cropLoading = true
        ocrLoading = true
        val result = try {
            withContext(Dispatchers.Default) {
                CertificateCardProcessor.process(ctx, source)
            }
        } catch (_: Exception) {
            null
        }
        cropLoading = false
        ocrLoading = false
        if (result == null) {
            snack.showSnackbar(ctx.getString(R.string.certifications_ocr_failed))
            return@LaunchedEffect
        }
        cardUri = result.displayUri.toString()
        pendingSourceUri = result.displayUri
        if (result.ocr.isNotEmpty()) {
            applyOcr(result.ocr)
            snack.showSnackbar(ctx.getString(R.string.certifications_ocr_applied))
        } else {
            snack.showSnackbar(ctx.getString(R.string.certifications_ocr_failed))
        }
    }

    val dateText = remember(issueDateMillis) {
        val d = Instant.ofEpochMilli(issueDateMillis).atZone(ZoneId.systemDefault()).toLocalDate()
        d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = issueDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { issueDateMillis = it }
                        showDatePicker = false
                    },
                ) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        ) { DatePicker(state = datePickerState) }
    }

    if (showPhotoPicker) {
        CertCardPhotoPickerSheet(
            onPickGallery = {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onTakePhoto = {
                val f = File(ctx.cacheDir, "cert_card_${System.currentTimeMillis()}.jpg")
                f.parentFile?.mkdirs()
                val u = fileProviderImageUri(ctx, f)
                certCameraTarget = u
                runCatching { takeCertPhoto.launch(u) }
            },
            onDismiss = { showPhotoPicker = false },
        )
    }

    Scaffold(
        containerColor = pageBg,
        snackbarHost = { SnackbarHost(snack) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosFormRouteHeader(
                title = stringResource(R.string.certifications_add_title),
                cancelLabel = stringResource(R.string.common_cancel),
                onCancel = onDismiss,
                doneLabel = stringResource(R.string.common_save),
                onDone = {
                    onSave(
                        AddCertificationForm(
                            agency = effectiveAgency,
                            level = level.trim(),
                            certificateNumber = certificateNumber.trim(),
                            instructorName = instructorName.trim(),
                            instructorNumber = instructorNumber.trim(),
                            issueDateMillis = issueDateMillis,
                            cardImageUri = cardUri,
                        ),
                    )
                },
                doneEnabled = canSave,
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    stringResource(R.string.certifications_section_photo),
                    color = secondary,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp, start = 4.dp),
                )

                Surface(
                    color = grouped,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        when {
                            cropLoading -> {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp))
                                    Spacer(Modifier.size(10.dp))
                                    Text(
                                        stringResource(R.string.certifications_processing_photo),
                                        color = secondary,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                            cardUri != null -> {
                                var showFullscreen by remember(cardUri) { mutableStateOf(false) }
                                if (showFullscreen) {
                                    FullscreenImageViewer(
                                        urls = listOf(cardUri!!),
                                        onDismiss = { showFullscreen = false },
                                    )
                                }
                                AsyncImage(
                                    model = Uri.parse(cardUri),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { showFullscreen = true },
                                    contentScale = ContentScale.Fit,
                                )
                                Spacer(Modifier.height(12.dp))
                                TextButton(
                                    onClick = { if (!saving && !ocrLoading) showPhotoPicker = true },
                                    enabled = !saving && !ocrLoading,
                                ) {
                                    Text(
                                        stringResource(R.string.certifications_change_photo),
                                        color = link,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                            else -> {
                                DashedPhotoAddBox(
                                    title = stringResource(R.string.certifications_add_card_photo),
                                    hint = stringResource(R.string.certifications_photo_add_hint),
                                    linkColor = link,
                                    secondaryColor = secondary,
                                    enabled = !saving,
                                    onClick = { showPhotoPicker = true },
                                )
                            }
                        }
                    }
                }

                Text(
                    stringResource(R.string.certifications_photo_footer),
                    color = secondary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
                )

                if (cardUri == null && !cropLoading) {
                    TextButton(
                        onClick = { showDetailsWithoutPhoto = true },
                        enabled = !saving,
                        modifier = Modifier.padding(start = 0.dp),
                    ) {
                        Text(
                            stringResource(R.string.certifications_enter_without_photo),
                            color = link,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                if (showDetailsSection) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.certifications_review_details),
                        color = secondary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp, start = 4.dp),
                    )
                    Surface(
                        color = grouped,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            if (ocrLoading) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.size(10.dp))
                                    Text(
                                        stringResource(R.string.certifications_recognizing),
                                        color = secondary,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                HorizontalDivider(
                                    Modifier.padding(start = 12.dp, end = 12.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                )
                            }

                            ExposedDropdownMenuBox(
                                expanded = agencyMenuExpanded,
                                onExpandedChange = { newExpanded ->
                                    if (!saving && !ocrLoading) agencyMenuExpanded = newExpanded
                                },
                            ) {
                                OutlinedTextField(
                                    value = when {
                                        agencyKey == null -> ""
                                        agencyKey == AgOther && customAgency.isNotBlank() -> customAgency
                                        agencyKey == AgOther -> stringResource(R.string.certifications_agency_custom_hint)
                                        else -> agencyKey!!
                                    },
                                    onValueChange = { },
                                    readOnly = true,
                                    enabled = !saving && !ocrLoading,
                                    label = { Text(stringResource(R.string.certifications_agency)) },
                                    placeholder = { Text(stringResource(R.string.certifications_org_placeholder)) },
                                    colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(
                                        focusedLabelColor = secondary,
                                    ),
                                    modifier = Modifier
                                        .menuAnchor()
                                        .fillMaxWidth(),
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = agencyMenuExpanded)
                                    },
                                )
                                ExposedDropdownMenu(
                                    expanded = agencyMenuExpanded,
                                    onDismissRequest = { agencyMenuExpanded = false },
                                    containerColor = iosGroupedCardColor(),
                                    tonalElevation = 0.dp,
                                    shadowElevation = 8.dp,
                                ) {
                                    for (a in AgencyPresets) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (a == AgOther) {
                                                        stringResource(R.string.certifications_agency_other)
                                                    } else {
                                                        a
                                                    },
                                                )
                                            },
                                            onClick = {
                                                agencyKey = a
                                                if (a != AgOther) customAgency = ""
                                                agencyMenuExpanded = false
                                            },
                                        )
                                    }
                                }
                            }
                            if (agencyKey == AgOther) {
                                OutlinedTextField(
                                    value = customAgency,
                                    onValueChange = { customAgency = it },
                                    enabled = !saving && !ocrLoading,
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.certifications_agency_custom_hint)) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            HorizontalDivider(
                                Modifier.padding(start = 12.dp, end = 12.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                            )
                            OutlinedTextField(
                                value = level,
                                onValueChange = { level = it },
                                enabled = !saving && !ocrLoading,
                                singleLine = true,
                                label = { Text(stringResource(R.string.certifications_level)) },
                                placeholder = { Text(stringResource(R.string.certifications_level_placeholder)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                            HorizontalDivider(
                                Modifier.padding(start = 12.dp, end = 12.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp, 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    stringResource(R.string.certifications_issue_date),
                                    color = if (dark) Color.White else MaterialTheme.colorScheme.onBackground,
                                )
                                TextButton(
                                    onClick = { if (!saving && !ocrLoading) showDatePicker = true },
                                    enabled = !saving && !ocrLoading,
                                ) {
                                    Text(dateText, color = link, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            HorizontalDivider(
                                Modifier.padding(start = 12.dp, end = 12.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                            )
                            OutlinedTextField(
                                value = certificateNumber,
                                onValueChange = { certificateNumber = it },
                                enabled = !saving && !ocrLoading,
                                singleLine = true,
                                label = { Text(stringResource(R.string.certifications_number)) },
                                placeholder = { Text(stringResource(R.string.certifications_number_hint)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                            HorizontalDivider(
                                Modifier.padding(start = 12.dp, end = 12.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                            )
                            OutlinedTextField(
                                value = instructorName,
                                onValueChange = { instructorName = it },
                                enabled = !saving && !ocrLoading,
                                singleLine = true,
                                label = { Text(stringResource(R.string.certifications_instructor_name)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                            HorizontalDivider(
                                Modifier.padding(start = 12.dp, end = 12.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                            )
                            OutlinedTextField(
                                value = instructorNumber,
                                onValueChange = { instructorNumber = it },
                                enabled = !saving && !ocrLoading,
                                singleLine = true,
                                label = { Text(stringResource(R.string.certifications_instructor_number)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                    .padding(bottom = 4.dp),
                            )

                            if (cardUri != null && !ocrLoading) {
                                HorizontalDivider(
                                    Modifier.padding(start = 12.dp, end = 12.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                )
                                TextButton(
                                    onClick = {
                                        val u = runCatching { Uri.parse(cardUri) }.getOrNull()
                                            ?: return@TextButton
                                        pendingSourceUri = u
                                        processGeneration += 1
                                    },
                                    enabled = !saving && !cropLoading && !ocrLoading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.certifications_recognize_again),
                                        color = link,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        stringResource(R.string.certifications_review_footer),
                        color = secondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DashedPhotoAddBox(
    title: String,
    hint: String,
    linkColor: Color,
    secondaryColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val dashColor = secondaryColor.copy(alpha = 0.45f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val stroke = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                )
                drawRoundRect(
                    color = dashColor,
                    topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                    size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = stroke,
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp),
            ) {
                Icon(
                    Icons.Outlined.DocumentScanner,
                    contentDescription = null,
                    tint = linkColor,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    title,
                    color = if (enabled) MaterialTheme.colorScheme.onBackground else secondaryColor,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    hint,
                    color = secondaryColor,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CertCardPhotoPickerSheet(
    onPickGallery: () -> Unit,
    onTakePhoto: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val link = iosAccentLinkColor()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = iosGroupedCardColor(),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(onClick = onPickGallery, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = link)
                Spacer(Modifier.size(10.dp))
                Text(
                    stringResource(R.string.photo_choose_gallery),
                    color = link,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
            }
            TextButton(onClick = onTakePhoto, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = link)
                Spacer(Modifier.size(10.dp))
                Text(
                    stringResource(R.string.photo_choose_camera),
                    color = link,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
