package com.example.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

data class VideoSceneInput(
    val bitmap: Bitmap,
    val caption: String,
    val cameraMotion: String,
    val narrationWav: File? = null
)

data class VideoRenderResult(
    val file: File,
    val durationMs: Long,
    val hasVoiceover: Boolean
)

private data class ParsedWav(
    val sampleRate: Int,
    val channels: Int,
    val pcm16Samples: ShortArray
) {
    val durationSec: Float
        get() = if (sampleRate > 0 && channels > 0) {
            pcm16Samples.size.toFloat() / (sampleRate * channels)
        } else 0f
}

/**
 * Real on-device MP4 composer encoding H.264 video (Ken Burns motion, cross-fade transitions,
 * RTL Arabic subtitles) AND an optional AAC Arabic TTS voiceover audio track into a single MP4.
 */
object VideoComposer {

    private const val VIDEO_MIME = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val AUDIO_MIME = MediaFormat.MIMETYPE_AUDIO_AAC
    private const val FRAME_RATE = 24
    private const val MIN_SCENE_SEC = 3.2f
    private const val TRANSITION_SEC = 0.45f
    private const val VIDEO_BIT_RATE = 3_200_000
    private const val AUDIO_BIT_RATE = 64_000
    private const val TARGET_SAMPLE_RATE = 22_050

