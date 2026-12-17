package com.divehub.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosHairlineStrokeColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.ui.theme.iosSegmentThumbColor
import com.divehub.app.ui.theme.iosSegmentTrackColor

/** iOS large navigation title (34pt bold, leading). Respects status bar under edge-to-edge. */
@Composable
fun IosLargeTitle(
    title: String,
    modifier: Modifier = Modifier,
    applyStatusBarsPadding: Boolean = true,
    topPadding: Dp = IosDesign.LargeTitleTopPadding,
    bottomPadding: Dp = IosDesign.LargeTitleBottomPadding,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .then(if (applyStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding)
            .padding(top = topPadding, bottom = bottomPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f, fill = false),
            fontSize = 34.sp,
            lineHeight = 41.sp,
            fontWeight = FontWeight.Bold,
            color = iosLabelPrimaryColor(),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = trailing,
        )
    }
}

/** iOS `.inline` navigation title — centered, status-bar aware. */
@Composable
fun IosInlineNavTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .statusBarsPadding()
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding)
            .padding(top = 10.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
    }
}

/** iOS dashboard stat tile (InstructorStatCard / ShopStatCard parity). */
@Composable
fun IosStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color = iosAccentLinkColor(),
) {
    Card(
        modifier = modifier,
        shape = IosDesign.CardCorner,
        colors = CardDefaults.cardColors(containerColor = iosGroupedCardColor()),
        elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            icon?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = iosLabelPrimaryColor(),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = iosSecondaryMutedTextColor(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 2×2 KPI grid matching iOS LazyVGrid dashboard density. */
@Composable
fun IosStatGrid2x2(
    cells: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    require(cells.size == 4) { "IosStatGrid2x2 requires exactly 4 cells" }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IosStatCard(label = cells[0].first, value = cells[0].second, modifier = Modifier.weight(1f))
            IosStatCard(label = cells[1].first, value = cells[1].second, modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IosStatCard(label = cells[2].first, value = cells[2].second, modifier = Modifier.weight(1f))
            IosStatCard(label = cells[3].first, value = cells[3].second, modifier = Modifier.weight(1f))
        }
    }
}

/** Horizontal stat row (e.g. shop dashboard: products · orders · revenue). */
@Composable
fun IosStatCardsRow(
    cells: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        cells.forEach { (label, value) ->
            IosStatCard(
                label = label,
                value = value,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Inset grouped white card (SwiftUI Form section). */
@Composable
fun IosGroupedSection(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding, vertical = 4.dp)
            .clip(IosDesign.CardCorner)
            .background(iosGroupedCardColor()),
        content = content,
    )
}

@Composable
fun IosSettingsRow(
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    showChevron: Boolean = true,
    /** When set (e.g. destructive red), overrides the default primary label color. */
    tint: Color? = null,
    /** Gray value on the trailing edge before the chevron (Language / Appearance). */
    trailingValue: String? = null,
) {
    val titleColor = tint ?: iosLabelPrimaryColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingIcon?.let {
            Icon(
                imageVector = it,
                contentDescription = null,
                tint = iosAccentLinkColor(),
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                )
            }
        }
        if (!trailingValue.isNullOrBlank()) {
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.bodyMedium,
                color = iosSecondaryMutedTextColor(),
                modifier = Modifier.padding(end = 6.dp),
            )
        }
        if (showChevron) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = iosSecondaryMutedTextColor(),
            )
        }
    }
}

@Composable
fun IosGroupedDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = 0.5.dp,
        color = iosHairlineStrokeColor(0.2f),
    )
}

@Composable
fun IosSectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding + 4.dp)
            .padding(top = 14.dp, bottom = 6.dp),
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        color = iosSecondaryMutedTextColor(),
        letterSpacing = 0.2.sp,
    )
}

@Composable
fun IosSectionFooter(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding)
            .padding(top = 6.dp, bottom = 8.dp),
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        color = iosSecondaryMutedTextColor(),
    )
}

/**
 * SwiftUI Form `TextField` row — placeholder as leading label when empty,
 * value fills the trailing side (inset grouped).
 */
@Composable
fun IosFormTextFieldRow(
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    singleLine: Boolean = true,
    minLines: Int = 1,
    showDivider: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
            singleLine = singleLine,
            minLines = if (singleLine) 1 else minLines,
            keyboardOptions = keyboardOptions,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = iosLabelPrimaryColor()),
            cursorBrush = SolidColor(iosAccentLinkColor()),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth()) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = iosSecondaryMutedTextColor(),
                        )
                    }
                    inner()
                }
            },
        )
    }
    if (showDivider) IosGroupedDivider()
}

