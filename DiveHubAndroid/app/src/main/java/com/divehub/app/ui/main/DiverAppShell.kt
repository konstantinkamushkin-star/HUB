package com.divehub.app.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CameraEnhance
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.diveHubApp
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.chat.ChatRoute
import com.divehub.app.ui.diveeditor.DiveEditorRoute
import com.divehub.app.ui.explore.ExploreRoute
import com.divehub.app.ui.feed.FeedRoute
import com.divehub.app.ui.logbook.LogbookRoute
import com.divehub.app.ui.profile.ProfileScreen
import com.divehub.app.ui.social.SocialRoute
import com.divehub.app.ui.trips.TripsTabRoute
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DiverAppShell(
    graph: AppGraph,
    innerNav: NavController,
    rootNav: NavController,
    sessionVm: SessionViewModel,
    onLoggedOut: () -> Unit,
) {
    val user by sessionVm.user.collectAsState()
    var diveEditorEnabled by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        diveEditorEnabled = graph.tokenStore.isDiveEditorEnabled()
    }

    // Survive push of trip/profile/etc. onto innerNav — plain remember resets to Explore (0).
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openChatFriendId by rememberSaveable { mutableStateOf<String?>(null) }
    var hideTabBar by remember { mutableStateOf(false) }
    var messagesTabUnread by remember { mutableIntStateOf(0) }
    val imeVisible = diveHubImeVisible()
    val showTabBar = !hideTabBar && !imeVisible
    val app = LocalContext.current.diveHubApp()
    val lifecycleOwner = LocalLifecycleOwner.current

    suspend fun refreshMessagesTabUnread() {
        messagesTabUnread = withContext(Dispatchers.IO) {
            runCatching {
                val chatUnread = graph.chatApi().conversations()
                    .sumOf { it.unreadCount.coerceAtLeast(0) }
                val notifPage = graph.notificationsApi().list()
                val notifUnread = notifPage.unreadTotal
                    ?: notifPage.notifications.count { !it.isRead }
                chatUnread + notifUnread.coerceAtLeast(0)
            }.getOrDefault(0)
        }
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            refreshMessagesTabUnread()
            while (true) {
                delay(45_000L)
                refreshMessagesTabUnread()
            }
        }
    }

    LaunchedEffect(tab) {
        if (tab != DiverTabIndices.CHAT) {
            hideTabBar = false
            refreshMessagesTabUnread()
        }
    }
    LaunchedEffect(Unit) {
        app.diverTabEvents.collect { tab = it }
    }

    LaunchedEffect(Unit) {
        app.businessChatOpenRequests.collect { (peerType, peerId) ->
            innerNav.navigate(InnerRoutes.businessChatOpen(peerType, peerId))
        }
    }

    LaunchedEffect(Unit) {
        app.innerNavDeepLinkRequests.collect { route ->
            innerNav.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(diveEditorEnabled) {
        if (diveEditorEnabled) {
            if (tab == DiverTabIndices.PROFILE_NO_EDITOR) tab = DiverTabIndices.PROFILE_WITH_EDITOR
        } else {
            when (tab) {
                DiverTabIndices.PROFILE_WITH_EDITOR -> tab = DiverTabIndices.PROFILE_NO_EDITOR
                DiverTabIndices.DIVE_EDITOR -> tab = DiverTabIndices.EXPLORE
            }
        }
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentColor = iosLabelPrimaryColor(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(iosChromePageBackground()),
        ) {
            when (tab) {
                DiverTabIndices.EXPLORE -> ExploreRoute(
                    graph = graph,
                    innerNav = innerNav,
                    onSignIn = onLoggedOut,
                )
                DiverTabIndices.FEED -> FeedRoute(graph, innerNav)
                DiverTabIndices.LOGBOOK -> LogbookRoute(
                    graph,
                    innerNav,
                    onSignIn = onLoggedOut,
                )
                DiverTabIndices.TRIPS -> TripsTabRoute(graph = graph, innerNav = innerNav, currentUser = user)
                DiverTabIndices.SOCIAL -> SocialRoute(
                    graph = graph,
                    innerNav = innerNav,
                    onOpenChat = { friendId ->
                        openChatFriendId = friendId
                        tab = DiverTabIndices.CHAT
                    },
                    onSignIn = onLoggedOut,
                )
                DiverTabIndices.CHAT -> ChatRoute(
                    graph = graph,
                    innerNav = innerNav,
                    openFriendId = openChatFriendId,
                    onOpenFriendConsumed = { openChatFriendId = null },
                    onHideTabBarChange = { hideTabBar = it },
                )
                DiverTabIndices.DIVE_EDITOR -> {
                    if (diveEditorEnabled) {
                        DiveEditorRoute()
                    } else {
                        ProfileScreen(
                            graph = graph,
                            sessionVm = sessionVm,
                            user = user,
                            innerNav = innerNav,
                            rootNav = rootNav,
                            onLoggedOut = onLoggedOut,
                        )
                    }
                }
                DiverTabIndices.PROFILE_WITH_EDITOR,
                DiverTabIndices.PROFILE_NO_EDITOR,
                -> ProfileScreen(
                    graph = graph,
                    sessionVm = sessionVm,
                    user = user,
                    innerNav = innerNav,
                    rootNav = rootNav,
                    onLoggedOut = onLoggedOut,
                )
            }

            if (showTabBar) {
                DiveHubIosScrollTabBar(
                    items = diverScrollTabItems(
                        diveEditorEnabled = diveEditorEnabled,
                        messagesUnread = messagesTabUnread,
                    ),
                    selectedIndex = tab,
                    onSelectIndex = { tab = it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

@Composable
private fun diverScrollTabItems(
    diveEditorEnabled: Boolean,
    messagesUnread: Int,
): List<DiveHubScrollTabItem> = buildList {
    add(DiveHubScrollTabItem(DiverTabIndices.EXPLORE, Icons.Default.Search, stringResource(R.string.nav_explore)))
    add(DiveHubScrollTabItem(DiverTabIndices.FEED, Icons.AutoMirrored.Filled.Article, stringResource(R.string.nav_feed)))
    add(DiveHubScrollTabItem(DiverTabIndices.LOGBOOK, Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.nav_logbook)))
    add(DiveHubScrollTabItem(DiverTabIndices.TRIPS, Icons.Default.Flight, stringResource(R.string.nav_trips)))
    add(DiveHubScrollTabItem(DiverTabIndices.SOCIAL, Icons.Default.People, stringResource(R.string.nav_social)))
    add(
        DiveHubScrollTabItem(
            DiverTabIndices.CHAT,
            Icons.AutoMirrored.Filled.Chat,
            stringResource(R.string.nav_chat),
            badgeCount = messagesUnread.coerceAtLeast(0),
        ),
    )
    if (diveEditorEnabled) {
        add(DiveHubScrollTabItem(DiverTabIndices.DIVE_EDITOR, Icons.Default.CameraEnhance, stringResource(R.string.nav_dive_editor)))
        add(DiveHubScrollTabItem(DiverTabIndices.PROFILE_WITH_EDITOR, Icons.Default.AccountCircle, stringResource(R.string.nav_profile)))
    } else {
        add(DiveHubScrollTabItem(DiverTabIndices.PROFILE_NO_EDITOR, Icons.Default.AccountCircle, stringResource(R.string.nav_profile)))
    }
}
