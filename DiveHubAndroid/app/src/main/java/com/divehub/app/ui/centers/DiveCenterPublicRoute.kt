package com.divehub.app.ui.centers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ReviewsRepository
import com.divehub.app.data.remote.dto.CourseListItemDto
import com.divehub.app.data.remote.dto.ReviewDto
import com.divehub.app.ui.components.DetailInfoRow
import com.divehub.app.ui.components.DetailSection
import com.divehub.app.ui.components.DetailSectionDivider
import com.divehub.app.ui.components.DiveCenterPromoCard
import com.divehub.app.ui.components.FullscreenImageViewer
import com.divehub.app.ui.components.IosFormSheetScaffold
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.reviews.AddReviewableDialog
import com.divehub.app.ui.reviews.ReviewListRow
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.absoluteMediaUrl
import com.divehub.app.util.userFacingErrorMessage
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DiveCenterPublicRoute(
    graph: AppGraph,
    centerId: String,
    innerNav: NavController,
    onSignIn: () -> Unit,
) {
    val vm: DiveCenterPublicViewModel = viewModel(
        key = "dive_center_public_$centerId",
        factory = DiveCenterPublicViewModel.factory(graph, centerId),
    )
    val state by vm.state.collectAsState()
    var loggedIn by remember { mutableStateOf(false) }
    var currentUserId by remember { mutableStateOf<String?>(null) }
    var reviews by remember { mutableStateOf<List<ReviewDto>>(emptyList()) }
    var reviewsLoading by remember { mutableStateOf(false) }
    var reviewsError by remember { mutableStateOf<String?>(null) }
    var showReviewDialog by remember { mutableStateOf(false) }
    val myReview = reviews.firstOrNull { !it.userId.isNullOrBlank() && it.userId == currentUserId }
    var selectedCourse by remember { mutableStateOf<CourseListItemDto?>(null) }
    var showAllBranches by remember { mutableStateOf(false) }
    var claimPrefill by remember { mutableStateOf<CatalogClaimPrefill?>(null) }
    var fullscreenPhotos by remember { mutableStateOf<List<String>?>(null) }
    var fullscreenPhotoIndex by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val openUri = rememberOpenUri()

    LaunchedEffect(graph.tokenStore) {
        loggedIn = !graph.tokenStore.getAccessToken().isNullOrBlank()
        currentUserId = graph.tokenStore.getUserJson()?.let { raw ->
            runCatching {
                graph.gson.fromJson(raw, com.divehub.app.data.remote.dto.UserDto::class.java).id
            }.getOrNull()
        }
    }

    LaunchedEffect(centerId) {
        reviewsLoading = true
        reviewsError = null
        // Always load reviews (public). Backend also self-heals average_rating / review_count.
        runCatching {
            ReviewsRepository(graph).listReviews("dive_center", centerId)
        }.onSuccess {
            reviews = it
            reviewsError = null
        }.onFailure { e ->
            reviews = emptyList()
            reviewsError = context.userFacingErrorMessage(e)
        }
        reviewsLoading = false
        vm.refresh()
    }

    // Header already applies statusBarsPadding — don't let Scaffold add it again.
    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = state.center?.name ?: stringResource(R.string.dive_center_public_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
                toolbarTrailing = {
                    val center = state.center
                    // Only partner centers have an inbox. Hide until loaded / for catalog.
                    val showMessage =
                        loggedIn &&
                            center != null &&
                            !center.isCatalogListing()
                    if (showMessage) {
                        IconButton(
                            onClick = {
                                innerNav.navigate(
                                    InnerRoutes.businessChatOpen("dive_center", centerId),
                                )
                            },
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Chat,
                                contentDescription = stringResource(R.string.dive_center_public_cd_message),
                            )
                        }
                    }
                },
            )
        when {
            state.loading && state.center == null && state.error == null -> Box(
                Modifier.fillMaxSize().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            state.error != null && state.center == null -> Column(
                Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    when (state.error) {
                        "not_found" -> stringResource(R.string.dive_center_public_not_found)
                        else -> state.error ?: stringResource(R.string.common_error)
                    },
                )
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { vm.refresh() }) {
                    Text(stringResource(R.string.common_retry))
                }
            }
            state.center != null -> {
                val c = state.center!!
                val photos = galleryRasterPhotos(c.photos, c.thumbnailUrl)
                val branches = c.locations.orEmpty()
                val hasMultipleBranches = branches.size > 1
                val showsPartnerProgram =
                    state.courses.isNotEmpty() ||
                        state.instructors.isNotEmpty() ||
                        state.upcomingTrips.isNotEmpty()
                val isCatalog = c.isCatalogListing()
                val centerPhones = splitContactPhones(c.phone)
                val primaryAddress = primaryAddressLine(c, branches)
                val visibleBranches = when {
                    !hasMultipleBranches -> emptyList()
                    showAllBranches || branches.size <= 4 -> branches
                    else -> branches.take(4)
                }
                val trainingSystems = buildList {
                    addAll(tokenizeTrainingSystems(c.certificationAgency))
                }.distinctBy { it.lowercase() }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    // Secondary catalog failure must not look like an empty program.
                    if (state.error != null && state.error != "not_found") {
                        item {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = IosDesign.ScreenPadding, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    stringResource(
                                        R.string.dive_center_public_catalog_load_error,
                                        state.error ?: stringResource(R.string.common_error),
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                TextButton(onClick = { vm.refresh() }) {
                                    Text(stringResource(R.string.common_retry))
                                }
                            }
                        }
                    }
                    item {
                        if (isCatalog) {
                            CatalogListingLogoCard(
                                name = c.name,
                                photos = (c.photos.orEmpty() + listOfNotNull(c.thumbnailUrl))
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .distinct(),
                                website = c.website,
                                imageApiRoot = state.imageApiRoot,
                            )
                        } else if (photos.isNotEmpty()) {
                            val absolute = photos.map {
                                absoluteMediaUrl(state.imageApiRoot, it).ifBlank { it }
                            }.filter { it.isNotEmpty() }
                            DiveCenterPartnerPhotoGallery(
                                photos = photos,
                                imageApiRoot = state.imageApiRoot,
                                contentDescription = c.name,
                                onOpenFullscreen = { index ->
                                    fullscreenPhotos = absolute
                                    fullscreenPhotoIndex = index
                                },
                            )
                        }
                    }
                    item {
                        Column(
                            Modifier.padding(horizontal = IosDesign.ScreenPadding),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    c.name,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = iosLabelPrimaryColor(),
                                    modifier = Modifier.weight(1f),
                                )
                                val displayRating = when {
                                    !reviewsLoading && reviews.isNotEmpty() ->
                                        reviews.map { it.rating.toDouble() }.average()
                                    !reviewsLoading && reviewsError == null -> 0.0
                                    else -> c.averageRating ?: 0.0
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Star,
                                        contentDescription = null,
                                        tint = Color(0xFFFFCC00),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "%.1f".format(displayRating),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = iosLabelPrimaryColor(),
                                    )
                                }
                            }
                            val loc = listOfNotNull(
                                c.city?.trim()?.takeIf { it.isNotEmpty() },
                                localizeCountryName(c.country).takeIf { it.isNotEmpty() },
                            ).joinToString(", ")
                            if (loc.isNotBlank()) {
                                Text(
                                    loc,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                            val displayReviewCount = when {
                                !reviewsLoading && reviewsError == null -> reviews.size
                                else -> c.reviewCount ?: 0
                            }
                            Text(
                                stringResource(
                                    R.string.dive_center_public_reviews_count,
                                    displayReviewCount,
                                    when {
                                        displayReviewCount % 10 == 1 && displayReviewCount % 100 != 11 ->
                                            stringResource(R.string.dive_center_public_review_one)
                                        displayReviewCount % 10 in 2..4 && displayReviewCount % 100 !in 12..14 ->
                                            stringResource(R.string.dive_center_public_review_few)
                                        else ->
                                            stringResource(R.string.dive_center_public_review_many)
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = iosSecondaryMutedTextColor(),
                            )
                            if (c.nitroxAvailable == true) {
                                Text(
                                    stringResource(R.string.dive_center_public_nitrox),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                            if (trainingSystems.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    trainingSystems.forEach { system ->
                                        Text(
                                            system,
                                            modifier = Modifier
                                                .background(
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                    shape = RoundedCornerShape(50),
                                                )
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showsPartnerProgram) {
                        item {
                            Column(Modifier.padding(horizontal = IosDesign.ScreenPadding)) {
                                Spacer(Modifier.height(4.dp))
                                DiveCenterPromoCard()
                            }
                        }
                    }
                    val hasLocationContent = primaryAddress != null ||
                        visibleBranches.any {
                            branchDisplayLine(it.city, it.address).isNotBlank()
                        }
                    if (hasLocationContent) {
                        item {
                            DetailSection(
                                title = if (hasMultipleBranches) {
                                    stringResource(R.string.dive_center_public_addresses)
                                } else {
                                    stringResource(R.string.dive_center_public_location)
                                },
                                useGroupedCard = true,
                            ) {
                                var locationRowIndex = 0
                                primaryAddress?.let { address ->
                                    DetailInfoRow(Icons.Default.LocationOn, address)
                                    locationRowIndex++
                                }
                                visibleBranches.forEach { branch ->
                                    val line = branchDisplayLine(branch.city, branch.address)
                                    if (line.isNotBlank()) {
                                        if (locationRowIndex > 0) IosGroupedDivider()
                                        DetailInfoRow(Icons.Default.LocationOn, line)
                                        locationRowIndex++
                                        val branchPhone = splitContactPhones(branch.phone).firstOrNull()
                                        if (branchPhone != null && centerPhones.none { samePhone(it, branchPhone) }) {
                                            IosGroupedDivider()
                                            DiveCenterContactLinkRow(
                                                icon = Icons.Default.Phone,
                                                text = branchPhone,
                                                onClick = { openUri(telUri(branchPhone)) },
                                            )
                                            locationRowIndex++
                                        }
                                    }
                                }
                            }
                            if (branches.size > 4) {
                                TextButton(
                                    onClick = { showAllBranches = !showAllBranches },
                                    modifier = Modifier.padding(
                                        horizontal = IosDesign.ScreenPadding,
                                        vertical = 4.dp,
                                    ),
                                ) {
                                    Text(
                                        if (showAllBranches) {
                                            stringResource(R.string.dive_center_public_show_less_addresses)
                                        } else {
                                            stringResource(
                                                R.string.dive_center_public_show_more_addresses,
                                                branches.size - 4,
                                            )
                                        },
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                    val hasContacts = centerPhones.isNotEmpty() ||
                        !c.email.isNullOrBlank() ||
                        !c.website.isNullOrBlank()
                    if (hasContacts) {
                        item {
                            DetailSection(
                                title = stringResource(R.string.dive_center_public_contacts),
                                useGroupedCard = true,
                            ) {
                                var contactRowIndex = 0
                                val contactRowCount = centerPhones.size +
                                    (if (!c.email.isNullOrBlank()) 1 else 0) +
                                    (if (!c.website.isNullOrBlank()) 1 else 0)
                                centerPhones.forEach { phone ->
                                    DiveCenterContactLinkRow(
                                        icon = Icons.Default.Phone,
                                        text = phone,
                                        onClick = { openUri(telUri(phone)) },
                                    )
                                    contactRowIndex++
                                    if (contactRowIndex < contactRowCount) IosGroupedDivider()
                                }
                                c.email?.takeIf { it.isNotBlank() }?.let { email ->
                                    DiveCenterContactLinkRow(
                                        icon = Icons.Default.Email,
                                        text = email,
                                        onClick = { openUri("mailto:$email") },
                                    )
                                    contactRowIndex++
                                    if (contactRowIndex < contactRowCount) IosGroupedDivider()
                                }
                                c.website?.takeIf { it.isNotBlank() }?.let { website ->
                                    DiveCenterContactLinkRow(
                                        icon = Icons.Default.Language,
                                        text = website,
                                        onClick = { openUri(website) },
                                    )
                                }
                            }
                        }
                    }
                    if (showsPartnerProgram) {
                        val desc = c.description?.trim().orEmpty()
                        if (desc.isNotEmpty()) {
                            item {
                                Text(
                                    desc,
                                    modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = iosLabelPrimaryColor(),
                                )
                            }
                        }
                    }
                    if (state.courses.isNotEmpty()) {
                        item {
                            DetailSectionDivider()
                            DiveCenterHorizontalCarousel(
                                title = stringResource(R.string.dive_center_public_section_courses),
                            ) {
                                DiveCenterCarouselRow(
                                    items = state.courses,
                                    key = { it.id },
                                ) { course ->
                                    DiveCenterCourseCarouselCard(
                                        course = course,
                                        imageApiRoot = state.imageApiRoot,
                                        onClick = { selectedCourse = course },
                                    )
                                }
                            }
                        }
                    }
                    if (state.instructors.isNotEmpty()) {
                        item {
                            DetailSectionDivider()
                            DiveCenterHorizontalCarousel(
                                title = stringResource(R.string.dive_center_public_section_instructors),
                            ) {
                                DiveCenterCarouselRow(
                                    items = state.instructors,
                                    key = { it.id },
                                ) { inst ->
                                    DiveCenterInstructorCarouselCard(
                                        instructor = inst,
                                        imageApiRoot = state.imageApiRoot,
                                        onClick = {
                                            innerNav.navigate(InnerRoutes.instructorPublic(inst.id, centerId))
                                        },
                                        onBook = {
                                            innerNav.navigate(
                                                InnerRoutes.bookingWizard(
                                                    centerId = centerId,
                                                    siteId = null,
                                                    instructorId = inst.id,
                                                    courseId = null,
                                                ),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (state.upcomingTrips.isNotEmpty()) {
                        item {
                            DetailSectionDivider()
                            DiveCenterHorizontalCarousel(
                                title = stringResource(R.string.dive_center_public_section_trips),
                            ) {
                                DiveCenterCarouselRow(
                                    items = state.upcomingTrips,
                                    key = { it.id },
                                ) { trip ->
                                    DiveCenterTripCarouselCard(
                                        trip = trip,
                                        imageApiRoot = state.imageApiRoot,
                                        onClick = { innerNav.navigate(InnerRoutes.tripDetail(trip.id)) },
                                    )
                                }
                            }
                        }
                    }
                    item {
                        DetailSectionDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = IosDesign.ScreenPadding),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.explore_reviews),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = iosLabelPrimaryColor(),
                            )
                            TextButton(
                                onClick = {
                                    if (!loggedIn) {
                                        onSignIn()
                                    } else {
                                        showReviewDialog = true
                                    }
                                },
                            ) {
                                Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    stringResource(
                                        if (myReview != null) R.string.review_edit else R.string.explore_add_review,
                                    ),
                                )
                            }
                        }
                        when {
                            reviewsLoading -> Row(
                                Modifier.padding(
                                    horizontal = IosDesign.ScreenPadding,
                                    vertical = 8.dp,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.chat_loading),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                            reviewsError != null -> Text(
                                reviewsError!!,
                                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            reviews.isEmpty() -> Text(
                                stringResource(R.string.explore_no_reviews_yet),
                                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                                color = iosSecondaryMutedTextColor(),
                            )
                            else -> {
                                IosGroupedSection {
                                    reviews.forEachIndexed { index, r ->
                                        ReviewListRow(
                                            r = r,
                                            isMine = !r.userId.isNullOrBlank() && r.userId == currentUserId,
                                            onEdit = { showReviewDialog = true },
                                        )
                                        if (index < reviews.lastIndex) IosGroupedDivider()
                                    }
                                }
                            }
                        }
                        if (isCatalog) {
                            Spacer(Modifier.height(12.dp))
                            CatalogListingClaimFooter(
                                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                                onContact = {
                                    claimPrefill = CatalogClaimPrefill.from(c)
                                },
                            )
                        }
                    }
                    if (state.pastTrips.isNotEmpty()) {
                        item {
                            DetailSectionDivider()
                            DiveCenterHorizontalCarousel(
                                title = stringResource(R.string.dive_center_public_section_trips_past),
                            ) {
                                DiveCenterCarouselRow(
                                    items = state.pastTrips,
                                    key = { it.id },
                                ) { trip ->
                                    DiveCenterTripCarouselCard(
                                        trip = trip,
                                        imageApiRoot = state.imageApiRoot,
                                        onClick = { innerNav.navigate(InnerRoutes.tripDetail(trip.id)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> Box(Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        }
    }

    selectedCourse?.let { course ->
        IosFormSheetScaffold(
            title = course.name,
            onDismiss = { selectedCourse = null },
            cancelLabel = stringResource(R.string.common_cancel),
            onCancel = { selectedCourse = null },
            doneLabel = stringResource(R.string.common_done),
            onDone = { selectedCourse = null },
        ) {
            DiveCenterCourseDetailContent(
                course = course,
                imageApiRoot = state.imageApiRoot,
                onBook = {
                    selectedCourse = null
                    innerNav.navigate(
                        InnerRoutes.courseBooking(
                            centerId = centerId,
                            courseId = course.id,
                        ),
                    )
                },
            )
        }
    }

    if (showReviewDialog) {
        AddReviewableDialog(
            reviewableType = "dive_center",
            reviewableId = centerId,
            graph = graph,
            existing = myReview,
            onDismiss = { showReviewDialog = false },
            onSignIn = onSignIn,
            onSuccess = {
                val editingMine = myReview != null
                showReviewDialog = false
                scope.launch {
                    runCatching {
                        ReviewsRepository(graph).listReviews("dive_center", centerId)
                    }.onSuccess {
                        reviews = it
                        reviewsError = null
                    }.onFailure { e ->
                        // Keep prior list; do not look like "no reviews" after a successful submit.
                        reviewsError = context.userFacingErrorMessage(e)
                    }
                    val stillMine = reviews.any { it.userId == currentUserId }
                    Toast.makeText(
                        context,
                        context.getString(
                            if (editingMine && !stillMine) R.string.review_deleted else R.string.review_sent,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                vm.refresh()
            },
        )
    }

    claimPrefill?.let { prefill ->
        CatalogPartnerContactSheet(
            graph = graph,
            prefill = prefill,
            onDismiss = { claimPrefill = null },
        )
    }

    fullscreenPhotos?.let { urls ->
        FullscreenImageViewer(
            urls = urls,
            startIndex = fullscreenPhotoIndex,
            onDismiss = { fullscreenPhotos = null },
        )
    }
}

private val knownTrainingSystems = listOf(
    "PADI", "SSI", "NAUI", "CMAS", "BSAC", "SDI", "TDI",
    "RAID", "GUE", "IANTD", "ANDI", "NDL", "ISO", "WRSTC", "PSA",
)

private fun tokenizeTrainingSystems(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    val knownMap = knownTrainingSystems.associateBy { it.lowercase() }
    val chunks = raw.split(',', ';', '/', '|').map { it.trim() }.filter { it.isNotEmpty() }
    val tokens = mutableListOf<String>()
    for (chunk in chunks) {
        val exact = knownMap[chunk.lowercase()]
        if (exact != null) {
            tokens.add(exact)
            continue
        }
        val words = chunk.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size > 1 && words.all { knownMap.containsKey(it.lowercase()) }) {
            tokens.addAll(words.mapNotNull { knownMap[it.lowercase()] })
        } else {
            tokens.add(chunk)
        }
    }
    return tokens.distinctBy { it.lowercase() }
}