/** SwiftUI `LabeledContent` row inside an inset grouped section. */
@Composable
fun IosFormLabeledValueRow(
    label: String,
    value: String,
    showDivider: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = iosLabelPrimaryColor())
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            color = iosSecondaryMutedTextColor(),
            textAlign = TextAlign.End,
            modifier = Modifier
                .padding(start = 12.dp)
                .weight(1f, fill = false),
        )
    }
    if (showDivider) IosGroupedDivider()
}

/** Action row with leading tinted icon (PhotosPicker / file picker style). */
@Composable
fun IosFormActionRow(
    title: String,
    leadingIcon: ImageVector,
    onClick: () -> Unit,
    showDivider: Boolean = true,
    titleColor: Color = iosAccentLinkColor(),
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = leadingIcon,
            contentDescription = null,
            tint = titleColor,
            modifier = Modifier
                .size(22.dp)
                .padding(end = 12.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = titleColor,
            modifier = Modifier.weight(1f),
        )
    }
    if (showDivider) IosGroupedDivider()
}

/** Back chevron row + title for pushed routes (replaces Material TopAppBar). */
@Composable
fun IosPushRouteHeader(
    title: String,
    onBack: () -> Unit,
    backContentDescription: String,
    modifier: Modifier = Modifier,
    /** When false, title sits inline between back and trailing (iOS `.inline` nav bar). */
    useLargeTitle: Boolean = true,
    toolbarTrailing: @Composable RowScope.() -> Unit = {},
    titleTrailing: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier
            .statusBarsPadding()
            .fillMaxWidth(),
    ) {
        if (useLargeTitle) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backContentDescription)
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = toolbarTrailing,
                )
            }
            IosLargeTitle(
                title = title,
                applyStatusBarsPadding = false,
                trailing = titleTrailing,
            )
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backContentDescription)
                }
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Balance the leading IconButton so the title stays visually centered.
                Box(
                    modifier = Modifier.widthIn(min = 48.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                        content = toolbarTrailing,
                    )
                }
            }
        }
    }
}

/** Cancel | title | Done row for full-screen iOS form routes. */
@Composable
fun IosFormRouteHeader(
    title: String,
    cancelLabel: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    doneLabel: String? = null,
    onDone: (() -> Unit)? = null,
    doneEnabled: Boolean = true,
) {
    Row(
        modifier
            .statusBarsPadding()
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onCancel) {
            Text(cancelLabel, color = iosAccentLinkColor())
        }
        Text(
            title,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
        if (doneLabel != null && onDone != null) {
            TextButton(onClick = onDone, enabled = doneEnabled) {
                Text(
                    doneLabel,
                    color = if (doneEnabled) iosAccentLinkColor() else iosSecondaryMutedTextColor(),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else {
            Spacer(Modifier.width(72.dp))
        }
    }
}

/** Circular blue add button (Feed / list screens). */
@Composable
fun IosToolbarAddButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(IosDesign.Explore.filterActiveFill)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Default.Add,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Circular outline filter button (iOS `line.3.horizontal.decrease.circle`). */
@Composable
fun IosToolbarFilterButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Default.FilterList,
) {
    val accent = iosAccentLinkColor()
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.14f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = accent,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * iOS inline nav bar: leading action, centered title, trailing action(s).
 * Matches Trips hub chrome (`Поездки` + filter + add).
 */
@Composable
fun IosInlineNavBar(
    title: String,
    modifier: Modifier = Modifier,
    leading: @Composable RowScope.() -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Box(
        modifier = modifier
            .statusBarsPadding()
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding)
            .padding(top = 10.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = leading,
        )
        Text(
            text = title,
            modifier = Modifier.align(Alignment.Center),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = trailing,
        )
    }
}

/** Generic iOS segmented control row. */
@Composable
fun IosSegmentedControl(
    segments: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val thumbShape = RoundedCornerShape(8.dp)
    val primary = iosLabelPrimaryColor()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(iosSegmentTrackColor())
            .padding(2.dp),
    ) {
        segments.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(thumbShape)
                    .background(if (selected) iosSegmentThumbColor() else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) primary else primary.copy(alpha = 0.45f),
                )
            }
        }
    }
}
