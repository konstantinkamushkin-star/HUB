package com.divehub.app.ui.achievements

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.divehub.app.R
import com.divehub.app.localization.AppLocale
import com.divehub.app.services.AchievementCatalog
import com.divehub.app.services.AchievementExtraCopy
import com.divehub.app.services.AchievementUnlockBus
import com.divehub.app.ui.components.DiveHubLogoMark

@Composable
fun AchievementUnlockOverlay() {
    val queue by AchievementUnlockBus.queue.collectAsState()
    val current = queue.firstOrNull() ?: return
    val context = LocalContext.current
    val tint = Color(0xFF007AFF)
    val lang = AppLocale.languageTag
    val def = remember(current.id) { AchievementCatalog.all.find { it.id == current.id } }
    val title = def?.let { AchievementExtraCopy.title(lang, it.id, it.titleEn, it.titleRu) } ?: current.title
    val description = def?.let { AchievementExtraCopy.description(lang, it.id, it.descriptionEn, it.descriptionRu) } ?: current.description
    val iconName = def?.iconName ?: current.iconName

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { AchievementUnlockBus.dismissCurrent(context) },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .padding(24.dp)
                .fillMaxWidth(0.88f)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                ) { /* consume */ },
        ) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.achievement_unlocked_banner),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
                if (achievementUsesBrandMark(iconName)) {
                    DiveHubLogoMark(modifier = Modifier.height(56.dp), color = tint)
                } else {
                    Icon(
                        achievementImageVectorForSfName(iconName),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.height(56.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { AchievementUnlockBus.dismissCurrent(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.achievement_unlocked_cta))
                }
            }
        }
    }
}
