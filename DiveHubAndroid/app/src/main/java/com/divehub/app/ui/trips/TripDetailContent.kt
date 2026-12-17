package com.divehub.app.ui.trips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Sailing
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.divehub.app.R
import com.divehub.app.ui.components.formatYmd
import com.divehub.app.ui.profile.DiveProfileCatalogLabels
import com.divehub.app.data.remote.dto.humanCourseLabel
import com.divehub.app.data.remote.dto.TripListItemDto
import com.divehub.app.data.remote.dto.TripParticipantRow
import com.divehub.app.data.remote.dto.availableSpots
import com.divehub.app.data.remote.dto.displayLabel
import com.divehub.app.data.remote.dto.hasLinkedAppProfile
import com.divehub.app.data.remote.dto.isFullyBooked
import com.divehub.app.data.remote.dto.listTitle
import com.divehub.app.data.remote.dto.participantRows
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.components.DetailInfoRow
import com.divehub.app.ui.components.DetailPhotoHero
import com.divehub.app.ui.components.DetailPriceRow
import com.divehub.app.ui.components.DetailProgramDayCard
import com.divehub.app.ui.components.DetailSectionDivider
import com.divehub.app.ui.components.DetailSectionTitle
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.ParticipantStatusChip
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.CountryDisplayNames
import com.divehub.app.util.formatIsoDate
import com.divehub.app.util.formatIsoDateTime
import java.util.Locale

