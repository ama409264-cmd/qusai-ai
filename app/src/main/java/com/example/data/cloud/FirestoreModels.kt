package com.example.data.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudChatSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val mode: String = "CHAT", // "CHAT" or "RESEARCH"
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionId: String = "",
    val role: String = "user", // "user" or "model"
    val text: String = "",
    val mode: String = "CHAT",
    val localImagePath: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudStudyNote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val toolType: String = "EXPLAIN", // TRANSLATE, CODE, SUMMARIZE, EXPLAIN, FLASHCARDS
    val title: String = "",
    val inputPrompt: String = "",
    val outputText: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudCreationMeta(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mediaType: String = "IMAGE", // "IMAGE" or "VIDEO"
    val title: String = "",
    val prompt: String = "",
    val style: String = "",
    val aspectRatio: String = "1:1",
    val localFilePath: String = "",
    val localThumbnailPath: String? = null,
    val durationMs: Long = 0L,
    val hasVoiceover: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)
