package com.divehub.app.ui.centers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.divehub.app.R
import com.divehub.app.data.remote.dto.CourseListItemDto
import com.divehub.app.data.remote.dto.DiveCenterInstructorDto
import com.divehub.app.data.remote.dto.TripListItemDto
import com.divehub.app.data.remote.dto.availableSpots
import com.divehub.app.data.remote.dto.listTitle
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.components.DetailSectionTitle
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.CountryDisplayNames
import com.divehub.app.util.absoluteMediaUrl
import com.divehub.app.util.formatIsoDate

/** iOS `TabView` photo gallery on partner dive-center profiles (height 250). */
@Composable
fun DiveCenterPartnerPhotoGallery(
    photos: List<String>,
    imageApiRoot: String,
    contentDescription: String,
    onOpenFullscreen: (Int) -> Unit,
) {
    val models = photos
        .map { absoluteMediaUrl(imageApiRoot, it).ifBlank { it } }
        .filter { it.isNotEmpty() }
    if (models.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { models.size })
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .background(Color(0xFF2C2C2E)),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val context = LocalContext.current
            val request = remember(models[page]) {
                ImageRequest.Builder(context)
                    .data(models[page])
                    .crossfade(true)
                    .allowHardware(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                placeholder = ColorPainter(Color(0xFF3A3A3C)),
                error = ColorPainter(Color(0xFF3A3A3C)),
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onOpenFullscreen(page) },
            )
        }
        if (models.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                repeat(models.size) { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (i == pagerState.currentPage) 7.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (i == pagerState.currentPage) {
                                    Color.White
                                } else {
                                    Color.White.copy(alpha = 0.4f)
                                },
                            ),
                    )
                }
            }
        }
        IconButton(
            onClick = { onOpenFullscreen(pagerState.currentPage) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .size(36.dp)
                .background(Color.Black.copy(alpha = 0.45f), CircleShape),
        ) {
            Icon(
                Icons.Default.OpenInFull,
                contentDescription = stringResource(R.string.dive_center_public_cd_expand_photos),
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
fun DiveCenterHorizontalCarousel(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        content()
    }
}

@Composable
fun DiveCenterCourseCarouselCard(
    course: CourseListItemDto,
    imageApiRoot: String,
    onClick: () -> Unit,
) {
    val firstPhoto = remember(course.photos, imageApiRoot) {
        galleryRasterPhotos(course.photos).firstOrNull()?.let {
            absoluteMediaUrl(imageApiRoot, it).ifBlank { it }
        }
    }
    Card(
        modifier = Modifier
            .width(280.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = iosGroupedCardColor()),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .background(Color.Gray.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                if (firstPhoto != null) {
                    val context = LocalContext.current
                    val request = remember(firstPhoto) {
                        ImageRequest.Builder(context)
                            .data(firstPhoto)
                            .crossfade(true)
                            .allowHardware(false)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = course.name,
                        contentScale = ContentScale.Crop,
                        placeholder = ColorPainter(Color.Gray.copy(alpha = 0.22f)),
                        error = ColorPainter(Color.Gray.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = Color.Gray,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text(
                    course.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val desc = course.description?.trim().orEmpty()
                if (desc.isNotEmpty()) {
                    Text(
                        desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = iosSecondaryMutedTextColor(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val days = course.duration
                if (days != null && days > 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.common_days_count, days),
                        style = MaterialTheme.typography.labelSmall,
                        color = iosSecondaryMutedTextColor(),
                    )
                }
            }
        }
    }
}

/** Course detail sheet — shows course photos when available, else book placeholder. */
@Composable
fun DiveCenterCourseDetailContent(
    course: CourseListItemDto,
    imageApiRoot: String,
    onBook: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val modules = course.modules.orEmpty().sortedBy { it.order ?: Int.MAX_VALUE }
    val training = course.trainingSystems.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
    val prereqs = course.prerequisites.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
    val levelLabel = courseLevelDisplayName(course.level)
    val days = course.duration?.takeIf { it > 0 }
    val photoUrls = remember(course.photos) {
        galleryRasterPhotos(course.photos)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        if (photoUrls.isNotEmpty()) {
            DiveCenterPartnerPhotoGallery(
                photos = photoUrls,
                imageApiRoot = imageApiRoot,
                contentDescription = course.name,
                onOpenFullscreen = {},
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(Color.Gray.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(50.dp),
                )
            }
        }
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                course.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = iosLabelPrimaryColor(),
            )
            val desc = course.description?.trim().orEmpty()
            if (desc.isNotEmpty()) {
                Text(
                    desc,
                    style = MaterialTheme.typography.bodyLarge,
                    color = iosLabelPrimaryColor(),
                )
            }
            IosProminentButton(
                text = stringResource(R.string.explore_book),
                onClick = onBook,
            )
            HorizontalDivider()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (days != null) {
                    CourseDetailInfoRow(
                        icon = Icons.Default.Schedule,
                        text = stringResource(R.string.common_days_count, days),
                    )
                }
                if (levelLabel.isNotEmpty()) {
                    CourseDetailInfoRow(
                        icon = Icons.Default.School,
                        text = levelLabel,
                    )
                }
                if (training.isNotEmpty()) {
                    CourseDetailInfoRow(
                        icon = Icons.Default.Verified,
                        text = training.joinToString(", "),
                    )
                }
                if (prereqs.isNotEmpty()) {
                    CourseDetailInfoRow(
                        icon = Icons.AutoMirrored.Filled.List,
                        text = stringResource(
                            R.string.dive_center_public_course_prerequisites_line,
                            prereqs.joinToString(", "),
                        ),
                    )
                }
            }
            if (modules.isNotEmpty()) {
                HorizontalDivider()
                DetailSectionTitle(stringResource(R.string.dive_center_public_course_program))
                modules.forEach { module ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(iosGroupedCardColor())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            module.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = iosLabelPrimaryColor(),
                        )
                        val moduleDesc = module.description?.trim().orEmpty()
                        if (moduleDesc.isNotEmpty()) {
                            Text(
                                moduleDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = iosSecondaryMutedTextColor(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun courseLevelDisplayName(level: String?): String {
    val key = level?.trim()?.lowercase().orEmpty()
    if (key.isEmpty()) return ""
    return when (key) {
        "basic" -> stringResource(R.string.partner_courses_level_basic)
        "advanced" -> stringResource(R.string.partner_courses_level_advanced)
        "professional" -> stringResource(R.string.partner_courses_level_professional)
        "technical" -> stringResource(R.string.partner_courses_level_technical)
        "specialization" -> stringResource(R.string.partner_courses_level_specialization)
        else -> level?.trim().orEmpty()
    }
}

@Composable
private fun CourseDetailInfoRow(
    icon: ImageVector,
    text: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = iosAccentLinkColor(),
            modifier = Modifier.size(20.dp),
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = iosLabelPrimaryColor(),
        )
    }
}

@Composable
fun DiveCenterInstructorCarouselCard(
    instructor: DiveCenterInstructorDto,
    imageApiRoot: String,
    onClick: () -> Unit,
    onBook: () -> Unit,
) {
    val avatar = instructor.photoURL ?: instructor.avatarURL
    Column(
        modifier = Modifier
            .width(216.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(iosGroupedCardColor())
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(192.dp)
                .align(Alignment.CenterHorizontally)
                .clip(CircleShape)
                .background(Color.Gray.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            if (!avatar.isNullOrBlank()) {
                AsyncImage(
                    model = absoluteMediaUrl(imageApiRoot, avatar).ifBlank { avatar },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    (instructor.name?.firstOrNull() ?: '?').toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = iosSecondaryMutedTextColor(),
                )
            }
        }
        Text(
            instructor.name?.trim().orEmpty().ifBlank { "—" },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        instructor.bio?.trim()?.takeIf { it.isNotEmpty() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Button(
            onClick = onBook,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = iosAccentLinkColor()),
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(
                stringResource(R.string.dive_center_public_book_instructor),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun DiveCenterTripCarouselCard(
    trip: TripListItemDto,
    imageApiRoot: String,
    onClick: () -> Unit,
) {
    val photo = galleryRasterPhotos(trip.photos).firstOrNull()
    val countryLocale = AppLocale.locale()
    val countryLabel = trip.country?.trim()?.takeIf { it.isNotEmpty() }?.let {
        CountryDisplayNames.localized(it, countryLocale)
    }
    Card(
        modifier = Modifier
            .width(280.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = iosGroupedCardColor()),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .background(Color.Gray.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                if (photo != null) {
                    AsyncImage(
                        model = absoluteMediaUrl(imageApiRoot, photo).ifBlank { photo },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        Icons.Default.AirplanemodeActive,
                        contentDescription = null,
                        tint = Color.Gray,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            Column(
                Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    trip.listTitle(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                countryLabel?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = iosSecondaryMutedTextColor())
                }
                trip.region?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = iosSecondaryMutedTextColor())
                }
                val dateLine = when {
                    !trip.startDate.isNullOrBlank() && !trip.endDate.isNullOrBlank() &&
                        trip.startDate != trip.endDate ->
                        "${formatIsoDate(trip.startDate)} – ${formatIsoDate(trip.endDate)}"
                    !trip.startDate.isNullOrBlank() -> formatIsoDate(trip.startDate)
                    else -> null
                }
                dateLine?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = iosSecondaryMutedTextColor())
                }
                Text(
                    stringResource(R.string.trip_available_spots, trip.availableSpots()),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                )
            }
        }
    }
}

@Composable
fun <T> DiveCenterCarouselRow(
    items: List<T>,
    key: (T) -> String,
    itemContent: @Composable (T) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(items, key = key) { itemContent(it) }
    }
}
