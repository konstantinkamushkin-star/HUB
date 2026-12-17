package com.divehub.app.ui.profile

import android.content.Context
import com.divehub.app.R
import java.util.Locale

/**
 * Fixed English (industry-style) labels for stored diver profile catalog *codes*.
 * We intentionally do not localize these values: certification names, agencies, etc. stay
 * consistent regardless of app UI language (matches iOS + onboarding pickers).
 */
object DiveProfileCatalog {
    val certificationLevels: List<String> = listOf(
        "TRY_SCUBA",
        "OPEN_WATER",
        "ADVANCED_OPEN_WATER",
        "RESCUE",
        "DIVEMASTER",
        "INSTRUCTOR",
        "NITROX",
        "ADVANCED_NITROX",
        "DECO_PROCEDURES",
        "EXTENDED_RANGE",
        "TRIMIX",
        "ADVANCED_TRIMIX",
        "DEEP_TRIMIX",
        "FREEDIVER",
        "OTHER",
    )

    fun certificationLevelsForPicker(currentSelection: String?): List<String> {
        val current = currentSelection?.trim().orEmpty()
        if (current.isEmpty() || certificationLevels.contains(current)) return certificationLevels
        return certificationLevels + current
    }

    val certifyingAgencies: List<String> = listOf(
        "PADI", "SSI", "CMAS", "NAUI", "RAID", "GUE", "OTHER", "NONE_YET",
    )

    val diveCountRanges: List<String> = listOf(
        "0", "1_10", "11_25", "26_50", "51_100", "100_PLUS",
    )

    val diveInterests: List<String> = listOf(
        "WRECK", "DRIFT", "NIGHT", "CAVE", "PHOTOGRAPHY", "VIDEOGRAPHY",
        "MACRO", "BIG_ANIMALS", "TECHNICAL", "FREEDIVING", "COLD_WATER", "CORAL_REEFS",
    )

    val equipmentKeys: List<String> = listOf(
        "BCD", "REGULATOR", "COMPUTER", "MASK_FINS_SNORKEL", "WETSUIT_DRY_SUIT",
        "TORCH", "CAMERA",
    )
}

object DiveProfileCatalogLabels {
    fun certificationLevelLabel(code: String): String = englishCatalogValue(code)

    /** Trip minimum-cert values are official names; show the translated catalog label. */
    fun tripCertificationLabel(context: Context, raw: String): String {
        val code = when (raw.trim().lowercase(Locale.ROOT)) {
            "open water", "open_water", "ow" -> "OPEN_WATER"
            "advanced open water", "advanced_open_water", "aow" -> "ADVANCED_OPEN_WATER"
            "rescue diver", "rescue", "rescue_diver" -> "RESCUE"
            "divemaster", "dive master", "dive_master" -> "DIVEMASTER"
            else -> raw.trim()
        }
        return localizedCatalogLabel(context, code)
    }

    fun localizedCatalogLabel(context: Context, code: String): String {
        val res = catalogStringRes(code) ?: return englishCatalogValue(code)
        return context.getString(res)
    }

