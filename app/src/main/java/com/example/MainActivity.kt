package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.StudyToolType
import com.example.ai.configureAppCheck
import com.example.auth.AuthScreen
import com.example.auth.signOutUser
import com.example.data.PreferencesManager
import com.example.data.cloud.CloudChatSession
import com.example.data.cloud.QusaiCloudRepository
import com.example.ui.navigation.QusaiTab
import com.example.ui.navigation.ROUTE_GALLERY
import com.example.ui.screens.chat.ChatScreen
import com.example.ui.screens.chat.ChatViewModel
import com.example.ui.screens.gallery.GalleryScreen
import com.example.ui.screens.gallery.GalleryViewModel
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.image.ImageStudioScreen
import com.example.ui.screens.image.ImageStudioViewModel
import com.example.ui.screens.tools.StudyToolsScreen
import com.example.ui.screens.tools.StudyToolsViewModel
import com.example.ui.screens.video.VideoStudioScreen
import com.example.ui.screens.video.VideoStudioViewModel
import com.example.ui.theme.QusaiAiTheme
import com.example.voice.ArabicTtsPlayer
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val prefs = PreferencesManager(applicationContext)

        setContent {
            val isDarkTheme by prefs.isDarkTheme.collectAsStateWithLifecycle(initialValue = true)
            val scope = rememberCoroutineScope()

            LaunchedEffect(isDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    }
                )
            }

            QusaiAiTheme(darkTheme = isDarkTheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                        DisposableEffect(Unit) {
                            val listener = FirebaseAuth.AuthStateListener { auth ->
                                currentUser = auth.currentUser
                            }
                            Firebase.auth.addAuthStateListener(listener)
                            onDispose { Firebase.auth.removeAuthStateListener(listener) }
                        }

                        if (currentUser == null) {
                            AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
                        } else {
                            val uid = currentUser!!.uid
                            val displayName = currentUser?.displayName ?: currentUser?.email?.substringBefore("@") ?: "مستخدم Qusai AI"
                            key(uid) {
                                QusaiAiApp(
                                    uid = uid,
                                    displayName = displayName,
                                    isDarkTheme = isDarkTheme,
                                    onToggleTheme = {
                                        scope.launch { prefs.toggleDarkTheme(isDarkTheme) }
                                    }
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
private fun QusaiAiApp(
    uid: String,
    displayName: String,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cloudRepo = remember(context) { QusaiCloudRepository(context) }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val ttsPlayer = remember(context) { ArabicTtsPlayer(context) }

    DisposableEffect(ttsPlayer) {
        onDispose { ttsPlayer.release() }
    }

    LaunchedEffect(uid) {
        cloudRepo.ensureUserProfile(displayName)
    }

    val chatViewModel: ChatViewModel = viewModel(
        key = "chat_$uid",
        factory = ChatViewModel.provideFactory(context, uid, cloudRepo)
    )
    val toolsViewModel: StudyToolsViewModel = viewModel(
        key = "tools_$uid",
        factory = StudyToolsViewModel.provideFactory(context, uid, cloudRepo)
    )
    val imageViewModel: ImageStudioViewModel = viewModel(
        key = "image_$uid",
        factory = ImageStudioViewModel.provideFactory(context, cloudRepo)
    )
    val videoViewModel: VideoStudioViewModel = viewModel(
        key = "video_$uid",
        factory = VideoStudioViewModel.provideFactory(context, cloudRepo)
    )
    val galleryViewModel: GalleryViewModel = viewModel(
        key = "gallery_$uid",
        factory = GalleryViewModel.provideFactory(context, uid, cloudRepo)
    )

    val recentCreations by galleryViewModel.recentCreations.collectAsStateWithLifecycle()
    val sessions by chatViewModel.sessions.collectAsStateWithLifecycle()
    val studyNotes by toolsViewModel.savedNotes.collectAsStateWithLifecycle()

    var currentRoute by remember { mutableStateOf(QusaiTab.HOME.route) }
    var previousTabRoute by remember { mutableStateOf(QusaiTab.HOME.route) }

    var pendingChatPrompt by remember { mutableStateOf<String?>(null) }
    var pendingChatMode by remember { mutableStateOf<String?>(null) }
    var pendingTool by remember { mutableStateOf<StudyToolType?>(null) }
    var pendingImagePrompt by remember { mutableStateOf<String?>(null) }
    var pendingVideoPrompt by remember { mutableStateOf<String?>(null) }

    fun navigateToTab(tab: QusaiTab) {
        ttsPlayer.stop()
        previousTabRoute = tab.route
        currentRoute = tab.route
    }

    val handleSignOut: () -> Unit = {
        ttsPlayer.stop()
        signOutUser(credentialManager, scope)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        if (useRail) {
            Row(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                if (currentRoute != ROUTE_GALLERY) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        QusaiTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    QusaiRouteContent(
                        currentRoute = currentRoute,
                        recentCreations = recentCreations,
                        sessions = sessions,
                        studyNotes = studyNotes,
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = onToggleTheme,
                        onSignOut = handleSignOut,
                        chatViewModel = chatViewModel,
                        toolsViewModel = toolsViewModel,
                        imageViewModel = imageViewModel,
                        videoViewModel = videoViewModel,
                        galleryViewModel = galleryViewModel,
                        ttsPlayer = ttsPlayer,
                        pendingChatPrompt = pendingChatPrompt,
                        pendingChatMode = pendingChatMode,
                        pendingTool = pendingTool,
                        pendingImagePrompt = pendingImagePrompt,
                        pendingVideoPrompt = pendingVideoPrompt,
                        onConsumeChatPrompt = { pendingChatPrompt = null; pendingChatMode = null },
                        onConsumeTool = { pendingTool = null },
                        onConsumeImagePrompt = { pendingImagePrompt = null },
                        onConsumeVideoPrompt = { pendingVideoPrompt = null },
                        onNavigateToTab = ::navigateToTab,
                        onLaunchResearch = {
                            pendingChatPrompt = it
                            pendingChatMode = "RESEARCH"
                            navigateToTab(QusaiTab.CHAT)
                        },
                        onLaunchTool = {
                            pendingTool = it
                            navigateToTab(QusaiTab.TOOLS)
                        },
                        onSelectSession = { sess ->
                            chatViewModel.selectSession(sess)
                            navigateToTab(QusaiTab.CHAT)
                        },
                        onOpenGallery = { currentRoute = ROUTE_GALLERY },
                        onBackFromGallery = { currentRoute = previousTabRoute }
                    )
                }
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (currentRoute != ROUTE_GALLERY) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            QusaiTab.entries.forEach { tab ->
                                val selected = currentRoute == tab.route
                                val accentColor = when (tab) {
                                    QusaiTab.IMAGES -> MaterialTheme.colorScheme.tertiary
                                    QusaiTab.VIDEO -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.primary
                                }
                                val pillColor = when (tab) {
                                    QusaiTab.IMAGES -> MaterialTheme.colorScheme.tertiaryContainer
                                    QusaiTab.VIDEO -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.primaryContainer
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = accentColor,
                                        selectedTextColor = accentColor,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        indicatorColor = pillColor
                                    ),
                                    modifier = Modifier.testTag("nav_${tab.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    QusaiRouteContent(
                        currentRoute = currentRoute,
                        recentCreations = recentCreations,
                        sessions = sessions,
                        studyNotes = studyNotes,
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = onToggleTheme,
                        onSignOut = handleSignOut,
                        chatViewModel = chatViewModel,
                        toolsViewModel = toolsViewModel,
                        imageViewModel = imageViewModel,
                        videoViewModel = videoViewModel,
                        galleryViewModel = galleryViewModel,
                        ttsPlayer = ttsPlayer,
                        pendingChatPrompt = pendingChatPrompt,
                        pendingChatMode = pendingChatMode,
                        pendingTool = pendingTool,
                        pendingImagePrompt = pendingImagePrompt,
                        pendingVideoPrompt = pendingVideoPrompt,
                        onConsumeChatPrompt = { pendingChatPrompt = null; pendingChatMode = null },
                        onConsumeTool = { pendingTool = null },
                        onConsumeImagePrompt = { pendingImagePrompt = null },
                        onConsumeVideoPrompt = { pendingVideoPrompt = null },
                        onNavigateToTab = ::navigateToTab,
                        onLaunchResearch = {
                            pendingChatPrompt = it
                            pendingChatMode = "RESEARCH"
                            navigateToTab(QusaiTab.CHAT)
                        },
                        onLaunchTool = {
                            pendingTool = it
                            navigateToTab(QusaiTab.TOOLS)
                        },
                        onSelectSession = { sess ->
                            chatViewModel.selectSession(sess)
                            navigateToTab(QusaiTab.CHAT)
                        },
                        onOpenGallery = { currentRoute = ROUTE_GALLERY },
                        onBackFromGallery = { currentRoute = previousTabRoute }
                    )
                }
            }
        }
    }
}

@Composable
private fun QusaiRouteContent(
    currentRoute: String,
    recentCreations: List<com.example.data.cloud.CloudCreationMeta>,
    sessions: List<CloudChatSession>,
    studyNotes: List<com.example.data.cloud.CloudStudyNote>,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onSignOut: () -> Unit,
    chatViewModel: ChatViewModel,
    toolsViewModel: StudyToolsViewModel,
    imageViewModel: ImageStudioViewModel,
    videoViewModel: VideoStudioViewModel,
    galleryViewModel: GalleryViewModel,
    ttsPlayer: ArabicTtsPlayer,
    pendingChatPrompt: String?,
    pendingChatMode: String?,
    pendingTool: StudyToolType?,
    pendingImagePrompt: String?,
    pendingVideoPrompt: String?,
    onConsumeChatPrompt: () -> Unit,
    onConsumeTool: () -> Unit,
    onConsumeImagePrompt: () -> Unit,
    onConsumeVideoPrompt: () -> Unit,
    onNavigateToTab: (QusaiTab) -> Unit,
    onLaunchResearch: (String) -> Unit,
    onLaunchTool: (StudyToolType) -> Unit,
    onSelectSession: (CloudChatSession) -> Unit,
    onOpenGallery: () -> Unit,
    onBackFromGallery: () -> Unit
) {
    Crossfade(targetState = currentRoute, label = "qusai_route") { route ->
        when (route) {
            QusaiTab.HOME.route -> HomeScreen(
                recentCreations = recentCreations,
                sessions = sessions,
                studyNotes = studyNotes,
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme,
                onSignOut = onSignOut,
                onNavigateToTab = onNavigateToTab,
                onLaunchResearchWithPrompt = onLaunchResearch,
                onLaunchTool = onLaunchTool,
                onSelectSession = onSelectSession,
                onOpenGallery = onOpenGallery
            )
            QusaiTab.CHAT.route -> ChatScreen(
                viewModel = chatViewModel,
                ttsPlayer = ttsPlayer,
                initialPrompt = pendingChatPrompt,
                initialMode = pendingChatMode,
                onConsumeInitialPrompt = onConsumeChatPrompt
            )
            QusaiTab.TOOLS.route -> StudyToolsScreen(
                viewModel = toolsViewModel,
                ttsPlayer = ttsPlayer,
                initialTool = pendingTool,
                onConsumeInitialTool = onConsumeTool
            )
            QusaiTab.IMAGES.route -> ImageStudioScreen(
                viewModel = imageViewModel,
                initialPrompt = pendingImagePrompt,
                onConsumeInitialPrompt = onConsumeImagePrompt
            )
            QusaiTab.VIDEO.route -> VideoStudioScreen(
                viewModel = videoViewModel,
                initialPrompt = pendingVideoPrompt,
                onConsumeInitialPrompt = onConsumeVideoPrompt
            )
            ROUTE_GALLERY -> GalleryScreen(
                viewModel = galleryViewModel,
                onBack = onBackFromGallery
            )
        }
    }
}
