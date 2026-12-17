package com.divehub.app.ui.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.exifinterface.media.ExifInterface
import com.divehub.app.R
import com.divehub.app.ui.components.IosFormRouteHeader
import com.divehub.app.ui.diveeditor.DiveEditorBitmapUtils
import com.divehub.app.ui.theme.iosChromePageBackground
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AvatarCropDialogSide = 300.dp

/**
 * Full-screen square avatar crop over any screen (sign-up, OAuth setup, edit profile).
 * [onCropped] receives a 1024 px square JPEG in the app cache.
 */
@Composable
fun AvatarCropDialog(
    sourceUri: Uri,
    onCancel: () -> Unit,
    onCropped: (Uri) -> Unit,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var upright by remember(sourceUri) { mutableStateOf<Uri?>(null) }
    var failed by remember(sourceUri) { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var scale by remember(sourceUri) { mutableFloatStateOf(1f) }
    var pan by remember(sourceUri) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(sourceUri) {
        upright = withContext(Dispatchers.IO) { uprightCopy(ctx, sourceUri) }
        failed = upright == null
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = iosChromePageBackground()) {
            Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                IosFormRouteHeader(
                    title = stringResource(R.string.profile_avatar_crop_title),
                    cancelLabel = stringResource(R.string.common_cancel),
                    onCancel = onCancel,
                    doneLabel = stringResource(R.string.common_done),
                    doneEnabled = upright != null && !exporting,
                    onDone = {
                        val src = upright ?: return@IosFormRouteHeader
                        val previewPx = with(density) { AvatarCropDialogSide.toPx() }
                        exporting = true
                        scope.launch {
                            val out = withContext(Dispatchers.IO) {
                                ProfileAvatarCropMath.renderSquareJpeg(
                                    context = ctx,
                                    sourceUri = src,
                                    previewSidePx = previewPx,
                                    userScale = scale,
                                    offset = pan,
                                )?.let { jpeg ->
                                    File(ctx.cacheDir, "avatar_cropped_${System.currentTimeMillis()}.jpg")
                                        .apply { writeBytes(jpeg) }
                                }
                            }
                            exporting = false
                            if (out != null) onCropped(Uri.fromFile(out)) else failed = true
                        }
                    },
                )
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    val src = upright
                    when {
                        src != null -> ProfileAvatarCropEditor(
                            imageUri = src,
                            side = AvatarCropDialogSide,
                            userScale = scale,
                            onUserScaleChange = { scale = it },
                            panOffset = pan,
                            onPanOffsetChange = { pan = it },
                        )
                        failed -> Text(
                            stringResource(R.string.profile_avatar_crop_error),
                            color = MaterialTheme.colorScheme.error,
                        )
                        else -> CircularProgressIndicator()
                    }
                }
                Text(
                    stringResource(R.string.profile_edit_avatar_crop_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** Camera JPEGs carry rotation in EXIF; the crop math works on raw pixels, so bake it in first. */
private fun uprightCopy(context: Context, uri: Uri): Uri? {
    val bitmap = DiveEditorBitmapUtils.decodeBitmapFromUri(context, uri, maxSide = 2048) ?: return null
    val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
    val matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
        }
    }
    val rotated = if (matrix.isIdentity) {
        bitmap
    } else {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
    return try {
        val jpeg = DiveEditorBitmapUtils.bitmapToJpegMaxSide(rotated, maxSide = 2048, quality = 92)
        val file = File(context.cacheDir, "avatar_crop_src_${System.currentTimeMillis()}.jpg")
        file.writeBytes(jpeg)
        Uri.fromFile(file)
    } finally {
        if (rotated !== bitmap) rotated.recycle()
        bitmap.recycle()
    }
}
