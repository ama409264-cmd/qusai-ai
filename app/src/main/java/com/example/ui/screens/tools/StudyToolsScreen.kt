package com.example.ui.screens.tools

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.StudyToolType
import com.example.data.MediaStorageHelper
import com.example.ui.components.PulsingAiOrb
import com.example.ui.components.QusaiErrorCard
import com.example.voice.ArabicSpeechHelper
import com.example.voice.ArabicTtsPlayer

@Composable
fun StudyToolsScreen(
    viewModel: StudyToolsViewModel,
    ttsPlayer: ArabicTtsPlayer,
    initialTool: StudyToolType? = null,
    onConsumeInitialTool: () -> Unit = {}
) {
    val context = LocalContext.current
    val selectedTool by viewModel.selectedTool.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val attachedBitmap by viewModel.attachedBitmap.collectAsStateWithLifecycle()
    val savedNotes by viewModel.savedNotes.collectAsStateWithLifecycle()
    val speakingId by ttsPlayer.speakingId.collectAsStateWithLifecycle()

    var inputText by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }

    val speechHelper = remember(context) {
        ArabicSpeechHelper(
            context = context,
            onPartialResult = { inputText = it },
            onFinalResult = { inputText = it },
            onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
            onListeningChanged = { isListening = it }
        )
    }

    DisposableEffect(Unit) {
        onDispose { speechHelper.release() }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) speechHelper.startListening()
        else Toast.makeText(context, "يرجى منح إذن المايكروفون للإدخال الصوتي.", Toast.LENGTH_SHORT).show()
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.attachImage(uri)
    }

    LaunchedEffect(initialTool) {
        if (initialTool != null) {
            viewModel.selectTool(initialTool)
            onConsumeInitialTool()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp).size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "أدوات الدراسة والإنتاجية",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "ترجمة • برمجة • تلخيص • شرح • بطاقات مراجعة",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Tool Selector Chips
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(StudyToolType.entries, key = { it.id }) { tool ->
                            val icon = when (tool) {
                                StudyToolType.TRANSLATE -> Icons.Rounded.Translate
                                StudyToolType.CODE -> Icons.Rounded.Code
                                StudyToolType.SUMMARIZE -> Icons.Rounded.Summarize
                                StudyToolType.EXPLAIN -> Icons.Rounded.MenuBook
                                StudyToolType.FLASHCARDS -> Icons.Rounded.Quiz
                            }
                            FilterChip(
                                selected = selectedTool == tool,
                                onClick = { viewModel.selectTool(tool) },
                                leadingIcon = {
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                label = { Text(tool.labelAr) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                // Input Card
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                placeholder = { Text(selectedTool.hintAr) },
                                minLines = 3,
                                maxLines = 6,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tools_input_field")
                            )

                            AnimatedVisibility(visible = attachedBitmap != null) {
                                attachedBitmap?.let { bmp ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "صورة مرفقة",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                                        )
                                        IconButton(onClick = { viewModel.clearAttachment() }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "إزالة الصورة")
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row {
                                    IconButton(
                                        onClick = {
                                            photoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.AddPhotoAlternate,
                                            contentDescription = "إرفاق صورة",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (isListening) {
                                                speechHelper.stopListening()
                                            } else {
                                                val granted = ContextCompat.checkSelfPermission(
                                                    context, Manifest.permission.RECORD_AUDIO
                                                ) == PackageManager.PERMISSION_GRANTED
                                                if (granted) speechHelper.startListening()
                                                else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                            contentDescription = "إدخال صوتي عربي",
                                            tint = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                                Button(
                                    onClick = { viewModel.runTool(inputText) },
                                    enabled = uiState !is StudyToolUiState.Loading,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("tools_run_button")
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("تنفيذ الآن")
                                }
                            }
                        }
                    }
                }

                // Result Area
                item {
                    when (val state = uiState) {
                        StudyToolUiState.Idle -> Unit
                        StudyToolUiState.Loading -> {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    PulsingAiOrb(sizeDp = 20)
                                    Text("جاري المعالجة والإعداد للمذاكرة…")
                                }
                            }
                        }
                        is StudyToolUiState.Streaming -> {
                            StudyResultCard(
                                text = state.text,
                                isStreaming = true,
                                isSpeaking = false,
                                savedToCloud = false,
                                onSpeak = {},
                                onCopy = {},
                                onShare = {},
                                onSave = {}
                            )
                        }
                        is StudyToolUiState.Success -> {
                            val utterId = "tool_result"
                            StudyResultCard(
                                text = state.text,
                                isStreaming = false,
                                isSpeaking = speakingId == utterId,
                                savedToCloud = state.savedToCloud,
                                onSpeak = { ttsPlayer.toggleSpeak(utterId, state.text) },
                                onCopy = {
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cb.setPrimaryClip(ClipData.newPlainText("Qusai AI", state.text))
                                    Toast.makeText(context, "تم النسخ إلى الحافظة", Toast.LENGTH_SHORT).show()
                                },
                                onShare = {
                                    MediaStorageHelper.shareText(context, state.text, "مشاركة النتيجة")
                                },
                                onSave = {
                                    viewModel.saveCurrentResultToCloud()
                                    Toast.makeText(context, "تم الحفظ في ملاحظاتك السحابية", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                        is StudyToolUiState.Error -> {
                            QusaiErrorCard(
                                message = state.message,
                                onRetry = { viewModel.runTool(inputText) }
                            )
                        }
                    }
                }

                // Saved Cloud Study Notes
                if (savedNotes.isNotEmpty()) {
                    item {
                        Text(
                            text = "ملاحظاتك المحفوظة سحابياً (${savedNotes.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(savedNotes, key = { it.id }) { note ->
                        val noteSpeakId = "note_${note.id}"
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = note.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row {
                                        IconButton(onClick = { ttsPlayer.toggleSpeak(noteSpeakId, note.outputText) }) {
                                            Icon(
                                                imageVector = if (speakingId == noteSpeakId) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                                contentDescription = "قراءة صوتية",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        IconButton(onClick = { viewModel.deleteNote(note.id) }) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "حذف",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = note.outputText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyResultCard(
    text: String,
    isStreaming: Boolean,
    isSpeaking: Boolean,
    savedToCloud: Boolean,
    onSpeak: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!isStreaming) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row {
                        IconButton(onClick = onSpeak) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                contentDescription = "قراءة صوتية",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onCopy) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ")
                        }
                        IconButton(onClick = onShare) {
                            Icon(Icons.Rounded.Share, contentDescription = "مشاركة")
                        }
                    }
                    OutlinedButton(
                        onClick = onSave,
                        enabled = !savedToCloud,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = if (savedToCloud) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (savedToCloud) "تم الحفظ" else "حفظ للمراجعة")
                    }
                }
            }
        }
    }
}
