package com.divehub.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.divehub.app.R

@Composable
fun GoogleSignInBrandButtonLabel(
    title: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val surfaceModifier = modifier.fillMaxWidth().height(50.dp)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
    val shape = MaterialTheme.shapes.medium
    if (onClick != null) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = surfaceModifier,
            color = Color.Transparent,
            border = border,
            shape = shape,
        ) {
            GoogleSignInBrandButtonRow(title = title)
        }
    } else {
        Surface(
            modifier = surfaceModifier,
            color = Color.Transparent,
            border = border,
            shape = shape,
        ) {
            GoogleSignInBrandButtonRow(title = title)
        }
    }
}

@Composable
private fun GoogleSignInBrandButtonRow(title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_google_g_logo),
            contentDescription = stringResource(R.string.auth_google_logo_cd),
            modifier = Modifier.size(20.dp),
            tint = Color.Unspecified,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

