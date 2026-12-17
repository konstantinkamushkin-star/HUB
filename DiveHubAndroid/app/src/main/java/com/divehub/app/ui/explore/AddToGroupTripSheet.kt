package com.divehub.app.ui.explore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.SocialRepository
import com.divehub.app.data.remote.dto.AddGroupTripItineraryBody
import com.divehub.app.data.remote.dto.CreateGroupTripBody
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.divehub.app.data.remote.dto.ExploreItemKind
import com.divehub.app.data.remote.dto.GroupTripDto
import com.divehub.app.ui.components.IosFormSheetScaffold
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import kotlinx.coroutines.launch
import java.time.LocalDate

data class AddToGroupTripTarget(
    val id: String,
    val kind: ExploreItemKind,
    val title: String,
)

fun ExploreDiveSite.toAddToGroupTripTarget(): AddToGroupTripTarget? =
    when (kind) {
        ExploreItemKind.DIVE_SITE, ExploreItemKind.DIVE_CENTER ->
            AddToGroupTripTarget(id = id, kind = kind, title = name)
        ExploreItemKind.SHOP -> null
    }

@Composable
fun AddToGroupTripSheet(
    graph: AppGraph,
    target: AddToGroupTripTarget,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
) {
    val repo = remember(graph) { SocialRepository(graph) }
    var trips by remember { mutableStateOf<List<GroupTripDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val successTemplate = stringResource(R.string.explore_added_to_trip)

    fun reload() {
        scope.launch {
            loading = true
            error = null
            runCatching { repo.groupTrips() }
                .onSuccess { trips = it }
                .onFailure { e ->
                    error = AuthRepository(graph).parseErrorMessage(e)
                    trips = emptyList()
                }
            loading = false
        }
    }

    fun add(trip: GroupTripDto) {
        if (saving) return
        scope.launch {
            saving = true
            error = null
            val date = trip.startDate?.take(10)?.takeIf { it.length == 10 }
                ?: LocalDate.now().toString()
            runCatching {
                repo.addGroupTripItinerary(
                    trip.id,
                    AddGroupTripItineraryBody(
                        date = date,
                        time = "09:00",
                        activity = target.title,
                        diveSiteId = target.id.takeIf { target.kind == ExploreItemKind.DIVE_SITE },
                        diveCenterId = target.id.takeIf { target.kind == ExploreItemKind.DIVE_CENTER },
                    ),
                )
            }.onSuccess {
                success = successTemplate.format(trip.name)
            }.onFailure { e ->
                error = AuthRepository(graph).parseErrorMessage(e)
            }
            saving = false
        }
    }

    LaunchedEffect(target.id) { reload() }

    if (showCreate) {
        CreateGroupTripQuickSheet(
            graph = graph,
            onDismiss = { showCreate = false },
            onCreated = { created ->
                showCreate = false
                trips = listOf(created) + trips.filterNot { it.id == created.id }
                add(created)
            },
        )
        return
    }

    IosFormSheetScaffold(
        title = stringResource(R.string.explore_add_to_trip_title),
        onDismiss = onDismiss,
        cancelLabel = stringResource(R.string.common_cancel),
        onCancel = onDismiss,
        doneLabel = stringResource(R.string.social_create_trip),
        onDone = { showCreate = true },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                stringResource(R.string.explore_adding_to_trip_item),
                style = MaterialTheme.typography.labelMedium,
                color = iosSecondaryMutedTextColor(),
            )
            Text(
                target.title,
                style = MaterialTheme.typography.bodyLarge,
                color = iosLabelPrimaryColor(),
            )
            Spacer(Modifier.height(16.dp))
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                !success.isNullOrBlank() -> {
                    Text(success!!, color = iosAccentLinkColor(), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    IosProminentButton(
                        text = stringResource(R.string.common_ok),
                        onClick = onDone,
                    )
                }
                trips.isEmpty() -> {
                    Text(
                        stringResource(R.string.explore_no_group_trips_for_add),
                        color = iosSecondaryMutedTextColor(),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    IosProminentButton(
                        text = stringResource(R.string.explore_create_group_trip),
                        onClick = { showCreate = true },
                    )
                }
                else -> {
                    Text(
                        stringResource(R.string.explore_select_group_trip),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    IosGroupedSection {
                        trips.forEachIndexed { index, trip ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !saving) { add(trip) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(trip.name, fontWeight = FontWeight.SemiBold, color = iosLabelPrimaryColor())
                                    trip.destination?.takeIf { it.isNotBlank() }?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = iosSecondaryMutedTextColor())
                                    }
                                }
                                if (saving) {
                                    CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("+", color = iosAccentLinkColor(), fontWeight = FontWeight.Bold)
                                }
                            }
                            if (index < trips.lastIndex) IosGroupedDivider()
                        }
                    }
                }
            }
            error?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun CreateGroupTripQuickSheet(
    graph: AppGraph,
    onDismiss: () -> Unit,
    onCreated: (GroupTripDto) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val start = remember { LocalDate.now().toString() }

    IosFormSheetScaffold(
        title = stringResource(R.string.explore_create_group_trip),
        onDismiss = onDismiss,
        cancelLabel = stringResource(R.string.common_cancel),
        onCancel = onDismiss,
        doneLabel = stringResource(R.string.common_save),
        onDone = {
            val trimmed = name.trim()
            if (trimmed.isNotEmpty() && !saving) {
                scope.launch {
                    saving = true
                    error = null
                    runCatching {
                        SocialRepository(graph).createGroupTrip(
                            CreateGroupTripBody(
                                name = trimmed,
                                destination = destination.trim().takeIf { it.isNotEmpty() },
                                startDate = start,
                                memberUserIds = emptyList(),
                            ),
                        )
                    }.onSuccess(onCreated)
                        .onFailure { e -> error = AuthRepository(graph).parseErrorMessage(e) }
                    saving = false
                }
            }
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.social_trip_name)) },
                singleLine = true,
            )
            OutlinedTextField(
                value = destination,
                onValueChange = { destination = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.social_trip_destination)) },
                singleLine = true,
            )
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
