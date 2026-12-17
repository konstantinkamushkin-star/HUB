package com.divehub.app.ui.booking

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.ui.centers.courseLevelDisplayName
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.MaterialDatePickerUtc

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseBookingRoute(
    graph: AppGraph,
    innerNav: NavController,
    centerId: String,
    courseId: String,
    onSignIn: () -> Unit,
) {
    val vm: CourseBookingViewModel = viewModel(
        factory = CourseBookingViewModel.factory(graph, centerId, courseId),
    )
    val state by vm.state.collectAsState()
    val snack = remember { SnackbarHostState() }
    var showDatePicker by remember { mutableStateOf(false) }
    val pageBg = iosChromePageBackground()

    LaunchedEffect(state.submitSuccess, state.confirmationSummary) {
        val summary = state.confirmationSummary
        if (state.submitSuccess && summary != null) {
            graph.setPendingBookingConfirmation(
                summary,
                state.chatConversationId,
                chatIntroFailed = state.chatConversationId == null,
            )
            vm.acknowledgeSubmitSuccess()
            innerNav.popBackStack()
            innerNav.navigate(InnerRoutes.BookingConfirmation)
        }
    }

    val signInLabel = stringResource(R.string.auth_sign_in)
    val notSignedIn = stringResource(R.string.booking_error_not_signed_in)
    LaunchedEffect(state.submitError) {
        val err = state.submitError ?: return@LaunchedEffect
        val result = if (err == notSignedIn) {
            snack.showSnackbar(err, actionLabel = signInLabel)
        } else {
            snack.showSnackbar(err)
        }
        vm.clearSubmitError()
        if (result == SnackbarResult.ActionPerformed) onSignIn()
    }

    StripePaymentSheetHost(
        pending = state.pendingStripeConfirm,
        onPresented = { vm.onStripeSheetPresented() },
        onResult = { vm.onStripePaymentResult(it) },
    )

    Scaffold(
        containerColor = pageBg,
        snackbarHost = { SnackbarHost(snack) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (!state.loading && state.course != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(pageBg)
                        .padding(16.dp),
                ) {
                    IosProminentButton(
                        text = stringResource(R.string.booking_confirm),
                        onClick = { vm.confirm() },
                        enabled = vm.canConfirm() && !state.submitting,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            IosPushRouteHeader(
                title = stringResource(R.string.course_booking_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_cancel),
            )
            when {
                state.loading -> {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                state.loadError != null -> {
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(state.loadError!!, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { innerNav.popBackStack() }) {
                            Text(stringResource(R.string.common_back))
                        }
                    }
                }
                else -> {
                    val course = state.course!!
                    val dateLabel = MaterialDatePickerUtc.format(
                        state.preferredDateMillis,
                        "dd MMM yyyy",
                    )
                    val instructorOptions = vm.instructorPickerOptions()
                    val unnamedExtra = (state.participantsCount - state.participants.size).coerceAtLeast(0)
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IosSectionHeader(stringResource(R.string.course_booking_details_header))
                        IosGroupedSection {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    course.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = iosLabelPrimaryColor(),
                                )
                                val level = courseLevelDisplayName(course.level)
                                if (level.isNotEmpty()) {
                                    Text(
                                        level,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = iosSecondaryMutedTextColor(),
                                    )
                                }
                                if (state.centerName.isNotBlank()) {
                                    Text(
                                        state.centerName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = iosSecondaryMutedTextColor(),
                                    )
                                }
                                val unitQuoted = course.quotedPriceOrNull()
                                val guestN = state.participantsCount.coerceAtLeast(1)
                                Text(
                                    if (unitQuoted != null) {
                                        stringResource(
                                            R.string.course_booking_price_estimate,
                                            formatCourseMoney(
                                                unitQuoted * guestN,
                                                course.quotedCurrencyOrUsd(),
                                            ),
                                        )
                                    } else {
                                        stringResource(R.string.course_booking_price_on_request)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                        }

                        if (state.instructorsError != null) {
                            Text(
                                state.instructorsError ?: "",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        } else if (instructorOptions.size > 1) {
                            IosSectionHeader(stringResource(R.string.course_booking_select_instructor))
                            IosGroupedSection {
                                instructorOptions.forEachIndexed { index, (id, name) ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .selectable(
                                                selected = state.selectedInstructorId == id,
                                                onClick = { vm.setSelectedInstructor(id) },
                                                role = Role.RadioButton,
                                            )
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            name,
                                            modifier = Modifier.weight(1f),
                                            color = iosLabelPrimaryColor(),
                                        )
                                        RadioButton(
                                            selected = state.selectedInstructorId == id,
                                            onClick = { vm.setSelectedInstructor(id) },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = IosDesign.Profile.linkBlue,
                                            ),
                                        )
                                    }
                                    if (index < instructorOptions.lastIndex) {
                                        HorizontalDivider(Modifier.padding(start = 16.dp))
                                    }
                                }
                            }
                            Text(
                                stringResource(R.string.course_booking_must_select_instructor),
                                style = MaterialTheme.typography.bodySmall,
                                color = iosSecondaryMutedTextColor(),
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }

                        IosSectionHeader(stringResource(R.string.course_booking_preferred_date))
                        IosGroupedSection {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { showDatePicker = true }
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(R.string.course_booking_preferred_date),
                                    color = iosLabelPrimaryColor(),
                                )
                                Text(dateLabel, color = IosDesign.Profile.linkBlue)
                            }
                        }

                        IosSectionHeader(stringResource(R.string.booking_step_participants))
                        IosGroupedSection {
                            Column(
                                Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        stringResource(
                                            R.string.booking_participants_count,
                                            state.participantsCount,
                                        ),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = iosLabelPrimaryColor(),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        IosBorderedButton(
                                            onClick = {
                                                vm.setParticipantsCount(state.participantsCount - 1)
                                            },
                                            enabled = state.participantsCount > 1,
                                        ) {
                                            Text("−", color = IosDesign.Profile.linkBlue)
                                        }
                                        IosBorderedButton(
                                            onClick = {
                                                vm.setParticipantsCount(state.participantsCount + 1)
                                            },
                                            enabled = state.participantsCount < (state.course?.seatLimit() ?: 8),
                                        ) {
                                            Text("+", color = IosDesign.Profile.linkBlue)
                                        }
                                    }
                                }
                                state.participants.forEachIndexed { index, p ->
                                    val isYou = index == 0
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(p.name, fontWeight = FontWeight.SemiBold)
                                                if (isYou) {
                                                    Text(
                                                        stringResource(R.string.course_booking_you_badge),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = IosDesign.Profile.linkBlue,
                                                    )
                                                }
                                            }
                                            p.email?.takeIf { it.isNotBlank() }?.let { em ->
                                                Text(
                                                    em,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = iosSecondaryMutedTextColor(),
                                                )
                                            }
                                        }
                                        if (!isYou) {
                                            TextButton(onClick = { vm.removeParticipant(p.id) }) {
                                                Text(stringResource(R.string.common_delete))
                                            }
                                        }
                                    }
                                }
                                if (unnamedExtra > 0) {
                                    Text(
                                        stringResource(
                                            R.string.course_booking_need_select_users,
                                            unnamedExtra,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                HorizontalDivider()
                                Text(
                                    stringResource(R.string.course_booking_pick_app_users),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                                OutlinedTextField(
                                    value = state.userSearchQuery,
                                    onValueChange = { vm.setUserSearchQuery(it) },
                                    label = { Text(stringResource(R.string.social_name_or_email)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = state.participants.size < (state.course?.seatLimit() ?: 8),
                                )
                                if (state.userSearching) {
                                    Box(
                                        Modifier.fillMaxWidth().padding(8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(Modifier.size(24.dp))
                                    }
                                }
                                state.userSearchError?.let { err ->
                                    Text(
                                        err,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                state.userSearchResults.take(8).forEach { user ->
                                    TextButton(
                                        onClick = { vm.addAppUserParticipant(user) },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = state.participants.size < (state.course?.seatLimit() ?: 8),
                                    ) {
                                        Column(Modifier.fillMaxWidth()) {
                                            Text(user.displayName(), fontWeight = FontWeight.Medium)
                                            Text(
                                                user.email,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = iosSecondaryMutedTextColor(),
                                            )
                                        }
                                    }
                                }
                                state.friendsError?.let { err ->
                                    if (state.userSearchQuery.trim().length < 2) {
                                        Text(
                                            err,
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                                val friends = vm.availableFriends()
                                if (state.userSearchQuery.trim().length < 2 && friends.isNotEmpty()) {
                                    Text(
                                        stringResource(R.string.trip_book_add_friend),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = iosLabelPrimaryColor(),
                                    )
                                    friends.take(12).forEach { friend ->
                                        TextButton(
                                            onClick = { vm.addAppUserParticipant(friend) },
                                            modifier = Modifier.fillMaxWidth(),
                                            enabled = state.participants.size < (state.course?.seatLimit() ?: 8),
                                        ) {
                                            Text(friend.displayName())
                                        }
                                    }
                                }
                            }
                        }

                        val allowsCard = course.quotedPriceOrNull() != null
                        LaunchedEffect(allowsCard) {
                            if (!allowsCard && state.paymentMethod != "on_site") {
                                vm.setPaymentMethod("on_site")
                            }
                        }
                        IosSectionHeader(stringResource(R.string.booking_step_payment))
                        IosGroupedSection {
                            PaymentMethodRow(
                                label = stringResource(R.string.booking_pay_onsite),
                                selected = state.paymentMethod == "on_site",
                                onClick = { vm.setPaymentMethod("on_site") },
                                showDivider = allowsCard,
                            )
                            if (allowsCard) {
                                PaymentMethodRow(
                                    label = stringResource(R.string.booking_pay_online),
                                    selected = state.paymentMethod == "online",
                                    onClick = { vm.setPaymentMethod("online") },
                                    showDivider = true,
                                )
                                PaymentMethodRow(
                                    label = stringResource(R.string.booking_pay_google),
                                    selected = state.paymentMethod == "google_pay",
                                    onClick = { vm.setPaymentMethod("google_pay") },
                                    showDivider = false,
                                )
                            }
                        }
                        if (!allowsCard) {
                            Text(
                                stringResource(R.string.booking_pay_onsite_only),
                                style = MaterialTheme.typography.bodySmall,
                                color = iosSecondaryMutedTextColor(),
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }

                        IosSectionHeader(stringResource(R.string.booking_notes_label))
                        IosGroupedSection {
                            OutlinedTextField(
                                value = state.notes,
                                onValueChange = { vm.setNotes(it) },
                                placeholder = {
                                    Text(stringResource(R.string.booking_notes_placeholder))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                                    .height(120.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = state.preferredDateMillis,
            initialDisplayMode = DisplayMode.Picker,
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        dateState.selectedDateMillis?.let { vm.setPreferredDateMillis(it) }
                        showDatePicker = false
                    },
                ) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        ) {
            DatePicker(state = dateState)
        }
    }
}

private fun formatCourseMoney(amount: Double, currencyCode: String): String {
    return runCatching {
        java.text.NumberFormat.getCurrencyInstance().apply {
            currency = java.util.Currency.getInstance(currencyCode.uppercase(java.util.Locale.ROOT))
        }.format(amount)
    }.getOrElse { "${currencyCode.uppercase(java.util.Locale.ROOT)} ${"%.2f".format(amount)}" }
}

@Composable
private fun PaymentMethodRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    showDivider: Boolean,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), color = iosLabelPrimaryColor())
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = IosDesign.Profile.linkBlue),
        )
    }
    if (showDivider) HorizontalDivider(Modifier.padding(start = 16.dp))
}
