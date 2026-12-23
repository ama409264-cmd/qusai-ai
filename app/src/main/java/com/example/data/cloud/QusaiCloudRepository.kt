package com.example.data.cloud

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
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

class QusaiCloudRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("يرجى تسجيل الدخول بحساب Google للوصول إلى السحابة.")
        }
        return uid
    }

    suspend fun ensureUserProfile(displayName: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().ifBlank { "مستخدم Qusai AI" }.take(100)
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeSessions(uid: String): Flow<List<CloudChatSession>> = flow {
        require(uid.isNotBlank()) { "Blank UID" }
        val path = "users/$uid/sessions"
        emitAll(
            db.collection("users").document(uid).collection("sessions")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudChatSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(uid: String, sessionId: String): Flow<List<CloudChatMessage>> = flow {
        require(uid.isNotBlank() && sessionId.isNotBlank()) { "Blank ID" }
        val path = "users/$uid/sessions/$sessionId/messages"
        emitAll(
            db.collection("users").document(uid)
                .collection("sessions").document(sessionId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getMessagesOnce(sessionId: String): Result<List<CloudChatMessage>> {
        var path = "users/unknown/sessions/$sessionId/messages"
        return try {
            val uid = requireUserId()
            path = "users/$uid/sessions/$sessionId/messages"
            val snap = db.collection("users").document(uid)
                .collection("sessions").document(sessionId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get().await()
            val list = snap.toObjects(
                CloudChatMessage::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun createSession(title: String, mode: String): Result<String> {
        var path = "users/unknown/sessions"
        return try {
            val uid = requireUserId()
            val validMode = if (mode == "RESEARCH") "RESEARCH" else "CHAT"
            val safeTitle = title.trim().ifBlank { "محادثة جديدة" }.take(120)
            val docRef = db.collection("users").document(uid).collection("sessions").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "mode" to validMode,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addMessage(
        sessionId: String,
        role: String,
        text: String,
        mode: String,
        localImagePath: String? = null
    ): Result<Unit> {
        var path = "users/unknown/sessions/$sessionId/messages"
        return try {
            val uid = requireUserId()
            val validRole = if (role == "model") "model" else "user"
            val validMode = if (mode == "RESEARCH") "RESEARCH" else "CHAT"
            val safeText = text.trim().take(20000)
            require(safeText.isNotEmpty()) { "Message text cannot be empty" }
            val sessionRef = db.collection("users").document(uid)
                .collection("sessions").document(sessionId)
            val msgRef = sessionRef.collection("messages").document()
            path = msgRef.path
            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("sessionId", sessionId)
                put("role", validRole)
                put("text", safeText)
                put("mode", validMode)
                if (!localImagePath.isNullOrBlank()) {
                    put("localImagePath", localImagePath.take(500))
                }
                put("createdAt", FieldValue.serverTimestamp())
            }
            msgRef.set(payload).await()
            sessionRef.update(mapOf("updatedAt" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSession(sessionId: String): Result<Unit> {
        var path = "users/unknown/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("sessions").document(sessionId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeStudyNotes(uid: String): Flow<List<CloudStudyNote>> = flow {
        require(uid.isNotBlank()) { "Blank UID" }
        val path = "users/$uid/study_notes"
        emitAll(
            db.collection("users").document(uid).collection("study_notes")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudStudyNote::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveStudyNote(
        toolType: String,
        title: String,
        inputPrompt: String,
        outputText: String
    ): Result<String> {
        var path = "users/unknown/study_notes"
        return try {
            val uid = requireUserId()
            val allowedTools = setOf("TRANSLATE", "CODE", "SUMMARIZE", "EXPLAIN", "FLASHCARDS")
            val validTool = if (toolType in allowedTools) toolType else "EXPLAIN"
            val docRef = db.collection("users").document(uid).collection("study_notes").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "toolType" to validTool,
                "title" to title.trim().ifBlank { "ملاحظة دراسية" }.take(140),
                "inputPrompt" to inputPrompt.trim().ifBlank { "-" }.take(4000),
                "outputText" to outputText.trim().take(20000),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudyNote(noteId: String): Result<Unit> {
        var path = "users/unknown/study_notes/$noteId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("study_notes").document(noteId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeCreations(uid: String): Flow<List<CloudCreationMeta>> = flow {
        require(uid.isNotBlank()) { "Blank UID" }
        val path = "users/$uid/creations"
        emitAll(
            db.collection("users").document(uid).collection("creations")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudCreationMeta::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveCreationMeta(
        mediaType: String,
        title: String,
        prompt: String,
        style: String,
        aspectRatio: String,
        localFilePath: String,
        localThumbnailPath: String? = null,
        durationMs: Long = 0L,
        hasVoiceover: Boolean = false
    ): Result<String> {
        var path = "users/unknown/creations"
        return try {
            val uid = requireUserId()
            val allowedRatios = setOf("1:1", "9:16", "16:9", "3:4", "4:3")
            val validRatio = if (aspectRatio in allowedRatios) aspectRatio else "1:1"
            val validMedia = if (mediaType == "VIDEO") "VIDEO" else "IMAGE"
            val docRef = db.collection("users").document(uid).collection("creations").document()
            path = docRef.path
            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("mediaType", validMedia)
                put("title", title.trim().ifBlank { "إبداع Qusai AI" }.take(140))
                put("prompt", prompt.trim().ifBlank { "-" }.take(2000))
                put("style", style.trim().take(80))
                put("aspectRatio", validRatio)
                put("localFilePath", localFilePath.take(500))
                if (!localThumbnailPath.isNullOrBlank()) {
                    put("localThumbnailPath", localThumbnailPath.take(500))
                }
                put("durationMs", durationMs.coerceIn(0L, 600_000L))
                put("hasVoiceover", hasVoiceover)
                put("createdAt", FieldValue.serverTimestamp())
            }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCreationMeta(creationId: String): Result<Unit> {
        var path = "users/unknown/creations/$creationId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("creations").document(creationId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
