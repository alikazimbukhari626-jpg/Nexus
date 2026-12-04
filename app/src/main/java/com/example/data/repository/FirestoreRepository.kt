package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CommunityReport
import com.example.data.model.DistanceUnit
import com.example.data.model.MapProvider
import com.example.data.model.ReportStatus
import com.example.data.model.ReportType
import com.example.data.model.SavedPlace
import com.example.data.model.ShareSession
import com.example.data.model.SystemConfig
import com.example.data.model.ThemePreference
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val BOOTSTRAPPED_ADMIN_EMAIL = "alikazimbukhari626@gmail.com"

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    // --- User Profile & Preferences ---

    suspend fun ensureUserProfile(): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/${user.uid}"
        return try {
            val docRef = db.collection("users").document(user.uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val profile = UserProfile(
                    userId = user.uid,
                    displayName = user.displayName ?: "Explorer",
                    email = user.email ?: "",
                    photoUrl = user.photoUrl?.toString(),
                    preferredTheme = ThemePreference.DARK.name,
                    preferredMapProvider = MapProvider.DARK_VECTOR.name,
                    distanceUnit = DistanceUnit.KM.name,
                    aiMemoryEnabled = true,
                    role = "USER",
                )
                docRef.set(profile.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session changed; refusing cross-user profile read." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap -> snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updatePreferences(
        userId: String,
        theme: ThemePreference,
        mapProvider: MapProvider,
        distanceUnit: DistanceUnit,
        aiMemoryEnabled: Boolean,
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user preference update." }
            db.collection("users").document(uid).update(
                mapOf(
                    "preferredTheme" to theme.name,
                    "preferredMapProvider" to mapProvider.name,
                    "distanceUnit" to distanceUnit.name,
                    "aiMemoryEnabled" to aiMemoryEnabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Saved Places ---

    fun observeSavedPlaces(userId: String): Flow<List<SavedPlace>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session changed; refusing cross-user saved places read." }
        val path = "users/$uid/savedPlaces"
        emitAll(
            db.collection("users").document(uid).collection("savedPlaces")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SavedPlace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun savePlace(place: SavedPlace): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}/savedPlaces"
        return try {
            val activeUid = requireUserId()
            val docRef = db.collection("users").document(activeUid).collection("savedPlaces").document()
            val payload = place.copy(userId = activeUid).toCreateMap()
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSavedPlace(placeId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}/savedPlaces/$placeId"
        return try {
            val activeUid = requireUserId()
            require(placeId.isNotBlank()) { "Place ID must not be blank" }
            db.collection("users").document(activeUid).collection("savedPlaces").document(placeId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- User-Controlled Temporary Location Sharing ---

    fun observeMyShareSessions(userId: String): Flow<List<ShareSession>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session changed; refusing cross-user share query." }
        val path = "shareSessions"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ShareSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createShareSession(
        label: String,
        latitude: Double,
        longitude: Double,
        durationMinutes: Int,
    ): Result<String> {
        val path = "shareSessions"
        return try {
            val uid = requireUserId()
            val user = auth.currentUser
            val docRef = db.collection(path).document()
            val session = ShareSession(
                ownerId = uid,
                ownerName = user?.displayName ?: "Explorer",
                label = label.trim().ifBlank { "Live Location" },
                latitude = latitude,
                longitude = longitude,
                active = true,
                expiresAtEpochMs = System.currentTimeMillis() + durationMinutes.coerceIn(5, 1440) * 60_000L,
            )
            docRef.set(session.toCreateMap()).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun stopShareSession(sessionId: String): Result<Unit> {
        val path = "shareSessions/$sessionId"
        return try {
            requireUserId()
            require(sessionId.isNotBlank()) { "Session ID required" }
            db.collection("shareSessions").document(sessionId).update(
                mapOf(
                    "active" to false,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun getShareSessionById(sessionId: String): Result<ShareSession?> {
        val cleanId = sessionId.trim()
        val path = "shareSessions/$cleanId"
        return try {
            requireUserId()
            require(cleanId.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) { "Invalid Share ID format" }
            val snap = db.collection("shareSessions").document(cleanId).get().await()
            val session = snap.toObject(ShareSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            Result.success(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    // --- Community Reports & Reviews ---

    fun observeCommunityReports(userId: String): Flow<List<CommunityReport>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session changed" }
        val path = "communityReports"
        emitAll(
            db.collection(path)
                .whereIn("status", listOf(ReportStatus.OPEN.name, ReportStatus.VERIFIED.name))
                .snapshots()
                .map { snap ->
                    snap.toObjects(CommunityReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun submitCommunityReport(
        placeName: String,
        reportType: ReportType,
        rating: Int,
        comment: String,
        latitude: Double,
        longitude: Double,
    ): Result<Unit> {
        val path = "communityReports"
        return try {
            val uid = requireUserId()
            val user = auth.currentUser
            val docRef = db.collection(path).document()
            val report = CommunityReport(
                userId = uid,
                authorName = user?.displayName ?: "Explorer",
                placeName = placeName.trim().take(120).ifBlank { "Map Location" },
                reportType = reportType.name,
                rating = rating.coerceIn(0, 5),
                comment = comment.trim().take(500).ifBlank { "Community update" },
                latitude = latitude,
                longitude = longitude,
                status = ReportStatus.OPEN.name,
            )
            docRef.set(report.toCreateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun moderateReport(reportId: String, newStatus: ReportStatus): Result<Unit> {
        val path = "communityReports/$reportId"
        return try {
            requireUserId()
            require(reportId.isNotBlank())
            db.collection("communityReports").document(reportId).update(
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Admin & System Config ---

    suspend fun checkIsAdmin(userId: String): Boolean {
        val user = auth.currentUser ?: return false
        if (user.isEmailVerified && user.email == BOOTSTRAPPED_ADMIN_EMAIL) return true
        return try {
            val snap = db.collection("admins").document(userId).get().await()
            snap.exists()
        } catch (_: Exception) {
            false
        }
    }

    fun observeSystemConfig(): Flow<SystemConfig?> = flow {
        requireUserId()
        val path = "systemConfig/providers"
        emitAll(
            db.collection("systemConfig").document("providers")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(SystemConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(null)
                }
        )
    }

    suspend fun updateSystemConfig(
        defaultProvider: MapProvider,
        satelliteEnabled: Boolean,
        arNavigationEnabled: Boolean,
        aiAssistantEnabled: Boolean,
        maintenanceNotice: String,
    ): Result<Unit> {
        val path = "systemConfig/providers"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("systemConfig").document("providers")
            val payload = mapOf(
                "defaultProvider" to defaultProvider.name,
                "satelliteEnabled" to satelliteEnabled,
                "arNavigationEnabled" to arNavigationEnabled,
                "aiAssistantEnabled" to aiAssistantEnabled,
                "maintenanceNotice" to maintenanceNotice.trim().take(200),
                "updatedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteUserAccountData(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val savedSnap = db.collection("users").document(uid).collection("savedPlaces").get().await()
            for (doc in savedSnap.documents) {
                doc.reference.delete().await()
            }
            db.collection("users").document(uid).delete().await()
            auth.currentUser?.delete()?.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
