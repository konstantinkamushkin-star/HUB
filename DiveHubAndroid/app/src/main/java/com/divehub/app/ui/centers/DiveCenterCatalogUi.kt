package com.divehub.app.ui.centers

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.divehub.app.R
import com.divehub.app.data.remote.dto.DiveCenterItemDto
import com.divehub.app.data.remote.dto.DiveCenterLocationDto
import com.divehub.app.localization.AppLocale
import java.util.Locale
import com.divehub.app.util.absoluteMediaUrl

fun DiveCenterItemDto.isCatalogListing(): Boolean {
    val openSources = dataSource?.equals("open_sources", ignoreCase = true) == true
    if (openSources || listingOnly == true) return true
    // Explicit partner center — no claim CTA.
    if (isPartner == true) return false
    // listingOnly=false without partner flag, or flags omitted by older API → treat as catalog.
    return isPartner != true
}

/** Prefill for the lightweight catalog claim sheet (parity with iOS `CatalogClaimPrefill`). */
data class CatalogClaimPrefill(
    val kind: String,
    val claimShopId: String? = null,
    val claimDiveCenterId: String? = null,
    val name: String,
    val phone: String? = null,
    val email: String? = null,
    val website: String? = null,
    val address: String? = null,
    val city: String? = null,
    val country: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    companion object {
        fun from(center: DiveCenterItemDto): CatalogClaimPrefill {
            val phone = splitContactPhones(center.phone).firstOrNull()
            return CatalogClaimPrefill(
                kind = "dive_center",
                claimDiveCenterId = center.id,
                name = center.name,
                phone = phone,
                email = center.email?.takeIf { it.isNotBlank() },
                website = center.website?.takeIf { it.isNotBlank() },
                address = center.address?.takeIf { it.isNotBlank() },
                city = center.city?.takeIf { it.isNotBlank() },
                country = center.country?.takeIf { it.isNotBlank() },
                latitude = center.latitude.takeIf { it != 0.0 },
                longitude = center.longitude.takeIf { it != 0.0 },
            )
        }
    }
}

fun splitContactPhones(raw: String?): List<String> =
    (raw ?: "")
        .split(',', ';', '\n', '/', '|')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

fun cleanedCatalogAddress(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val seen = linkedSetOf<String>()
    return raw.split(',', '·', '|')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .filter { part ->
            val key = part.lowercase()
            if (key in seen) false else {
                seen += key
                true
            }
        }
        .joinToString(", ")
}

fun branchDisplayLine(city: String?, address: String?): String {
    val cityTrim = city?.trim().orEmpty()
    val addressTrim = cleanedCatalogAddress(address)
    if (addressTrim.isEmpty()) return cityTrim
    if (cityTrim.isEmpty()) return addressTrim
    if (addressTrim.contains(cityTrim, ignoreCase = true)) return addressTrim
    return "$cityTrim · $addressTrim"
}

fun samePhone(a: String?, b: String?): Boolean {
    val da = (a ?: "").filter { it.isDigit() }
    val db = (b ?: "").filter { it.isDigit() }
    if (da.length < 7 || db.length < 7) return false
    return da == db || da.endsWith(db) || db.endsWith(da)
}

fun primaryAddressLine(center: DiveCenterItemDto, branches: List<DiveCenterLocationDto>): String? {
    val main = cleanedCatalogAddress(center.address)
    if (main.isEmpty()) {
        // Street missing: still show a usable line (city / single branch) so «Локация» isn't empty.
        if (branches.size <= 1) {
            val fromBranch = branches.firstOrNull()?.let { branchDisplayLine(it.city, it.address) }
                ?.takeIf { it.isNotBlank() }
            if (fromBranch != null) return fromBranch
            return branchDisplayLine(center.city, center.address).takeIf { it.isNotBlank() }
        }
        return null
    }
    if (branches.size <= 1) return main
    val overlaps = branches.any { branch ->
        val branchAddress = cleanedCatalogAddress(branch.address)
        val branchLine = branchDisplayLine(branch.city, branch.address)
        (!branchAddress.isEmpty() && (
            main.contains(branchAddress, ignoreCase = true) ||
                branchAddress.contains(main, ignoreCase = true)
            )) ||
            (branchLine.isNotEmpty() && (
                main.contains(branchLine, ignoreCase = true) ||
                    branchLine.contains(main, ignoreCase = true)
                ))
    }
    return if (overlaps) null else main
}

private val countryAliases = mapOf(
    "russia" to "RU",
    "russian federation" to "RU",
    "россия" to "RU",
    "turkey" to "TR",
    "türkiye" to "TR",
    "turkiye" to "TR",
    "usa" to "US",
    "u.s.a." to "US",
    "united states of america" to "US",
    "uk" to "GB",
    "u.k." to "GB",
    "great britain" to "GB",
    "uae" to "AE",
    "u.a.e." to "AE",
    "south korea" to "KR",
    "korea" to "KR",
    "viet nam" to "VN",
)

