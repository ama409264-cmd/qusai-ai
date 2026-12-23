package com.example.ui.screens.tools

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
import com.example.ai.StudyToolType
import com.example.data.MediaStorageHelper
import com.example.data.cloud.CloudStudyNote
import com.example.data.cloud.QusaiCloudRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "StudyToolsViewModel"

sealed interface StudyToolUiState {
    data object Idle : StudyToolUiState
    data object Loading : StudyToolUiState
    data class Streaming(val text: String) : StudyToolUiState
    data class Success(val text: String, val savedToCloud: Boolean = false) : StudyToolUiState
    data class Error(val message: String) : StudyToolUiState
}

class StudyToolsViewModel(
    private val appContext: Context,
    private val userId: String,
    private val cloudRepo: QusaiCloudRepository
) : ViewModel() {

    private val aiService = QusaiAiService()

    private val _selectedTool = MutableStateFlow(StudyToolType.EXPLAIN)
    val selectedTool: StateFlow<StudyToolType> = _selectedTool.asStateFlow()

    private val _uiState = MutableStateFlow<StudyToolUiState>(StudyToolUiState.Idle)
    val uiState: StateFlow<StudyToolUiState> = _uiState.asStateFlow()

    private val _attachedBitmap = MutableStateFlow<Bitmap?>(null)
    val attachedBitmap: StateFlow<Bitmap?> = _attachedBitmap.asStateFlow()

    val savedNotes: StateFlow<List<CloudStudyNote>> = cloudRepo.observeStudyNotes(userId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var lastInputText: String = ""

    fun selectTool(tool: StudyToolType) {
        _selectedTool.value = tool
        _uiState.value = StudyToolUiState.Idle
    }

    fun attachImage(uri: Uri) {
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

    fun runTool(rawInput: String) {
        val text = rawInput.trim()
        val image = _attachedBitmap.value
        if (text.isEmpty() && image == null) {
            _uiState.value = StudyToolUiState.Error("أدخل النص أو أرفق صورة الدرس أولاً.")
            return
        }
        val tool = _selectedTool.value
        val promptToRun = text.ifBlank { "حلّل الصورة المرفقة ونفّذ المطلوب." }
        lastInputText = promptToRun

        viewModelScope.launch {
            _uiState.value = StudyToolUiState.Loading
            try {
                val result = aiService.streamStudyTool(
                    tool = tool,
                    inputText = promptToRun,
                    attachedImage = image,
                    onChunk = { accumulated ->
                        _uiState.value = StudyToolUiState.Streaming(accumulated)
                    }
                )
                if (result.isNotBlank()) {
                    _uiState.value = StudyToolUiState.Success(result, savedToCloud = false)
                } else {
                    _uiState.value = StudyToolUiState.Error("لم يرجع المساعد أي نتيجة.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Study tool timed out", e)
                _uiState.value = StudyToolUiState.Error("انتهت مهلة الاتصال. حاول مرة أخرى.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Study tool failed", e)
                _uiState.value = StudyToolUiState.Error(e.localizedMessage ?: "حدث خطأ أثناء المعالجة.")
            }
        }
    }

    fun saveCurrentResultToCloud() {
        val current = _uiState.value as? StudyToolUiState.Success ?: return
        if (current.savedToCloud) return
        val tool = _selectedTool.value
        viewModelScope.launch {
            val title = "${tool.labelAr}: ${lastInputText.take(40)}"
            val res = cloudRepo.saveStudyNote(
                toolType = tool.id,
                title = title,
                inputPrompt = lastInputText,
                outputText = current.text
            )
            if (res.isSuccess) {
                _uiState.value = current.copy(savedToCloud = true)
            }
        }
    }

    fun deleteNote(noteId: String) {
        viewModelScope.launch {
            cloudRepo.deleteStudyNote(noteId)
        }
    }

    companion object {
        fun provideFactory(
            context: Context,
            userId: String,
            cloudRepo: QusaiCloudRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                StudyToolsViewModel(context.applicationContext, userId, cloudRepo)
            }
        }
    }
}
