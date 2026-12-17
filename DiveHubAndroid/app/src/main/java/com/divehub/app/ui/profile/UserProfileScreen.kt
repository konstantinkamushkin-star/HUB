package com.divehub.app.ui.profile

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.FeedRepository
import com.divehub.app.data.SocialRepository
import com.divehub.app.data.UsersRepository
import com.divehub.app.data.remote.dto.CertificationDto
import com.divehub.app.data.remote.dto.FeedPostDto
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.data.remote.dto.UserProfileSummaryDto
import com.divehub.app.ui.components.DiveHubUserAvatar
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.feed.FeedCard
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosHairlineStrokeColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import kotlinx.coroutines.launch
import retrofit2.HttpException
import com.divehub.app.util.userFacingErrorMessage

@Composable
fun UserProfileRoute(
    graph: AppGraph,
    userId: String,
    innerNav: NavController,
) {
    val repo = remember { UsersRepository(graph) }
    val feedRepo = remember { FeedRepository(graph) }
    val socialRepo = remember { SocialRepository(graph) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val ctx = LocalContext.current
    var user by remember { mutableStateOf<UserDto?>(null) }
    var summary by remember { mutableStateOf<UserProfileSummaryDto?>(null) }
    var certs by remember { mutableStateOf<List<CertificationDto>>(emptyList()) }
    var profilePosts by remember { mutableStateOf<List<FeedPostDto>>(emptyList()) }
    var profileFeedPrivate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var apiRoot by remember { mutableStateOf("") }
    var meId by remember { mutableStateOf<String?>(null) }
    var showUnfriendConfirm by remember { mutableStateOf(false) }
    var unfriending by remember { mutableStateOf(false) }
    var unfriendError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        apiRoot = graph.tokenStore.getRootBaseUrl()
        meId = runCatching {
            graph.tokenStore.getUserJson()?.let {
                graph.gson.fromJson(it, UserDto::class.java).id
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    LaunchedEffect(userId) {
        loading = true
        error = null
        runCatching { repo.getUser(userId) }
            .onSuccess { user = it }
            .onFailure { e -> error = graph.application.userFacingErrorMessage(e) }
        runCatching { repo.getUserSummary(userId) }
            .onSuccess { s ->
                summary = s
                if (s.certificationLevel != null) {
                    runCatching { repo.listCertifications(userId) }
                        .onSuccess { certs = it }
                }
            }
        runCatching { feedRepo.listProfilePosts(userId) }
            .onSuccess { page ->
                profilePosts = page.items
                profileFeedPrivate = false
            }
            .onFailure { e ->
                profilePosts = emptyList()
                profileFeedPrivate = (e as? HttpException)?.code() == 403
            }
        loading = false
    }

    val headerTitle = user?.displayName()?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.user_profile_title)

    if (showUnfriendConfirm) {
        AlertDialog(
            onDismissRequest = { if (!unfriending) showUnfriendConfirm = false },
            title = { Text(stringResource(R.string.social_unfriend)) },
            text = { Text(stringResource(R.string.social_unfriend_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        unfriending = true
                        unfriendError = null
                        scope.launch {
                            runCatching { socialRepo.unfriend(userId) }
                                .onSuccess {
                                    summary = summary?.copy(isFriend = false)
                                    showUnfriendConfirm = false
                                }
                                .onFailure { e ->
                                    unfriendError = graph.application.userFacingErrorMessage(e)
                                    showUnfriendConfirm = false
                                }
                            unfriending = false
                        }
                    },
                    enabled = !unfriending,
                ) {
                    Text(
                        stringResource(R.string.social_unfriend),
                        color = IosDesign.destructiveRed,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showUnfriendConfirm = false },
                    enabled = !unfriending,
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        snackbarHost = { SnackbarHost(snack) },
        // Header applies statusBarsPadding itself — avoid double inset (large empty top).
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = headerTitle,
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
            )
            when {
                loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                error != null -> Column(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(error ?: "", color = iosLabelPrimaryColor())
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { innerNav.popBackStack() }) {
                        Text(stringResource(R.string.common_back))
                    }
                }
                user != null -> {
                    val u = user!!
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp),
                    ) {
                        ProfileIdentityHeader(
                            displayName = u.displayName(),
                            city = summary?.city?.takeIf { it.isNotBlank() },
                            bio = u.bio,
                            avatarUrl = u.avatarUrl,
                            apiRoot = apiRoot,
                        )

                        val isSelf = meId != null && meId == userId
                        if (!isSelf && summary?.isFriend == true) {
                            TextButton(
                                onClick = { showUnfriendConfirm = true },
                                enabled = !unfriending,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = IosDesign.ScreenPadding),
                            ) {
                                Text(
                                    stringResource(R.string.social_unfriend),
                                    color = IosDesign.destructiveRed,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            unfriendError?.let { msg ->
                                Text(
                                    msg,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(
                                        horizontal = IosDesign.ScreenPadding,
                                        vertical = 4.dp,
                                    ),
                                )
                            }
                        }

                        summary?.let { s ->
                            IosSectionHeader(stringResource(R.string.screen_statistics))
                            IosGroupedSection {
                                ProfileStatRows(summary = s, certs = certs)
                            }
                        } ?: u.totalDives?.takeIf { it >= 0 }?.let { dives ->
                            IosSectionHeader(stringResource(R.string.screen_statistics))
                            IosGroupedSection {
                                ProfileStatLine(
                                    label = stringResource(R.string.user_profile_total_dives, dives),
                                    showDivider = false,
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
                            thickness = 0.5.dp,
                            color = iosHairlineStrokeColor(0.22f),
                        )

                        IosSectionHeader(stringResource(R.string.nav_feed))
                        when {
                            profilePosts.isNotEmpty() -> {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = IosDesign.ScreenPadding)
                                        .clip(IosDesign.CardCorner)
                                        .background(iosGroupedCardColor()),
                                ) {
                                    profilePosts.forEachIndexed { index, post ->
                                        FeedCard(
                                            post = post,
                                            imageApiRoot = apiRoot,
                                            isOwnPost = meId != null && post.userId == meId,
                                            onLike = {},
                                            onComments = {},
                                            onDelete = {
                                                val postId = post.id
                                                val previous = profilePosts
                                                profilePosts = profilePosts.filterNot { it.id == postId }
                                                scope.launch {
                                                    runCatching { feedRepo.deletePost(postId) }
                                                        .onFailure { e ->
                                                            profilePosts = previous
                                                            val msg = graph.application.userFacingErrorMessage(e)
                                                                .ifBlank {
                                                                    ctx.getString(R.string.feed_delete_post_failed)
                                                                }
                                                            snack.showSnackbar(msg)
                                                        }
                                                }
                                            },
                                            onOpenDiveLog = {},
                                        )
                                        if (index < profilePosts.lastIndex) {
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = Color(0x33000000),
                                            )
                                        }
                                    }
                                }
                            }
                            profileFeedPrivate -> {
                                Text(
                                    stringResource(R.string.user_profile_feed_private),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = iosSecondaryMutedTextColor(),
                                    modifier = Modifier.padding(
                                        horizontal = IosDesign.ScreenPadding,
                                        vertical = 8.dp,
                                    ),
                                )
                            }
                            else -> {
                                Text(
                                    stringResource(R.string.feed_no_posts_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = iosSecondaryMutedTextColor(),
                                    modifier = Modifier.padding(
                                        horizontal = IosDesign.ScreenPadding,
                                        vertical = 8.dp,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileIdentityHeader(
    displayName: String,
    city: String?,
    bio: String?,
    avatarUrl: String?,
    apiRoot: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = IosDesign.ScreenPadding)
            .padding(top = 8.dp, bottom = 4.dp)
            .clip(IosDesign.CardCorner)
            .background(iosGroupedCardColor())
            .padding(horizontal = 16.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DiveHubUserAvatar(
            avatarUrl = avatarUrl,
            apiRoot = apiRoot,
            size = 88.dp,
        )
        Text(
            displayName,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
        city?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = iosSecondaryMutedTextColor(),
            )
        }
        bio?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = iosLabelPrimaryColor(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ProfileStatRows(
    summary: UserProfileSummaryDto,
    certs: List<CertificationDto>,
) {
    val certLabel = stringResource(R.string.screen_certifications)
    val totalDivesLabel = summary.totalDives?.let { stringResource(R.string.user_profile_total_dives, it) }
    val maxDepthLabel = summary.deepestDiveMeters?.let { stringResource(R.string.user_profile_max_depth, it) }
    val uniqueSitesLabel = summary.uniqueDiveSitesCount?.let {
        stringResource(R.string.user_profile_unique_sites, it)
    }
    val countriesTitle = stringResource(R.string.user_profile_countries)

    data class StatItem(val label: String?, val value: String)

    val rows = buildList {
        summary.certificationLevel?.takeIf { it.isNotBlank() }?.let {
            add(StatItem(certLabel, it))
        }
        summary.certifyingAgencies?.takeIf { it.isNotEmpty() }?.let {
            add(StatItem(null, it.joinToString(", ")))
        }
        totalDivesLabel?.let { add(StatItem(null, it)) }
        maxDepthLabel?.let { add(StatItem(null, it)) }
        uniqueSitesLabel?.let { add(StatItem(null, it)) }
    }

    val hasCountries = !summary.countriesDived.isNullOrEmpty()
    val hasCerts = certs.isNotEmpty()

    rows.forEachIndexed { index, item ->
        val moreBelow = index < rows.lastIndex || hasCountries || hasCerts
        if (item.label != null) {
            ProfileStatLabeledRow(
                label = item.label,
                value = item.value,
                showDivider = moreBelow,
            )
        } else {
            ProfileStatLine(
                label = item.value,
                showDivider = moreBelow,
            )
        }
    }

    summary.countriesDived?.takeIf { it.isNotEmpty() }?.let { countries ->
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                countriesTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = iosSecondaryMutedTextColor(),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                countries.forEach { code ->
                    Text(
                        code,
                        modifier = Modifier
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(16.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = iosLabelPrimaryColor(),
                    )
                }
            }
        }
        if (hasCerts) IosGroupedDivider()
    }

    certs.forEachIndexed { index, c ->
        ProfileStatLine(
            label = "${c.agency} — ${c.level}",
            showDivider = index < certs.lastIndex,
        )
    }
}

@Composable
private fun ProfileStatLabeledRow(
    label: String,
    value: String,
    showDivider: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = iosSecondaryMutedTextColor(),
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
    }
    if (showDivider) IosGroupedDivider()
}

@Composable
private fun ProfileStatLine(
    label: String,
    showDivider: Boolean,
) {
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        color = iosLabelPrimaryColor(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
    if (showDivider) IosGroupedDivider()
}
