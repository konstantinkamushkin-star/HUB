package com.divehub.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object IosDesign {
    val ScreenPadding = 16.dp
    val SectionSpacing = 12.dp
    /** Space below status bar before large title text (shared by all tab roots). */
    val LargeTitleTopPadding = 8.dp
    val LargeTitleBottomPadding = 6.dp
    /** Matches iOS `DiveHubTabBarStyle.rowHeight` (62pt). */
    val TabBarRowHeight = 62.dp
    val CardCorner = RoundedCornerShape(12.dp)
    val SearchFieldCorner = RoundedCornerShape(10.dp)
    val CapsuleShape = RoundedCornerShape(999.dp)
    val BubbleCorner = RoundedCornerShape(16.dp)
    val SmallChipCorner = RoundedCornerShape(8.dp)
    val CardElevation = 0.dp
    val AvatarSizeLarge = 80.dp
    val AvatarSizeMedium = 50.dp
    val AvatarSizeSmall = 40.dp
    val BubbleMaxWidth = 300.dp
    val destructiveRed = Color(0xFFFF3B30)
    val toolbarCapsuleStroke = Color(0x14000000)
    val ultraThinMaterialLight = Color(0xB8FFFFFF)
    val ultraThinMaterialDark = Color(0xB81C1C1E)
    /** iOS `systemChromeMaterial` tab bar / map floating controls */
    val systemChromeMaterialLight = Color(0xE8F2F2F7)
    val systemChromeMaterialDark = Color(0xE81C1C1E)
    val mapControlCorner = RoundedCornerShape(12.dp)
    val tabBarContentBottomExtra = 14.dp
    /** Full system nav inset under the tab bar (was 0.5 — caused overlap with 3-button nav). */
    val tabBarBottomSafeAreaFactor = 1f

    /** UISegmentedControl track, UISearchBar fill, filter pills — iOS system colors */
    object Explore {
        val pageBackground = Color.White
        val listBackground = Color(0xFFF2F2F7)
        val segmentTrack = Color(0xFFE5E5EA)
        val segmentThumb = Color.White
        /** Distinct from grouped page bg (#F2F2F7) so search fields stay visible. */
        val searchFill = Color(0xFFE5E5EA)
        val filterActiveBlue = Color(0xFF007AFF)
        val filterActiveFill = Color(0xFF007AFF)
        val filterActiveText = Color.White
        val filterInactiveFill = Color(0xFFE5E5EA)
        /** @deprecated use filterActiveFill + filterActiveText for selected pills */
        val filterSelectedFill = Color(0xFF007AFF)
        val labelPrimary = Color(0xFF000000)
        val labelSecondary = Color(0x993C3C43)
        val navBarIconTint = Color(0xFF111111)
        val navBarButtonFill = Color(0xFFF2F2F7)
        /** iOS system blue for map UI */
        val mapAccent = Color(0xFF007AFF)
        val segmentShadowAmbient = Color(0x1A000000)
        val segmentShadowSpot = Color(0x33000000)
    }

    object Profile {
        val pageBackground = Color(0xFFF2F2F7)
        val groupedCard = Color.White
        val groupedSurface = Color.White
        val secondaryLabel = Color(0x993C3C43)
        val linkBlue = Color(0xFF007AFF)
    }

    object DarkChrome {
        /** iOS `systemBackground` / `systemGroupedBackground` (dark). */
        val pageBackground = Color(0xFF000000)
        /** iOS `secondarySystemBackground` (dark). */
        val groupedSurface = Color(0xFF1C1C1E)
        val groupedCard = Color(0xFF1C1C1E)
        val secondaryLabel = Color(0xFFAEAEB2)
        val systemBlue = Color(0xFF0A84FF)
        /** iOS `systemGray5` (dark) — chip / segment fills on cards. */
        val segmentTrack = Color(0xFF2C2C2E)
    }

    object Chat {
        val bubbleIncoming = Color(0xFFE5E5EA)
        val bubbleOutgoing = Color(0xFF007AFF)
    }
}
