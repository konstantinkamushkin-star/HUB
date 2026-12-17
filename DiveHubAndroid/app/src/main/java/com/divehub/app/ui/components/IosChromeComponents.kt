package com.divehub.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.divehub.app.R
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.LocalDiveHubDarkTheme
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosFilterInactiveFillColor
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosHairlineStrokeColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosLabelSecondaryColor
import com.divehub.app.util.UserFacingError
import com.divehub.app.util.userFacingErrorMessage
import com.divehub.app.ui.theme.iosSearchFillColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.ui.theme.iosSegmentTrackColor

enum class IosMaterialVariant {
    UltraThin,
    SystemChrome,
}

/** Android equivalent of iOS `.ultraThinMaterial` / `systemChromeMaterial`. */
@Composable
fun IosBlurSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(0.dp),
    strokeAlpha: Float = 0.08f,
    variant: IosMaterialVariant = IosMaterialVariant.UltraThin,
    content: @Composable BoxScope.() -> Unit,
) {
    val dark = LocalDiveHubDarkTheme.current
    val fill = when (variant) {
        IosMaterialVariant.UltraThin ->
            if (dark) IosDesign.ultraThinMaterialDark else IosDesign.ultraThinMaterialLight
        IosMaterialVariant.SystemChrome ->
            if (dark) IosDesign.systemChromeMaterialDark else IosDesign.systemChromeMaterialLight
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(
                width = 0.5.dp,
                color = iosHairlineStrokeColor(strokeAlpha),
                shape = shape,
            ),
        content = content,
    )
}

/** iOS `QuickFilterChip`: active = white on blue, inactive = primary on tertiary fill. */
@Composable
fun IosCapsuleChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Filter-sheet chips match iOS body pills; toolbar quick filters stay compact. */
    compact: Boolean = true,
) {
    val bg = if (selected) IosDesign.Explore.filterActiveFill else iosFilterInactiveFillColor()
    val fg = if (selected) IosDesign.Explore.filterActiveText else iosLabelPrimaryColor()
    val hPad = if (compact) 10.dp else 12.dp
    val vPad = if (compact) 5.dp else 7.dp
    val size = if (compact) 11.sp else 15.sp
    val line = if (compact) 13.sp else 20.sp
    Box(
        modifier = modifier
            .clip(IosDesign.CapsuleShape)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = hPad, vertical = vPad),
            fontSize = size,
            lineHeight = line,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Non-interactive tag chip (e.g. site metadata on cards). */
@Composable
fun IosCapsuleTag(
    text: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .clip(IosDesign.CapsuleShape)
            .background(iosFilterInactiveFillColor())
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
    ) {
        leadingIcon?.let {
            Icon(it, contentDescription = null, modifier = Modifier.size(14.dp), tint = iosLabelSecondaryColor())
        }
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = iosLabelPrimaryColor(),
            maxLines = 1,
        )
    }
}

/** Flat inset grouped list row (SwiftUI List row). */
@Composable
fun IosGroupedListRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
    showChevron: Boolean = true,
    titleColor: Color = Color.Unspecified,
) {
    val resolvedTitle = if (titleColor == Color.Unspecified) iosLabelPrimaryColor() else titleColor
    Row(
        modifier = modifier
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
                modifier = Modifier
                    .size(22.dp)
                    .padding(end = 12.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = resolvedTitle,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                )
            }
        }
        trailing?.invoke()
        if (showChevron && trailing == null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = iosSecondaryMutedTextColor(),
            )
        }
    }
}

/** iOS searchable field — ~36pt tall (not Material TextField ~56dp). */
@Composable
fun IosSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val fill = iosSearchFillColor()
    val primary = iosLabelPrimaryColor()
    val secondary = iosLabelSecondaryColor()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(IosDesign.SearchFieldCorner)
            .background(fill)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            Icons.Default.Search,
            contentDescription = null,
            tint = secondary,
            modifier = Modifier.size(16.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    placeholder,
                    color = secondary,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = primary,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                ),
                cursorBrush = SolidColor(iosAccentLinkColor()),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onQueryChange("") },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = null,
                    tint = secondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** iOS `MapChromeZoomCluster` — glass +/- stack, no Material FAB shadow. */
