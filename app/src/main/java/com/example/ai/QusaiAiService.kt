package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "QusaiAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class QusaiAspectRatio(
    val labelAr: String,
    val ratioLabel: String,
    val sdkRatio: AspectRatio,
    val widthFactor: Float,
    val heightFactor: Float
) {
    SQUARE("مربع", "1:1", AspectRatio.SQUARE_1x1, 1f, 1f),
    PORTRAIT_9_16("ريلز / عمودي", "9:16", AspectRatio.PORTRAIT_9x16, 9f, 16f),
    LANDSCAPE_16_9("يوتيوب / أفقي", "16:9", AspectRatio.LANDSCAPE_16x9, 16f, 9f),
    PORTRAIT_3_4("بورتريه", "3:4", AspectRatio.PORTRAIT_3x4, 3f, 4f),
    LANDSCAPE_4_3("قياسي", "4:3", AspectRatio.LANDSCAPE_4x3, 4f, 3f)
}

enum class QusaiImageQuality(val labelAr: String, val modelName: String) {
    FAST("سريع", "gemini-nano-banana-2.1"),
    PRO("احترافي", "gemini-3-pro-image")
}

enum class StudyToolType(
    val id: String,
    val labelAr: String,
    val hintAr: String,
    val systemDirectiveAr: String
) {
    TRANSLATE(
        id = "TRANSLATE",
        labelAr = "ترجمة احترافية",
        hintAr = "أدخل النص العربي أو الإنجليزي لترجمته بدقة…",
        systemDirectiveAr = "أنت مترجم خبير. ترجم النص التالي بدقة وسلاسة بين العربية والإنجليزية (أو اللغة المطلوبة)، ثم أضف ملاحظة مختصرة لأهم المصطلحات عند الفائدة."
    ),
    CODE(
        id = "CODE",
        labelAr = "مساعد البرمجة",
        hintAr = "اسأل عن كود أو الصق خطأ برمجي لشرحه وحله…",
        systemDirectiveAr = "أنت مهندس برمجيات خبير ومعلم صبور. اشرح الفكرة أو الكود بالعربية الواضحة، قدّم الحل العملي النظيف في خطوات مرقمة، ووضّح سبب أي خطأ وكيفية تفاديه."
    ),
    SUMMARIZE(
        id = "SUMMARIZE",
        labelAr = "تلخيص ذكي",
        hintAr = "الصق نصاً أو درساً طويلاً لتلخيصه في نقاط واضحة…",
        systemDirectiveAr = "لخّص النص التالي باللغة العربية في بنية واضحة للمذاكرة: (1) الفكرة العامة في سطرين، (2) أهم النقاط الرئيسية، (3) المصطلحات المهمة التي يجب حفظها."
    ),
    EXPLAIN(
        id = "EXPLAIN",
        labelAr = "شرح درس مبسّط",
        hintAr = "اكتب اسم المفهوم أو الدرس الذي تريد فهمه…",
        systemDirectiveAr = "اشرح المفهوم أو الدرس التالي باللغة العربية بأسلوب معلم ماهر يبسّط الفكرة من الصفر، مع مثال من الحياة اليومية وتلخيص سريع في النهاية."
    ),
    FLASHCARDS(
        id = "FLASHCARDS",
        labelAr = "بطاقات مراجعة",
        hintAr = "اكتب موضوع الدرس لتوليد أسئلة وأجوبة للمراجعة…",
        systemDirectiveAr = "أنشئ 6 بطاقات مراجعة (سؤال وجواب) باللغة العربية تغطي أهم أفكار الموضوع التالي بشكل دقيق ومختصر ومناسب للاستعداد للاختبار."
    )
}

data class StoryboardSceneDraft(
    val index: Int,
    val captionAr: String,
    val visualPromptEn: String,
    val cameraMotion: String
)

data class StoryboardDraft(
    val titleAr: String,
    val moodAr: String,
    val scenes: List<StoryboardSceneDraft>
)

class QusaiAiService {

    private val chatSystemInstruction = content {
        text(
            "أنت Qusai AI، مساعد ذكاء اصطناعي متكامل وشديد الذكاء صُمّم ليعرف ويساعد في كل المجالات " +
                "وخاصة الدراسة والبحث العلمي والعلوم والبرمجة والترجمة والتخطيط الإبداعي. " +
                "أجب بلغة المستخدم (العربية الفصحى الواضحة والسلسة افتراضياً) بأسلوب مرتب ومباشر ومفيد."
        )
    }