    suspend fun composeMp4(
        context: Context,
        scenes: List<VideoSceneInput>,
        outputFile: File,
        isPortrait: Boolean,
        titleText: String,
        onProgress: (Int) -> Unit
    ): VideoRenderResult = withContext(Dispatchers.IO) {
        require(scenes.isNotEmpty()) { "Cannot compose video without scenes." }

        val width = if (isPortrait) 720 else 1280
        val height = if (isPortrait) 1280 else 720

        // Parse optional per-scene narration WAVs and calculate scene durations dynamically
        val parsedWavs = scenes.map { scene ->
            scene.narrationWav?.takeIf { it.exists() && it.length() > 44L }?.let { parseWav(it) }
        }
        val hasVoiceover = parsedWavs.any { it != null }

        val sceneFrameCounts = scenes.indices.map { i ->
            val wavSec = parsedWavs[i]?.durationSec ?: 0f
            val sec = max(MIN_SCENE_SEC, wavSec + 0.55f)
            (sec * FRAME_RATE).toInt().coerceAtLeast(FRAME_RATE * 2)
        }
        val totalFrames = sceneFrameCounts.sum()
        val durationMs = ((totalFrames.toFloat() / FRAME_RATE) * 1000f).toLong()
        val transitionFrames = (TRANSITION_SEC * FRAME_RATE).toInt()

        // Build scene cumulative start frames
        val sceneStarts = IntArray(scenes.size)
        var cursor = 0
        for (i in scenes.indices) {
            sceneStarts[i] = cursor
            cursor += sceneFrameCounts[i]
        }

        // Prepare combined mono 16-bit PCM buffer matching exact video duration if voiceover exists
        val combinedPcm: ShortArray? = if (hasVoiceover) {
            val totalSamples = ((durationMs / 1000.0) * TARGET_SAMPLE_RATE).toInt().coerceAtLeast(1)
            val buffer = ShortArray(totalSamples)
            for (i in scenes.indices) {
                val wav = parsedWavs[i] ?: continue
                val startSec = sceneStarts[i].toDouble() / FRAME_RATE
                val startOffset = (startSec * TARGET_SAMPLE_RATE).toInt() + (TARGET_SAMPLE_RATE / 8)
                val mono = resampleToMono(wav, TARGET_SAMPLE_RATE)
                for (j in mono.indices) {
                    val dst = startOffset + j
                    if (dst in buffer.indices) {
                        buffer[dst] = mono[j]
                    }
                }
            }
            buffer
        } else null

        val cairoTypeface = runCatching {
            ResourcesCompat.getFont(context, R.font.cairo)
        }.getOrNull() ?: Typeface.DEFAULT_BOLD

        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, height * 0.56f, 0f, height.toFloat(),
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(175, 9, 13, 22),
                    Color.argb(235, 9, 13, 22)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val topBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, height * 0.16f,
                Color.argb(150, 9, 13, 22),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (isPortrait) 40f else 38f
            typeface = Typeface.create(cairoTypeface, Typeface.BOLD)
            setShadowLayer(12f, 0f, 3f, Color.argb(215, 0, 0, 0))
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 56, 189, 248)
            textSize = 24f
            typeface = Typeface.create(cairoTypeface, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val progressBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 255, 255, 255)
        }
        val progressFgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(56, 189, 248)
        }

        val videoFormat = MediaFormat.createVideoFormat(VIDEO_MIME, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BIT_RATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        var videoEncoder: MediaCodec? = null
        var audioEncoder: MediaCodec? = null
        var inputSurface: android.view.Surface? = null
        var muxer: MediaMuxer? = null

        var muxerStarted = false
        var videoTrackIndex = -1
        var audioTrackIndex = -1
        var videoFormatReady = false
        var audioFormatReady = combinedPcm == null

        val pendingVideoSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
        val pendingAudioSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()

        var encodedVideoFrameIndex = 0L
        val videoBufferInfo = MediaCodec.BufferInfo()
        val audioBufferInfo = MediaCodec.BufferInfo()

        fun maybeStartMuxer() {
            val activeMuxer = muxer ?: return
            if (!muxerStarted && videoFormatReady && audioFormatReady) {
                activeMuxer.start()
                muxerStarted = true
                for ((bytes, info) in pendingVideoSamples) {
                    activeMuxer.writeSampleData(videoTrackIndex, ByteBuffer.wrap(bytes), info)
                }
                pendingVideoSamples.clear()
                for ((bytes, info) in pendingAudioSamples) {
                    activeMuxer.writeSampleData(audioTrackIndex, ByteBuffer.wrap(bytes), info)
                }
                pendingAudioSamples.clear()
            }
        }

        fun drainVideoEncoder(endOfStream: Boolean) {
            val codec = videoEncoder ?: return
            val activeMuxer = muxer ?: return
            if (endOfStream) codec.signalEndOfInputStream()
            var eosTries = 0
            while (true) {
                val outIndex = codec.dequeueOutputBuffer(videoBufferInfo, 10_000L)
                when {
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream || ++eosTries > 100) break
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        videoTrackIndex = activeMuxer.addTrack(codec.outputFormat)
                        videoFormatReady = true
                        maybeStartMuxer()
                    }
                    outIndex >= 0 -> {
                        val encoded = codec.getOutputBuffer(outIndex)
                        if (encoded != null && (videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && videoBufferInfo.size > 0) {
                            val infoCopy = MediaCodec.BufferInfo().apply {
                                set(
                                    0,
                                    videoBufferInfo.size,
                                    (encodedVideoFrameIndex * 1_000_000L) / FRAME_RATE,
                                    videoBufferInfo.flags
                                )
                            }
                            encodedVideoFrameIndex++
                            encoded.position(videoBufferInfo.offset)
                            encoded.limit(videoBufferInfo.offset + videoBufferInfo.size)
                            if (muxerStarted) {
                                activeMuxer.writeSampleData(videoTrackIndex, encoded, infoCopy)
                            } else {
                                val bytes = ByteArray(videoBufferInfo.size)
                                encoded.get(bytes)
                                pendingVideoSamples.add(bytes to infoCopy)
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        fun drainAudioEncoder(endOfStream: Boolean) {
            val codec = audioEncoder ?: return
            val activeMuxer = muxer ?: return
            while (true) {
                val outIndex = codec.dequeueOutputBuffer(audioBufferInfo, if (endOfStream) 10_000L else 0L)
                when {
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        audioTrackIndex = activeMuxer.addTrack(codec.outputFormat)
                        audioFormatReady = true
                        maybeStartMuxer()
                    }
                    outIndex >= 0 -> {
                        val encoded = codec.getOutputBuffer(outIndex)
                        if (encoded != null && (audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && audioBufferInfo.size > 0) {
                            val infoCopy = MediaCodec.BufferInfo().apply {
                                set(0, audioBufferInfo.size, audioBufferInfo.presentationTimeUs, audioBufferInfo.flags)
                            }
                            encoded.position(audioBufferInfo.offset)
                            encoded.limit(audioBufferInfo.offset + audioBufferInfo.size)
                            if (muxerStarted) {
                                activeMuxer.writeSampleData(audioTrackIndex, encoded, infoCopy)
                            } else {
                                val bytes = ByteArray(audioBufferInfo.size)
                                encoded.get(bytes)
                                pendingAudioSamples.add(bytes to infoCopy)
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        try {
            if (outputFile.exists()) outputFile.delete()
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            videoEncoder = MediaCodec.createEncoderByType(VIDEO_MIME).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = createInputSurface()
                start()
            }

            if (combinedPcm != null) {
                val audioFormat = MediaFormat.createAudioFormat(AUDIO_MIME, TARGET_SAMPLE_RATE, 1).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BIT_RATE)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
                }
                audioEncoder = MediaCodec.createEncoderByType(AUDIO_MIME).apply {
                    configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
            }

            // 1. Encode all video frames (0% -> 82%)
            val safeWidth = width - (if (isPortrait) 88 else 140)
            val destinationRect = RectF()
            var lastReported = -1
            var sceneIdx = 0

            for (globalFrame in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()

                while (sceneIdx < scenes.lastIndex && globalFrame >= sceneStarts[sceneIdx + 1]) {
                    sceneIdx++
                }
                val localFrame = globalFrame - sceneStarts[sceneIdx]
                val sceneLen = sceneFrameCounts[sceneIdx]
                val progressInScene = localFrame.toFloat() / max(1, sceneLen - 1)
                val currentScene = scenes[sceneIdx]

                val canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    inputSurface!!.lockHardwareCanvas()
                } else {
                    inputSurface!!.lockCanvas(null)
                }

                try {
                    canvas.drawColor(Color.rgb(9, 13, 22))
                    bitmapPaint.alpha = 255
                    drawKenBurns(canvas, currentScene.bitmap, width.toFloat(), height.toFloat(), progressInScene, currentScene.cameraMotion, bitmapPaint, destinationRect)

                    if (sceneIdx > 0 && localFrame < transitionFrames) {
                        val fadeOutAlpha = ((1f - (localFrame.toFloat() / transitionFrames)) * 255f).toInt()
                        bitmapPaint.alpha = fadeOutAlpha.coerceIn(0, 255)
                        drawKenBurns(canvas, scenes[sceneIdx - 1].bitmap, width.toFloat(), height.toFloat(), 1f, scenes[sceneIdx - 1].cameraMotion, bitmapPaint, destinationRect)
                        bitmapPaint.alpha = 255
                    }

                    canvas.drawRect(0f, 0f, width.toFloat(), height * 0.16f, topBarPaint)
                    canvas.drawRect(0f, height * 0.56f, width.toFloat(), height.toFloat(), gradientPaint)
                    canvas.drawText("QUSAI AI", 40f, 64f, badgePaint)

                    val barY = height - 18f
                    val overallProgress = (globalFrame + 1).toFloat() / totalFrames
                    canvas.drawRect(0f, barY, width.toFloat(), height.toFloat(), progressBgPaint)
                    canvas.drawRect(0f, barY, width * overallProgress, height.toFloat(), progressFgPaint)

                    val caption = currentScene.caption.ifBlank { titleText }
                    if (caption.isNotBlank()) {
                        val layout = StaticLayout.Builder
                            .obtain(caption, 0, caption.length, subtitlePaint, safeWidth)
                            .setAlignment(Layout.Alignment.ALIGN_CENTER)
                            .setLineSpacing(6f, 1.15f)
                            .setIncludePad(false)
                            .build()
                        val textAlpha = when {
                            localFrame < 8 -> (localFrame / 8f * 255f).toInt()
                            localFrame > sceneLen - 8 -> ((sceneLen - localFrame) / 8f * 255f).toInt()
                            else -> 255
                        }.coerceIn(0, 255)
                        subtitlePaint.alpha = textAlpha
                        val tx = (width - safeWidth) / 2f
                        val ty = height - layout.height - (if (isPortrait) 140f else 82f)
                        canvas.save()
                        canvas.translate(tx, ty)
                        layout.draw(canvas)
                        canvas.restore()
                        subtitlePaint.alpha = 255
                    }
                } finally {
                    inputSurface!!.unlockCanvasAndPost(canvas)
                }

                drainVideoEncoder(endOfStream = false)

                val pct = (((globalFrame + 1) * (if (combinedPcm != null) 80f else 98f)) / totalFrames).toInt()
                if (pct != lastReported) {
                    lastReported = pct
                    onProgress(pct.coerceIn(0, 98))
                }
            }

            drainVideoEncoder(endOfStream = true)

            // 2. Encode combined AAC Arabic voiceover audio track (80% -> 99%)
            if (combinedPcm != null && audioEncoder != null) {
                val codec = audioEncoder!!
                var samplePos = 0
                val chunkSamples = 2048
                var inputDone = false
                while (!inputDone) {
                    currentCoroutineContext().ensureActive()
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        inBuf.clear()
                        if (samplePos >= combinedPcm.size) {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                (samplePos.toLong() * 1_000_000L) / TARGET_SAMPLE_RATE,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val maxSamples = (inBuf.remaining() / 2).coerceAtLeast(1)
                            val count = minOf(chunkSamples, combinedPcm.size - samplePos, maxSamples)
                            val byteBuf = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
                            for (k in 0 until count) {
                                byteBuf.putShort(combinedPcm[samplePos + k])
                            }
                            inBuf.put(byteBuf.array())
                            val ptsUs = (samplePos.toLong() * 1_000_000L) / TARGET_SAMPLE_RATE
                            codec.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                            samplePos += count
                        }
                    }
                    drainAudioEncoder(endOfStream = false)
                    val pct = 80 + ((samplePos.toFloat() / max(1, combinedPcm.size)) * 18f).toInt()
                    if (pct != lastReported) {
                        lastReported = pct
                        onProgress(pct.coerceIn(80, 98))
                    }
                }
                repeat(40) {
                    drainAudioEncoder(endOfStream = true)
                }
            }

            onProgress(100)
            VideoRenderResult(
                file = outputFile,
                durationMs = durationMs,
                hasVoiceover = hasVoiceover && audioTrackIndex >= 0
            )
        } finally {
            runCatching { videoEncoder?.stop() }
            runCatching { videoEncoder?.release() }
            runCatching { audioEncoder?.stop() }
            runCatching { audioEncoder?.release() }
            runCatching { inputSurface?.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
        }
    }

    private fun parseWav(file: File): ParsedWav? = runCatching {
        val bytes = FileInputStream(file).use { it.readBytes() }
        if (bytes.size < 44) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val channels = bb.getShort(22).toInt().coerceAtLeast(1)
        val sampleRate = bb.getInt(24).coerceAtLeast(8000)

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val chunkSize = bb.getInt(pos + 4)
            if (id == "data") {
                val dataStart = pos + 8
                val safeSize = min(chunkSize, bytes.size - dataStart)
                val sampleCount = safeSize / 2
                val samples = ShortArray(sampleCount)
                val dataBuf = ByteBuffer.wrap(bytes, dataStart, safeSize).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until sampleCount) {
                    samples[i] = dataBuf.short
                }
                return ParsedWav(sampleRate, channels, samples)
            }
            pos += 8 + max(0, chunkSize) + (max(0, chunkSize) and 1)
        }
        null
    }.getOrNull()

    private fun resampleToMono(wav: ParsedWav, targetRate: Int): ShortArray {
        val monoLen = wav.pcm16Samples.size / wav.channels
        if (monoLen <= 0) return ShortArray(0)
        val mono = ShortArray(monoLen)
        for (i in 0 until monoLen) {
            var sum = 0
            for (c in 0 until wav.channels) {
                sum += wav.pcm16Samples[i * wav.channels + c].toInt()
            }
            mono[i] = (sum / wav.channels).toShort()
        }
        if (wav.sampleRate == targetRate) return mono
        val outLen = ((monoLen.toLong() * targetRate) / wav.sampleRate).toInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        val ratio = monoLen.toDouble() / outLen.toDouble()
        for (i in 0 until outLen) {
            val srcIdx = (i * ratio).toInt().coerceIn(0, monoLen - 1)
            out[i] = mono[srcIdx]
        }
        return out
    }

    private fun drawKenBurns(
        canvas: Canvas,
        bitmap: Bitmap,
        canvasW: Float,
        canvasH: Float,
        t: Float,
        motion: String,
        paint: Paint,
        destRect: RectF
    ) {
        val eased = t * t * (3f - 2f * t)
        val scaleBase = max(canvasW / bitmap.width, canvasH / bitmap.height)
        val zoom = when (motion) {
            "ZOOM_OUT" -> 1.14f - 0.12f * eased
            "PAN_LEFT", "PAN_RIGHT" -> 1.12f
            else -> 1.02f + 0.12f * eased
        }
        val drawW = bitmap.width * scaleBase * zoom
        val drawH = bitmap.height * scaleBase * zoom
        val maxPanX = max(0f, (drawW - canvasW) / 2f)
        val dx = when (motion) {
            "PAN_LEFT" -> maxPanX * (1f - 2f * eased)
            "PAN_RIGHT" -> -maxPanX * (1f - 2f * eased)
            else -> 0f
        }
        val left = (canvasW - drawW) / 2f + dx
        val top = (canvasH - drawH) / 2f
        destRect.set(left, top, left + drawW, top + drawH)
        canvas.drawBitmap(bitmap, null, destRect, paint)
    }
}
