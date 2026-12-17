package com.divehub.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalDiveHubDarkTheme = staticCompositionLocalOf { false }

@Composable
fun ProvideDiveHubDarkTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDiveHubDarkTheme provides darkTheme, content = content)
}

@Composable
fun iosChromePageBackground(): Color =
    if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.pageBackground else IosDesign.Profile.pageBackground

@Composable
fun iosGroupedFormPageBackground(): Color = iosChromePageBackground()

@Composable
fun iosGroupedCardColor(): Color =
    if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.groupedCard else IosDesign.Profile.groupedCard

@Composable
fun iosAccentLinkColor(): Color =
    if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.systemBlue else IosDesign.Profile.linkBlue

@Composable
fun iosSecondaryMutedTextColor(): Color =
    if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.secondaryLabel else IosDesign.Profile.secondaryLabel

@Composable
fun iosLabelPrimaryColor(): Color =
    if (LocalDiveHubDarkTheme.current) Color.White else IosDesign.Explore.labelPrimary

@Composable
fun iosLabelSecondaryColor(): Color =
    if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.secondaryLabel else IosDesign.Explore.labelSecondary

@Composable
fun iosSegmentTrackColor(): Color =
    if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.segmentTrack else IosDesign.Explore.segmentTrack

@Composable
fun iosSearchFillColor(): Color =
    if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.segmentTrack else IosDesign.Explore.searchFill

@Composable
fun iosFilterInactiveFillColor(): Color =
    if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.segmentTrack else IosDesign.Explore.filterInactiveFill

@Composable
fun iosHairlineStrokeColor(alpha: Float = 0.12f): Color =
    if (LocalDiveHubDarkTheme.current) Color.White.copy(alpha = alpha) else Color.Black.copy(alpha = alpha)

@Composable
fun iosSegmentThumbColor(): Color =
    if (LocalDiveHubDarkTheme.current) Color(0xFF3A3A3C) else IosDesign.Explore.segmentThumb

object DarkChrome {
    val pageBackground = Color(0xFF121212)
    val groupedCard = Color(0xFF1E1E1E)
}

object Chat {
    val bubbleOutgoing = Color(0xFF007AFF)
    val bubbleIncomingLight = Color(0xFFE5E5EA)
    val bubbleIncomingDark = Color(0xFF2C2C2E)
}

@Composable
fun exploreChromeColors(): ExploreChromeColors = ExploreChromeColors(
    pageBackground = if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.pageBackground else IosDesign.Explore.pageBackground,
    /** iOS list canvas: grouped page bg; cards sit on secondarySystemBackground. */
    listBackground = if (LocalDiveHubDarkTheme.current) IosDesign.DarkChrome.pageBackground else IosDesign.Explore.listBackground,
)

data class ExploreChromeColors(
    val pageBackground: Color,
    val listBackground: Color,
)

@Composable
fun groupedSurface(): Color = iosGroupedCardColor()

@Composable
fun linkBlue(): Color = iosAccentLinkColor()

@Composable
fun secondaryLabel(): Color = iosSecondaryMutedTextColor()