@Composable
fun IosMapChromeZoomCluster(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val iconTint = iosLabelPrimaryColor()
    IosBlurSurface(
        modifier = modifier.width(44.dp),
        shape = IosDesign.mapControlCorner,
        strokeAlpha = 0.10f,
        variant = IosMaterialVariant.UltraThin,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onZoomIn,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Add, null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
            HorizontalDivider(thickness = 0.5.dp, color = iosHairlineStrokeColor(0.12f))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onZoomOut,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Remove, null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** iOS `MapChromeLocateButton` — 44pt glass circle, blue arrow. */
@Composable
fun IosMapChromeLocateButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IosBlurSurface(
        modifier = modifier
            .size(44.dp)
            .clickable(onClick = onClick),
        shape = CircleShape,
        strokeAlpha = 0.10f,
        variant = IosMaterialVariant.UltraThin,
    ) {
        Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Default.Navigation,
                contentDescription = null,
                tint = IosDesign.Explore.mapAccent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** iOS secondary action — bordered capsule, no Material OutlinedButton. */
@Composable
fun IosBorderedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val track = iosSegmentTrackColor()
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, track, RoundedCornerShape(10.dp))
            .background(iosGroupedCardColor())
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = content,
    )
}

/** iOS primary CTA — full-width blue fill. */
@Composable
fun IosProminentButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (enabled) IosDesign.Explore.filterActiveFill else iosSegmentTrackColor(),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) Color.White else iosSecondaryMutedTextColor(),
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** iOS empty state with icon + primary CTA. */
@Composable
fun IosEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            color = iosLabelPrimaryColor(),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = iosSecondaryMutedTextColor(),
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.size(20.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(IosDesign.Explore.filterActiveFill)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(actionLabel, color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Full-screen load failure: sanitized copy + iOS primary CTA (no raw host/IP). */
@Composable
fun IosErrorState(
    error: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val body = remember(error) { context.userFacingErrorMessage(error) }
    val network = remember(error) { UserFacingError.isNetworkLikeMessage(error) }
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        IosEmptyState(
            title = stringResource(
                if (network) R.string.error_state_connection_title else R.string.error_state_generic_title,
            ),
            body = body,
            actionLabel = stringResource(R.string.common_retry),
            onAction = onRetry,
        )
    }
}

/** Soft inline banner when content is already visible. */
@Composable
fun IosInlineErrorText(
    error: String?,
    modifier: Modifier = Modifier,
) {
    if (error.isNullOrBlank()) return
    val context = LocalContext.current
    val text = remember(error) { context.userFacingErrorMessage(error) }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = iosSecondaryMutedTextColor(),
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth(),
    )
}

/** Shared iOS form sheet: Cancel | Title | Done — full-height card like SwiftUI `.sheet`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IosFormSheetScaffold(
    title: String,
    onDismiss: () -> Unit,
    cancelLabel: String,
    onCancel: (() -> Unit)? = null,
    doneLabel: String? = null,
    onDone: (() -> Unit)? = null,
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    searchPlaceholder: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val link = iosAccentLinkColor()
    val secondary = iosSecondaryMutedTextColor()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = iosChromePageBackground(),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                // Keep sheet edge-to-edge, but push chrome below punch-hole / status bar.
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Compact grabber — Material default DragHandle adds ~24dp vertical chrome.
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(secondary.copy(alpha = 0.45f)),
                )
            }
            // 44pt nav bar row like UINavigationBar (not Material TextButton min height).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    cancelLabel,
                    color = link,
                    fontSize = 17.sp,
                    modifier = Modifier
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                            onClick = { onCancel?.invoke() ?: onDismiss() },
                        )
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                )
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (doneLabel != null && onDone != null) {
                    Text(
                        doneLabel,
                        color = link,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = onDone,
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                    )
                } else {
                    Spacer(Modifier.width(56.dp))
                }
            }
            if (searchQuery != null && onSearchQueryChange != null && searchPlaceholder != null) {
                IosSearchField(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    placeholder = searchPlaceholder,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            content()
        }
    }
}

@Composable
fun IosFormToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    showDivider: Boolean = true,
) {
    val iosGreen = Color(0xFF34C759)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = iosLabelPrimaryColor(),
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        )
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedTrackColor = iosGreen,
                checkedThumbColor = Color.White,
                uncheckedTrackColor = iosSegmentTrackColor(),
                uncheckedThumbColor = Color.White,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
    if (showDivider) IosGroupedDivider()
}

/** Single-select Form row with trailing checkmark (Language / Appearance / Units). */
@Composable
fun IosCheckmarkRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    showDivider: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = iosLabelPrimaryColor(),
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = iosAccentLinkColor(),
            )
        }
    }
    if (showDivider) IosGroupedDivider()
}
