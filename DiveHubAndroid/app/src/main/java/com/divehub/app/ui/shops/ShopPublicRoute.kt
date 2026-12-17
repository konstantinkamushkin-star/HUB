package com.divehub.app.ui.shops

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ReviewsRepository
import com.divehub.app.data.remote.dto.ReviewDto
import com.divehub.app.data.remote.dto.displayDescriptionForUi
import com.divehub.app.data.remote.dto.isCatalogListing
import com.divehub.app.ui.centers.CatalogClaimPrefill
import com.divehub.app.ui.centers.CatalogListingClaimFooter
import com.divehub.app.ui.centers.CatalogListingLogoCard
import com.divehub.app.ui.centers.CatalogPartnerContactSheet
import com.divehub.app.ui.centers.DiveCenterContactLinkRow
import com.divehub.app.ui.centers.rememberOpenUri
import com.divehub.app.ui.centers.telUri
import com.divehub.app.ui.components.DetailInfoRow
import com.divehub.app.ui.components.DetailSection
import com.divehub.app.ui.components.DetailSectionDivider
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import androidx.compose.ui.unit.sp
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.reviews.AddReviewableDialog
import com.divehub.app.ui.reviews.ReviewListRow
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.util.userFacingErrorMessage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopPublicRoute(
    graph: AppGraph,
    shopId: String,
    innerNav: NavController,
    onSignIn: () -> Unit,
) {
    val vm: ShopPublicViewModel = viewModel(
        key = "shop_public_$shopId",
        factory = ShopPublicViewModel.factory(graph, shopId),
    )
    val state by vm.state.collectAsState()
    var loggedIn by remember { mutableStateOf(false) }
    var currentUserId by remember { mutableStateOf<String?>(null) }
    var reviews by remember { mutableStateOf<List<ReviewDto>>(emptyList()) }
    var reviewsLoading by remember { mutableStateOf(false) }
    var reviewsError by remember { mutableStateOf<String?>(null) }
    var showReviewDialog by remember { mutableStateOf(false) }
    var claimPrefill by remember { mutableStateOf<CatalogClaimPrefill?>(null) }
    val myReview = reviews.firstOrNull { !it.userId.isNullOrBlank() && it.userId == currentUserId }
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

    LaunchedEffect(shopId) {
        reviewsLoading = true
        reviewsError = null
        runCatching {
            ReviewsRepository(graph).listReviews("shop", shopId)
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

    val isCatalog = state.shop?.isCatalogListing() == true

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = state.shop?.name ?: stringResource(R.string.shop_public_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
                toolbarTrailing = {
                    // Catalog shops have no partner inbox.
                    if (loggedIn && !isCatalog) {
                        IconButton(
                            onClick = {
                                innerNav.navigate(InnerRoutes.businessChatOpen("shop", shopId))
                            },
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Chat,
                                contentDescription = stringResource(R.string.explore_message_shop),
                            )
                        }
                    }
                },
            )
            when {
                state.loading && state.shop == null && state.error == null -> Box(
                    Modifier.fillMaxSize().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                state.error != null && state.shop == null -> Column(
                    Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.shop_public_not_found))
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { vm.refresh() }) {
                        Text(stringResource(R.string.common_retry))
                    }
                }
                state.shop != null -> {
                    val s = state.shop!!
                    Column(
                        Modifier
                            .fillMaxSize()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        // Same full-bleed logo banner as dive-center catalog pages.
                        CatalogListingLogoCard(
                            name = s.name,
                            photos = s.photoUrls.orEmpty(),
                            website = s.website,
                            imageApiRoot = state.imageApiRoot,
                        )
                        Column(Modifier.padding(IosDesign.ScreenPadding)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                s.name,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = iosLabelPrimaryColor(),
                                modifier = Modifier.weight(1f),
                            )
                            val displayRating = when {
                                !reviewsLoading && reviews.isNotEmpty() ->
                                    reviews.map { it.rating.toDouble() }.average()
                                !reviewsLoading && reviewsError == null -> 0.0
                                else -> s.averageRating ?: 0.0
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Star,
                                    null,
                                    tint = androidx.compose.ui.graphics.Color(0xFFFFCC00),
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
                        s.type?.takeIf { it.isNotBlank() }?.let { t ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                t,
                                style = MaterialTheme.typography.bodyMedium,
                                color = iosSecondaryMutedTextColor(),
                            )
                        }
                        val loc = listOfNotNull(s.city?.trim(), s.country?.trim())
                            .filter { it.isNotEmpty() }
                            .joinToString(", ")
                        if (loc.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                loc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = iosSecondaryMutedTextColor(),
                            )
                        }
                        val displayReviewCount = when {
                            !reviewsLoading && reviewsError == null -> reviews.size
                            else -> s.reviewCount ?: 0
                        }
                        if (displayReviewCount > 0 || reviewsLoading || reviewsError != null) {
                            Spacer(Modifier.height(4.dp))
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
                        }

                        s.address?.takeIf { it.isNotBlank() }?.let { address ->
                            Spacer(Modifier.height(12.dp))
                            DetailSection(
                                title = stringResource(R.string.dive_center_public_location),
                                useGroupedCard = true,
                            ) {
                                DetailInfoRow(Icons.Default.LocationOn, address)
                            }
                        }

                        val phones = (s.phone ?: "")
                            .split(',', ';', '\n', '/', '|')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        if (phones.isNotEmpty() || !s.email.isNullOrBlank() || !s.website.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            DetailSection(
                                title = stringResource(R.string.dive_center_admin_contact_section),
                                useGroupedCard = true,
                            ) {
                                var rowIndex = 0
                                val totalRows = phones.size +
                                    (if (!s.email.isNullOrBlank()) 1 else 0) +
                                    (if (!s.website.isNullOrBlank()) 1 else 0)
                                phones.forEach { phone ->
                                    DiveCenterContactLinkRow(
                                        icon = Icons.Default.Phone,
                                        text = phone,
                                        onClick = { openUri(telUri(phone)) },
                                    )
                                    rowIndex++
                                    if (rowIndex < totalRows) IosGroupedDivider()
                                }
                                s.email?.takeIf { it.isNotBlank() }?.let { email ->
                                    DiveCenterContactLinkRow(
                                        icon = Icons.Default.Email,
                                        text = email,
                                        onClick = { openUri("mailto:$email") },
                                    )
                                    rowIndex++
                                    if (rowIndex < totalRows) IosGroupedDivider()
                                }
                                s.website?.takeIf { it.isNotBlank() }?.let { website ->
                                    DiveCenterContactLinkRow(
                                        icon = Icons.Default.Language,
                                        text = website,
                                        onClick = { openUri(website) },
                                    )
                                }
                            }
                        }

                        // Partner shops only — never show dive-center "booking unavailable" copy.
                        if (!isCatalog) {
                            s.displayDescriptionForUi()?.let { desc ->
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    desc,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = iosLabelPrimaryColor(),
                                )
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        DetailSectionDivider()
                        Row(
                            Modifier.fillMaxWidth(),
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
                                Modifier.padding(vertical = 8.dp),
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
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            reviews.isEmpty() -> Text(
                                stringResource(R.string.explore_no_reviews_yet),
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
                                onContact = {
                                    claimPrefill = CatalogClaimPrefill(
                                        kind = "shop",
                                        claimShopId = s.id,
                                        name = s.name,
                                        phone = phones.firstOrNull(),
                                        email = s.email?.takeIf { it.isNotBlank() },
                                        website = s.website?.takeIf { it.isNotBlank() },
                                        address = s.address?.takeIf { it.isNotBlank() },
                                        city = s.city?.takeIf { it.isNotBlank() },
                                        country = s.country?.takeIf { it.isNotBlank() },
                                    )
                                },
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        } // padded content
                    }
                }
                else -> Box(Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
    }

    claimPrefill?.let { prefill ->
        CatalogPartnerContactSheet(
            graph = graph,
            prefill = prefill,
            onDismiss = { claimPrefill = null },
        )
    }

    if (showReviewDialog) {
        AddReviewableDialog(
            reviewableType = "shop",
            reviewableId = shopId,
            graph = graph,
            existing = myReview,
            onDismiss = { showReviewDialog = false },
            onSignIn = onSignIn,
            onSuccess = {
                val editingMine = myReview != null
                showReviewDialog = false
                scope.launch {
                    runCatching {
                        ReviewsRepository(graph).listReviews("shop", shopId)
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
}
