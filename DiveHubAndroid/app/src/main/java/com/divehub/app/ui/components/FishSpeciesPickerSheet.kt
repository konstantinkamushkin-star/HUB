package com.divehub.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.divehub.app.R

@Composable
fun FishSpeciesPickerSheet(
    selected: List<String>,
    onSelectedChange: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val allSpecies = remember {
        listOf(
            "Clownfish", "Angelfish", "Butterflyfish", "Parrotfish", "Triggerfish",
            "Surgeonfish", "Wrasse", "Grouper", "Snapper", "Barracuda",
            "Shark", "Ray", "Turtle", "Moray Eel", "Lionfish",
            "Pufferfish", "Seahorse", "Octopus", "Squid", "Cuttlefish",
            "Lobster", "Crab", "Shrimp", "Nudibranch", "Sea Star",
            "Sea Urchin", "Jellyfish", "Manta Ray", "Whale Shark", "Dolphin",
            "Tuna", "Mackerel", "Jackfish", "Trevally", "Emperor",
            "Sweetlips", "Goatfish", "Squirrelfish", "Cardinalfish", "Damselfish",
        )
    }
    val labels = allSpecies.associateWith { name ->
        fishSpeciesLabels[name]?.let { stringResource(it) } ?: name
    }
    val filtered = remember(q, labels) {
        val query = q.trim()
        if (query.isBlank()) allSpecies
        else allSpecies.filter { species ->
            species.contains(query, ignoreCase = true) ||
                labels[species].orEmpty().contains(query, ignoreCase = true)
        }
    }

    IosFormSheetScaffold(
        title = stringResource(R.string.logbook_select_fish_species),
        onDismiss = onDismiss,
        cancelLabel = stringResource(R.string.common_close),
        doneLabel = stringResource(R.string.common_done),
        onDone = onDismiss,
        searchQuery = q,
        onSearchQueryChange = { q = it },
        searchPlaceholder = stringResource(R.string.logbook_search_fish_species),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp),
        ) {
            item {
                IosGroupedSection {
                    filtered.forEachIndexed { index, species ->
                        val checked = selected.contains(species)
                        IosCheckmarkRow(
                            title = labels[species] ?: species,
                            selected = checked,
                            onClick = {
                                if (checked) onSelectedChange(selected.filterNot { it == species })
                                else onSelectedChange(selected + species)
                            },
                            showDivider = index < filtered.lastIndex,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun localizedFishSpeciesName(name: String): String =
    fishSpeciesLabels[name]?.let { stringResource(it) } ?: name

@Composable
fun localizedFishSpeciesList(names: List<String>): String {
    val parts = ArrayList<String>(names.size)
    for (name in names) {
        parts.add(localizedFishSpeciesName(name))
    }
    return parts.joinToString(", ")
}

private val fishSpeciesLabels = mapOf(
    "Clownfish" to R.string.fish_clownfish,
    "Angelfish" to R.string.fish_angelfish,
    "Butterflyfish" to R.string.fish_butterflyfish,
    "Parrotfish" to R.string.fish_parrotfish,
    "Triggerfish" to R.string.fish_triggerfish,
    "Surgeonfish" to R.string.fish_surgeonfish,
    "Wrasse" to R.string.fish_wrasse,
    "Grouper" to R.string.fish_grouper,
    "Snapper" to R.string.fish_snapper,
    "Barracuda" to R.string.fish_barracuda,
    "Shark" to R.string.fish_shark,
    "Ray" to R.string.fish_ray,
    "Turtle" to R.string.fish_turtle,
    "Moray Eel" to R.string.fish_moray_eel,
    "Lionfish" to R.string.fish_lionfish,
    "Pufferfish" to R.string.fish_pufferfish,
    "Seahorse" to R.string.fish_seahorse,
    "Octopus" to R.string.fish_octopus,
    "Squid" to R.string.fish_squid,
    "Cuttlefish" to R.string.fish_cuttlefish,
    "Lobster" to R.string.fish_lobster,
    "Crab" to R.string.fish_crab,
    "Shrimp" to R.string.fish_shrimp,
    "Nudibranch" to R.string.fish_nudibranch,
    "Sea Star" to R.string.fish_sea_star,
    "Sea Urchin" to R.string.fish_sea_urchin,
    "Jellyfish" to R.string.fish_jellyfish,
    "Manta Ray" to R.string.fish_manta_ray,
    "Whale Shark" to R.string.fish_whale_shark,
    "Dolphin" to R.string.fish_dolphin,
    "Tuna" to R.string.fish_tuna,
    "Mackerel" to R.string.fish_mackerel,
    "Jackfish" to R.string.fish_jackfish,
    "Trevally" to R.string.fish_trevally,
    "Emperor" to R.string.fish_emperor,
    "Sweetlips" to R.string.fish_sweetlips,
    "Goatfish" to R.string.fish_goatfish,
    "Squirrelfish" to R.string.fish_squirrelfish,
    "Cardinalfish" to R.string.fish_cardinalfish,
    "Damselfish" to R.string.fish_damselfish,
)
