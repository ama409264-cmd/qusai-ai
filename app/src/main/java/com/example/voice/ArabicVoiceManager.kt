package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

private const val TAG = "ArabicVoiceManager"

class ArabicTtsPlayer(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var isReady = false

    private val _speakingId = MutableStateFlow<String?>(null)
    val speakingId: StateFlow<String?> = _speakingId.asStateFlow()

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val arLocale = Locale.forLanguageTag("ar")
                val langResult = tts?.setLanguage(arLocale)
                if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
                tts?.setSpeechRate(0.95f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        if (_speakingId.value == utteranceId) {
                            _speakingId.value = null
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (_speakingId.value == utteranceId) {
                            _speakingId.value = null
                        }
                    }
                })
                isReady = true
            } else {
                Log.w(TAG, "TTS init failed with status $status")
            }
        }
    }

    fun toggleSpeak(id: String, text: String) {
        val engine = tts ?: return
        if (!isReady) return
        if (_speakingId.value == id) {
            stop()
            return
        }
        val cleanText = text
            .replace(Regex("[#*_`>]+"), " ")
            .trim()
            .take(3500)
        if (cleanText.isEmpty()) return

        _speakingId.value = id
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, id)
        }
        engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, id)
    }

    fun stop() {
        tts?.stop()
        _speakingId.value = null
    }

    fun release() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _speakingId.value = null
    }
}

/**
 * One-shot offline Arabic TTS synthesizer that outputs a PCM WAV file for VideoComposer.
 * Returns null gracefully if the device lacks an installed TTS voice engine.
 */
object ArabicNarrationSynthesizer {

    suspend fun synthesizeSceneWav(
        context: Context,
        text: String,
        outputFile: File
    ): File? = withTimeoutOrNull(18_000L) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withTimeoutOrNull null

        var engine: TextToSpeech? = null
        try {
            val initialized = suspendCancellableCoroutine { cont: CancellableContinuation<Boolean> ->
                engine = TextToSpeech(context.applicationContext) { status ->
                    if (cont.isActive) cont.resume(status == TextToSpeech.SUCCESS)
                }
            }
            if (!initialized || engine == null) return@withTimeoutOrNull null

            val tts = engine!!
            val arLocale = Locale.forLanguageTag("ar")
            val result = tts.setLanguage(arLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w(TAG, "Arabic TTS voice pack not available on device; trying default locale.")
                tts.setLanguage(Locale.getDefault())
            }
            tts.setSpeechRate(0.95f)

            val utteranceId = "narration_${UUID.randomUUID()}"
            val synthOk = suspendCancellableCoroutine { cont: CancellableContinuation<Boolean> ->
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(true)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(false)
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && cont.isActive) cont.resume(false)
                    }
                })
                if (outputFile.exists()) outputFile.delete()
                val res = tts.synthesizeToFile(clean, Bundle(), outputFile, utteranceId)
                if (res != TextToSpeech.SUCCESS && cont.isActive) {
                    cont.resume(false)
                }
            }
            if (synthOk && outputFile.exists() && outputFile.length() > 44L) outputFile else null
        } catch (e: Exception) {
            Log.w(TAG, "Narration synthesis failed", e)
            null
        } finally {
            runCatching { engine?.stop(); engine?.shutdown() }
        }
    }
}

class ArabicSpeechHelper(
    private val context: Context,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit
) {
    private var recognizer: SpeechRecognizer? = null

    fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("الإدخال الصوتي غير متاح على هذا الجهاز.")
            return
        }
        stopListening()
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    onListeningChanged(true)
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    onListeningChanged(false)
                }

                override fun onError(error: Int) {
                    onListeningChanged(false)
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "لم ألتقط كلاماً واضحاً، حاول مجدداً."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "انتهى وقت الاستماع، اضغط المايكروفون وتحدث."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "يرجى السماح بإذن المايكروفون أولاً."
                        else -> "تعذّر التعرف على الصوت، حاول مرة أخرى."
                    }
                    onError(msg)
                }

                override fun onResults(results: Bundle?) {
                    onListeningChanged(false)
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (text.isNotBlank()) onFinalResult(text)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (text.isNotBlank()) onPartialResult(text)
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { recognizer?.startListening(intent) }
            .onFailure {
                onListeningChanged(false)
                onError("تعذّر بدء المايكروفون.")
            }
    }

    fun stopListening() {
        runCatching {
            recognizer?.stopListening()
            recognizer?.destroy()
        }
        recognizer = null
        onListeningChanged(false)
    }

    fun release() {
        stopListening()
    }
}
