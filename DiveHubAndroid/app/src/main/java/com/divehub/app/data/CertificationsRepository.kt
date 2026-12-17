package com.divehub.app.data

import android.content.Context
import android.net.Uri
import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.CertificationDto
import com.divehub.app.data.remote.dto.CreateCertificationRequest
import com.divehub.app.data.remote.dto.UpdateCertificationRequest
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import retrofit2.HttpException

class CertificationsRepository(private val graph: AppGraph) {

    private val feedRepo = FeedRepository(graph)

    suspend fun list(userId: String): List<CertificationDto> =
        graph.usersApi().listCertifications(userId)

    suspend fun delete(certificationId: String) {
        graph.usersApi().deleteCertification(certificationId).use { }
    }

    suspend fun update(
        certificationId: String,
        agency: String? = null,
        level: String? = null,
        instructorNumber: String? = null,
        certificateNumber: String? = null,
        issueDateIso: String? = null,
        cardImagePathOrUrl: String? = null,
        context: Context? = null,
    ): CertificationDto {
        var cardUrl = cardImagePathOrUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (cardUrl != null && context != null &&
            (cardUrl.startsWith("content:") || cardUrl.startsWith("file:"))
        ) {
            cardUrl = feedRepo.uploadMedia(context, Uri.parse(cardUrl), visibility = "private")
        }
        // Match create(): never update while silently dropping a local card the user attached.
        if (cardUrl != null && (cardUrl.startsWith("content:") || cardUrl.startsWith("file:"))) {
            error("Could not upload certification card image")
        }
        return graph.usersApi().updateCertification(
            certificationId,
            UpdateCertificationRequest(
                agency = agency?.trim()?.takeIf { it.isNotEmpty() },
                level = level?.trim()?.takeIf { it.isNotEmpty() },
                issueDate = issueDateIso?.trim()?.takeIf { it.isNotEmpty() },
                instructorNumber = instructorNumber?.trim(),
                certificateNumber = certificateNumber?.trim(),
                cardImageUrl = cardUrl,
            ),
        )
    }

    suspend fun create(
        userId: String,
        agency: String,
        level: String,
        instructorNumber: String?,
        certificateNumber: String? = null,
        issueDateIso: String?,
        cardImagePathOrUrl: String?,
        context: Context?,
    ): CertificationDto {
        val issue = issueDateIso?.trim()?.takeIf { it.isNotEmpty() }
            ?: DateTimeFormatter.ISO_INSTANT.format(Instant.now())
        var cardUrl = cardImagePathOrUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (cardUrl != null && context != null &&
            (cardUrl.startsWith("content:") || cardUrl.startsWith("file:"))
        ) {
            cardUrl = feedRepo.uploadMedia(context, Uri.parse(cardUrl), visibility = "private")
        }
        // Never create a cert while silently dropping a local card image the user attached.
        if (cardUrl != null && (cardUrl.startsWith("content:") || cardUrl.startsWith("file:"))) {
            error("Could not upload certification card image")
        }
        val wantedNumber = certificateNumber?.trim()?.takeIf { it.isNotEmpty() }
        val body = CreateCertificationRequest(
            agency = agency.trim(),
            level = level.trim(),
            issueDate = issue,
            instructorNumber = instructorNumber?.trim()?.takeIf { it.isNotEmpty() },
            certificateNumber = wantedNumber,
            cardImageUrl = cardUrl,
            verificationStatus = "PENDING",
        )
        return try {
            finalizeCreated(
                graph.usersApi().createCertification(userId, body),
                wantedNumber,
            )
        } catch (e: HttpException) {
            // Legacy prod whitelist may reject certificateNumber on create — retry then PATCH.
            if (!shouldRetryWithoutCertificateNumber(e) || wantedNumber == null) throw e
            val created = graph.usersApi().createCertification(
                userId,
                body.copy(certificateNumber = null),
            )
            finalizeCreated(created, wantedNumber)
        }
    }

    /**
     * iOS [CertificationSubmitAPI.finalizeCreatedCertification] parity:
     * if the user entered a number and create omitted it, PATCH must succeed or create fails.
     */
    private suspend fun finalizeCreated(
        created: CertificationDto,
        wantedNumber: String?,
    ): CertificationDto {
        val serverMissing = created.certificateNumber.isNullOrBlank()
        if (wantedNumber != null && serverMissing) {
            return graph.usersApi().updateCertification(
                created.id,
                UpdateCertificationRequest(certificateNumber = wantedNumber),
            )
        }
        return created
    }

    private fun shouldRetryWithoutCertificateNumber(e: HttpException): Boolean {
        if (e.code() != 400) return false
        val raw = e.response()?.errorBody()?.string().orEmpty().lowercase(Locale.ROOT)
        return raw.contains("certificatenumber") && raw.contains("should not exist")
    }
}
