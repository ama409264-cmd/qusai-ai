package com.example.ui.screens.image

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
import com.example.ai.QusaiAspectRatio
import com.example.ai.QusaiImageQuality
import com.example.data.MediaStorageHelper
import com.example.data.cloud.QusaiCloudRepository
import com.google.firebase.ai.type.QuotaExceededException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "ImageStudioViewModel"

data class ImageStylePreset(
    val id: String,
    val labelAr: String,
    val promptSuffixEn: String
)

val imageStylePresets = listOf(
    ImageStylePreset("cinematic", "سينمائي", "cinematic dramatic lighting, ultra detailed, film still aesthetic, 8k"),
    ImageStylePreset("educational", "توضيحي دراسي", "clean educational infographic illustration, crisp diagram aesthetic, soft lighting, no text"),
    ImageStylePreset("realistic", "واقعي فائق", "hyper-realistic photography, natural lighting, sharp focus, DSLR lens"),
    ImageStylePreset("3d", "ثلاثي الأبعاد", "stylized luxury 3D render, soft volumetric lighting, octane render"),
    ImageStylePreset("anime", "أنمي", "high quality vibrant modern anime artwork, crisp shading, expressive lighting"),
    ImageStylePreset("logo", "شعار احترافي", "minimalist modern vector logo design, clean bold geometric mark, balanced negative space")
)

sealed interface ImageGenUiState {
    data object Idle : ImageGenUiState
    data object Loading : ImageGenUiState
    data class Success(val bitmap: Bitmap, val savedFile: File, val prompt: String) : ImageGenUiState
    data class Error(val message: String) : ImageGenUiState
}

class ImageStudioViewModel(
    private val appContext: Context,
    private val cloudRepo: QusaiCloudRepository
) : ViewModel() {

    private val aiService = QusaiAiService()

    private val _uiState = MutableStateFlow<ImageGenUiState>(ImageGenUiState.Idle)
    val uiState: StateFlow<ImageGenUiState> = _uiState.asStateFlow()

    private val _selectedStyle = MutableStateFlow(imageStylePresets.first())
    val selectedStyle: StateFlow<ImageStylePreset> = _selectedStyle.asStateFlow()

    private val _selectedRatio = MutableStateFlow(QusaiAspectRatio.SQUARE)
    val selectedRatio: StateFlow<QusaiAspectRatio> = _selectedRatio.asStateFlow()

    private val _selectedQuality = MutableStateFlow(QusaiImageQuality.FAST)
    val selectedQuality: StateFlow<QusaiImageQuality> = _selectedQuality.asStateFlow()

    private val _referenceBitmap = MutableStateFlow<Bitmap?>(null)
    val referenceBitmap: StateFlow<Bitmap?> = _referenceBitmap.asStateFlow()

    fun selectStyle(style: ImageStylePreset) {
        _selectedStyle.value = style
    }

    fun selectRatio(ratio: QusaiAspectRatio) {
        _selectedRatio.value = ratio
    }

    fun selectQuality(quality: QusaiImageQuality) {
        _selectedQuality.value = quality
    }

    fun attachReferenceImage(uri: Uri) {
        viewModelScope.launch {
            _referenceBitmap.value = MediaStorageHelper.decodeSampledBitmapFromUri(
                appContext,
                uri,
                maxDimension = 1280
            )
        }
    }

    fun clearReferenceImage() {
        _referenceBitmap.value = null
    }

    fun generateImage(rawPrompt: String) {
        val trimmed = rawPrompt.trim()
        if (trimmed.isEmpty()) {
            _uiState.value = ImageGenUiState.Error("يرجى كتابة وصف للصورة أولاً.")
            return
        }
        if (_uiState.value is ImageGenUiState.Loading) return

        val style = _selectedStyle.value
        val ratio = _selectedRatio.value
        val quality = _selectedQuality.value
        val refBitmap = _referenceBitmap.value

        val fullPrompt = if (refBitmap != null) {
            "$trimmed. Style: ${style.promptSuffixEn}"
        } else {
            "$trimmed, ${style.promptSuffixEn}"
        }

        viewModelScope.launch {
            _uiState.value = ImageGenUiState.Loading
            try {
                val bitmap = aiService.generateImage(
                    prompt = fullPrompt,
                    aspectRatio = ratio,
                    quality = quality,
                    referenceBitmap = refBitmap
                )
                val savedFile = MediaStorageHelper.saveBitmapInternal(appContext, bitmap, prefix = "qusai_img")
                cloudRepo.saveCreationMeta(
                    mediaType = "IMAGE",
                    title = trimmed.take(100),
                    prompt = trimmed,
                    style = style.labelAr,
                    aspectRatio = ratio.ratioLabel,
                    localFilePath = savedFile.absolutePath,
                    localThumbnailPath = savedFile.absolutePath,
                    durationMs = 0L,
                    hasVoiceover = false
                )
                _uiState.value = ImageGenUiState.Success(
                    bitmap = bitmap,
                    savedFile = savedFile,
                    prompt = trimmed
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Image generation timed out", e)
                _uiState.value = ImageGenUiState.Error("استغرق توليد الصورة أكثر من 60 ثانية. يرجى المحاولة مجدداً.")
            } catch (e: QuotaExceededException) {
                Log.e(TAG, "Image generation quota exceeded", e)
                _uiState.value = ImageGenUiState.Error("تم تجاوز الحد المسموح حالياً. قد يتطلب توليد الصور تفعيل خطة Blaze في مشروع Firebase.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image generation failed", e)
                _uiState.value = ImageGenUiState.Error(e.localizedMessage ?: "تعذّر توليد الصورة.")
            }
        }
    }

    companion object {
        fun provideFactory(
            context: Context,
            cloudRepo: QusaiCloudRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ImageStudioViewModel(context.applicationContext, cloudRepo)
            }
        }
    }
}
