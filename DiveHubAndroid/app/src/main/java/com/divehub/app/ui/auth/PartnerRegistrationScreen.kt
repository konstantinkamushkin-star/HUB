package com.divehub.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.divehub.app.AppGraph
import com.divehub.app.BuildConfig
import com.divehub.app.R
import com.divehub.app.ui.components.IosCapsuleChip
import com.divehub.app.ui.components.IosFormTextFieldRow
import com.divehub.app.ui.components.IosFormToggleRow
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSectionFooter
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor

@Composable
fun PartnerRegistrationRoute(
    nav: NavHostController,
    graph: AppGraph,
    fixedKind: PartnerRegKind? = null,
) {
    val vm: PartnerRegistrationViewModel = viewModel(factory = PartnerRegistrationViewModel.factory(graph))
    val state by vm.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var kind by remember(fixedKind) { mutableStateOf(fixedKind ?: PartnerRegKind.DIVE_CENTER) }
    var shopType by remember { mutableStateOf(PartnerRegShopType.OFFLINE) }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var contactEmail by remember { mutableStateOf("") }
    var contactPhone by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var website by remember { mutableStateOf("") }
    var latitudeText by remember { mutableStateOf("") }
    var longitudeText by remember { mutableStateOf("") }
    var consentAccepted by remember { mutableStateOf(false) }

    val uriHandler = LocalUriHandler.current
    val legalBase = BuildConfig.LEGAL_DOCS_BASE_URL.trimEnd('/')

    LaunchedEffect(state.error) {
        state.error?.let { msg ->
            snackbar.showSnackbar(msg)
            vm.clearError()
        }
    }

    val successMsg = state.successMessage
    if (successMsg != null) {
        AlertDialog(
            onDismissRequest = {
                vm.clearSuccess()
                nav.popBackStack()
            },
            title = { Text(stringResource(R.string.partner_reg_success_title)) },
            text = { Text(successMsg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.clearSuccess()
                        nav.popBackStack()
                    },
                ) {
                    Text(stringResource(R.string.common_ok))
                }
            },
        )
    }

    state.otpPrompt?.let { prompt ->
        var code by remember(prompt) { mutableStateOf(prompt.hintCode.orEmpty()) }
        AlertDialog(
            onDismissRequest = { vm.cancelOtp() },
            title = { Text(stringResource(R.string.catalog_claim_otp_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.catalog_claim_otp_body))
                    Spacer(Modifier.height(8.dp))
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.catalog_claim_otp_title),
                        value = code,
                        onValueChange = { code = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        showDivider = false,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.confirmOtp(code) },
                    enabled = code.trim().length >= 4,
                ) {
                    Text(stringResource(R.string.common_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.cancelOtp() }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(iosChromePageBackground()),
        ) {
            IosPushRouteHeader(
                title = if (fixedKind == PartnerRegKind.DIVE_CENTER) {
                    stringResource(R.string.dive_center_registration_title)
                } else {
                    stringResource(R.string.partner_reg_title)
                },
                onBack = { nav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    if (fixedKind == PartnerRegKind.DIVE_CENTER) {
                        stringResource(R.string.dive_center_registration_subtitle)
                    } else {
                        stringResource(R.string.partner_reg_subtitle)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )

                if (fixedKind == null) {
                    IosSectionHeader(stringResource(R.string.partner_reg_kind_label))
                    IosGroupedSection {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IosCapsuleChip(
                                text = stringResource(R.string.partner_reg_kind_dive_center),
                                selected = kind == PartnerRegKind.DIVE_CENTER,
                                onClick = { kind = PartnerRegKind.DIVE_CENTER },
                                modifier = Modifier.weight(1f),
                            )
                            IosCapsuleChip(
                                text = stringResource(R.string.partner_reg_kind_shop),
                                selected = kind == PartnerRegKind.SHOP,
                                onClick = { kind = PartnerRegKind.SHOP },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (kind == PartnerRegKind.SHOP) {
                    IosSectionHeader(stringResource(R.string.partner_reg_shop_type_label))
                    IosGroupedSection {
                        Column(
                            Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IosCapsuleChip(
                                text = stringResource(R.string.partner_reg_shop_offline),
                                selected = shopType == PartnerRegShopType.OFFLINE,
                                onClick = { shopType = PartnerRegShopType.OFFLINE },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            IosCapsuleChip(
                                text = stringResource(R.string.partner_reg_shop_online),
                                selected = shopType == PartnerRegShopType.ONLINE,
                                onClick = { shopType = PartnerRegShopType.ONLINE },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                IosSectionHeader(stringResource(R.string.partner_reg_org_section))
                IosGroupedSection {
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.partner_reg_name),
                        value = name,
                        onValueChange = { name = it },
                        showDivider = true,
                    )
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.partner_reg_description),
                        value = description,
                        onValueChange = { description = it },
                        singleLine = false,
                        minLines = 2,
                        showDivider = false,
                    )
                }

                IosSectionHeader(stringResource(R.string.catalog_claim_contacts_section))
                IosGroupedSection {
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.catalog_claim_phone_placeholder),
                        value = contactPhone,
                        onValueChange = { contactPhone = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        showDivider = true,
                    )
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.catalog_claim_email_placeholder),
                        value = contactEmail,
                        onValueChange = { contactEmail = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        showDivider = false,
                    )
                }

                IosSectionHeader(stringResource(R.string.partner_reg_location_section))
                IosGroupedSection {
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.partner_reg_country),
                        value = country,
                        onValueChange = { country = it },
                        showDivider = true,
                    )
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.partner_reg_city),
                        value = city,
                        onValueChange = { city = it },
                        showDivider = true,
                    )
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.partner_reg_address),
                        value = address,
                        onValueChange = { address = it },
                        showDivider = true,
                    )
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.partner_reg_website),
                        value = website,
                        onValueChange = { website = it },
                        showDivider = true,
                    )
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.partner_reg_latitude),
                        value = latitudeText,
                        onValueChange = { latitudeText = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        showDivider = true,
                    )
                    IosFormTextFieldRow(
                        placeholder = stringResource(R.string.partner_reg_longitude),
                        value = longitudeText,
                        onValueChange = { longitudeText = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        showDivider = false,
                    )
                }
                IosSectionFooter(
                    when {
                        kind == PartnerRegKind.DIVE_CENTER -> stringResource(R.string.partner_reg_coords_hint_dive)
                        shopType == PartnerRegShopType.OFFLINE -> stringResource(R.string.partner_reg_coords_hint_shop_offline)
                        else -> stringResource(R.string.partner_reg_coords_hint_shop_online)
                    },
                )

                IosGroupedSection {
                    IosFormToggleRow(
                        label = stringResource(R.string.personal_data_consent_checkbox),
                        checked = consentAccepted,
                        onCheckedChange = { consentAccepted = it },
                        showDivider = false,
                    )
                }
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = { uriHandler.openUri("$legalBase/privacy") }) {
                        Text(stringResource(R.string.legal_open_privacy), color = iosAccentLinkColor())
                    }
                    TextButton(onClick = { uriHandler.openUri("$legalBase/agreement") }) {
                        Text(stringResource(R.string.legal_open_agreement), color = iosAccentLinkColor())
                    }
                }
                Text(
                    text = stringResource(R.string.personal_data_consent_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )

                Spacer(Modifier.height(12.dp))
                if (state.loading) {
                    CircularProgressIndicator(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(vertical = 16.dp),
                    )
                } else {
                    IosProminentButton(
                        text = stringResource(R.string.partner_reg_submit),
                        onClick = {
                            vm.submit(
                                kind = fixedKind ?: kind,
                                shopType = shopType,
                                name = name,
                                description = description,
                                contactEmail = contactEmail,
                                contactPhone = contactPhone,
                                country = country,
                                city = city,
                                address = address,
                                website = website,
                                latitudeText = latitudeText,
                                longitudeText = longitudeText,
                                personalDataConsent = consentAccepted,
                            )
                        },
                        enabled = consentAccepted,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun DiveCenterRegistrationRoute(nav: NavHostController, graph: AppGraph) {
    PartnerRegistrationRoute(
        nav = nav,
        graph = graph,
        fixedKind = PartnerRegKind.DIVE_CENTER,
    )
}
