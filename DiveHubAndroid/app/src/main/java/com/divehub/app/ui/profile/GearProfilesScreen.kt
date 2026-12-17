package com.divehub.app.ui.profile

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.GearProfilesRepository
import com.divehub.app.data.remote.dto.GearProfileItemStored
import com.divehub.app.data.remote.dto.GearProfileStored
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosToolbarAddButton
import com.divehub.app.ui.profile.gear.GearProfileCategory
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.util.userFacingErrorMessage
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GearProfilesRoute(
    graph: AppGraph,
    innerNav: NavController,
) {
    val repo = remember { GearProfilesRepository(graph) }
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf<List<GearProfileStored>>(emptyList()) }
    var showAddProfile by remember { mutableStateOf(false) }
    var showAddItemFor by remember { mutableStateOf<GearProfileStored?>(null) }
    var profileName by remember { mutableStateOf("") }
    var itemCategory by remember { mutableStateOf("wetsuit") }
    var itemSize by remember { mutableStateOf("") }
    var itemNotes by remember { mutableStateOf("") }
    var syncError by remember { mutableStateOf<String?>(null) }

    suspend fun persist(next: List<GearProfileStored>): Boolean {
        syncError = null
        return runCatching {
            repo.saveAll(next)
            val (loaded, loadErr) = repo.loadAllWithFallback()
            profiles = loaded
            syncError = loadErr
            loadErr == null
        }.getOrElse { e ->
            if (e is HttpException && e.code() == 409) {
                // saveAll already rebased local cache from server; refresh UI.
                val (loaded, _) = repo.loadAllWithFallback()
                profiles = loaded
            }
            syncError = graph.application.userFacingErrorMessage(e)
            false
        }
    }

    LaunchedEffect(Unit) {
        val (loaded, loadErr) = repo.loadAllWithFallback()
        profiles = loaded
        syncError = loadErr
    }

    LaunchedEffect(showAddItemFor) {
        if (showAddItemFor != null) {
            itemCategory = "wetsuit"
            itemSize = ""
            itemNotes = ""
        }
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.screen_gear_profiles),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                titleTrailing = {
                    IosToolbarAddButton(
                        onClick = { profileName = ""; showAddProfile = true },
                        contentDescription = stringResource(R.string.gear_add_profile),
                    )
                },
            )
            syncError?.takeIf { it.isNotBlank() }?.let { err ->
                Text(
                    err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (profiles.isEmpty()) {
                Text(
                    stringResource(R.string.gear_profiles_empty),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    item {
                        IosGroupedSection {
                            profiles.forEachIndexed { index, p ->
                                if (index > 0) IosGroupedDivider()
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(p.name, style = MaterialTheme.typography.bodyLarge)
                                            Text(
                                                stringResource(R.string.gear_item_count, p.items.size),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        TextButton(onClick = { showAddItemFor = p }) {
                                            Text(stringResource(R.string.gear_add_item))
                                        }
                                    }
                                    p.items.forEach { item ->
                                        val known = GearProfileCategory.matchStored(item.category)
                                        val categoryLabel = if (known != null) {
                                            stringResource(known.labelRes)
                                        } else {
                                            item.category
                                        }
                                        Text(
                                            "• $categoryLabel: ${item.size}" + (item.notes?.let { n -> " — $n" } ?: ""),
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                persist(profiles.filter { it.id != p.id })
                                            }
                                        },
                                    ) {
                                        Text(
                                            stringResource(R.string.gear_delete_profile),
                                            color = MaterialTheme.colorScheme.error,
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

    if (showAddProfile) {
        AlertDialog(
            onDismissRequest = { showAddProfile = false },
            title = { Text(stringResource(R.string.gear_new_profile_title)) },
            text = {
                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it },
                    label = { Text(stringResource(R.string.gear_profile_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = profileName.isNotBlank(),
                    onClick = {
                        val name = profileName.trim()
                        val now = System.currentTimeMillis()
                        val p = GearProfileStored(
                            id = UUID.randomUUID().toString(),
                            name = name,
                            items = emptyList(),
                            createdAtMs = now,
                            updatedAtMs = now,
                        )
                        scope.launch {
                            if (persist(profiles + p)) {
                                showAddProfile = false
                            }
                        }
                    },
                ) { Text(stringResource(R.string.profile_edit_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddProfile = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    val editing = showAddItemFor
    if (editing != null) {
        var categoryMenu by remember { mutableStateOf(false) }
        val selectedCategory = GearProfileCategory.fromRaw(itemCategory)
        AlertDialog(
            onDismissRequest = { showAddItemFor = null },
            title = { Text(stringResource(R.string.gear_add_item_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExposedDropdownMenuBox(
                        expanded = categoryMenu,
                        onExpandedChange = { categoryMenu = it },
                    ) {
                        OutlinedTextField(
                            value = stringResource(selectedCategory.labelRes),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.gear_category)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryMenu) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(),
                        )
                        ExposedDropdownMenu(
                            expanded = categoryMenu,
                            onDismissRequest = { categoryMenu = false },
                        ) {
                            GearProfileCategory.allEntries.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(cat.labelRes)) },
                                    onClick = {
                                        itemCategory = cat.raw
                                        categoryMenu = false
                                    },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = itemSize,
                        onValueChange = { itemSize = it },
                        label = { Text(stringResource(R.string.gear_size)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = itemNotes,
                        onValueChange = { itemNotes = it },
                        label = { Text(stringResource(R.string.gear_notes_optional)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = itemSize.isNotBlank(),
                    onClick = {
                        val profile = editing
                        val item = GearProfileItemStored(
                            id = UUID.randomUUID().toString(),
                            category = itemCategory.trim().ifBlank { "other" },
                            size = itemSize.trim(),
                            notes = itemNotes.trim().takeIf { it.isNotEmpty() },
                        )
                        scope.launch {
                            val now = System.currentTimeMillis()
                            val next = profiles.map {
                                if (it.id == profile.id) {
                                    it.copy(
                                        items = it.items + item,
                                        updatedAtMs = now,
                                    )
                                } else {
                                    it
                                }
                            }
                            if (persist(next)) {
                                showAddItemFor = null
                            }
                        }
                    },
                ) { Text(stringResource(R.string.profile_edit_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddItemFor = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
