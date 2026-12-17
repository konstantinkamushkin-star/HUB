package com.divehub.app.ui.centers

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.remote.dto.CreatePartnerRegistrationSessionRequestDto
import com.divehub.app.data.remote.dto.SubmitPartnerRegistrationRequestDto
import com.divehub.app.data.remote.dto.VerifyPartnerRegistrationOtpRequestDto
import com.divehub.app.ui.components.IosFormActionRow
import com.divehub.app.ui.components.IosFormLabeledValueRow
import com.divehub.app.ui.components.IosFormSheetScaffold
import com.divehub.app.ui.components.IosFormTextFieldRow
import com.divehub.app.ui.components.IosFormToggleRow
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosSectionFooter
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.ConsentTexts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File

/**
 * Lightweight partner-claim form for catalog listings — matches iOS `CatalogPartnerContactSheet`
 * (SwiftUI Form / inset grouped), not Material OutlinedTextField.
 */
@Composable
fun CatalogPartnerContactSheet(
    graph: AppGraph,
    prefill: CatalogClaimPrefill,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authRepo = remember { AuthRepository(graph) }

    var contactPhone by remember { mutableStateOf(prefill.phone.orEmpty()) }
    var contactEmail by remember { mutableStateOf(prefill.email.orEmpty()) }
    var consent by remember { mutableStateOf(false) }
    var proofUri by remember { mutableStateOf<Uri?>(null) }
    var proofName by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var otpPrompt by remember { mutableStateOf<OtpPromptState?>(null) }

    val pickPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            proofUri = uri
            proofName = uri.lastPathSegment?.substringAfterLast('/') ?: "proof.jpg"
        }
    }
    val pickDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            proofUri = uri
            proofName = uri.lastPathSegment?.substringAfterLast('/') ?: "proof.pdf"
        }
    }

    fun submit() {
        errorMessage = null
        val phone = contactPhone.trim()
        val email = contactEmail.trim()
        when {
            phone.isEmpty() -> {
                errorMessage = context.getString(R.string.catalog_claim_err_phone)
                return
            }
            !email.contains('@') -> {
                errorMessage = context.getString(R.string.catalog_claim_err_email)
                return
            }
            proofUri == null -> {
                errorMessage = context.getString(R.string.catalog_claim_err_proof)
                return
            }
            !consent -> {
                errorMessage = context.getString(R.string.personal_data_consent_required)
                return
            }
        }

        val uri = proofUri!!
        submitting = true
        scope.launch {
            try {
                val (proofPath, sessionToken) = uploadProofWithEmailOtp(
                    graph = graph,
                    context = context,
                    uri = uri,
                    fileName = proofName ?: "proof.jpg",
                    email = email,
                    promptOtp = { hint ->
                        val deferred = CompletableDeferred<String>()
                        otpPrompt = OtpPromptState(
                            hintCode = hint,
                            onConfirm = { code ->
                                otpPrompt = null
                                deferred.complete(code)
                            },
                            onCancel = {
                                otpPrompt = null
                                deferred.completeExceptionally(
                                    IllegalStateException(
                                        context.getString(R.string.catalog_claim_otp_cancelled),
                                    ),
                                )
                            },
                        )
                        deferred.await()
                    },
                )
                val country = prefill.country?.trim().orEmpty().ifBlank { "—" }
                    .let { if (it.length >= 2) it else "N/A" }
                val city = prefill.city?.trim().orEmpty().ifBlank { "—" }
                    .let { if (it.length >= 2) it else "N/A" }
                val body = SubmitPartnerRegistrationRequestDto(
                    kind = prefill.kind,
                    name = prefill.name,
                    contactEmail = email,
                    contactPhone = phone,
                    country = country,
                    city = city,
                    address = prefill.address,
                    website = prefill.website,
                    latitude = prefill.latitude,
                    longitude = prefill.longitude,
                    personalDataConsent = true,
                    personalDataConsentText = ConsentTexts.registrationConsentText(),
                    claimShopId = prefill.claimShopId,
                    claimDiveCenterId = prefill.claimDiveCenterId,
                    proofDocumentUrl = proofPath,
                    registrationSessionToken = sessionToken,
                )
                val res = withContext(Dispatchers.IO) {
                    graph.partnerRegistrationApi().submit(body)
                }
                successMessage = res.message.ifBlank {
                    context.getString(R.string.catalog_claim_success_body)
                }
            } catch (e: Exception) {
                errorMessage = authRepo.parseErrorMessage(e)
            } finally {
                submitting = false
            }
        }
    }

    if (successMessage != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.partner_reg_success_title)) },
            text = { Text(successMessage!!) },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_done))
                }
            },
        )
    }

    otpPrompt?.let { prompt ->
        var code by remember(prompt) { mutableStateOf(prompt.hintCode.orEmpty()) }
        AlertDialog(
            onDismissRequest = prompt.onCancel,
            title = { Text(stringResource(R.string.catalog_claim_otp_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.catalog_claim_otp_body))
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(6) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text(stringResource(R.string.catalog_claim_otp_label)) },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { prompt.onConfirm(code.trim()) },
                    enabled = code.trim().length >= 4,
                ) {
                    Text(stringResource(R.string.common_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = prompt.onCancel) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    IosFormSheetScaffold(
        title = stringResource(R.string.catalog_claim_title),
        onDismiss = onDismiss,
        cancelLabel = stringResource(R.string.common_cancel),
        onCancel = onDismiss,
        doneLabel = stringResource(R.string.catalog_claim_send),
        onDone = { if (!submitting) submit() },
    ) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 2.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Text(
                    stringResource(R.string.catalog_claim_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )

                IosGroupedSection {
                    IosFormLabeledValueRow(
                        label = stringResource(R.string.catalog_claim_name_label),
                        value = prefill.name,
                    )
                }

                IosSectionHeader(stringResource(R.string.catalog_claim_contacts_section))
                IosGroupedSection {
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.catalog_claim_phone_placeholder),
                        value = contactPhone,
                        onValueChange = { contactPhone = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        showDivider = true,
                    )
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.catalog_claim_email_placeholder),
                        value = contactEmail,
                        onValueChange = { contactEmail = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        showDivider = false,
                    )
                }

                IosSectionHeader(stringResource(R.string.catalog_claim_proof_section))
                IosGroupedSection {
                    IosFormActionRow(
                        title = stringResource(R.string.catalog_claim_pick_photo),
                        leadingIcon = Icons.Default.Image,
                        onClick = {
                            pickPhoto.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        showDivider = true,
                    )
                    IosFormActionRow(
                        title = stringResource(R.string.catalog_claim_pick_file),
                        leadingIcon = Icons.Default.Description,
                        onClick = {
                            pickDocument.launch(arrayOf("application/pdf", "image/*"))
                        },
                        showDivider = proofName != null,
                    )
                    proofName?.let { name ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.AttachFile,
                                contentDescription = null,
                                tint = iosAccentLinkColor(),
                                modifier = Modifier
                                    .size(22.dp)
                                    .padding(end = 12.dp),
                            )
                            Text(name, modifier = Modifier.weight(1f), maxLines = 1)
                            IconButton(
                                onClick = {
                                    proofUri = null
                                    proofName = null
                                },
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.catalog_claim_remove_proof),
                                    tint = iosSecondaryMutedTextColor(),
                                )
                            }
                        }
                    }
                }
                IosSectionFooter(stringResource(R.string.catalog_claim_proof_footer))

                IosGroupedSection {
                    IosFormToggleRow(
                        label = stringResource(R.string.catalog_claim_consent),
                        checked = consent,
                        onCheckedChange = { consent = it },
                        showDivider = false,
                    )
                }

                errorMessage?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }

                Spacer(Modifier.height(16.dp))
            }

            if (submitting) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }
    }
}

