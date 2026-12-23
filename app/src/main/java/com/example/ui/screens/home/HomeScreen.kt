package com.example.ui.screens.home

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ai.StudyToolType
import com.example.data.cloud.CloudChatSession
import com.example.data.cloud.CloudCreationMeta
import com.example.data.cloud.CloudStudyNote
import com.example.ui.components.QusaiBrandBadge
import com.example.ui.navigation.QusaiTab
import java.io.File

@Composable
fun HomeScreen(
    recentCreations: List<CloudCreationMeta>,
    sessions: List<CloudChatSession>,
    studyNotes: List<CloudStudyNote>,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onSignOut: () -> Unit,
    onNavigateToTab: (QusaiTab) -> Unit,
    onLaunchResearchWithPrompt: (String) -> Unit,
    onLaunchTool: (StudyToolType) -> Unit,
    onSelectSession: (CloudChatSession) -> Unit,
    onOpenGallery: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val trimmedQuery = searchQuery.trim()

    val matchingSessions = remember(sessions, trimmedQuery) {
        if (trimmedQuery.isEmpty()) emptyList()
        else sessions.filter { it.title.contains(trimmedQuery, ignoreCase = true) }.take(3)
    }
    val matchingNotes = remember(studyNotes, trimmedQuery) {
        if (trimmedQuery.isEmpty()) emptyList()
        else studyNotes.filter {
            it.title.contains(trimmedQuery, ignoreCase = true) ||
                it.outputText.contains(trimmedQuery, ignoreCase = true)
        }.take(3)
    }
    val matchingCreations = remember(recentCreations, trimmedQuery) {
        if (trimmedQuery.isEmpty()) emptyList()
        else recentCreations.filter {
            it.title.contains(trimmedQuery, ignoreCase = true) ||
                it.prompt.contains(trimmedQuery, ignoreCase = true)
        }.take(3)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceContainerLowest,
                        MaterialTheme.colorScheme.background
                    )
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QusaiBrandBadge()
                    Row {
                        IconButton(onClick = onOpenGallery, modifier = Modifier.testTag("home_gallery_button")) {
                            Icon(Icons.Rounded.Collections, contentDescription = stringResource(R.string.nav_gallery))
                        }
                        IconButton(onClick = onToggleTheme, modifier = Modifier.testTag("theme_toggle_button")) {
                            Icon(
                                imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = stringResource(R.string.cd_theme_toggle),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                        IconButton(onClick = onSignOut, modifier = Modifier.testTag("sign_out_button")) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "تسجيل الخروج",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Unified Global Search & Study Research Bar
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = "ابحث في دروسك ومحادثاتك أو اسأل Qusai AI…",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (trimmedQuery.isNotEmpty()) {
                                        onLaunchResearchWithPrompt(trimmedQuery)
                                        searchQuery = ""
                                    }
                                }
                            ),
                            modifier = Modifier.weight(1f).testTag("home_search_input")
                        )
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "مسح")
                            }
                        }
                    }
                }
            }

            // Live Search Results Dropdown
            item {
                AnimatedVisibility(visible = trimmedQuery.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onLaunchResearchWithPrompt(trimmedQuery)
                                        searchQuery = ""
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        text = "ابحث دراسياً عن: \"$trimmedQuery\"",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            matchingSessions.forEach { sess ->
                                SearchResultRow("محادثة", sess.title) {
                                    onSelectSession(sess)
                                    searchQuery = ""
                                }
                            }
                            matchingNotes.forEach { note ->
                                SearchResultRow("ملاحظة", note.title) {
                                    onNavigateToTab(QusaiTab.TOOLS)
                                    searchQuery = ""
                                }
                            }
                            matchingCreations.forEach { cr ->
                                SearchResultRow(if (cr.mediaType == "VIDEO") "فيديو" else "صورة", cr.title) {
                                    onOpenGallery()
                                    searchQuery = ""
                                }
                            }
                        }
                    }
                }
            }

            // Hero Study Banner
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth().height(186.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_hero_qusai),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier.fillMaxSize().background(
                                Brush.horizontalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color(0xCC090B12),
                                        0.6f to Color(0x99090B12),
                                        1.0f to Color(0x33090B12)
                                    )
                                )
                            )
                        )
                        Column(
                            modifier = Modifier.fillMaxSize().padding(18.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50.dp),
                                color = Color(0xB30C3444),
                                border = BorderStroke(1.dp, Color(0x9922D3EE))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.MenuBook, contentDescription = null, tint = Color(0xFF22D3EE), modifier = Modifier.size(14.dp))
                                    Text("مساعد الدراسة والبحث الذكي", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9DF0FF))
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "افهم، ابحث، واصنع محتواك بذكاء",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color(0xFFF4F6FC),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "دعم عربي صوتي كامل • مزامنة سحابية • فيديو MP4 ناطق",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFD5DDF2)
                                )
                            }
                        }
                    }
                }
            }

            // Quick Study Tools Row
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("أدوات سريعة للدراسة والإنتاجية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item { ToolShortcutChip("ترجمة", Icons.Rounded.Translate) { onLaunchTool(StudyToolType.TRANSLATE) } }
                        item { ToolShortcutChip("برمجة", Icons.Rounded.Code) { onLaunchTool(StudyToolType.CODE) } }
                        item { ToolShortcutChip("تلخيص", Icons.Rounded.Summarize) { onLaunchTool(StudyToolType.SUMMARIZE) } }
                        item { ToolShortcutChip("شرح درس", Icons.Rounded.MenuBook) { onLaunchTool(StudyToolType.EXPLAIN) } }
                        item { ToolShortcutChip("بطاقات مراجعة", Icons.Rounded.Quiz) { onLaunchTool(StudyToolType.FLASHCARDS) } }
                    }
                }
            }

            // Main Studios Grid
            item {
                Text("الاستوديوهات الذكية", style = MaterialTheme.typography.titleLarge)
            }

            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onNavigateToTab(QusaiTab.CHAT) }
                        .testTag("home_card_chat")
                ) {
                    Row(modifier = Modifier.fillMaxWidth().height(126.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1.25f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text("البحث والدردشة الصوتية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "بحث دراسي منظّم، إدخال صوتي عربي، وقراءة الردود بصوت واضح",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                        Image(
                            painter = painterResource(id = R.drawable.img_card_chat_ai),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(0.95f).fillMaxSize()
                        )
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioCard(
                        title = "توليد الصور",
                        desc = "رسوم تعليمية ولوحات فنية عالية الدقة",
                        imageRes = R.drawable.img_card_image_studio,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        onClick = { onNavigateToTab(QusaiTab.IMAGES) },
                        modifier = Modifier.weight(1f).testTag("home_card_image")
                    )
                    StudioCard(
                        title = "فيديو MP4 ناطق",
                        desc = "سيناريو ذكي + تعليق صوتي عربي تلقائي",
                        imageRes = R.drawable.img_card_video_studio,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = { onNavigateToTab(QusaiTab.VIDEO) },
                        modifier = Modifier.weight(1f).testTag("home_card_video")
                    )
                }
            }

            // Recent Creations
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("أحدث إبداعاتك المتزامنة", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onOpenGallery) {
                            Text("عرض الكل", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (recentCreations.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "ستظهر هنا كل الصور والفيديوهات التي تنشئها داخل Qusai AI.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(recentCreations, key = { it.id }) { item ->
                                val previewFile = File(item.localThumbnailPath ?: item.localFilePath)
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.width(126.dp).clip(RoundedCornerShape(16.dp)).clickable { onOpenGallery() }
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                                        if (previewFile.exists()) {
                                            AsyncImage(
                                                model = previewFile,
                                                contentDescription = item.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        if (item.mediaType == "VIDEO") {
                                            Box(
                                                modifier = Modifier.align(Alignment.Center).size(34.dp).clip(CircleShape).background(Color(0xBB090B12)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(tag: String, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(text = tag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ToolShortcutChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun StudioCard(
    title: String,
    desc: String,
    imageRes: Int,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = modifier.clip(RoundedCornerShape(22.dp)).clickable(onClick = onClick)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(98.dp)) {
                Image(painter = painterResource(id = imageRes), contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainer))))
            }
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("فتح", style = MaterialTheme.typography.labelMedium, color = accentColor)
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