fun localizeCountryName(raw: String?): String {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return ""
    val locale = Locale.forLanguageTag(AppLocale.languageTag.ifBlank { "en" })
    val key = value.lowercase(Locale.ROOT)
    val directCode = when {
        key.length == 2 && key.all { it.isLetter() } -> key.uppercase(Locale.ROOT)
        else -> countryAliases[key]
    }
    if (directCode != null) {
        val display = Locale("", directCode).getDisplayCountry(locale)
        if (display.isNotBlank() && !display.equals(directCode, ignoreCase = true)) return display
    }
    for (code in Locale.getISOCountries()) {
        val english = Locale("", code).getDisplayCountry(Locale.ENGLISH)
        if (english.equals(value, ignoreCase = true)) {
            return Locale("", code).getDisplayCountry(locale)
        }
    }
    return value
}

/** Raster gallery URLs (iOS `CatalogContactFormatting.galleryPhotos` — Coil cannot render SVG). */
fun galleryRasterPhotos(photos: List<String>?, thumbnailUrl: String? = null): List<String> {
    val raw = photos.orEmpty() + listOfNotNull(thumbnailUrl)
    return raw
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .filter { !CatalogLogoResolver.isLikelySvg(it) }
        .distinct()
}

/**
 * Full-bleed hero like the iOS Alpha screenshot: edge-to-edge, no side gutters,
 * no rounded “card”, logo stretched to fill the banner.
 */
@Composable
fun CatalogListingLogoCard(
    name: String,
    photos: List<String>,
    website: String?,
    imageApiRoot: String,
) {
    // Paint stored photo immediately; only scrape website when photos are empty.
    var logo by remember(photos, website, imageApiRoot) {
        mutableStateOf(CatalogLogoResolver.resolveSync(photos))
    }
    var didResolve by remember(photos, website, imageApiRoot) {
        mutableStateOf(CatalogLogoResolver.resolveSync(photos) != null)
    }
    var loadFailed by remember(photos, website, imageApiRoot) { mutableStateOf(false) }
    LaunchedEffect(photos, website, imageApiRoot) {
        loadFailed = false
        val resolved = CatalogLogoResolver.resolve(photos, website)
        if (resolved != null) {
            logo = resolved
        }
        didResolve = true
    }
    val model = logo?.let { absoluteMediaUrl(imageApiRoot, it).ifBlank { it } }
    val initials = remember(name) {
        name.split(Regex("""[\s\-]+"""))
            .filter { it.isNotBlank() }
            .take(2)
            .mapNotNull { it.firstOrNull()?.uppercaseChar()?.toString() }
            .joinToString("")
            .ifEmpty { name.trim().take(1).uppercase().ifEmpty { "?" } }
    }
    val plate = Color(0xFF1C1C1E)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .background(plate),
        contentAlignment = Alignment.Center,
    ) {
        val showPlaceholder = (didResolve && model == null) || loadFailed
        when {
            showPlaceholder -> Text(
                initials,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.85f),
            )
            model != null -> SubcomposeAsyncImage(
                model = model,
                contentDescription = name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                loading = {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.dp,
                        color = Color.White.copy(alpha = 0.5f),
                    )
                },
                error = {
                    Text(
                        initials,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                },
            )
            else -> CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 2.dp,
                color = Color.White.copy(alpha = 0.5f),
            )
        }
    }
}

@Composable
fun DiveCenterAddressRow(line: String) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            Icons.Default.LocationOn,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(line, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun DiveCenterContactLinkRow(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun CatalogListingClaimFooter(
    onContact: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val linkBlue = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider()
        Text(
            stringResource(R.string.catalog_open_sources_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            buildAnnotatedString {
                append(stringResource(R.string.catalog_partner_invite_lead))
                withStyle(
                    SpanStyle(
                        color = linkBlue,
                        textDecoration = TextDecoration.Underline,
                        fontWeight = FontWeight.SemiBold,
                    ),
                ) {
                    append(stringResource(R.string.catalog_partner_invite_action))
                }
                append(stringResource(R.string.catalog_partner_invite_period))
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(onClick = onContact),
        )
    }
}
@Composable
fun rememberOpenUri(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { raw: String ->
            val uri = when {
                raw.startsWith("tel:") || raw.startsWith("mailto:") || raw.startsWith("http") -> Uri.parse(raw)
                raw.contains("@") -> Uri.parse("mailto:$raw")
                else -> Uri.parse(if (raw.startsWith("http")) raw else "https://$raw")
            }
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

fun telUri(phone: String): String = "tel:" + phone.filter { it.isDigit() || it == '+' }