@Composable
fun TripDetailContent(
    trip: TripListItemDto,
    state: TripDetailUiState,
    innerNav: NavController,
    onSignIn: () -> Unit,
) {
    val t = trip
    val participantRows = t.participantRows()
    val title = t.listTitle()
    val localizedCountry = t.country?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
        CountryDisplayNames.localized(raw, AppLocale.locale())
    }
    val localizedRegion = t.region?.trim()?.takeIf { it.isNotEmpty() }
    val photoUrls = t.photos.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
    val isDaily = t.tripType?.equals("daily", ignoreCase = true) == true
    val pd = t.priceDetails
    val roomRows = parseRoomPrices(pd)
    val cabinRows = parseCabinPrices(pd)
    val rootDiv = pd.rootDivingPrice()
    val rootNon = pd.rootNonDivingPrice()
    val hasStructuredPrices = (isDaily && roomRows.isNotEmpty()) || (!isDaily && cabinRows.isNotEmpty())
    val hasRootPrices = rootDiv != null || rootNon != null
    val spots = t.totalSpots ?: 0
    val booked = t.bookedSpots ?: 0
    val available = t.availableSpots()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        if (photoUrls.isNotEmpty()) {
            DetailPhotoHero(
                photoUrls = photoUrls,
                imageApiRoot = state.imageApiRoot,
                contentDescription = title,
            )
            Spacer(Modifier.height(8.dp))
        }

        Column(
            Modifier.padding(horizontal = IosDesign.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                title,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = iosLabelPrimaryColor(),
            )
            localizedCountry?.let { country ->
                Text(
                    country,
                    style = MaterialTheme.typography.bodyMedium,
                    color = iosSecondaryMutedTextColor(),
                )
            }
            localizedRegion?.takeIf { it.isNotBlank() && !it.equals(title, ignoreCase = true) }?.let { region ->
                Text(
                    region,
                    style = MaterialTheme.typography.bodyMedium,
                    color = iosSecondaryMutedTextColor(),
                )
            }
            t.description?.takeIf { it.isNotBlank() }?.let { desc ->
                Text(
                    desc,
                    style = MaterialTheme.typography.bodyLarge,
                    color = iosSecondaryMutedTextColor(),
                )
            }
        }

        DetailSectionDivider()

        t.hotelLabel?.takeIf { it.isNotBlank() }?.let { hotel ->
            DetailSectionTitle(stringResource(R.string.trip_detail_hotel_section))
            DetailInfoRow(
                icon = Icons.Default.Hotel,
                text = stringResource(R.string.trip_detail_hotel, hotel),
            )
            DetailSectionDivider()
        }
        t.yachtLabel?.takeIf { it.isNotBlank() }?.let { yacht ->
            DetailSectionTitle(stringResource(R.string.trip_detail_yacht_section))
            DetailInfoRow(
                icon = Icons.Default.Sailing,
                text = stringResource(R.string.trip_detail_yacht, yacht),
            )
            DetailSectionDivider()
        }

        Column(Modifier.fillMaxWidth()) {
            t.startDate?.let { start ->
                val endLabel = t.endDate?.let { formatIsoDate(it) } ?: "—"
                DetailInfoRow(
                    icon = Icons.Default.CalendarMonth,
                    text = stringResource(R.string.trip_dates, formatIsoDate(start), endLabel),
                )
            }
            if (spots > 0) {
                DetailInfoRow(
                    icon = Icons.Default.People,
                    text = stringResource(R.string.trip_detail_spots_available, available, spots),
                )
            }
            t.minimumCertificationLevel?.let { cert ->
                val certLabel = DiveProfileCatalogLabels.tripCertificationLabel(LocalContext.current, cert)
                val dives = t.minimumDives?.takeIf { it > 0 } ?: 0
                val certLine = if (dives > 0) {
                    stringResource(R.string.trip_detail_cert_with_dives, certLabel, dives)
                } else {
                    stringResource(R.string.trip_min_cert, certLabel)
                }
                DetailInfoRow(icon = Icons.Default.Verified, text = certLine)
            }
            if (t.nitroxAvailable == true) {
                DetailInfoRow(
                    icon = Icons.Default.Air,
                    text = stringResource(R.string.trip_detail_nitrox_available),
                )
            }
            if (t.equipmentRentalAvailable == true) {
                DetailInfoRow(
                    icon = Icons.Default.Build,
                    text = stringResource(R.string.trip_detail_equipment_available),
                )
            }
        }

        val orgId = t.organizerId?.trim().orEmpty()
        val orgType = t.organizerType?.trim()?.lowercase().orEmpty()
        if (orgId.isNotEmpty()) {
            DetailSectionDivider()
            DetailSectionTitle(stringResource(R.string.trip_detail_organizer_section))
            IosGroupedSection {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            when (orgType) {
                                "dive_center" -> innerNav.navigate(InnerRoutes.diveCenterPublic(orgId))
                                else -> innerNav.navigate(InnerRoutes.userProfile(orgId))
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        state.organizerDisplayName
                            ?: stringResource(
                                if (orgType == "dive_center") {
                                    R.string.trip_detail_open_organizer_center
                                } else {
                                    R.string.trip_detail_open_organizer_profile
                                },
                            ),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = iosLabelPrimaryColor(),
                    )
                    Text(
                        stringResource(
                            if (orgType == "dive_center") {
                                R.string.trip_detail_open_organizer_center
                            } else {
                                R.string.trip_detail_open_organizer_profile
                            },
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = iosAccentLinkColor(),
                    )
                }
            }
        }

        t.programDays?.takeIf { it.size() > 0 }?.let { arr ->
            val programParsed = parseProgramDaysFromJson(arr)
            DetailSectionDivider()
            DetailSectionTitle(stringResource(R.string.trip_detail_section_program))
            if (programParsed.isNotEmpty()) {
                programParsed.forEach { day ->
                    DetailProgramDayCard(day = day)
                }
            } else {
                Text(
                    stringResource(R.string.trip_detail_program_unavailable),
                    modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = iosSecondaryMutedTextColor(),
                )
            }
        }

        if (hasStructuredPrices || hasRootPrices) {
            DetailSectionDivider()
            DetailSectionTitle(stringResource(R.string.trip_detail_section_prices))
            Text(
                stringResource(R.string.trip_detail_prices_currency, priceDetailsCurrency(pd)),
                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
            )
            when {
                isDaily && roomRows.isNotEmpty() ->
                    roomRows.forEach { r ->
                        DetailPriceRow(
                            title = r.roomType,
                            divingPrice = formatTripMoney(r.divingPrice),
                            nonDivingPrice = formatTripMoney(r.nonDivingPrice),
                        )
                    }
                !isDaily && cabinRows.isNotEmpty() ->
                    cabinRows.forEach { c ->
                        DetailPriceRow(
                            title = c.cabinType,
                            divingPrice = formatTripMoney(c.divingPrice),
                            nonDivingPrice = formatTripMoney(c.nonDivingPrice),
                        )
                    }
                hasRootPrices -> {
                    val dStr = rootDiv?.let { formatTripMoney(it) } ?: "—"
                    val nStr = rootNon?.let { formatTripMoney(it) } ?: "—"
                    DetailPriceRow(
                        title = stringResource(R.string.trip_detail_section_prices),
                        divingPrice = dStr,
                        nonDivingPrice = nStr,
                    )
                }
            }
        }

        val expenseRows = parseTripAdditionalExpenseRows(t.additionalExpenses)
        if (expenseRows.isNotEmpty()) {
            DetailSectionDivider()
            DetailSectionTitle(stringResource(R.string.trip_detail_section_expenses))
            expenseRows.forEach { row ->
                // Product: additional expense unit costs are per guest (× guests at book).
                val money = buildString {
                    row.cost?.let { append(formatTripMoney(it)) }
                    if (row.currency.isNotBlank()) {
                        if (isNotEmpty()) append(' ')
                        append(row.currency)
                    }
                    if (isNotEmpty()) append(" / person")
                }.ifBlank { "—" }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = IosDesign.ScreenPadding, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            row.expenseType.ifBlank { "—" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = iosLabelPrimaryColor(),
                        )
                        Text(
                            money,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = iosLabelPrimaryColor(),
                        )
                    }
                    if (row.description.isNotBlank()) {
                        Text(
                            row.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = iosSecondaryMutedTextColor(),
                        )
                    }
                }
            }
        }

        val courseIds = t.availableCourses.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
        if (courseIds.isNotEmpty() || state.loadingCourseNames) {
            DetailSectionDivider()
            DetailSectionTitle(stringResource(R.string.trip_detail_section_courses))
            if (state.loadingCourseNames) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp)
                        .size(22.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                IosGroupedSection {
                    courseIds.forEachIndexed { index, cid ->
                        val label = humanCourseLabel(cid, state.courseLabels[cid]) ?: "—"
                        Text(
                            label,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = iosLabelPrimaryColor(),
                        )
                        if (index < courseIds.lastIndex) IosGroupedDivider()
                    }
                }
                state.courseLabelsError?.takeIf { it.isNotBlank() }?.let { err ->
                    Text(
                        err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(
                            horizontal = IosDesign.ScreenPadding,
                            vertical = 8.dp,
                        ),
                    )
                }
            }
        }

        if (participantRows.isNotEmpty()) {
            DetailSectionDivider()
            DetailSectionTitle(stringResource(R.string.trip_participants_title))
            if (state.participantsNamesLoading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp)
                        .size(22.dp),
                    strokeWidth = 2.dp,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = IosDesign.ScreenPadding),
            ) {
                participantRows.forEach { row ->
                    val resolved = row.userId?.let { state.participantDisplayNames[it] }
                    val display = row.displayLabel(resolved)
                        .ifBlank { stringResource(R.string.feed_user_fallback) }
                    val canOpenProfile = row.hasLinkedAppProfile(participantRows, resolved)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (canOpenProfile) {
                                    Modifier.clickable {
                                        row.userId?.let { uid ->
                                            innerNav.navigate(InnerRoutes.userProfile(uid))
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                display,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = iosLabelPrimaryColor(),
                            )
                            row.email?.takeIf { it.isNotBlank() }?.let { email ->
                                Text(
                                    email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                            row.phoneNumber?.takeIf { it.isNotBlank() }?.let { phone ->
                                Text(
                                    phone,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                            row.certificationLevel?.takeIf { it.isNotBlank() }?.let { cert ->
                                Text(
                                    DiveProfileCatalogLabels.tripCertificationLabel(LocalContext.current, cert),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                            instructorLanguageLabel(row.instructorLanguage)?.let { label ->
                                Text(
                                    label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                            participantFacts(row)?.let { facts ->
                                Text(
                                    facts,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                        }
                        ParticipantStatusChip(isDiving = row.isDiving)
                    }
                }
            }
        }

        if (!state.loggedIn) {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.trip_join_login_hint),
                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
            )
            TextButton(
                onClick = onSignIn,
                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
            ) {
                Text(stringResource(R.string.auth_sign_in))
            }
        } else if (state.manageResolveError?.isNotBlank() == true) {
            Spacer(Modifier.height(12.dp))
            Text(
                state.manageResolveError.orEmpty(),
                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (state.canManageTrip) {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.trip_cannot_book_own),
                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                style = MaterialTheme.typography.bodyMedium,
                color = iosSecondaryMutedTextColor(),
            )
        } else if (state.loggedIn && spots > 0 && booked >= spots) {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.trip_join_full),
                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding),
                style = MaterialTheme.typography.bodyMedium,
                color = iosSecondaryMutedTextColor(),
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun participantFacts(row: TripParticipantRow): String? {
    val divesLabel = stringResource(R.string.trip_book_dives_count)
    val heightLabel = stringResource(R.string.trip_book_height)
    val weightLabel = stringResource(R.string.trip_book_weight)
    val swimLabel = stringResource(
        if (row.canSwim == false) R.string.trip_book_cannot_swim else R.string.trip_book_can_swim,
    )
    val courseLabel = stringResource(R.string.trip_book_select_course)
    val lastDiveLabel = stringResource(R.string.trip_book_last_dive)
    val courseNames = row.requestedCourseNames?.takeIf { it.isNotEmpty() }?.joinToString(", ")
    val parts = buildList {
        row.numberOfDives?.let { add("$divesLabel: $it") }
        row.lastDiveDate?.takeIf { it.isNotBlank() }?.let { raw ->
            add("$lastDiveLabel: ${formatYmd(raw.take(10))}")
        }
        if (row.canSwim != null) add(swimLabel)
        row.heightCm?.let { add("$heightLabel: $it") }
        row.weightKg?.let { add("$weightLabel: $it") }
        if (courseNames != null) add("$courseLabel: $courseNames")
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
internal fun instructorLanguageLabel(code: String?): String? {
    val key = code?.trim()?.lowercase().orEmpty()
    val res = when (key) {
        "ru" -> R.string.onboarding_language_ru
        "en" -> R.string.onboarding_language_en
        "es" -> R.string.onboarding_language_es
        "de" -> R.string.onboarding_language_de
        "fr" -> R.string.onboarding_language_fr
        "zh" -> R.string.onboarding_language_zh
        "ar" -> R.string.onboarding_language_ar
        else -> return null
    }
    return stringResource(res)
}

private fun formatTripMoney(v: Double): String =
    if (kotlin.math.abs(v - v.toLong().toDouble()) < 1e-9) {
        v.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", v)
    }
