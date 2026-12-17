package com.divehub.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.divehub.app.R
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosHairlineStrokeColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.ui.trips.TripProgramActivityModel
import com.divehub.app.ui.trips.TripProgramDayModel
import com.divehub.app.util.absoluteMediaUrl

/** iOS `InfoRow` — icon + single line (TripDetailView, DiveCenterDetailView). */
@Composable
fun DetailInfoRow(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    iconTint: Color = iosAccentLinkColor(),
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = iosLabelPrimaryColor(),
        )
    }
}

/** iOS `.headline` section title on detail screens (not uppercase settings style). */
@Composable
fun DetailSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        title,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding)
            .padding(top = 8.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = iosLabelPrimaryColor(),
    )
}

@Composable
fun DetailSectionDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
        thickness = 0.5.dp,
        color = iosHairlineStrokeColor(0.25f),
    )
}

/** Section with optional grouped card content (iOS inset grouped when [useGroupedCard] = true). */
@Composable
fun DetailSection(
    title: String,
    modifier: Modifier = Modifier,
    useGroupedCard: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        DetailSectionTitle(title)
        if (useGroupedCard) {
            IosGroupedSection(content = content)
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Paged hero gallery — iOS TripDetailView TabView (300pt). */
@Composable
fun DetailPhotoHero(
    photoUrls: List<String>,
    imageApiRoot: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 300.dp,
) {
    val models = photoUrls
        .map { absoluteMediaUrl(imageApiRoot, it).ifBlank { it } }
        .filter { it.isNotEmpty() }
    if (models.isEmpty()) return

    var fullscreenIndex by remember { mutableIntStateOf(-1) }
    val pagerState = rememberPagerState(pageCount = { models.size })

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(Color(0xFF2C2C2E)),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val context = LocalContext.current
            val request = remember(models[page]) {
                ImageRequest.Builder(context)
                    .data(models[page])
                    .crossfade(true)
                    .allowHardware(false)
                    .build()
            }
            SubcomposeAsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { fullscreenIndex = page },
                loading = {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.dp,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                },
                error = {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(0xFF3A3A3C)),
                    )
                },
            )
        }
        if (models.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(models.size) { index ->
                    Box(
                        Modifier
                            .size(if (pagerState.currentPage == index) 8.dp else 6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (pagerState.currentPage == index) {
                                    Color.White
                                } else {
                                    Color.White.copy(alpha = 0.45f)
                                },
                            ),
                    )
                }
            }
        }
    }

    if (fullscreenIndex >= 0) {
        FullscreenImageViewer(
            urls = models,
            startIndex = fullscreenIndex,
            onDismiss = { fullscreenIndex = -1 },
        )
    }
}

/** iOS program day card on `Color.diveBackground`. */
@Composable
fun DetailProgramDayCard(
    day: TripProgramDayModel,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding, vertical = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(iosGroupedCardColor())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            day.dateYmd,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
        if (day.description.isNotBlank()) {
            Text(
                day.description,
                style = MaterialTheme.typography.bodyMedium,
                color = iosSecondaryMutedTextColor(),
            )
        }
        day.activities.forEach { act ->
            DetailProgramActivityRow(act)
        }
    }
}

@Composable
private fun DetailProgramActivityRow(activity: TripProgramActivityModel) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            activity.time.ifBlank { "—" },
            fontSize = 12.sp,
            color = iosSecondaryMutedTextColor(),
            modifier = Modifier.width(50.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                activity.activity.ifBlank { "—" },
                fontSize = 12.sp,
                color = iosLabelPrimaryColor(),
            )
            activity.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                Text(
                    notes,
                    fontSize = 11.sp,
                    color = iosSecondaryMutedTextColor(),
                )
            }
        }
    }
}

/** Room/cabin price row — diving vs non-diving columns like iOS TripDetailView. */
@Composable
fun DetailPriceRow(
    title: String,
    divingPrice: String,
    nonDivingPrice: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(R.string.trip_detail_diving_price, divingPrice),
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
            )
            Text(
                stringResource(R.string.trip_detail_nondiving_price, nonDivingPrice),
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
                textAlign = TextAlign.End,
            )
        }
    }
}

/** iOS participant diving / non-diving capsule badge. */
@Composable
fun ParticipantStatusChip(
    isDiving: Boolean,
    modifier: Modifier = Modifier,
) {
    val bg = if (isDiving) {
        iosAccentLinkColor().copy(alpha = 0.2f)
    } else {
        Color(0xFFE5E5EA)
    }
    val fg = if (isDiving) iosAccentLinkColor() else iosSecondaryMutedTextColor()
    val label = if (isDiving) {
        stringResource(R.string.trip_participant_diving)
    } else {
        stringResource(R.string.trip_participant_non_diving)
    }
    Text(
        label,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = fg,
    )
}

/** Label / value row inside grouped booking detail card. */
@Composable
fun DetailLabelValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = iosSecondaryMutedTextColor(),
            modifier = Modifier.weight(0.42f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = iosLabelPrimaryColor(),
            modifier = Modifier.weight(0.58f),
            textAlign = TextAlign.End,
        )
    }
}

/** iOS instructor language chip — primary tint capsule. */
@Composable
fun DetailLanguageChip(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier = modifier
            .clip(IosDesign.CapsuleShape)
            .background(iosAccentLinkColor().copy(alpha = 0.1f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = iosAccentLinkColor(),
    )
}

/** iOS AI summary card (sparkles header + secondary body on grouped bg). */
@Composable
fun DetailAiSummaryCard(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding)
            .clip(IosDesign.CardCorner)
            .background(iosGroupedCardColor())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
        Text(
            summary,
            style = MaterialTheme.typography.bodyMedium,
            color = iosSecondaryMutedTextColor(),
        )
    }
}

/** Compact map sheet stat chip. */
@Composable
fun DetailStatChip(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier = modifier
            .clip(IosDesign.CapsuleShape)
            .background(Color(0xFFF2F2F7))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = iosLabelPrimaryColor(),
    )
}

/** Label / value row for map explore stats (icon + label + value). */
@Composable
fun DetailStatInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    iconTint: Color = iosAccentLinkColor(),
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, color = iosSecondaryMutedTextColor(), fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = iosLabelPrimaryColor())
    }
}
