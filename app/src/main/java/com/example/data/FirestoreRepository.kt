package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.model.BuildJob
import com.example.model.BuildRoute
import com.example.model.BuildStatus
import com.example.model.MigrationProject
import com.example.model.ProjectStatus
import com.example.model.UserProfile
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = FirebaseAuth.getInstance()
    val currentUser = auth.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

class FirestoreRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = FirebaseAuth.getInstance()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before saving to cloud history.")

    fun observeProjects(): Flow<List<MigrationProject>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/projects"
        emitAll(
            db.collection("users").document(uid).collection("projects")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MigrationProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) {
                        null
                    } else {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveOrUpdateUserProfile(
        displayName: String,
        organization: String,
        preferredBuildRoute: String,
        bio: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().take(60)
            require(cleanName.isNotEmpty()) { "Display name is required (1–60 characters)." }
            val cleanOrg = organization.trim().take(80)
            val cleanBio = bio.trim().take(200)
            val safeRoute = BuildRoute.fromWire(preferredBuildRoute).wireName

            val ref = db.collection("users").document(uid)
            docPath = ref.path
            val exists = ref.get().await().exists()
            if (!exists) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "organization" to cleanOrg,
                    "preferredBuildRoute" to safeRoute,
                    "bio" to cleanBio,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            } else {
                val updates = mapOf(
                    "displayName" to cleanName,
                    "organization" to cleanOrg,
                    "preferredBuildRoute" to safeRoute,
                    "bio" to cleanBio,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeBuildJobs(): Flow<List<BuildJob>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/buildJobs"
        emitAll(
            db.collection("users").document(uid).collection("buildJobs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BuildJob::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveProject(project: MigrationProject): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("projects").document()
            docPath = ref.path
            val payload = mapOf(
                "userId" to uid,
                "title" to project.title.trim().take(100).ifBlank { "Untitled Project" },
                "workflow" to project.workflow,
                "status" to project.status,
                "sourceFileName" to project.sourceFileName.trim().take(200).ifBlank { "unknown" },
                "sourceFileSizeBytes" to project.sourceFileSizeBytes.coerceIn(0L, 524_288_000L),
                "sha256Hash" to project.sha256Hash.take(128).ifBlank { null },
                "architecture" to project.architecture.take(64).ifBlank { null },
                "compatibilityLevel" to project.compatibilityLevel.take(64).ifBlank { null },
                "summary" to project.summary.take(2000).ifBlank { null },
                "highlights" to project.highlights.take(4000).ifBlank { null },
                "aiReport" to project.aiReport.take(20000).ifBlank { null },
                "demoSample" to project.demoSample,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectReport(
        projectId: String,
        status: String,
        aiReport: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "Project ID cannot be blank" }
            val ref = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "status" to status,
                    "aiReport" to aiReport.take(20000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createBuildJob(job: BuildJob): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/buildJobs"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("buildJobs").document()
            docPath = ref.path
            val safeProjectId = job.projectId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { "manual_job" }
            val payload = mapOf(
                "userId" to uid,
                "projectId" to safeProjectId,
                "projectTitle" to job.projectTitle.trim().take(100).ifBlank { "Android Export" },
                "route" to job.route,
                "status" to job.status,
                "packageName" to job.packageName.trim().take(120).ifBlank { "com.example.app" },
                "appName" to job.appName.trim().take(60).ifBlank { "Generated App" },
                "artifactNote" to job.artifactNote.take(400).ifBlank { null },
                "demoSample" to job.demoSample,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectStatus(projectId: String, status: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "Project ID cannot be blank" }
            val validStatus = ProjectStatus.entries.firstOrNull { it.wireName == status }?.wireName
                ?: throw IllegalArgumentException("Invalid project status: $status")
            val ref = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "status" to validStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBuildJobStatus(
        jobId: String,
        status: String,
        artifactNote: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/buildJobs/$jobId"
        return try {
            val uid = requireUserId()
            require(jobId.isNotBlank()) { "Build job ID cannot be blank" }
            val validStatus = BuildStatus.entries.firstOrNull { it.wireName == status }?.wireName
                ?: throw IllegalArgumentException("Invalid build status: $status")
            val ref = db.collection("users").document(uid).collection("buildJobs").document(jobId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "status" to validStatus,
                    "artifactNote" to artifactNote.trim().take(400),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBuildJob(jobId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/buildJobs/$jobId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("buildJobs").document(jobId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
