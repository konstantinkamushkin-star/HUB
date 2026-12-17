package com.divehub.app.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.divehub.app.ui.components.IosBlurSurface
import com.divehub.app.ui.components.IosMaterialVariant
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.LocalDiveHubDarkTheme

/**
 * iOS `DiveHubCarouselTabBar`: ~5 column slots, horizontal scroll, pill selection.
 * Used for diver main tabs and partner (dive center) shell — not Material [NavigationBar].
 */
object DiveHubCarouselTabBarTokens {
    /** iOS `DiveHubTabBarStyle.rowHeight`. */
    val rowHeight = 62.dp
    val selectionCorner = 18.dp
    /** iOS `iconSquare` 28 / `iconSize` 26 — glyph fills the square. */
    val iconSquare = 28.dp
    val iconGlyph = 26.dp
    val iconLabelSpacing = 4.dp
    val selectionPaddingH = 6.dp
    val selectionPaddingV = 5.dp
    val itemSpacing = 6.dp
    val rowHorizontalPadding = 16.dp
    val slotEdgePadding = 16.dp
    val slotInterItem = 6.dp
    val slotMin = 54.dp
    /** Wide enough for RU «Исследовать» at 11sp without ellipsis. */
    val slotMax = 88.dp
    val hairline = 1.dp
}

/** Wider slots when the bar is horizontally scrollable (5+ items) so long RU labels fit. */
fun diveHubTabSlotWidth(screenWidthDp: Int, itemCount: Int): Dp {
    val visible = when {
        itemCount <= 4 -> minOf(4, maxOf(2, itemCount))
        else -> 3
    }
    val w = screenWidthDp.dp
    val gaps = DiveHubCarouselTabBarTokens.slotInterItem * (visible - 1)
    val usable = w - DiveHubCarouselTabBarTokens.slotEdgePadding * 2 - gaps
    val per = usable / visible
    return per.coerceIn(DiveHubCarouselTabBarTokens.slotMin, DiveHubCarouselTabBarTokens.slotMax)
}

private val DiveHubPrimary = Color(0xFF0080CC)

@Composable
fun diveHubIosScrollTabBarBottomInset(): Dp {
    val systemNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectiveNavBottom = systemNavBottom * IosDesign.tabBarBottomSafeAreaFactor
    return DiveHubCarouselTabBarTokens.hairline +
        DiveHubCarouselTabBarTokens.rowHeight +
        IosDesign.tabBarContentBottomExtra +
        effectiveNavBottom
}

/** True while the soft keyboard is visible (iOS-style hide chrome while typing). */
@Composable
fun diveHubImeVisible(): Boolean {
    val view = LocalView.current
    var visible by remember { mutableStateOf(false) }
    DisposableEffect(view) {
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            visible = ViewCompat.getRootWindowInsets(view)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        visible = ViewCompat.getRootWindowInsets(view)
            ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        onDispose {
            view.viewTreeObserver.removeOnGlobalLayoutListener(listener)
        }
    }
    return visible
}

/** Bottom padding for scrollable tab content when the tab bar overlays the screen. */
@Composable
fun diveHubTabBarContentPadding(extra: Dp = 0.dp): PaddingValues =
    PaddingValues(bottom = diveHubIosScrollTabBarBottomInset() + extra)

data class DiveHubScrollTabItem(
    val index: Int,
    val icon: ImageVector,
    val label: String,
    /** Unread count on the tab icon (0 = hidden). Chat + notifications for Messages. */
    val badgeCount: Int = 0,
)

/**
 * @param items Each [DiveHubScrollTabItem.index] is the selected tab id (0..n-1).
 */
@Composable
fun DiveHubIosScrollTabBar(
    items: List<DiveHubScrollTabItem>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val configuration = LocalConfiguration.current
    val slotW = remember(items.size, configuration.screenWidthDp) {
        diveHubTabSlotWidth(configuration.screenWidthDp, items.size)
    }
    val listState = rememberLazyListState()
    val isDark = LocalDiveHubDarkTheme.current
    val sorted = remember(items) { items.sortedBy { it.index } }
    val scrollTo = sorted.indexOfFirst { it.index == selectedIndex }.coerceAtLeast(0)
    LaunchedEffect(selectedIndex, items.size) {
        listState.animateScrollToItem(scrollTo)
    }
    IosBlurSurface(
        modifier = modifier.fillMaxWidth(),
        variant = IosMaterialVariant.SystemChrome,
        strokeAlpha = 0.12f,
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.35f else 0.12f),
                thickness = 0.5.dp,
            )
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(DiveHubCarouselTabBarTokens.itemSpacing),
                contentPadding = PaddingValues(horizontal = DiveHubCarouselTabBarTokens.rowHorizontalPadding),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(DiveHubCarouselTabBarTokens.rowHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(sorted) { _, item ->
                    val selected = selectedIndex == item.index
                    val onSurface = MaterialTheme.colorScheme.onSurface
                    val muted = if (isDark) 0.58f else 0.48f
                    val iconTint = if (selected) DiveHubPrimary else onSurface.copy(alpha = 0.42f)
                    val textColor = if (selected) DiveHubPrimary else onSurface.copy(alpha = muted)
                    val ultraThin = if (isDark) IosDesign.ultraThinMaterialDark else IosDesign.ultraThinMaterialLight
                    val selectionShape = RoundedCornerShape(DiveHubCarouselTabBarTokens.selectionCorner)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(DiveHubCarouselTabBarTokens.iconLabelSpacing),
                        modifier = Modifier
                            .width(slotW)
                            .height(DiveHubCarouselTabBarTokens.rowHeight)
                            .clip(selectionShape)
                            .then(
                                if (selected) {
                                    Modifier
                                        .background(ultraThin)
                                        .background(DiveHubPrimary.copy(alpha = if (isDark) 0.22f else 0.14f))
                                        .border(
                                            width = 1.dp,
                                            color = DiveHubPrimary.copy(alpha = 0.38f),
                                            shape = selectionShape,
                                        )
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onSelectIndex(item.index) }
                            .padding(
                                horizontal = DiveHubCarouselTabBarTokens.selectionPaddingH,
                                vertical = DiveHubCarouselTabBarTokens.selectionPaddingV,
                            ),
                    ) {
                        Box(
                            modifier = Modifier.size(DiveHubCarouselTabBarTokens.iconSquare),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = iconTint,
                                modifier = Modifier.size(DiveHubCarouselTabBarTokens.iconGlyph),
                            )
                            if (item.badgeCount > 0) {
                                val badgeText =
                                    if (item.badgeCount > 99) "99+" else "${item.badgeCount}"
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-4).dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFE53935))
                                        .padding(
                                            horizontal = if (item.badgeCount > 9) 4.dp else 5.dp,
                                            vertical = 2.dp,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = badgeText,
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Text(
                            text = item.label,
                            fontSize = 11.sp,
                            lineHeight = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(
                        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() *
                            IosDesign.tabBarBottomSafeAreaFactor,
                    ),
            )
        }
    }
}
