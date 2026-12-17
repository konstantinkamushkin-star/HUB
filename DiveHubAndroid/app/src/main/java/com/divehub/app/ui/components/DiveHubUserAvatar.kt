package com.divehub.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.divehub.app.util.absoluteMediaUrl

/**
 * Circular avatar: diving preset, remote photo, or DiveHub logo when missing.
 */
@Composable
fun DiveHubUserAvatar(
    avatarUrl: String?,
    apiRoot: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val trimmed = avatarUrl?.trim().orEmpty()
    val preset = ProfileAvatarPresets.itemForAvatarUrl(trimmed)
    val remote = when {
        trimmed.isEmpty() || preset != null -> ""
        else -> absoluteMediaUrl(apiRoot, trimmed)
    }
    val showRemote = remote.isNotBlank() && remote.startsWith("http", ignoreCase = true)

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            preset != null -> {
                Image(
                    painter = painterResource(id = preset.drawableRes),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            showRemote -> {
                SubcomposeAsyncImage(
                    model = remote,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    loading = {
                        DiveHubLogoMark(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(size * 0.18f),
                        )
                    },
                    error = {
                        DiveHubLogoMark(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(size * 0.18f),
                        )
                    },
                )
            }
            else -> {
                DiveHubLogoMark(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(size * 0.18f),
                )
            }
        }
    }
}
