package com.divehub.app.ui.profile

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AdminAffiliatedSitesRepository
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.remote.dto.DiveCenterItemDto
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.components.IosSettingsRow
import com.divehub.app.ui.main.PartnerShellTab
import com.divehub.app.ui.main.SessionViewModel
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.userFacingErrorMessage

@Composable
fun DiveCenterAdminProfileRoute(
    graph: AppGraph,
    innerNav: NavController,
    sessionVm: SessionViewModel,
) {
    val user by sessionVm.user.collectAsState()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var center by remember { mutableStateOf<DiveCenterItemDto?>(null) }
    var instructorsCount by remember { mutableStateOf(0) }
    var affiliatedSitesCount by remember { mutableStateOf(0) }

    LaunchedEffect(user?.diveCenterId) {
        val centerId = user?.diveCenterId?.trim().orEmpty()
        if (centerId.isBlank()) {
            loading = false
            error = graph.application.getString(R.string.dive_center_admin_no_center)
            center = null
            return@LaunchedEffect
        }
        loading = true
        error = null
        runCatching {
            val repo = ExploreRepository(graph)
            val loadedCenter = repo.getDiveCenterById(centerId)
            val instructors = repo.listDiveCenterInstructors(centerId)
            val (sites, sitesErr) = AdminAffiliatedSitesRepository(graph).loadRemoteWithFallback(centerId)
            LoadedCenterAdminData(
                center = loadedCenter,
                instructors = instructors.size,
                affiliatedSites = sites.size,
                softSyncError = sitesErr,
            )
        }.onSuccess { loaded ->
            center = loaded.center
            instructorsCount = loaded.instructors
            affiliatedSitesCount = loaded.affiliatedSites
            loading = false
            error = when {
                loaded.center == null ->
                    graph.application.getString(R.string.dive_center_admin_not_found)
                else -> loaded.softSyncError
            }
        }.onFailure { e ->
            loading = false
            error = graph.application.userFacingErrorMessage(e)
        }
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.dive_center_admin_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
            )
            when {
                loading -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                error != null && center == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(error ?: "", color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { innerNav.popBackStack() }) {
                            Text(stringResource(R.string.common_back))
                        }
                    }
                }
                center != null -> {
                    val c = center!!
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp),
                    ) {
                        IosGroupedSection {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    c.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = iosLabelPrimaryColor(),
                                )
                                val loc = listOfNotNull(c.city?.trim(), c.country?.trim())
                                    .filter { it.isNotEmpty() }
                                    .joinToString(", ")
                                if (loc.isNotBlank()) {
                                    Text(loc, color = iosSecondaryMutedTextColor())
                                }
                            }
                        }

                        IosSectionHeader(stringResource(R.string.dive_center_admin_contact_section))
                        IosGroupedSection {
                            val phone = c.phone?.trim().orEmpty()
                            val email = c.email?.trim().orEmpty()
                            val website = c.website?.trim().orEmpty()
                            CenterAdminContactRow(
                                icon = Icons.Default.Phone,
                                text = "${stringResource(R.string.dive_center_admin_phone_label)}: $phone",
                            )
                            IosGroupedDivider()
                            CenterAdminContactRow(
                                icon = Icons.Default.Email,
                                text = "${stringResource(R.string.dive_center_admin_email_label)}: $email",
                            )
                            if (website.isNotBlank()) {
                                IosGroupedDivider()
                                CenterAdminContactRow(
                                    icon = Icons.Default.Language,
                                    text = "${stringResource(R.string.dive_center_admin_website_label)}: $website",
                                )
                            }
                        }

                        IosSectionHeader(stringResource(R.string.dive_center_admin_stats_section))
                        IosGroupedSection {
                            CenterAdminValueRow(
                                label = stringResource(R.string.dive_center_admin_stat_rating),
                                value = String.format("%.1f", c.averageRating ?: 0.0),
                                trailingIcon = true,
                            )
                            IosGroupedDivider()
                            CenterAdminValueRow(
                                label = stringResource(R.string.dive_center_admin_stat_reviews),
                                value = (c.reviewCount ?: 0).toString(),
                            )
                            IosGroupedDivider()
                            CenterAdminValueRow(
                                label = stringResource(R.string.dive_center_admin_section_instructors),
                                value = instructorsCount.toString(),
                            )
                            IosGroupedDivider()
                            CenterAdminValueRow(
                                label = stringResource(R.string.dive_center_admin_section_affiliated_sites),
                                value = affiliatedSitesCount.toString(),
                            )
                        }

                        IosSectionHeader(stringResource(R.string.dive_center_admin_section_instructors))
                        IosGroupedSection {
                            IosSettingsRow(
                                title = stringResource(R.string.dive_center_admin_manage_instructors),
                                leadingIcon = Icons.Default.People,
                                onClick = { innerNav.navigate(InnerRoutes.centerInstructors(c.id)) },
                            )
                            IosGroupedDivider()
                            Text(
                                if (instructorsCount == 0) {
                                    stringResource(R.string.dive_center_admin_no_instructors_yet)
                                } else {
                                    stringResource(R.string.dive_center_admin_instructors_caption, instructorsCount)
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = iosSecondaryMutedTextColor(),
                            )
                        }

                        IosSectionHeader(stringResource(R.string.dive_center_admin_section_affiliated_sites))
                        IosGroupedSection {
                            IosSettingsRow(
                                title = stringResource(R.string.dive_center_admin_manage_sites),
                                leadingIcon = Icons.Default.Map,
                                onClick = { innerNav.navigate(InnerRoutes.AdminAffiliatedSites) },
                            )
                            IosGroupedDivider()
                            Text(
                                if (affiliatedSitesCount == 0) {
                                    stringResource(R.string.dive_center_admin_no_sites_yet)
                                } else {
                                    stringResource(R.string.dive_center_admin_sites_caption, affiliatedSitesCount)
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = iosSecondaryMutedTextColor(),
                            )
                        }

                        IosSectionHeader(stringResource(R.string.dive_center_admin_section_management))
                        IosGroupedSection {
                            IosSettingsRow(
                                title = stringResource(R.string.admin_bookings_title),
                                leadingIcon = Icons.AutoMirrored.Filled.Assignment,
                                onClick = {
                                    sessionVm.setPreferDiverShell(false)
                                    innerNav.navigate(InnerRoutes.AdminBookingManagement)
                                },
                            )
                            IosGroupedDivider()
                            IosSettingsRow(
                                title = stringResource(R.string.admin_booking_calendar_title),
                                leadingIcon = Icons.Default.DateRange,
                                onClick = {
                                    sessionVm.setPreferDiverShell(false)
                                    innerNav.navigate(InnerRoutes.AdminBookingCalendar)
                                },
                            )
                            IosGroupedDivider()
                            IosSettingsRow(
                                title = stringResource(R.string.dive_center_admin_open_dashboard),
                                leadingIcon = Icons.Default.BarChart,
                                onClick = {
                                    sessionVm.setPreferDiverShell(false)
                                    sessionVm.requestPartnerTab(PartnerShellTab.DASHBOARD)
                                    innerNav.popBackStack(InnerRoutes.Home, inclusive = false)
                                },
                            )
                        }
                        Spacer(Modifier.height(IosDesign.ScreenPadding))
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterAdminContactRow(
    icon: ImageVector,
    text: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = Color(0xFF0080CC),
            modifier = Modifier.padding(end = 2.dp),
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = iosLabelPrimaryColor(),
        )
    }
}

@Composable
private fun CenterAdminValueRow(
    label: String,
    value: String,
    trailingIcon: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = iosLabelPrimaryColor(),
        )
        if (trailingIcon) {
            Icon(
                Icons.Default.Star,
                contentDescription = null,
                tint = Color(0xFFF2C94C),
                modifier = Modifier.padding(end = 6.dp),
            )
        }
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            color = iosLabelPrimaryColor(),
        )
    }
}

private data class LoadedCenterAdminData(
    val center: DiveCenterItemDto?,
    val instructors: Int,
    val affiliatedSites: Int,
    val softSyncError: String? = null,
)
