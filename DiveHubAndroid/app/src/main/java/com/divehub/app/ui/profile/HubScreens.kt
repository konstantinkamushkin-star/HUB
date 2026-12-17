package com.divehub.app.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.divehub.app.ui.components.IosBorderedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import android.content.Intent
import android.net.Uri
import com.divehub.app.AppGraph
import com.divehub.app.BuildConfig
import com.divehub.app.R
import com.divehub.app.ui.components.IosEmptyState
import com.divehub.app.ui.components.IosFormToggleRow
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSearchField
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.components.IosSettingsRow
import com.divehub.app.ui.main.SessionViewModel
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpRoute(
    innerNav: NavController,
    onPartnerApplication: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    val query = searchQuery.trim().lowercase()
    val faqItems = listOf(
        stringResource(R.string.help_faq_q1) to stringResource(R.string.help_faq_a1),
        stringResource(R.string.help_faq_q2) to stringResource(R.string.help_faq_a2),
        stringResource(R.string.help_faq_q3) to stringResource(R.string.help_faq_a3),
        stringResource(R.string.help_faq_q4) to stringResource(R.string.help_faq_a4),
    )
    val filteredFaq = if (query.isEmpty()) {
        faqItems
    } else {
        faqItems.filter { (q, a) ->
            q.lowercase().contains(query) || a.lowercase().contains(query)
        }
    }
    val helpSections = listOf(
        stringResource(R.string.help_section_explore_title) to stringResource(R.string.help_section_explore_body),
        stringResource(R.string.help_section_logbook_title) to stringResource(R.string.help_section_logbook_body),
        stringResource(R.string.help_section_trips_title) to stringResource(R.string.help_section_trips_body),
        stringResource(R.string.help_section_account_title) to stringResource(R.string.help_section_account_body),
        stringResource(R.string.help_section_partners_title) to stringResource(R.string.help_section_partners_body),
    )
    val filteredSections = if (query.isEmpty()) {
        helpSections
    } else {
        helpSections.filter { (title, body) ->
            title.lowercase().contains(query) || body.lowercase().contains(query)
        }
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            IosPushRouteHeader(
                title = stringResource(R.string.screen_help),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
            )
            Column(
                Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.help_intro), style = MaterialTheme.typography.bodyLarge)
                IosSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = stringResource(R.string.help_search_topics_ios),
                )
                IosSectionHeader(stringResource(R.string.help_section_faq_title))
                if (filteredFaq.isEmpty() && query.isNotEmpty()) {
                    IosEmptyState(
                        title = stringResource(R.string.help_no_search_results),
                        body = stringResource(R.string.help_search_topics_ios),
                    )
                } else {
                    IosGroupedSection {
                        filteredFaq.forEachIndexed { index, (question, answer) ->
                            if (index > 0) IosGroupedDivider()
                            HelpFaqItem(question = question, answer = answer)
                        }
                    }
                }
                IosSectionHeader(stringResource(R.string.help_section_contact_title))
                IosGroupedSection {
                    IosSettingsRow(
                        title = stringResource(R.string.help_contact_email),
                        onClick = {
                            runCatching {
                                ctx.startActivity(
                                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${ctx.getString(R.string.help_support_email)}")),
                                )
                            }
                        },
                    )
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.support_open_chat_menu),
                        onClick = { innerNav.navigate(InnerRoutes.AppSupportNewTopic) },
                    )
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.support_form_feedback_title),
                        onClick = { innerNav.navigate(InnerRoutes.supportTicketForm("feedback")) },
                    )
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.support_form_bug_title),
                        onClick = { innerNav.navigate(InnerRoutes.supportTicketForm("bug")) },
                    )
                }
                Text(
                    stringResource(R.string.help_support_in_app_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IosSectionHeader(stringResource(R.string.help_section_resources_title))
                IosGroupedSection {
                    IosSettingsRow(
                        title = stringResource(R.string.help_link_website_faq),
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ctx.getString(R.string.help_url_faq))))
                            }
                        },
                    )
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.help_link_terms),
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ctx.getString(R.string.help_url_terms))))
                            }
                        },
                    )
                    IosGroupedDivider()
                    IosSettingsRow(
                        title = stringResource(R.string.help_link_privacy),
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ctx.getString(R.string.help_url_privacy))))
                            }
                        },
                    )
                }
                filteredSections.forEach { (title, body) ->
                    HelpSection(title = title, body = body)
                }
                IosBorderedButton(
                    onClick = onPartnerApplication,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.help_partner_application_button))
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun HelpFaqItem(question: String, answer: String) {
    var expanded by remember(question) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                question,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = IosDesign.Profile.secondaryLabel,
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Text(
                answer,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HelpSection(title: String, body: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsRoute(
    graph: AppGraph,
    sessionVm: SessionViewModel,
    innerNav: NavController,
) {
    val context = LocalContext.current
    val user by sessionVm.user.collectAsState()
    val preferDiverShell by sessionVm.preferDiverShell.collectAsState()

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            IosPushRouteHeader(
                title = stringResource(R.string.screen_settings),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
            )

            IosSectionHeader(stringResource(R.string.settings_account_section))
            IosGroupedSection {
                user?.let { u ->
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(u.displayName(), style = MaterialTheme.typography.titleMedium)
                        Text(u.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        u.role?.let {
                            Text(
                                stringResource(R.string.profile_role, it),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        u.certificationLevel?.let { code ->
                            Text(
                                stringResource(
                                    R.string.settings_cert_level,
                                    DiveProfileCatalogLabels.localizedCatalogLabel(context, code),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                } ?: Text(
                    stringResource(R.string.profile_loading),
                    modifier = Modifier.padding(16.dp),
                )
                if (user?.role?.trim()?.uppercase() == "INSTRUCTOR") {
                    IosGroupedDivider()
                    IosFormToggleRow(
                        label = stringResource(R.string.settings_use_diver_home_title),
                        checked = preferDiverShell,
                        onCheckedChange = { sessionVm.setPreferDiverShell(it) },
                        showDivider = false,
                    )
                    Text(
                        stringResource(R.string.settings_use_diver_home_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.profile_edit_title),
                    onClick = { innerNav.navigate(InnerRoutes.EditProfile) },
                )
            }

            IosSectionHeader(stringResource(R.string.settings_shortcuts_section))
            IosGroupedSection {
                IosSettingsRow(
                    title = stringResource(R.string.screen_notifications),
                    onClick = { innerNav.navigate(InnerRoutes.Notifications) },
                )
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.screen_achievements),
                    onClick = { innerNav.navigate(InnerRoutes.Achievements) },
                )
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.screen_help),
                    onClick = { innerNav.navigate(InnerRoutes.Help) },
                )
            }

            IosSectionHeader(stringResource(R.string.settings_app_section))
            IosGroupedSection {
                IosSettingsRow(
                    title = stringResource(R.string.profile_language_label),
                    onClick = { innerNav.navigate(InnerRoutes.LanguageSettings) },
                )
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.settings_appearance_section),
                    onClick = { innerNav.navigate(InnerRoutes.AppearanceSettings) },
                )
            }

            IosSectionHeader(stringResource(R.string.settings_preferences_section))
            IosGroupedSection {
                IosSettingsRow(
                    title = stringResource(R.string.search_screen_title),
                    onClick = { innerNav.navigate(InnerRoutes.Search) },
                )
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.screen_subscription),
                    onClick = { innerNav.navigate(InnerRoutes.Subscription) },
                )
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.screen_certifications),
                    onClick = { innerNav.navigate(InnerRoutes.Certifications) },
                )
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.screen_privacy_settings),
                    onClick = { innerNav.navigate(InnerRoutes.PrivacySettings) },
                )
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.screen_notification_settings),
                    onClick = { innerNav.navigate(InnerRoutes.NotificationSettings) },
                )
                IosGroupedDivider()
                IosSettingsRow(
                    title = stringResource(R.string.screen_measurement_units),
                    onClick = { innerNav.navigate(InnerRoutes.MeasurementUnits) },
                )
            }

            IosSectionHeader(stringResource(R.string.settings_about_section))
            IosGroupedSection {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        stringResource(R.string.settings_version_format, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_about_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
