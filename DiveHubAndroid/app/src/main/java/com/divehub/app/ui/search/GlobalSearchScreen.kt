package com.divehub.app.ui.search

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.remote.dto.ExploreItemKind
import com.divehub.app.ui.components.IosCapsuleChip
import com.divehub.app.ui.components.IosEmptyState
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedListRow
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosLargeTitle
import com.divehub.app.ui.components.IosSearchField
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.iosChromePageBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchRoute(graph: AppGraph, innerNav: NavController) {
    val vm: GlobalSearchViewModel = viewModel(factory = GlobalSearchViewModel.factory(graph))
    val state by vm.state.collectAsState()

    LaunchedEffect(Unit) {
        graph.consumePendingGlobalSearchQuery()?.let { q ->
            vm.setQuery(q)
            vm.search()
        }
    }

    LaunchedEffect(state.query) {
        val q = state.query.trim()
        if (q.length < 2) return@LaunchedEffect
        delay(400)
        if (vm.state.value.query.trim() == q) {
            vm.search()
        }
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
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { innerNav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = { vm.search() },
                    enabled = !state.loading && state.query.trim().length >= 2,
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.common_refresh_list),
                    )
                }
            }
            IosLargeTitle(title = stringResource(R.string.search_screen_title))
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            ) {
                IosSearchField(
                    query = state.query,
                    onQueryChange = vm::setQuery,
                    placeholder = stringResource(R.string.search_query_hint),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchCategory.entries.forEach { cat ->
                        IosCapsuleChip(
                            text = searchCategoryLabel(cat),
                            selected = state.category == cat,
                            onClick = { vm.setCategory(cat) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                when {
                    !state.hasSearched -> Text(
                        stringResource(R.string.search_intro_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    state.query.trim().length < 2 -> Text(
                        stringResource(R.string.search_min_chars),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    state.loading && state.sites.isEmpty() && state.users.isEmpty() -> Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                    state.error != null && state.sites.isEmpty() && state.users.isEmpty() -> Text(
                        state.error ?: "",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    else -> PullToRefreshBox(
                        isRefreshing = state.loading && (state.sites.isNotEmpty() || state.users.isNotEmpty()),
                        onRefresh = { vm.search() },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (state.error != null) {
                                item {
                                    Text(
                                        state.error ?: "",
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(bottom = 4.dp),
                                    )
                                }
                            }
                            if (state.users.isNotEmpty() && (state.category == SearchCategory.ALL || state.category == SearchCategory.USERS)) {
                                item {
                                    IosSectionHeader(stringResource(R.string.search_section_users))
                                }
                                item {
                                    IosGroupedSection {
                                        state.users.forEachIndexed { index, u ->
                                            if (index > 0) IosGroupedDivider()
                                            IosGroupedListRow(
                                                title = u.displayName(),
                                                subtitle = u.email,
                                                onClick = {
                                                    val route = if (u.role?.equals("INSTRUCTOR", ignoreCase = true) == true) {
                                                        InnerRoutes.instructorPublic(u.id, null)
                                                    } else {
                                                        InnerRoutes.userProfile(u.id)
                                                    }
                                                    innerNav.navigate(route)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            val filteredSites = state.sites.filter { site ->
                                when (state.category) {
                                    SearchCategory.ALL -> true
                                    SearchCategory.SITES -> site.kind == ExploreItemKind.DIVE_SITE
                                    SearchCategory.CENTERS -> site.kind == ExploreItemKind.DIVE_CENTER
                                    SearchCategory.SHOPS -> site.kind == ExploreItemKind.SHOP
                                    SearchCategory.USERS -> false
                                }
                            }
                            if (filteredSites.isNotEmpty()) {
                                item {
                                    IosSectionHeader(stringResource(R.string.search_section_places))
                                }
                                item {
                                    IosGroupedSection {
                                        filteredSites.forEachIndexed { index, s ->
                                            if (index > 0) IosGroupedDivider()
                                            val kindLabel = when (s.kind) {
                                                ExploreItemKind.DIVE_CENTER -> stringResource(R.string.explore_centers)
                                                ExploreItemKind.SHOP -> stringResource(R.string.explore_shops)
                                                ExploreItemKind.DIVE_SITE -> stringResource(R.string.explore_sites)
                                            }
                                            val sub = listOfNotNull(s.region, s.country).filter { it.isNotBlank() }.joinToString(", ")
                                            IosGroupedListRow(
                                                title = s.name,
                                                subtitle = listOf(kindLabel, sub).filter { it.isNotBlank() }.joinToString(" · "),
                                                onClick = {
                                                    when (s.kind) {
                                                        ExploreItemKind.DIVE_CENTER ->
                                                            innerNav.navigate(InnerRoutes.diveCenterPublic(s.id))
                                                        ExploreItemKind.SHOP ->
                                                            innerNav.navigate(InnerRoutes.shopPublic(s.id))
                                                        ExploreItemKind.DIVE_SITE ->
                                                            innerNav.navigate(
                                                                InnerRoutes.bookingWizard(
                                                                    centerId = null,
                                                                    siteId = s.id,
                                                                    instructorId = null,
                                                                ),
                                                            )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            if (state.hasSearched && !state.loading && state.users.isEmpty() && filteredSites.isEmpty() && state.query.trim().length >= 2) {
                                item {
                                    IosEmptyState(
                                        title = stringResource(R.string.search_no_results),
                                        body = stringResource(R.string.search_intro_hint),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun searchCategoryLabel(category: SearchCategory): String = when (category) {
    SearchCategory.ALL -> stringResource(R.string.search_category_all)
    SearchCategory.SITES -> stringResource(R.string.search_category_sites)
    SearchCategory.CENTERS -> stringResource(R.string.search_category_centers)
    SearchCategory.SHOPS -> stringResource(R.string.search_category_shops)
    SearchCategory.USERS -> stringResource(R.string.search_category_users)
}
