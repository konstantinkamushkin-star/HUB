package com.divehub.app.ui.onboarding

import androidx.appcompat.app.AppCompatDelegate
import com.divehub.app.localization.AppLocale
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.ui.Routes
import com.divehub.app.ui.localization.ProvidePreviewLayoutDirection
import com.divehub.app.ui.localization.previewStringResource
import kotlinx.coroutines.launch

private data class OnboardingLanguageOption(val tag: String, val nativeName: String)

private val onboardingLanguages = listOf(
    OnboardingLanguageOption("en", "English"),
    OnboardingLanguageOption("ru", "Русский"),
    OnboardingLanguageOption("es", "Español"),
    OnboardingLanguageOption("de", "Deutsch"),
    OnboardingLanguageOption("fr", "Français"),
    OnboardingLanguageOption("zh", "中文"),
    OnboardingLanguageOption("ar", "العربية"),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingRoute(nav: NavHostController, graph: AppGraph) {
    var page by rememberSaveable { mutableStateOf(0) }
    val storedLang by graph.tokenStore.appLanguageTagFlow.collectAsStateWithLifecycle(initialValue = "ru")
    var selectedLanguage by rememberSaveable { mutableStateOf(storedLang.ifBlank { "ru" }) }
    val scope = rememberCoroutineScope()
    val marketingPages = listOf(
        Triple(Icons.Default.Map, R.string.onboarding_marketing_title_1, R.string.onboarding_marketing_body_1),
        Triple(Icons.Default.Groups, R.string.onboarding_marketing_title_2, R.string.onboarding_marketing_body_2),
        Triple(Icons.Default.Book, R.string.onboarding_marketing_title_3, R.string.onboarding_marketing_body_3),
        Triple(Icons.Default.Person, R.string.onboarding_marketing_title_4, R.string.onboarding_marketing_body_4),
    )
    val pagerState = rememberPagerState(initialPage = 0) { marketingPages.size }

    fun applyOnboardingLanguage(tag: String) {
        selectedLanguage = tag
    }

    fun persistOnboardingLanguage() {
        scope.launch {
            graph.tokenStore.setAppLanguageTag(selectedLanguage)
            AppLocale.apply(selectedLanguage)
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(selectedLanguage),
            )
        }
    }

    fun completeOnboarding() {
        scope.launch {
            graph.tokenStore.setAppLanguageTag(selectedLanguage)
            AppLocale.apply(selectedLanguage)
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(selectedLanguage),
            )
            graph.tokenStore.setHasCompletedOnboarding(true)
            nav.navigate(Routes.Login) {
                popUpTo(Routes.Onboarding) { inclusive = true }
            }
        }
    }

    val screenBackground = if (page == 0) {
        Modifier.background(MaterialTheme.colorScheme.background)
    } else {
        Modifier.background(
            Brush.verticalGradient(
                listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    MaterialTheme.colorScheme.background,
                ),
            ),
        )
    }

    ProvidePreviewLayoutDirection(selectedLanguage) {
        Box(modifier = Modifier.fillMaxSize().then(screenBackground)) {
            when (page) {
                0 -> LanguageSelectionStep(
                    previewLanguageTag = selectedLanguage,
                    selectedLanguage = selectedLanguage,
                    onSelect = { applyOnboardingLanguage(it) },
                    onContinue = {
                        persistOnboardingLanguage()
                        page = 1
                    },
                )
                else -> Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = { completeOnboarding() },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary,
                            ),
                        ) {
                            Text(
                                previewStringResource(selectedLanguage, R.string.onboarding_skip),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f),
                        ) { index ->
                            val item = marketingPages[index]
                            OnboardingMarketingPage(
                                previewLanguageTag = selectedLanguage,
                                icon = item.first,
                                titleRes = item.second,
                                bodyRes = item.third,
                            )
                        }
                        if (pagerState.currentPage < marketingPages.lastIndex) {
                            Text(
                                previewStringResource(selectedLanguage, R.string.onboarding_swipe_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                            )
                        } else {
                            Button(
                                onClick = { completeOnboarding() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 40.dp, vertical = 24.dp),
                            ) {
                                Text(previewStringResource(selectedLanguage, R.string.onboarding_get_started))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageSelectionStep(
    previewLanguageTag: String,
    selectedLanguage: String,
    onSelect: (String) -> Unit,
    onContinue: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            previewStringResource(previewLanguageTag, R.string.onboarding_language_title),
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            previewStringResource(previewLanguageTag, R.string.onboarding_language_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(30.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            onboardingLanguages.forEach { lang ->
                LanguageOptionRow(
                    label = lang.nativeName,
                    selected = selectedLanguage == lang.tag,
                    onClick = { onSelect(lang.tag) },
                )
            }
        }
        Spacer(Modifier.height(30.dp))
        Button(
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(
                previewStringResource(previewLanguageTag, R.string.onboarding_continue),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun LanguageOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) primary.copy(alpha = 0.1f) else Color.Transparent)
            .border(
                width = if (selected) 2.dp else 0.dp,
                color = if (selected) primary else Color.Transparent,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = primary,
            )
        }
    }
}

@Composable
private fun OnboardingMarketingPage(
    previewLanguageTag: String,
    icon: ImageVector,
    titleRes: Int,
    bodyRes: Int,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(14.dp))
        Text(
            previewStringResource(previewLanguageTag, titleRes),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            previewStringResource(previewLanguageTag, bodyRes),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