private data class OtpPromptState(
    val hintCode: String?,
    val onConfirm: (String) -> Unit,
    val onCancel: () -> Unit,
)

private suspend fun uploadProofWithEmailOtp(
    graph: AppGraph,
    context: android.content.Context,
    uri: Uri,
    fileName: String,
    email: String,
    promptOtp: suspend (hintCode: String?) -> String,
): Pair<String, String> {
    val api = graph.partnerRegistrationApi()
    val session = withContext(Dispatchers.IO) {
        api.createSession(CreatePartnerRegistrationSessionRequestDto(email = email))
    }
    if (session.otpRequired == true) {
        val code = session.otpCode?.takeIf { it.isNotBlank() } ?: promptOtp(session.otpCode)
        withContext(Dispatchers.IO) {
            api.verifySessionOtp(
                VerifyPartnerRegistrationOtpRequestDto(
                    sessionToken = session.sessionToken,
                    code = code.trim(),
                ),
            )
        }
    }
    return withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)?.lowercase().orEmpty().ifBlank {
            when {
                fileName.lowercase().endsWith(".png") -> "image/png"
                fileName.lowercase().endsWith(".pdf") -> "application/pdf"
                else -> "image/jpeg"
            }
        }
        val ext = when {
            mime.contains("png") -> ".png"
            mime.contains("pdf") -> ".pdf"
            else -> ".jpg"
        }
        val input = resolver.openInputStream(uri) ?: error("Unable to read file")
        val temp = File.createTempFile("partner_proof_", ext, context.cacheDir)
        temp.outputStream().use { out -> input.use { it.copyTo(out) } }
        val body = temp.asRequestBody(mime.toMediaType())
        val part = MultipartBody.Part.createFormData("file", fileName.ifBlank { "proof$ext" }, body)
        val res = api.uploadProof(part, session.sessionToken)
        temp.delete()
        val path = res.path ?: res.url ?: error("Upload failed")
        path to session.sessionToken
    }
}
