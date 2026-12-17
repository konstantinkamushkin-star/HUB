package com.divehub.app.ui.profile

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ReviewsRepository
import com.divehub.app.data.UsersRepository
import com.divehub.app.data.remote.dto.ReviewDto
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.ui.components.DetailAiSummaryCard
import com.divehub.app.ui.components.DetailLanguageChip
import com.divehub.app.ui.components.DetailSectionDivider
import com.divehub.app.ui.components.DetailSectionTitle
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.reviews.AddReviewableDialog
import com.divehub.app.ui.reviews.ReviewListRow
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.absoluteMediaUrl
import kotlinx.coroutines.launch
import com.divehub.app.util.userFacingErrorMessage

private fun UserDto.certificationsFromProfile(): List<String> {
    val dp = diverProfile ?: return emptyList()
    val raw = dp["certifications"] ?: dp["certification"] ?: return emptyList()
    return when (raw) {
        is List<*> -> raw.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
        is String -> raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }
}

private fun UserDto.languagesFromProfile(): List<String> {
    val dp = diverProfile ?: return emptyList()
    val raw = dp["languages"] ?: dp["spokenLanguages"] ?: return emptyList()
    return when (raw) {
        is List<*> -> raw.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
        is String -> raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }
}

private fun UserDto.aiSummaryFromProfile(): String? {
    val dp = diverProfile ?: return null
    return (dp["aiSummary"] ?: dp["ai_summary"])?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}

