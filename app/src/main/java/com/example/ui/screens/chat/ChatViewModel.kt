package com.example.ui.screens.chat

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.QusaiAiService
import com.example.data.MediaStorageHelper
import com.example.data.cloud.CloudChatMessage
import com.example.data.cloud.CloudChatSession
import com.example.data.cloud.QusaiCloudRepository
import com.google.firebase.ai.type.content
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "ChatViewModel"

sealed interface ChatStreamState {
    data object Idle : ChatStreamState
    data object WaitingFirstToken : ChatStreamState
    data class Streaming(val partialText: String) : ChatStreamState
    data class Error(val message: String, val lastPrompt: String) : ChatStreamState
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val appContext: Context,
    private val userId: String,
    private val cloudRepo: QusaiCloudRepository
) : ViewModel() {

    private val aiService = QusaiAiService()

    private val _currentSessionId = MutableStateFlow<String?>(null)
    val currentSessionId: StateFlow<String?> = _currentSessionId.asStateFlow()

    private val _chatMode = MutableStateFlow("RESEARCH") // Default to user's top priority: Study Research
    val chatMode: StateFlow<String> = _chatMode.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    val sessions: StateFlow<List<CloudChatSession>> = cloudRepo.observeSessions(userId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            _syncError.value = (fsErr ?: error).message
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val messages: StateFlow<List<CloudChatMessage>> = _currentSessionId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(emptyList())
            else cloudRepo.observeMessages(userId, id)
        }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            _syncError.value = (fsErr ?: error).message
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _streamState = MutableStateFlow<ChatStreamState>(ChatStreamState.Idle)
    val streamState: StateFlow<ChatStreamState> = _streamState.asStateFlow()

    private val _attachedBitmap = MutableStateFlow<Bitmap?>(null)
    val attachedBitmap: StateFlow<Bitmap?> = _attachedBitmap.asStateFlow()

    fun setMode(mode: String) {
        _chatMode.value = if (mode == "RESEARCH") "RESEARCH" else "CHAT"
    }

    fun attachImageFromUri(uri: Uri) {
        viewModelScope.launch {
            _attachedBitmap.value = MediaStorageHelper.decodeSampledBitmapFromUri(
                appContext,
                uri,
                maxDimension = 1280
            )
        }
    }

    fun clearAttachment() {
        _attachedBitmap.value = null
    }

    fun startNewSession() {
        _currentSessionId.value = null
        _streamState.value = ChatStreamState.Idle
        _attachedBitmap.value = null
    }

    fun selectSession(session: CloudChatSession) {
        _currentSessionId.value = session.id
        _chatMode.value = session.mode
        _streamState.value = ChatStreamState.Idle
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            cloudRepo.deleteSession(sessionId)
            if (_currentSessionId.value == sessionId) {
                _currentSessionId.value = null
            }
        }
    }

    fun sendMessage(rawPrompt: String, overrideMode: String? = null) {
        val text = rawPrompt.trim()
        val imageToSend = _attachedBitmap.value
        if (text.isEmpty() && imageToSend == null) return
        if (_streamState.value is ChatStreamState.WaitingFirstToken ||
            _streamState.value is ChatStreamState.Streaming
        ) return

        val activeMode = overrideMode ?: _chatMode.value
        _chatMode.value = activeMode
        _attachedBitmap.value = null

        viewModelScope.launch {
            _streamState.value = ChatStreamState.WaitingFirstToken
            try {
                val displayTitle = text.ifBlank { "تحليل صورة دراسية" }.take(60)
                val sessionId = _currentSessionId.value ?: run {
                    val created = cloudRepo.createSession(displayTitle, activeMode).getOrThrow()
                    _currentSessionId.value = created
                    created
                }

                val priorMessages = cloudRepo.getMessagesOnce(sessionId).getOrDefault(emptyList())
                val historyContents = priorMessages.takeLast(12).map { msg ->
                    content(msg.role) { text(msg.text) }
                }

                val savedImagePath = imageToSend?.let { bmp ->
                    MediaStorageHelper.saveBitmapInternal(appContext, bmp, prefix = "chat").absolutePath
                }

                val finalPromptText = text.ifBlank { "حلّل هذه الصورة بالتفصيل واشرحها للدراسة." }
                cloudRepo.addMessage(
                    sessionId = sessionId,
                    role = "user",
                    text = finalPromptText,
                    mode = activeMode,
                    localImagePath = savedImagePath
                ).getOrThrow()

                val fullReply = aiService.streamChatReply(
                    history = historyContents,
                    userText = finalPromptText,
                    mode = activeMode,
                    attachedImage = imageToSend,
                    onChunk = { accumulated ->
                        _streamState.value = ChatStreamState.Streaming(accumulated)
                    }
                )

                if (fullReply.isNotBlank()) {
                    cloudRepo.addMessage(
                        sessionId = sessionId,
                        role = "model",
                        text = fullReply,
                        mode = activeMode
                    )
                    _streamState.value = ChatStreamState.Idle
                } else {
                    _streamState.value = ChatStreamState.Error(
                        message = "لم يرجع المساعد أي نص. يرجى المحاولة مجدداً.",
                        lastPrompt = finalPromptText
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                _streamState.value = ChatStreamState.Error(
                    message = "انتهت مهلة الاتصال. يرجى المحاولة مرة أخرى.",
                    lastPrompt = text
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat failed", e)
                _streamState.value = ChatStreamState.Error(
                    message = e.localizedMessage ?: "تعذّر الحصول على الرد.",
                    lastPrompt = text
                )
            }
        }
    }

    companion object {
        fun provideFactory(
            context: Context,
            userId: String,
            cloudRepo: QusaiCloudRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ChatViewModel(context.applicationContext, userId, cloudRepo)
            }
        }
    }
}
