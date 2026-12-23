package com.example.ui.screens.video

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
import com.example.video.VideoComposer
import com.example.video.VideoSceneInput
import com.example.voice.ArabicNarrationSynthesizer
import com.google.firebase.ai.type.QuotaExceededException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "VideoStudioViewModel"

data class VideoSceneItem(
    val index: Int,
    val captionAr: String,
    val visualPromptEn: String,
    val cameraMotion: String,
    val bitmap: Bitmap? = null,
    val isGeneratingFrame: Boolean = false
)

sealed interface VideoStudioStage {
    data object Idle : VideoStudioStage
    data object GeneratingScript : VideoStudioStage
    data class EditingScenes(
        val titleAr: String,
        val moodAr: String,
        val scenes: List<VideoSceneItem>,
        val generatingBatchIndex: Int? = null
    ) : VideoStudioStage
    data class RenderingMp4(
        val titleAr: String,
        val progress: Int,
        val statusLabel: String
    ) : VideoStudioStage
    data class VideoReady(
        val titleAr: String,
        val videoFile: File,
        val durationMs: Long,
        val hasVoiceover: Boolean
    ) : VideoStudioStage
    data class Error(
        val message: String,
        val recoverableScenes: List<VideoSceneItem>? = null,
        val titleAr: String = ""
    ) : VideoStudioStage
}

val videoVisualStyles = listOf(
    "سينمائي فاخر" to "cinematic 35mm film, dramatic atmospheric lighting, epic composition",
    "شرح تعليمي" to "clean vibrant educational visual storytelling, sharp focus, inspiring lighting",
    "وثائقي واقعي" to "ultra-realistic documentary cinematography, natural golden light, crisp depth",
    "خيال مستقبلي" to "futuristic sci-fi concept cinematography, electric cyan and amber reflections"
)

