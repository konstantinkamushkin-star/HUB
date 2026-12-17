package com.divehub.app.ui.explore

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.theme.iosChromePageBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreDiveSiteDetailRoute(
    graph: AppGraph,
    innerNav: NavController,
    siteId: String,
    onSignIn: () -> Unit,
) {
    var site by remember { mutableStateOf<ExploreDiveSite?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var contributionMode by remember { mutableStateOf<DiveSiteContributionMode?>(null) }
    val loggedIn by produceState(initialValue = false) {
        graph.tokenStore.accessToken.collect { value = !it.isNullOrBlank() }
    }

    LaunchedEffect(siteId) {
        loading = true
        loadError = null
        val pending = graph.consumePendingExploreDiveSite()
        site = when {
            pending != null && pending.id == siteId -> pending
            else -> null
        }
        // Always prefer full detail (includes photoUrls) over list stub.
        val detailed = runCatching {
            val lang = AppLocale.languageTag
            ExploreRepository(graph).getDiveSiteById(siteId, language = lang)
        }.getOrNull()
        if (detailed != null) {
            site = detailed
        } else if (site == null) {
            site = runCatching {
                val lang = AppLocale.languageTag
                ExploreRepository(graph).getDiveSitesExplore(language = lang, limit = 100, q = null)
                    .items
                    .find { it.id == siteId }
            }.getOrNull()
        }
        if (site == null) {
            loadError = "not_found"
        }
        loading = false
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            IosPushRouteHeader(
                title = site?.name ?: stringResource(R.string.explore_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
                toolbarTrailing = {
                    // iOS Explore sheet: only `exclamationmark.bubble` (no map).
                    if (loggedIn && site != null) {
                        IconButton(
                            onClick = {
                                contributionMode = DiveSiteContributionMode.Correction(site!!)
                            },
                        ) {
                            Icon(
                                Icons.Default.Feedback,
                                contentDescription = stringResource(R.string.dive_site_report_inaccuracy),
                                tint = Color(0xFF0080CC),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                },
            )
            when {
                loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                loadError != null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.common_error))
                        TextButton(onClick = { innerNav.popBackStack() }) {
                            Text(stringResource(R.string.common_back))
                        }
                    }
                }
                site != null -> {
                    val s = site!!
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        ExploreDiveSiteDetailContent(
                            site = s,
                            graph = graph,
                            onReviewSubmitted = { },
                            innerNav = innerNav,
                            onRequestClose = { innerNav.popBackStack() },
                            onReportInaccuracy = {
                                contributionMode = DiveSiteContributionMode.Correction(s)
                            },
                            onShowOnMap = {},
                            onBusinessChat = null,
                            chromeInNavBar = true,
                            onSignIn = onSignIn,
                        )
                    }
                }
            }
        }
    }

    contributionMode?.let { mode ->
        ModalBottomSheet(onDismissRequest = { contributionMode = null }) {
            DiveSiteContributionSheetContent(
                mode = mode,
                graph = graph,
                onDismiss = { contributionMode = null },
                onSignIn = onSignIn,
            )
        }
    }
}
