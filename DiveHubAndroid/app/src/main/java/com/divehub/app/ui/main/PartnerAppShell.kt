package com.divehub.app.ui.main

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import com.divehub.app.ui.admin.AdminWebPanelRoute
import com.divehub.app.ui.components.IosBorderedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.diveHubApp
import com.divehub.app.data.AdminBookingsRepository
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.InventoryRepository
import com.divehub.app.data.local.AdminDashboardLayout
import com.divehub.app.data.remote.dto.AdminBookingLocal
import com.divehub.app.data.remote.dto.DiveCenterBriefDto
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.data.remote.dto.scheduleCenterLabel
import com.divehub.app.data.remote.dto.ShopV1DetailDto
import com.divehub.app.data.repository.ShopRepository
import com.divehub.app.data.repository.TripsRepository
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosLargeTitle
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.components.IosSettingsRow
import com.divehub.app.ui.components.IosStatGrid2x2
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.util.userFacingErrorMessage
import com.divehub.app.ui.admin.AdminHomeDashboardIos
import com.divehub.app.ui.admin.AdminPanelConfigureBottomSheet
import com.divehub.app.ui.admin.parseAdminIosHomeConfig
import com.divehub.app.ui.admin.CenterServicesTabRoute
import com.divehub.app.ui.explore.ExploreRoute
import com.divehub.app.ui.feed.FeedRoute
import com.divehub.app.ui.chat.ChatRoute
import com.divehub.app.ui.navigation.AppShellKind
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.Routes
import com.divehub.app.ui.partner.InstructorPhotoTab
import com.divehub.app.ui.partner.InstructorScheduleTab
import com.divehub.app.ui.partner.PartnerAnalyticsTab
import com.divehub.app.ui.partner.PartnerCoursesTab
import com.divehub.app.ui.partner.ShopSellTab
import com.divehub.app.ui.profile.ProfileScreen
import com.divehub.app.ui.trips.TripsListTabContent
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