class VideoStudioViewModel(
    private val appContext: Context,
    private val cloudRepo: QusaiCloudRepository
) : ViewModel() {

    private val aiService = QusaiAiService()

    private val _stage = MutableStateFlow<VideoStudioStage>(VideoStudioStage.Idle)
    val stage: StateFlow<VideoStudioStage> = _stage.asStateFlow()

    private val _sceneCount = MutableStateFlow(3)
    val sceneCount: StateFlow<Int> = _sceneCount.asStateFlow()

    private val _isPortrait = MutableStateFlow(true)
    val isPortrait: StateFlow<Boolean> = _isPortrait.asStateFlow()

    private val _selectedStyleIndex = MutableStateFlow(0)
    val selectedStyleIndex: StateFlow<Int> = _selectedStyleIndex.asStateFlow()

    private val _voiceoverEnabled = MutableStateFlow(true)
    val voiceoverEnabled: StateFlow<Boolean> = _voiceoverEnabled.asStateFlow()

    private var currentIdeaPrompt: String = ""
    private var lastTitle: String = ""
    private var lastMood: String = ""

    fun setSceneCount(count: Int) {
        _sceneCount.value = count.coerceIn(3, 5)
    }

    fun setPortrait(portrait: Boolean) {
        _isPortrait.value = portrait
    }

    fun setVoiceoverEnabled(enabled: Boolean) {
        _voiceoverEnabled.value = enabled
    }

    fun selectStyle(index: Int) {
        _selectedStyleIndex.value = index.coerceIn(videoVisualStyles.indices)
    }

    fun resetProject() {
        _stage.value = VideoStudioStage.Idle
    }

    fun generateStoryboard(rawIdea: String) {
        val idea = rawIdea.trim()
        if (idea.isEmpty()) {
            _stage.value = VideoStudioStage.Error("يرجى كتابة فكرة الفيديو أولاً.")
            return
        }
        currentIdeaPrompt = idea
        val (styleLabelAr, styleEn) = videoVisualStyles[_selectedStyleIndex.value]
        val ratioLabel = if (_isPortrait.value) "9:16 vertical portrait" else "16:9 widescreen landscape"

        viewModelScope.launch {
            _stage.value = VideoStudioStage.GeneratingScript
            try {
                val draft = aiService.generateVideoStoryboard(
                    idea = idea,
                    sceneCount = _sceneCount.value,
                    visualStyle = "$styleLabelAr ($styleEn)",
                    aspectRatioLabel = ratioLabel
                )
                lastTitle = draft.titleAr
                lastMood = draft.moodAr
                val items = draft.scenes.map { scene ->
                    VideoSceneItem(
                        index = scene.index,
                        captionAr = scene.captionAr,
                        visualPromptEn = scene.visualPromptEn,
                        cameraMotion = scene.cameraMotion
                    )
                }
                _stage.value = VideoStudioStage.EditingScenes(
                    titleAr = draft.titleAr,
                    moodAr = draft.moodAr,
                    scenes = items
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Storyboard timed out", e)
                _stage.value = VideoStudioStage.Error("انتهت مهلة إعداد السيناريو. يرجى المحاولة مجدداً.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Storyboard failed", e)
                _stage.value = VideoStudioStage.Error(e.localizedMessage ?: "تعذّر إعداد السيناريو.")
            }
        }
    }

    fun updateSceneCaption(sceneIndex: Int, newCaption: String) {
        _stage.update { current ->
            if (current is VideoStudioStage.EditingScenes) {
                current.copy(
                    scenes = current.scenes.map { scene ->
                        if (scene.index == sceneIndex) scene.copy(captionAr = newCaption) else scene
                    }
                )
            } else current
        }
    }

    fun assignPhotoToScene(sceneIndex: Int, uri: Uri) {
        viewModelScope.launch {
            val bitmap = MediaStorageHelper.decodeSampledBitmapFromUri(
                appContext,
                uri,
                maxDimension = 1280
            ) ?: return@launch
            _stage.update { current ->
                if (current is VideoStudioStage.EditingScenes) {
                    current.copy(
                        scenes = current.scenes.map { scene ->
                            if (scene.index == sceneIndex) scene.copy(bitmap = bitmap, isGeneratingFrame = false) else scene
                        }
                    )
                } else current
            }
        }
    }

    fun generateSingleFrame(sceneIndex: Int) {
        val current = _stage.value as? VideoStudioStage.EditingScenes ?: return
        val scene = current.scenes.firstOrNull { it.index == sceneIndex } ?: return
        val ratio = if (_isPortrait.value) QusaiAspectRatio.PORTRAIT_9_16 else QusaiAspectRatio.LANDSCAPE_16_9

        viewModelScope.launch {
            _stage.update { st ->
                if (st is VideoStudioStage.EditingScenes) {
                    st.copy(
                        scenes = st.scenes.map {
                            if (it.index == sceneIndex) it.copy(isGeneratingFrame = true) else it
                        }
                    )
                } else st
            }
            try {
                val bmp = aiService.generateImage(
                    prompt = scene.visualPromptEn,
                    aspectRatio = ratio,
                    quality = QusaiImageQuality.FAST
                )
                _stage.update { st ->
                    if (st is VideoStudioStage.EditingScenes) {
                        st.copy(
                            scenes = st.scenes.map {
                                if (it.index == sceneIndex) it.copy(bitmap = bmp, isGeneratingFrame = false) else it
                            }
                        )
                    } else st
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Frame $sceneIndex generation failed", e)
                val currentScenes = (_stage.value as? VideoStudioStage.EditingScenes)?.scenes?.map {
                    if (it.index == sceneIndex) it.copy(isGeneratingFrame = false) else it
                }
                val friendlyMsg = if (e is QuotaExceededException) {
                    "تم تجاوز حد توليد الصور حالياً. يمكنك إضافة صور من جهازك للمشاهد ثم تصدير الفيديو مع التعليق الصوتي."
                } else {
                    e.localizedMessage ?: "تعذّر توليد صورة المشهد $sceneIndex."
                }
                _stage.value = VideoStudioStage.Error(
                    message = friendlyMsg,
                    recoverableScenes = currentScenes,
                    titleAr = current.titleAr
                )
            }
        }
    }

    fun generateAllMissingFrames() {
        val current = _stage.value as? VideoStudioStage.EditingScenes ?: return
        val ratio = if (_isPortrait.value) QusaiAspectRatio.PORTRAIT_9_16 else QusaiAspectRatio.LANDSCAPE_16_9

        viewModelScope.launch {
            var workingScenes = current.scenes
            for (i in workingScenes.indices) {
                val scene = workingScenes[i]
                if (scene.bitmap != null) continue
                _stage.value = VideoStudioStage.EditingScenes(
                    titleAr = current.titleAr,
                    moodAr = current.moodAr,
                    scenes = workingScenes.mapIndexed { idx, s ->
                        if (idx == i) s.copy(isGeneratingFrame = true) else s
                    },
                    generatingBatchIndex = i + 1
                )
                try {
                    val bmp = aiService.generateImage(
                        prompt = scene.visualPromptEn,
                        aspectRatio = ratio,
                        quality = QusaiImageQuality.FAST
                    )
                    workingScenes = workingScenes.mapIndexed { idx, s ->
                        if (idx == i) s.copy(bitmap = bmp, isGeneratingFrame = false) else s
                    }
                    _stage.value = VideoStudioStage.EditingScenes(
                        titleAr = current.titleAr,
                        moodAr = current.moodAr,
                        scenes = workingScenes,
                        generatingBatchIndex = i + 1
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Batch frame generation failed at scene ${i + 1}", e)
                    workingScenes = workingScenes.map { it.copy(isGeneratingFrame = false) }
                    val friendlyMsg = if (e is QuotaExceededException) {
                        "توقف توليد المشاهد بسبب حد الاستخدام. يمكنك إضافة صور من جهازك للمشاهد المتبقية ثم تصدير الفيديو الناطق."
                    } else {
                        e.localizedMessage ?: "تعذّر توليد صور المشاهد."
                    }
                    _stage.value = VideoStudioStage.Error(
                        message = friendlyMsg,
                        recoverableScenes = workingScenes,
                        titleAr = current.titleAr
                    )
                    return@launch
                }
            }
            _stage.value = VideoStudioStage.EditingScenes(
                titleAr = current.titleAr,
                moodAr = current.moodAr,
                scenes = workingScenes,
                generatingBatchIndex = null
            )
        }
    }

    fun restoreRecoverableScenes() {
        val err = _stage.value as? VideoStudioStage.Error ?: return
        val scenes = err.recoverableScenes ?: return
        _stage.value = VideoStudioStage.EditingScenes(
            titleAr = err.titleAr.ifBlank { lastTitle },
            moodAr = lastMood,
            scenes = scenes
        )
    }

    fun renderMp4() {
        val current = _stage.value as? VideoStudioStage.EditingScenes ?: return
        val readyScenes = current.scenes.filter { it.bitmap != null }
        if (readyScenes.size != current.scenes.size) {
            _stage.value = VideoStudioStage.Error(
                message = "أضف صورة لكل مشهد (بالتوليد الذكي أو من معرض جهازك) قبل تصدير الفيديو.",
                recoverableScenes = current.scenes,
                titleAr = current.titleAr
            )
            return
        }

        val includeVoice = _voiceoverEnabled.value

        viewModelScope.launch {
            val tempWavFiles = mutableListOf<File>()
            try {
                // Step 1: Synthesize Arabic TTS narration per scene if enabled
                val inputs = readyScenes.mapIndexed { idx, scene ->
                    val wavFile = if (includeVoice && scene.captionAr.isNotBlank()) {
                        _stage.value = VideoStudioStage.RenderingMp4(
                            titleAr = current.titleAr,
                            progress = ((idx.toFloat() / readyScenes.size) * 18f).toInt(),
                            statusLabel = "جاري توليد التعليق الصوتي للمشهد ${idx + 1}…"
                        )
                        val tmpWav = File(appContext.cacheDir, "narration_${System.currentTimeMillis()}_$idx.wav")
                        tempWavFiles.add(tmpWav)
                        ArabicNarrationSynthesizer.synthesizeSceneWav(appContext, scene.captionAr, tmpWav)
                    } else null

                    VideoSceneInput(
                        bitmap = scene.bitmap!!,
                        caption = scene.captionAr,
                        cameraMotion = scene.cameraMotion,
                        narrationWav = wavFile
                    )
                }

                // Step 2: Compose H.264 + AAC MP4
                val outputFile = MediaStorageHelper.createOutputVideoFile(appContext)
                val result = VideoComposer.composeMp4(
                    context = appContext,
                    scenes = inputs,
                    outputFile = outputFile,
                    isPortrait = _isPortrait.value,
                    titleText = current.titleAr,
                    onProgress = { pct ->
                        val mappedPct = if (includeVoice) 18 + (pct * 0.82f).toInt() else pct
                        _stage.value = VideoStudioStage.RenderingMp4(
                            titleAr = current.titleAr,
                            progress = mappedPct.coerceIn(0, 100),
                            statusLabel = if (pct >= 80 && includeVoice) "جاري دمج التعليق الصوتي العربي…" else "جاري إنتاج مشاهد الفيديو…"
                        )
                    }
                )

                val coverFile = MediaStorageHelper.saveBitmapInternal(
                    appContext,
                    readyScenes.first().bitmap!!,
                    prefix = "vid_cover"
                )
                cloudRepo.saveCreationMeta(
                    mediaType = "VIDEO",
                    title = current.titleAr,
                    prompt = currentIdeaPrompt,
                    style = videoVisualStyles[_selectedStyleIndex.value].first,
                    aspectRatio = if (_isPortrait.value) "9:16" else "16:9",
                    localFilePath = result.file.absolutePath,
                    localThumbnailPath = coverFile.absolutePath,
                    durationMs = result.durationMs,
                    hasVoiceover = result.hasVoiceover
                )

                _stage.value = VideoStudioStage.VideoReady(
                    titleAr = current.titleAr,
                    videoFile = result.file,
                    durationMs = result.durationMs,
                    hasVoiceover = result.hasVoiceover
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "MP4 render failed", e)
                _stage.value = VideoStudioStage.Error(
                    message = e.localizedMessage ?: "تعذّر إنتاج ملف الفيديو MP4.",
                    recoverableScenes = current.scenes,
                    titleAr = current.titleAr
                )
            } finally {
                tempWavFiles.forEach { runCatching { it.delete() } }
            }
        }
    }

    companion object {
        fun provideFactory(
            context: Context,
            cloudRepo: QusaiCloudRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                VideoStudioViewModel(context.applicationContext, cloudRepo)
            }
        }
    }
}