private fun UserDto.fallbackCertifications(): List<String> {
    val c = certificationsFromProfile()
    if (c.isNotEmpty()) return c
    val level = certificationLevel?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
    return level.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InstructorPublicRoute(
    graph: AppGraph,
    userId: String,
    centerId: String?,
    innerNav: NavController,
    onSignIn: () -> Unit,
) {
    val repo = remember { UsersRepository(graph) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var user by remember { mutableStateOf<UserDto?>(null) }
    var reviews by remember { mutableStateOf<List<ReviewDto>>(emptyList()) }
    var reviewsLoading by remember { mutableStateOf(false) }
    var reviewsError by remember { mutableStateOf<String?>(null) }
    var apiRoot by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var showReviewDialog by remember { mutableStateOf(false) }
    var currentUserId by remember { mutableStateOf<String?>(null) }
    val myReview = reviews.firstOrNull { !it.userId.isNullOrBlank() && it.userId == currentUserId }

    LaunchedEffect(userId) {
        loading = true
        error = null
        reviewsError = null
        reviews = emptyList()
        apiRoot = graph.tokenStore.getRootBaseUrl()
        currentUserId = graph.tokenStore.getUserJson()?.let { raw ->
            runCatching {
                graph.gson.fromJson(raw, UserDto::class.java).id
            }.getOrNull()
        }
        runCatching {
            user = repo.getUser(userId)
        }.onFailure { e ->
            error = context.userFacingErrorMessage(e)
        }
        loading = false
        // Reviews are public and independent of profile load — never show load failure as "no reviews".
        reviewsLoading = true
        runCatching {
            ReviewsRepository(graph).listReviews("instructor", userId)
        }.onSuccess {
            reviews = it
            reviewsError = null
        }.onFailure { e ->
            reviews = emptyList()
            reviewsError = context.userFacingErrorMessage(e)
        }
        reviewsLoading = false
    }

    Scaffold(
        containerColor = com.divehub.app.ui.theme.iosChromePageBackground(),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = user?.displayName() ?: stringResource(R.string.instructor_public_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                toolbarTrailing = {
                    if (user != null) {
                        TextButton(
                            onClick = {
                                val c = centerId?.takeIf { it.isNotBlank() }
                                innerNav.navigate(
                                    InnerRoutes.bookingWizard(
                                        centerId = c,
                                        siteId = null,
                                        instructorId = userId,
                                        courseId = null,
                                    ),
                                )
                            },
                        ) {
                            Text(stringResource(R.string.explore_book))
                        }
                    }
                },
            )
            when {
                loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                error != null -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(error ?: "")
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { innerNav.popBackStack() }) {
                        Text(stringResource(R.string.common_back))
                    }
                }
                user != null -> {
                    val u = user!!
                    val avg = if (reviews.isNotEmpty()) {
                        reviews.map { it.rating }.average()
                    } else {
                        null
                    }
                    val certs = u.fallbackCertifications()
                    val langs = u.languagesFromProfile()
                    val aiSummary = u.aiSummaryFromProfile()
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(IosDesign.ScreenPadding),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val avatar = u.avatarUrl?.trim()
                            if (!avatar.isNullOrEmpty()) {
                                AsyncImage(
                                    model = absoluteMediaUrl(apiRoot, avatar),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(100.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                Box(
                                    Modifier
                                        .size(100.dp)
                                        .clip(CircleShape)
                                        .padding(0.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(72.dp),
                                        tint = iosSecondaryMutedTextColor(),
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    u.displayName(),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = iosLabelPrimaryColor(),
                                )
                                if (avg != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Star,
                                            contentDescription = null,
                                            tint = Color(0xFFF2C94C),
                                        )
                                        Text(
                                            String.format("%.1f", avg),
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = iosLabelPrimaryColor(),
                                        )
                                        Text(
                                            stringResource(R.string.instructor_public_reviews_count, reviews.size),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = iosSecondaryMutedTextColor(),
                                        )
                                    }
                                }
                            }
                        }

                        DetailSectionDivider()

                        if (certs.isNotEmpty()) {
                            DetailSectionTitle(stringResource(R.string.instructor_public_certifications))
                            IosGroupedSection {
                                certs.forEachIndexed { index, cert ->
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = Color(0xFF34C759),
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(cert, style = MaterialTheme.typography.bodyMedium, color = iosLabelPrimaryColor())
                                    }
                                    if (index < certs.lastIndex) IosGroupedDivider()
                                }
                            }
                            DetailSectionDivider()
                        }

                        if (langs.isNotEmpty()) {
                            DetailSectionTitle(stringResource(R.string.instructor_public_languages))
                            FlowRow(
                                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                langs.forEach { lang ->
                                    DetailLanguageChip(text = lang)
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            DetailSectionDivider()
                        }

                        u.bio?.takeIf { it.isNotBlank() }?.let { bio ->
                            DetailSectionTitle(stringResource(R.string.instructor_public_about))
                            Text(
                                bio,
                                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                                style = MaterialTheme.typography.bodyLarge,
                                color = iosLabelPrimaryColor(),
                            )
                            Spacer(Modifier.height(12.dp))
                            DetailSectionDivider()
                        }

                        aiSummary?.let { summary ->
                            DetailAiSummaryCard(
                                title = stringResource(R.string.instructor_public_ai_summary),
                                summary = summary,
                            )
                            Spacer(Modifier.height(12.dp))
                            DetailSectionDivider()
                        }

                        IosProminentButton(
                            text = stringResource(R.string.explore_book),
                            onClick = {
                                val c = centerId?.takeIf { it.isNotBlank() }
                                innerNav.navigate(
                                    InnerRoutes.bookingWizard(
                                        centerId = c,
                                        siteId = null,
                                        instructorId = userId,
                                        courseId = null,
                                    ),
                                )
                            },
                            modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                        )

                        Spacer(Modifier.height(16.dp))
                        DetailSectionTitle(stringResource(R.string.instructor_public_reviews_section))
                        when {
                            reviewsLoading -> Row(
                                Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    stringResource(R.string.chat_loading),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                            reviewsError != null -> Text(
                                reviewsError!!,
                                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            reviews.isEmpty() -> Text(
                                stringResource(R.string.explore_no_reviews_yet),
                                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                                style = MaterialTheme.typography.bodyMedium,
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
                        TextButton(
                            onClick = {
                                if (currentUserId.isNullOrBlank()) onSignIn() else showReviewDialog = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = IosDesign.ScreenPadding),
                        ) {
                            Text(
                                stringResource(
                                    if (myReview != null) R.string.review_edit else R.string.explore_add_review,
                                ),
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }

    if (showReviewDialog && user != null) {
        AddReviewableDialog(
            reviewableType = "instructor",
            reviewableId = userId,
            graph = graph,
            existing = myReview,
            onDismiss = { showReviewDialog = false },
            onSignIn = onSignIn,
            onSuccess = {
                val editingMine = myReview != null
                showReviewDialog = false
                scope.launch {
                    runCatching {
                        ReviewsRepository(graph).listReviews("instructor", userId)
                    }.onSuccess {
                        reviews = it
                        reviewsError = null
                    }.onFailure { e ->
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
            },
        )
    }
}
