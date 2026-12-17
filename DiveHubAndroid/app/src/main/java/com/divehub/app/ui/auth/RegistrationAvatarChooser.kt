package com.divehub.app.ui.auth

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.divehub.app.R
import com.divehub.app.ui.components.DiveHubUserAvatar
import com.divehub.app.ui.profile.AvatarCropDialog
import com.divehub.app.ui.profile.ProfileAvatarPickerSheet
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.util.fileProviderImageUri
import java.io.File

/**
 * Optional avatar circle for sign-up flows: diving presets, gallery or camera.
 * [avatarUrl] is a `preset:<id>` or an existing remote avatar; a picked [photoUri] wins over it.
 */
@Composable
fun RegistrationAvatarChooser(
    avatarUrl: String?,
    photoUri: Uri?,
    onAvatarChange: (avatarUrl: String?, photoUri: Uri?) -> Unit,
    modifier: Modifier = Modifier,
    apiRoot: String = "",
    enabled: Boolean = true,
) {
    val ctx = LocalContext.current
    var showSheet by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var cropSource by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            cropSource = uri
            showSheet = false
        }
    }
    val takePicture = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { ok ->
        if (ok) {
            pendingCameraUri?.let {
                cropSource = it
                showSheet = false
            }
        }
        pendingCameraUri = null
    }
    fun launchCameraCapture() {
        val f = File(ctx.cacheDir, "avatar_camera_${System.currentTimeMillis()}.jpg")
        val u = fileProviderImageUri(ctx, f)
        pendingCameraUri = u
        takePicture.launch(u)
    }
    val cameraPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) launchCameraCapture()
    }

    if (showSheet) {
        ProfileAvatarPickerSheet(
            selectedPresetUrl = if (photoUri == null) avatarUrl else null,
            onSelectPreset = { item ->
                onAvatarChange(item.avatarUrlValue, null)
                showSheet = false
            },
            onPickPhoto = {
                photoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onTakePhoto = {
                val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) launchCameraCapture() else cameraPermission.launch(Manifest.permission.CAMERA)
            },
            onDismiss = { showSheet = false },
        )
    }

    cropSource?.let { source ->
        AvatarCropDialog(
            sourceUri = source,
            onCancel = { cropSource = null },
            onCropped = { cropped ->
                cropSource = null
                onAvatarChange(null, cropped)
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { showSheet = true },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(88.dp)) {
            if (photoUri != null) {
                AsyncImage(
                    model = photoUri,
                    contentDescription = stringResource(R.string.profile_edit_avatar_accessibility),
                    modifier = Modifier.size(88.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            } else {
                DiveHubUserAvatar(avatarUrl = avatarUrl, apiRoot = apiRoot, size = 88.dp)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(IosDesign.Explore.filterActiveBlue),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.PhotoCamera,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.auth_registration_avatar_optional),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