    fun catalogStringRes(code: String): Int? = when (code.trim()) {
        "TRY_SCUBA" -> R.string.onboarding_opt_try_scuba
        "OPEN_WATER" -> R.string.onboarding_opt_open_water
        "ADVANCED_OPEN_WATER" -> R.string.onboarding_opt_advanced_open_water
        "RESCUE" -> R.string.onboarding_opt_rescue
        "DIVEMASTER" -> R.string.onboarding_opt_divemaster
        "INSTRUCTOR" -> R.string.onboarding_opt_instructor
        "NITROX" -> R.string.onboarding_opt_nitrox
        "ADVANCED_NITROX" -> R.string.onboarding_opt_advanced_nitrox
        "DECO_PROCEDURES" -> R.string.onboarding_opt_deco_procedures
        "EXTENDED_RANGE" -> R.string.onboarding_opt_extended_range
        "TRIMIX" -> R.string.onboarding_opt_trimix
        "ADVANCED_TRIMIX" -> R.string.onboarding_opt_advanced_trimix
        "DEEP_TRIMIX" -> R.string.onboarding_opt_deep_trimix
        "TECHNICAL" -> R.string.onboarding_opt_technical
        "FREEDIVER" -> R.string.onboarding_opt_freediver
        "NONE_YET" -> R.string.onboarding_opt_none_yet
        "OTHER" -> R.string.onboarding_catalog_other
        "0" -> R.string.onboarding_opt_range_0
        "1_10" -> R.string.onboarding_opt_range_1_10
        "11_25" -> R.string.onboarding_opt_range_11_25
        "26_50" -> R.string.onboarding_opt_range_26_50
        "51_100" -> R.string.onboarding_opt_range_51_100
        "100_PLUS" -> R.string.onboarding_opt_range_100_plus
        "WRECK" -> R.string.onboarding_interest_wreck
        "DRIFT" -> R.string.onboarding_interest_drift
        "NIGHT" -> R.string.onboarding_interest_night
        "CAVE" -> R.string.onboarding_interest_cave
        "PHOTOGRAPHY" -> R.string.onboarding_interest_photography
        "VIDEOGRAPHY" -> R.string.onboarding_interest_videography
        "MACRO" -> R.string.onboarding_interest_macro
        "BIG_ANIMALS" -> R.string.onboarding_interest_big_animals
        "FREEDIVING" -> R.string.onboarding_interest_freediving
        "COLD_WATER" -> R.string.onboarding_interest_cold_water
        "CORAL_REEFS" -> R.string.onboarding_interest_coral_reefs
        "BCD" -> R.string.onboarding_equip_bcd
        "REGULATOR" -> R.string.onboarding_equip_regulator
        "COMPUTER" -> R.string.onboarding_equip_computer
        "MASK_FINS_SNORKEL" -> R.string.onboarding_equip_mask_fins_snorkel
        "WETSUIT_DRY_SUIT" -> R.string.onboarding_equip_wetsuit_dry_suit
        "TORCH" -> R.string.onboarding_equip_torch
        "CAMERA" -> R.string.onboarding_equip_camera
        else -> null
    }

    fun englishCatalogValue(code: String): String {
        val c = code.trim()
        if (c.isEmpty()) return ""
        return when (c) {
            "TRY_SCUBA" -> "Discover Scuba / Try Scuba"
            "OPEN_WATER" -> "Open Water Diver"
            "ADVANCED_OPEN_WATER" -> "Advanced Open Water Diver"
            "RESCUE" -> "Rescue Diver"
            "DIVEMASTER" -> "Divemaster"
            "INSTRUCTOR" -> "Instructor"
            "NITROX" -> "Nitrox Diver"
            "ADVANCED_NITROX" -> "Advanced Nitrox"
            "DECO_PROCEDURES" -> "Decompression Procedures"
            "EXTENDED_RANGE" -> "Extended Range"
            "TRIMIX" -> "Trimix Diver"
            "ADVANCED_TRIMIX" -> "Advanced Trimix"
            "DEEP_TRIMIX" -> "Deep Trimix"
            "TECHNICAL" -> "Technical Diver"
            "FREEDIVER" -> "Freediver"
            "OTHER" -> "Other"
            "PADI" -> "PADI"
            "SSI" -> "SSI"
            "CMAS" -> "CMAS"
            "NAUI" -> "NAUI"
            "RAID" -> "RAID"
            "GUE" -> "GUE"
            "NONE_YET" -> "None yet"
            "0" -> "0"
            "1_10" -> "1-10"
            "11_25" -> "11-25"
            "26_50" -> "26-50"
            "51_100" -> "51-100"
            "100_PLUS" -> "100+"
            "WRECK" -> "Wreck"
            "DRIFT" -> "Drift"
            "NIGHT" -> "Night"
            "CAVE" -> "Cave"
            "PHOTOGRAPHY" -> "Photography"
            "VIDEOGRAPHY" -> "Videography"
            "MACRO" -> "Macro"
            "BIG_ANIMALS" -> "Big animals"
            "FREEDIVING" -> "Freediving"
            "COLD_WATER" -> "Cold water"
            "CORAL_REEFS" -> "Coral reefs"
            "BCD" -> "BCD"
            "REGULATOR" -> "Regulator"
            "COMPUTER" -> "Computer"
            "MASK_FINS_SNORKEL" -> "Mask, fins, snorkel"
            "WETSUIT_DRY_SUIT" -> "Wetsuit / dry suit"
            "TORCH" -> "Torch"
            "CAMERA" -> "Camera"
            else -> titlecaseUnderscoreCode(c)
        }
    }

    private fun titlecaseUnderscoreCode(raw: String): String =
        raw.replace('_', ' ').lowercase(Locale.ROOT)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
}