@Composable
fun PartnerAppShell(
    kind: AppShellKind,
    graph: AppGraph,
    innerNav: NavController,
    rootNav: NavController,
    sessionVm: SessionViewModel,
    onLoggedOut: () -> Unit,
) {
    val user by sessionVm.user.collectAsState()
    var tab by rememberSaveable(kind) { mutableIntStateOf(0) }

    val title = when (kind) {
        AppShellKind.ADMIN -> stringResource(R.string.partner_portal_admin_title)
        AppShellKind.SHOP -> stringResource(R.string.partner_portal_shop_title)
        AppShellKind.INSTRUCTOR -> stringResource(R.string.partner_portal_instructor_title)
        AppShellKind.DIVER -> stringResource(R.string.app_name)
    }
    val isSuperAdmin = kind == AppShellKind.ADMIN && user?.role?.uppercase(Locale.ROOT) == "SUPER_ADMIN"
    val showCreateTripFab = kind == AppShellKind.ADMIN || kind == AppShellKind.INSTRUCTOR

    @Suppress("UNCHECKED_CAST")
    val adminLayoutMap: Map<String, Any?>? =
        (user?.diverProfile?.get("adminDashboardLayout") as? Map<*, *>)
            ?.mapNotNull { (k, v) -> (k as? String)?.let { it to v } }
            ?.toMap()

    var revealedTabs by remember { mutableStateOf(setOf<String>()) }
    val diveCenterTabKeys = remember(adminLayoutMap, revealedTabs) {
        PartnerShellTab.visibleKeys(adminLayoutMap, revealedTabs)
    }

    LaunchedEffect(isSuperAdmin, diveCenterTabKeys.size) {
        when {
            isSuperAdmin && tab !in 0..1 -> tab = 0
            kind == AppShellKind.ADMIN && !isSuperAdmin && tab >= diveCenterTabKeys.size -> {
                tab = (diveCenterTabKeys.size - 1).coerceAtLeast(0)
            }
            kind == AppShellKind.INSTRUCTOR && tab !in 0..3 -> tab = 0
            kind == AppShellKind.SHOP && tab !in 0..5 -> tab = 0
        }
    }

    fun navigateAdminTabKey(key: String) {
        if (kind != AppShellKind.ADMIN || isSuperAdmin) return
        val k = key.lowercase(Locale.ROOT)
        if (k == "instructors") {
            val centerId = user?.diveCenterId?.trim().orEmpty()
            if (centerId.isNotBlank()) {
                innerNav.navigate(InnerRoutes.centerInstructors(centerId))
            } else {
                innerNav.navigate(InnerRoutes.DiveCenterAdminProfile)
            }
            return
        }
        if (k !in PartnerShellTab.orderedKeys) return
        val nextRevealed = if (k in diveCenterTabKeys) revealedTabs else revealedTabs + k
        if (nextRevealed != revealedTabs) revealedTabs = nextRevealed
        val idx = PartnerShellTab.visibleKeys(adminLayoutMap, nextRevealed).indexOf(k)
        if (idx >= 0) tab = idx
    }

    LaunchedEffect(kind, isSuperAdmin, diveCenterTabKeys) {
        sessionVm.partnerTabRequests.collect { key ->
            if (kind != AppShellKind.ADMIN || isSuperAdmin) return@collect
            navigateAdminTabKey(key)
        }
    }

    val bottomInset = diveHubIosScrollTabBarBottomInset()

    val app = LocalContext.current.diveHubApp()
    LaunchedEffect(Unit) {
        app.innerNavDeepLinkRequests.collect { route ->
            innerNav.navigate(route) {
                launchSingleTop = true
            }
        }
    }
    LaunchedEffect(Unit) {
        app.businessChatOpenRequests.collect { (peerType, peerId) ->
            innerNav.navigate(InnerRoutes.businessChatOpen(peerType, peerId)) {
                launchSingleTop = true
            }
        }
    }
    LaunchedEffect(Unit) {
        app.partnerShellTabRequests.collect { key ->
            navigateAdminTabKey(key)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(iosChromePageBackground()),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(bottom = if (kind != AppShellKind.DIVER) bottomInset else 0.dp),
        ) {
            when (kind) {
                AppShellKind.ADMIN -> {
                    if (isSuperAdmin) {
                        when (tab) {
                            SuperAdminShellTab.WEB_PANEL -> AdminWebPanelRoute(
                                graph = graph,
                                innerNav = innerNav,
                                user = user,
                                embeddedInTab = true,
                                onSignIn = onLoggedOut,
                            )
                            SuperAdminShellTab.PROFILE -> ProfileScreen(
                                graph = graph,
                                sessionVm = sessionVm,
                                user = user,
                                innerNav = innerNav,
                                rootNav = rootNav,
                                onLoggedOut = onLoggedOut,
                            )
                        }
                    } else {
                        val key = diveCenterTabKeys.getOrNull(tab) ?: PartnerShellTab.DASHBOARD
                        AdminDiveCenterTabPage(
                            tabKey = key,
                            graph = graph,
                            sessionVm = sessionVm,
                            innerNav = innerNav,
                            rootNav = rootNav,
                            user = user,
                            showCreateTripFab = showCreateTripFab,
                            onLoggedOut = onLoggedOut,
                            onNavigateToTabKey = ::navigateAdminTabKey,
                        )
                    }
                }
                AppShellKind.INSTRUCTOR -> when (tab) {
                    InstructorShellTab.DASHBOARD -> InstructorHomeTab(
                        graph = graph,
                        innerNav = innerNav,
                        portalTitle = title,
                        user = user,
                        onOpenSchedule = { tab = InstructorShellTab.SCHEDULE },
                        onOpenPhoto = { tab = InstructorShellTab.PHOTO },
                    )
                    InstructorShellTab.SCHEDULE -> InstructorScheduleTab(graph = graph)
                    InstructorShellTab.PHOTO -> InstructorPhotoTab(innerNav = innerNav)
                    InstructorShellTab.PROFILE -> ProfileScreen(
                        graph = graph,
                        sessionVm = sessionVm,
                        user = user,
                        innerNav = innerNav,
                        rootNav = rootNav,
                        onLoggedOut = onLoggedOut,
                    )
                }
                AppShellKind.SHOP -> when (tab) {
                    ShopShellTab.DASHBOARD -> ShopHomeTab(
                        graph = graph,
                        shopId = user?.shopId,
                        portalTitle = title,
                        user = user,
                        onOpenTrips = { tab = ShopShellTab.PRODUCTS },
                    )
                    ShopShellTab.MY_SHOP -> ShopHomeTab(
                        graph = graph,
                        shopId = user?.shopId,
                        portalTitle = stringResource(R.string.shop_tab_store_title),
                        user = user,
                        onOpenTrips = { tab = ShopShellTab.PRODUCTS },
                    )
                    ShopShellTab.PRODUCTS -> ShopSellTab(graph = graph, innerNav = innerNav, fixedSegment = 0)
                    ShopShellTab.ORDERS -> ShopSellTab(graph = graph, innerNav = innerNav, fixedSegment = 1)
                    ShopShellTab.ANALYTICS -> PartnerAnalyticsTab(graph = graph)
                    ShopShellTab.PROFILE -> ProfileScreen(
                        graph = graph,
                        sessionVm = sessionVm,
                        user = user,
                        innerNav = innerNav,
                        rootNav = rootNav,
                        onLoggedOut = onLoggedOut,
                    )
                }
                AppShellKind.DIVER -> PartnerDashboardTab(portalTitle = title, user = user)
            }
        }

        if (kind != AppShellKind.DIVER) {
            val barItems = when (kind) {
                AppShellKind.ADMIN -> if (isSuperAdmin) {
                    SuperAdminShellTab.scrollTabItems()
                } else {
                    PartnerShellTab.scrollTabItems(diveCenterTabKeys)
                }
                AppShellKind.INSTRUCTOR -> InstructorShellTab.scrollTabItems()
                AppShellKind.SHOP -> ShopShellTab.scrollTabItems()
                AppShellKind.DIVER -> emptyList()
            }
            DiveHubIosScrollTabBar(
                items = barItems,
                selectedIndex = tab,
                onSelectIndex = { tab = it },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun AdminDiveCenterTabPage(
    tabKey: String,
    graph: AppGraph,
    sessionVm: SessionViewModel,
    innerNav: NavController,
    rootNav: NavController,
    user: UserDto?,
    showCreateTripFab: Boolean,
    onLoggedOut: () -> Unit,
    onNavigateToTabKey: (String) -> Unit,
) {
    when (tabKey.lowercase(Locale.ROOT)) {
        PartnerShellTab.DASHBOARD -> AdminHomeTab(
            graph = graph,
            sessionVm = sessionVm,
            user = user,
            onNavigateToTabKey = onNavigateToTabKey,
            onOpenTripDetail = { tripId -> innerNav.navigate(InnerRoutes.tripDetail(tripId)) },
            onOpenTrips = { onNavigateToTabKey(PartnerShellTab.TRIPS) },
        )
        PartnerShellTab.EXPLORE -> ExploreRoute(
            graph = graph,
            innerNav = innerNav,
            onSignIn = onLoggedOut,
        )
        PartnerShellTab.FEED -> FeedRoute(graph = graph)
        PartnerShellTab.COURSES -> PartnerCoursesTab(graph = graph, innerNav = innerNav)
        PartnerShellTab.TRIPS -> TripsListTabContent(
            graph = graph,
            innerNav = innerNav,
            showCreateFab = showCreateTripFab,
            onCreateTrip = { innerNav.navigate(InnerRoutes.TripCreate) },
        )
        PartnerShellTab.PHOTO -> InstructorPhotoTab(innerNav = innerNav)
        PartnerShellTab.SERVICES -> CenterServicesTabRoute(graph = graph, sessionVm = sessionVm)
        PartnerShellTab.CHATS -> ChatRoute(graph = graph, innerNav = innerNav)
        PartnerShellTab.PROFILE -> ProfileScreen(
            graph = graph,
            sessionVm = sessionVm,
            user = user,
            innerNav = innerNav,
            rootNav = rootNav,
            onLoggedOut = onLoggedOut,
        )
        else -> AdminHomeTab(
            graph = graph,
            sessionVm = sessionVm,
            user = user,
            onNavigateToTabKey = onNavigateToTabKey,
            onOpenTripDetail = { tripId -> innerNav.navigate(InnerRoutes.tripDetail(tripId)) },
            onOpenTrips = { onNavigateToTabKey(PartnerShellTab.TRIPS) },
        )
    }
}

@Composable
private fun InstructorHomeTab(
    graph: AppGraph,
    innerNav: NavController,
    portalTitle: String,
    user: UserDto?,
    onOpenSchedule: () -> Unit,
    onOpenPhoto: () -> Unit,
) {
    var loadGen by remember { mutableIntStateOf(0) }
    var scheduleRows by remember { mutableStateOf<List<AdminBookingLocal>>(emptyList()) }

    LaunchedEffect(loadGen, user?.id) {
        runCatching { AdminBookingsRepository(graph).loadInstructorSchedule() }
            .onSuccess { rows ->
                scheduleRows = rows.sortedWith(compareBy({ it.date }, { it.startTime }))
            }
    }

    val today = remember { LocalDate.now() }
    val todayCount = remember(scheduleRows, today) {
        scheduleRows.count { runCatching { LocalDate.parse(it.date) }.getOrNull() == today }
    }
    val weekCount = remember(scheduleRows, today) {
        val weekStart = today.with(DayOfWeek.MONDAY)
        val weekEnd = weekStart.plusWeeks(1)
        scheduleRows.count { b ->
            val d = runCatching { LocalDate.parse(b.date) }.getOrNull() ?: return@count false
            !d.isBefore(weekStart) && d.isBefore(weekEnd)
        }
    }
    val upcomingCount = remember(scheduleRows, today) {
        scheduleRows.count { b ->
            val d = runCatching { LocalDate.parse(b.date) }.getOrNull() ?: return@count false
            d.isAfter(today) && !b.status.equals("cancelled", ignoreCase = true)
        }
    }
    val completedCount = remember(scheduleRows) {
        scheduleRows.count { it.status.equals("completed", ignoreCase = true) }
    }
    val upcomingPreview = remember(scheduleRows, today) {
        scheduleRows
            .filter { b ->
                val d = runCatching { LocalDate.parse(b.date) }.getOrNull() ?: return@filter false
                !d.isBefore(today) && !b.status.equals("cancelled", ignoreCase = true)
            }
            .take(3)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(iosChromePageBackground())
            .verticalScroll(rememberScrollState()),
    ) {
        IosLargeTitle(
            title = portalTitle,
            trailing = {
                IconButton(onClick = { loadGen++ }) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.common_refresh),
                    )
                }
            },
        )
        user?.let { u ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = IosDesign.ScreenPadding, vertical = 4.dp),
            ) {
                Text(u.displayName(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(u.email, style = MaterialTheme.typography.bodySmall, color = IosDesign.Profile.secondaryLabel)
                u.role?.let {
                    Text(
                        stringResource(R.string.profile_role, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = IosDesign.Profile.secondaryLabel,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        IosStatGrid2x2(
            cells = listOf(
                stringResource(R.string.instructor_stat_today) to todayCount.toString(),
                stringResource(R.string.instructor_stat_this_week) to weekCount.toString(),
                stringResource(R.string.instructor_stat_upcoming) to upcomingCount.toString(),
                stringResource(R.string.instructor_stat_completed) to completedCount.toString(),
            ),
        )
        IosSectionHeader(stringResource(R.string.instructor_today_schedule))
        IosGroupedSection {
            if (upcomingPreview.isEmpty()) {
                Text(
                    stringResource(R.string.instructor_schedule_empty_today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = IosDesign.Profile.secondaryLabel,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                upcomingPreview.forEachIndexed { index, booking ->
                    if (index > 0) IosGroupedDivider()
                    InstructorSchedulePreviewRow(booking)
                }
            }
        }
        IosSectionHeader(stringResource(R.string.admin_home_quick_actions))
        IosGroupedSection {
            IosSettingsRow(
                title = stringResource(R.string.instructor_open_schedule),
                onClick = onOpenSchedule,
            )
            IosGroupedDivider()
            IosSettingsRow(
                title = stringResource(R.string.instructor_open_photo_tab),
                onClick = onOpenPhoto,
            )
            IosGroupedDivider()
            IosSettingsRow(
                title = stringResource(R.string.instructor_open_dive_editor),
                onClick = { innerNav.navigate(InnerRoutes.DiveEditor) },
            )
            IosGroupedDivider()
            IosSettingsRow(
                title = stringResource(R.string.instructor_open_notifications),
                onClick = { innerNav.navigate(InnerRoutes.Notifications) },
            )
        }
        Text(
            stringResource(R.string.instructor_dashboard_hint),
            style = MaterialTheme.typography.bodySmall,
            color = IosDesign.Profile.secondaryLabel,
            modifier = Modifier.padding(IosDesign.ScreenPadding),
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun InstructorSchedulePreviewRow(booking: AdminBookingLocal) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "${booking.date} · ${booking.startTime}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                stringResource(
                    R.string.instructor_schedule_center,
                    booking.scheduleCenterLabel(),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = IosDesign.Profile.secondaryLabel,
            )
        }
    }
}

@Composable
private fun AdminHomeTab(
    graph: AppGraph,
    sessionVm: SessionViewModel,
    user: UserDto?,
    onNavigateToTabKey: (String) -> Unit,
    onOpenTripDetail: (String) -> Unit,
    onOpenTrips: () -> Unit,
) {
    var showCustomize by remember { mutableStateOf(false) }
    val iosConfig = parseAdminIosHomeConfig(user?.diverProfile)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = IosDesign.ScreenPadding)
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AdminHomeDashboardIos(
            config = iosConfig,
            graph = graph,
            loadGen = 0,
            onOpenCustomize = { showCustomize = true },
            onNavigateToShellTab = onNavigateToTabKey,
            onOpenTripDetail = onOpenTripDetail,
            onOpenTrips = onOpenTrips,
        )
    }

    if (showCustomize && user != null) {
        AdminPanelConfigureBottomSheet(
            graph = graph,
            user = user,
            sessionVm = sessionVm,
            onDismiss = { showCustomize = false },
        )
    }
}

@Composable
private fun ShopHomeTab(
    graph: AppGraph,
    shopId: String?,
    portalTitle: String,
    user: UserDto?,
    onOpenTrips: () -> Unit,
) {
    var loadGen by remember { mutableIntStateOf(0) }
    var shop by remember { mutableStateOf<ShopV1DetailDto?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current

    LaunchedEffect(shopId, loadGen) {
        when {
            shopId.isNullOrBlank() -> {
                shop = null
                loadError = null
                loading = false
            }
            else -> {
                loading = true
                loadError = null
                shop = null
                runCatching { ShopRepository(graph).getShop(shopId) }
                    .onSuccess {
                        shop = it
                        loading = false
                    }
                    .onFailure { e ->
                        loadError = ctx.userFacingErrorMessage(e)
                        loading = false
                    }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(portalTitle, style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.shop_portal_subtitle),
            style = MaterialTheme.typography.bodyLarge,
        )
        user?.let { u ->
            Spacer(Modifier.height(8.dp))
            Text(u.displayName(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(u.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            u.role?.let {
                Text(
                    stringResource(R.string.profile_role, it),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.shop_my_store_section),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        when {
            shopId.isNullOrBlank() -> Text(
                stringResource(R.string.shop_no_shop_id),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            loading && shop == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.size(12.dp))
                Text(
                    stringResource(R.string.shop_loading_profile),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            loadError != null -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    loadError ?: stringResource(R.string.common_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = { loadGen++ }) {
                    Text(stringResource(R.string.common_retry))
                }
            }
            shop != null -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val s = shop!!
                Text(s.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                listOfNotNull(s.city, s.country).joinToString(", ").takeIf { it.isNotBlank() }?.let { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                s.address?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val rating = s.averageRating
                val reviews = s.reviewCount
                if (rating != null && rating > 0.0) {
                    Text(
                        stringResource(R.string.shop_rating_line, rating, reviews ?: 0),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                s.description?.take(200)?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
                s.website?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                    Spacer(Modifier.height(8.dp))
                    IosBorderedButton(
                        onClick = {
                            val href = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(href)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.shop_open_website))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.shop_dashboard_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onOpenTrips,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.shop_open_trips))
        }
    }
}

@Composable
private fun PartnerDashboardTab(
    portalTitle: String,
    user: UserDto?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(portalTitle, style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.partner_portal_subtitle),
            style = MaterialTheme.typography.bodyLarge,
        )
        user?.let { u ->
            Spacer(Modifier.height(8.dp))
            Text(u.displayName(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(u.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            u.role?.let {
                Text(
                    stringResource(R.string.profile_role, it),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.partner_dashboard_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PartnerMoreTab(
    kind: AppShellKind,
    graph: AppGraph,
    innerNav: NavController,
    rootNav: NavController,
    sessionVm: SessionViewModel,
    onLoggedOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            stringResource(R.string.partner_quick_links),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(R.string.partner_portal_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        PartnerMoreSection(title = stringResource(R.string.partner_more_section_tools)) {
            MoreLinkRow(
                label = stringResource(R.string.screen_notifications),
                icon = Icons.Default.Notifications,
                onClick = { innerNav.navigate(InnerRoutes.Notifications) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            MoreLinkRow(
                label = stringResource(R.string.partner_photo_open_editor),
                icon = Icons.Default.PhotoCamera,
                onClick = { innerNav.navigate(InnerRoutes.DiveEditor) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            MoreLinkRow(
                label = stringResource(R.string.profile_edit_title),
                icon = Icons.Default.Person,
                onClick = { innerNav.navigate(InnerRoutes.EditProfile) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            MoreLinkRow(
                label = stringResource(R.string.screen_statistics),
                icon = Icons.Default.BarChart,
                onClick = { innerNav.navigate(InnerRoutes.Statistics) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            MoreLinkRow(
                label = stringResource(R.string.trip_create_title),
                icon = Icons.Default.Add,
                onClick = { innerNav.navigate(InnerRoutes.TripCreate) },
            )
        }

        if (kind == AppShellKind.ADMIN) {
            PartnerMoreSection(title = stringResource(R.string.partner_more_section_admin)) {
                MoreLinkRow(
                    label = stringResource(R.string.admin_web_panel_title),
                    icon = Icons.Default.Language,
                    onClick = { innerNav.navigate(InnerRoutes.AdminWebPanel) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                MoreLinkRow(
                    label = stringResource(R.string.inventory_title),
                    icon = Icons.Default.Inventory2,
                    onClick = { innerNav.navigate(InnerRoutes.Inventory) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                MoreLinkRow(
                    label = stringResource(R.string.admin_booking_calendar_title),
                    icon = Icons.Default.DateRange,
                    onClick = { innerNav.navigate(InnerRoutes.AdminBookingCalendar) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                MoreLinkRow(
                    label = stringResource(R.string.admin_bookings_title),
                    icon = Icons.AutoMirrored.Filled.Assignment,
                    onClick = { innerNav.navigate(InnerRoutes.AdminBookingManagement) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                MoreLinkRow(
                    label = stringResource(R.string.admin_affiliated_sites_title),
                    icon = Icons.Default.Link,
                    onClick = { innerNav.navigate(InnerRoutes.AdminAffiliatedSites) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                MoreLinkRow(
                    label = stringResource(R.string.admin_shops_title),
                    icon = Icons.Default.Store,
                    onClick = { innerNav.navigate(InnerRoutes.AdminShopsManagement) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                MoreLinkRow(
                    label = stringResource(R.string.admin_gear_title),
                    icon = Icons.Default.Build,
                    onClick = { innerNav.navigate(InnerRoutes.AdminGearManagement) },
                )
            }
        }

        PartnerMoreSection(title = stringResource(R.string.partner_more_section_account)) {
            MoreLinkRow(
                label = stringResource(R.string.screen_settings),
                icon = Icons.Default.Settings,
                onClick = { innerNav.navigate(InnerRoutes.Settings) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            MoreLinkRow(
                label = stringResource(R.string.screen_help),
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                onClick = { innerNav.navigate(InnerRoutes.Help) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            MoreLinkRow(
                label = stringResource(R.string.help_partner_application_button),
                icon = Icons.Default.Person,
                onClick = { rootNav.navigate(Routes.PartnerRegistration) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            MoreLinkRow(
                label = stringResource(R.string.partner_open_website),
                icon = Icons.Default.Public,
                onClick = {
                    scope.launch {
                        val base = graph.tokenStore.getRootBaseUrl()
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(base)))
                        }
                    }
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                scope.launch {
                    sessionVm.logout()
                    onLoggedOut()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ExitToApp,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.profile_logout))
        }
    }
}

@Composable
private fun PartnerMoreSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun MoreLinkRow(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        leadingContent = {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun AdminKpiGrid(
    bookingsCount: Int,
    bookingsPending: Int,
    bookingsRevenue: String,
    inventoryCount: Int,
    inventoryMaintenance: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AdminStatCard(
                label = stringResource(R.string.admin_stat_bookings_total),
                value = bookingsCount.toString(),
                modifier = Modifier.weight(1f),
            )
            AdminStatCard(
                label = stringResource(R.string.admin_stat_pending),
                value = bookingsPending.toString(),
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AdminStatCard(
                label = stringResource(R.string.admin_stat_revenue),
                value = bookingsRevenue,
                modifier = Modifier.weight(1f),
            )
            AdminStatCard(
                label = stringResource(R.string.admin_stat_inventory),
                value = inventoryCount.toString(),
                subtitle = stringResource(R.string.admin_stat_inventory_maint, inventoryMaintenance),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AdminStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            subtitle?.let { line ->
                Spacer(Modifier.height(4.dp))
                Text(
                    line,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
