package com.example.ui.screens.video

import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.MediaStorageHelper
import com.example.ui.components.PulsingAiOrb
import com.example.ui.components.QusaiErrorCard
import kotlinx.coroutines.launch

@Composable
fun VideoStudioScreen(
    viewModel: VideoStudioViewModel,
    initialPrompt: String?,
    onConsumeInitialPrompt: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val stage by viewModel.stage.collectAsStateWithLifecycle()
    val sceneCount by viewModel.sceneCount.collectAsStateWithLifecycle()
    val isPortrait by viewModel.isPortrait.collectAsStateWithLifecycle()
    val selectedStyleIdx by viewModel.selectedStyleIndex.collectAsStateWithLifecycle()
    val voiceoverEnabled by viewModel.voiceoverEnabled.collectAsStateWithLifecycle()

    var ideaPrompt by remember { mutableStateOf("") }
    var targetSceneForPhoto by remember { mutableIntStateOf(-1) }

    val scenePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && targetSceneForPhoto > 0) {
            viewModel.assignPhotoToScene(targetSceneForPhoto, uri)
        }
    }

    LaunchedEffect(initialPrompt) {
        if (!initialPrompt.isNullOrBlank()) {
            ideaPrompt = initialPrompt
            onConsumeInitialPrompt()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Icon(Icons.Rounded.MovieCreation, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(10.dp).size(22.dp))
                        }
                        Column {
                            Text("استوديو الفيديو الناطق", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("تعليق صوتي عربي تلقائي + MP4 حقيقي", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    if (stage !is VideoStudioStage.Idle && stage !is VideoStudioStage.RenderingMp4) {
                        TextButton(onClick = { viewModel.resetProject() }) {
                            Text(stringResource(R.string.video_new_project))
                        }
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
                when (val current = stage) {
                    is VideoStudioStage.Idle -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                        Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(14.dp).size(30.dp))
                                    }
                                    Text("فيديو تعليمي أو إبداعي بصوت عربي", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "اكتب فكرتك ليُعدّ Qusai AI السيناريو، المشاهد، والتعليق الصوتي العربي ثم يصدّر ملف MP4 جاهز للمشاركة.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        item {
                            OutlinedTextField(
                                value = ideaPrompt,
                                onValueChange = { ideaPrompt = it },
                                placeholder = { Text(stringResource(R.string.video_prompt_hint)) },
                                minLines = 3,
                                maxLines = 5,
                                shape = RoundedCornerShape(18.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.secondary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("video_prompt_input")
                            )
                        }

                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                        Column {
                                            Text("تعليق صوتي عربي تلقائي", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text("يدمج الصوت مع المشاهد في ملف MP4", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Switch(checked = voiceoverEnabled, onCheckedChange = { viewModel.setVoiceoverEnabled(it) })
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.video_scenes_label), style = MaterialTheme.typography.titleSmall)
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    listOf(3, 4, 5).forEachIndexed { idx, count ->
                                        SegmentedButton(
                                            selected = sceneCount == count,
                                            onClick = { viewModel.setSceneCount(count) },
                                            shape = SegmentedButtonDefaults.itemShape(idx, 3),
                                            label = { Text("$count مشاهد") }
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.video_ratio_label), style = MaterialTheme.typography.titleSmall)
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    SegmentedButton(
                                        selected = isPortrait,
                                        onClick = { viewModel.setPortrait(true) },
                                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                                        label = { Text("9:16 ريلز") }
                                    )
                                    SegmentedButton(
                                        selected = !isPortrait,
                                        onClick = { viewModel.setPortrait(false) },
                                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                                        label = { Text("16:9 يوتيوب") }
                                    )
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.video_style_label), style = MaterialTheme.typography.titleSmall)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(videoVisualStyles.indices.toList()) { idx ->
                                        FilterChip(
                                            selected = selectedStyleIdx == idx,
                                            onClick = { viewModel.selectStyle(idx) },
                                            label = { Text(videoVisualStyles[idx].first) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Button(
                                onClick = { viewModel.generateStoryboard(ideaPrompt) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                ),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("video_script_button")
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.video_create_script_btn), fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    is VideoStudioStage.GeneratingScript -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    PulsingAiOrb(sizeDp = 42)
                                    Text(stringResource(R.string.video_generating_script), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }

                    is VideoStudioStage.EditingScenes -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(current.titleAr, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "الطابع: ${current.moodAr} • ${current.scenes.size} مشاهد" + if (voiceoverEnabled) " • تعليق صوتي مفعّل" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }

                        item {
                            val missingCount = current.scenes.count { it.bitmap == null }
                            val isBatchRunning = current.generatingBatchIndex != null
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (missingCount > 0) {
                                    OutlinedButton(
                                        onClick = { viewModel.generateAllMissingFrames() },
                                        enabled = !isBatchRunning,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth().height(50.dp)
                                    ) {
                                        if (isBatchRunning) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(R.string.video_generating_frame, current.generatingBatchIndex ?: 1, current.scenes.size))
                                        } else {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("${stringResource(R.string.video_generate_all_frames)} ($missingCount)")
                                        }
                                    }
                                }
                                Button(
                                    onClick = { viewModel.renderMp4() },
                                    enabled = missingCount == 0 && !isBatchRunning,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("video_render_button")
                                ) {
                                    Icon(Icons.Rounded.MovieCreation, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (voiceoverEnabled) "إنتاج فيديو ناطق (MP4)" else stringResource(R.string.video_render_mp4_btn), fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        items(current.scenes, key = { it.index }) { scene ->
                            SceneEditorCard(
                                scene = scene,
                                isPortrait = isPortrait,
                                onCaptionChange = { viewModel.updateSceneCaption(scene.index, it) },
                                onGenerateFrame = { viewModel.generateSingleFrame(scene.index) },
                                onPickPhoto = {
                                    targetSceneForPhoto = scene.index
                                    scenePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            )
                        }
                    }

                    is VideoStudioStage.RenderingMp4 -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    CircularProgressIndicator(progress = { current.progress / 100f }, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(64.dp), strokeWidth = 6.dp)
                                    Text(current.statusLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                    Text("${current.progress}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                                    LinearProgressIndicator(
                                        progress = { current.progress / 100f },
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                    }

                    is VideoStudioStage.VideoReady -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.video_ready_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                                    if (current.hasVoiceover) {
                                        Surface(shape = RoundedCornerShape(50.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                            Text("صوت عربي مدمج", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                                LoopingVideoPlayer(videoFile = current.videoFile, isPortrait = isPortrait, modifier = Modifier.fillMaxWidth())
                                Text("${current.titleAr} • ${current.durationMs / 1000} ثانية", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val ok = MediaStorageHelper.saveVideoToGallery(context, current.videoFile)
                                                val msg = if (ok) context.getString(R.string.video_saved) else context.getString(R.string.error_save_failed)
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.image_save))
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            MediaStorageHelper.shareFile(context, current.videoFile, "video/mp4", context.getString(R.string.chat_share))
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.chat_share))
                                    }
                                }
                            }
                        }
                    }

                    is VideoStudioStage.Error -> {
                        item {
                            QusaiErrorCard(
                                message = current.message,
                                onRetry = {
                                    if (current.recoverableScenes != null) viewModel.restoreRecoverableScenes()
                                    else viewModel.resetProject()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SceneEditorCard(
    scene: VideoSceneItem,
    isPortrait: Boolean,
    onCaptionChange: (String) -> Unit,
    onGenerateFrame: () -> Unit,
    onPickPhoto: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(50.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("مشهد ${scene.index}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                }
                Text(
                    text = when (scene.cameraMotion) {
                        "ZOOM_OUT" -> "حركة: إبعاد"
                        "PAN_LEFT" -> "حركة: يسار"
                        "PAN_RIGHT" -> "حركة: يمين"
                        else -> "حركة: تقريب"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isPortrait) 185.dp else 145.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                when {
                    scene.isGeneratingFrame -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.height(8.dp))
                            Text("جاري توليد المشهد…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    scene.bitmap != null -> {
                        Image(bitmap = scene.bitmap.asImageBitmap(), contentDescription = "مشهد ${scene.index}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    else -> {
                        Text("لا توجد صورة للمشهد بعد", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            OutlinedTextField(
                value = scene.captionAr,
                onValueChange = onCaptionChange,
                label = { Text("النص والتعليق الصوتي العربي") },
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onGenerateFrame, enabled = !scene.isGeneratingFrame, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Icon(if (scene.bitmap != null) Icons.Rounded.Refresh else Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (scene.bitmap != null) "إعادة توليد" else "توليد ذكي", maxLines = 1)
                }
                OutlinedButton(onClick = onPickPhoto, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.video_pick_photo), maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun LoopingVideoPlayer(
    videoFile: java.io.File,
    isPortrait: Boolean,
    modifier: Modifier = Modifier
) {
    var isPlaying by remember(videoFile) { mutableStateOf(true) }
    var videoViewRef by remember(videoFile) { mutableStateOf<VideoView?>(null) }

    Box(
        modifier = modifier
            .aspectRatio(if (isPortrait) 9f / 14f else 16f / 9f)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black)
            .clickable {
                val vv = videoViewRef ?: return@clickable
                if (vv.isPlaying) {
                    vv.pause()
                    isPlaying = false
                } else {
                    vv.start()
                    isPlaying = true
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoURI(Uri.fromFile(videoFile))
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        start()
                        isPlaying = true
                    }
                    videoViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (!isPlaying) {
            Box(
                modifier = Modifier.size(62.dp).clip(CircleShape).background(Color(0xAA090B12)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.cd_play_pause), tint = Color.White, modifier = Modifier.size(34.dp))
            }
        }
    }
}
