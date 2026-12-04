package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val preferredTheme: String = ThemePreference.DARK.name,
    val preferredMapProvider: String = MapProvider.DARK_VECTOR.name,
    val distanceUnit: String = DistanceUnit.KM.name,
    val aiMemoryEnabled: Boolean = true,
    val role: String = "USER",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = buildMap {
        put("userId", userId)
        put("displayName", displayName.take(80).ifBlank { "Explorer" })
        if (email.isNotBlank()) put("email", email.take(120))
        photoUrl?.takeIf { it.isNotBlank() }?.let { put("photoUrl", it.take(500)) }
        put("preferredTheme", preferredTheme)
        put("preferredMapProvider", preferredMapProvider)
        put("distanceUnit", distanceUnit)
        put("aiMemoryEnabled", aiMemoryEnabled)
        put("role", "USER")
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class SavedPlace(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = "General",
    val address: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val collectionName: String = "Favorites",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "name" to name.take(120).ifBlank { "Pinned Location" },
        "category" to category.take(50).ifBlank { "General" },
        "address" to address.take(250),
        "latitude" to latitude.coerceIn(-90.0, 90.0),
        "longitude" to longitude.coerceIn(-180.0, 180.0),
        "collectionName" to collectionName.take(60).ifBlank { "Favorites" },
        "notes" to notes.take(400),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class ShareSession(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val label: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val active: Boolean = true,
    val expiresAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "ownerId" to ownerId,
        "ownerName" to ownerName.take(80).ifBlank { "Explorer" },
        "label" to label.take(100).ifBlank { "Live Location" },
        "latitude" to latitude.coerceIn(-90.0, 90.0),
        "longitude" to longitude.coerceIn(-180.0, 180.0),
        "active" to active,
        "expiresAtEpochMs" to expiresAtEpochMs.coerceAtLeast(1L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

enum class ReportType(val label: String) {
    REVIEW("Place Review"),
    HAZARD("Road Hazard"),
    ROADWORK("Roadwork"),
    ACCESSIBILITY("Accessibility"),
    ;

    companion object {
        fun safeParse(raw: String?): ReportType =
            entries.firstOrNull { it.name == raw } ?: REVIEW
    }
}

enum class ReportStatus(val label: String) {
    OPEN("Open"),
    VERIFIED("Verified"),
    RESOLVED("Resolved"),
    ;

    companion object {
        fun safeParse(raw: String?): ReportStatus =
            entries.firstOrNull { it.name == raw } ?: OPEN
    }
}

@Keep
@IgnoreExtraProperties
data class CommunityReport(
    @DocumentId val id: String = "",
    val userId: String = "",
    val authorName: String = "",
    val placeName: String = "",
    val reportType: String = ReportType.REVIEW.name,
    val rating: Int = 5,
    val comment: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val status: String = ReportStatus.OPEN.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "authorName" to authorName.take(80).ifBlank { "Explorer" },
        "placeName" to placeName.take(120).ifBlank { "Map Location" },
        "reportType" to ReportType.safeParse(reportType).name,
        "rating" to rating.coerceIn(0, 5),
        "comment" to comment.take(500).ifBlank { "Community update" },
        "latitude" to latitude.coerceIn(-90.0, 90.0),
        "longitude" to longitude.coerceIn(-180.0, 180.0),
        "status" to ReportStatus.OPEN.name,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class SystemConfig(
    @DocumentId val id: String = "providers",
    val defaultProvider: String = MapProvider.DARK_VECTOR.name,
    val satelliteEnabled: Boolean = true,
    val arNavigationEnabled: Boolean = true,
    val aiAssistantEnabled: Boolean = true,
    val maintenanceNotice: String = "",
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)