    private val researchSystemInstruction = content {
        text(
            "أنت Qusai AI في وضع البحث الدراسي العميق. عند أي سؤال أو موضوع بحث، " +
                "قدّم إجابة عربية منظمة ومريحة للمذاكرة تتبع الأقسام التالية بدقة:\n" +
                "📌 الخلاصة السريعة:\n(إجابة مركزة في سطرين)\n\n" +
                "🧠 الشرح المبسّط:\n(توضيح متدرج وسهل الفهم)\n\n" +
                "📝 نقاط رئيسية للحفظ:\n(نقاط مرقمة واضحة)\n\n" +
                "💡 مثال تطبيقي:\n(مثال واقعي يرسّخ الفكرة)\n\n" +
                "❓ سؤال مراجعة:\n(سؤال واحد يختبر فهم الطالب)\n\n" +
                "لا تختلق روابط أو مصادر وهمية أبداً."
        )
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemInstruction,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig { thinkingLevel = level }
        }
    )

    private val primaryChatModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW, chatSystemInstruction)
    }
    private val fallbackChatModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, chatSystemInstruction)
    }

    private val primaryResearchModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW, researchSystemInstruction)
    }
    private val fallbackResearchModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, researchSystemInstruction)
    }

    private val storyboardSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Catchy Arabic title for the video"),
            "mood" to Schema.string(description = "Short Arabic mood descriptor such as سينمائي ملهم"),
            "scenes" to Schema.array(
                description = "Ordered list of video scenes",
                items = Schema.obj(
                    properties = mapOf(
                        "caption" to Schema.string(description = "Short crisp Arabic narration/subtitle sentence (max 14 words, natural for Arabic voiceover)"),
                        "visualPrompt" to Schema.string(description = "Detailed English prompt to generate a cinematic keyframe image without text or watermarks"),
                        "cameraMotion" to Schema.enumeration(
                            values = listOf("ZOOM_IN", "ZOOM_OUT", "PAN_LEFT", "PAN_RIGHT"),
                            description = "Smooth Ken Burns camera motion for this scene"
                        )
                    )
                )
            )
        )
    )

    private fun createStoryboardModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text(
                    "You are Qusai AI Film Director. Create engaging short educational/creative video storyboards. " +
                        "Write title, mood, and each scene caption in natural modern Arabic suited for spoken TTS voiceover. " +
                        "Write each scene visualPrompt in vivid descriptive English suitable for image generation, " +
                        "always specifying style and explicitly ending with 'no text, no subtitles, no watermark'."
                )
            },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = storyboardSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryStoryboardModel by lazy {
        createStoryboardModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }
    private val fallbackStoryboardModel by lazy {
        createStoryboardModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamChatReply(
        history: List<Content>,
        userText: String,
        mode: String,
        attachedImage: Bitmap?,
        onChunk: (String) -> Unit
    ): String {
        val messageContent = content("user") {
            if (attachedImage != null) image(attachedImage)
            text(userText.ifBlank { "حلّل هذه الصورة بالتفصيل واشرح ما تحتوي عليه للدراسة والفهم." })
        }

        val primary = if (mode == "RESEARCH") primaryResearchModel else primaryChatModel
        val fallback = if (mode == "RESEARCH") fallbackResearchModel else fallbackChatModel

        return runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            chat.sendMessageStream(messageContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun streamStudyTool(
        tool: StudyToolType,
        inputText: String,
        attachedImage: Bitmap?,
        onChunk: (String) -> Unit
    ): String {
        val promptContent = content("user") {
            if (attachedImage != null) image(attachedImage)
            text("${tool.systemDirectiveAr}\n\nالمحتوى:\n$inputText")
        }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun generateImage(
        prompt: String,
        aspectRatio: QusaiAspectRatio,
        quality: QusaiImageQuality,
        referenceBitmap: Bitmap? = null
    ): Bitmap {
        val model = Firebase.ai.generativeModel(
            modelName = quality.modelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(aspectRatio.sdkRatio)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )

        val response = withTimeout(IMAGE_TIMEOUT_MS) {
            if (referenceBitmap != null) {
                model.generateContent(
                    content {
                        image(referenceBitmap)
                        text(prompt)
                    }
                )
            } else {
                model.generateContent(prompt)
            }
        }

        val imagePart = response.candidates.firstOrNull()
            ?.content?.parts?.filterIsInstance<ImagePart>()
            ?.firstOrNull()

        return imagePart?.image
            ?: throw IllegalStateException("لم يرجع النموذج صورة لهذا الوصف. جرّب صياغة مختلفة.")
    }

    suspend fun generateVideoStoryboard(
        idea: String,
        sceneCount: Int,
        visualStyle: String,
        aspectRatioLabel: String
    ): StoryboardDraft {
        val prompt = """
            Create a compelling short video storyboard with exactly $sceneCount scenes.
            User idea: "$idea"
            Visual style: $visualStyle
            Aspect ratio framing: $aspectRatioLabel
            Keep every scene visually coherent with consistent lighting and color mood.
        """.trimIndent()

        val jsonString = runWithFallback(primaryStoryboardModel, fallbackStoryboardModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("لم يتم إرجاع بيانات السيناريو من النموذج.")
        }

        val root = JSONObject(jsonString)
        val title = root.getString("title")
        val mood = root.optString("mood", visualStyle)
        val scenesArray = root.getJSONArray("scenes")
        val scenes = buildList {
            for (i in 0 until scenesArray.length()) {
                val obj = scenesArray.getJSONObject(i)
                add(
                    StoryboardSceneDraft(
                        index = i + 1,
                        captionAr = obj.getString("caption"),
                        visualPromptEn = obj.getString("visualPrompt"),
                        cameraMotion = obj.optString("cameraMotion", "ZOOM_IN")
                    )
                )
            }
        }
        if (scenes.isEmpty()) {
            throw IllegalStateException("لم يحتوي السيناريو على أي مشاهد.")
        }
        return StoryboardDraft(
            titleAr = title,
            moodAr = mood,
            scenes = scenes
        )
    }
}
