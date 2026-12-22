package com.example.ui.navigation

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navigation
import com.example.ui.components.AppRoot
import com.example.ui.screens.auth.LoginScreen
import com.example.ui.screens.auth.SignUpScreen
import com.example.ui.screens.auth.WelcomeScreen
import com.example.ui.screens.builder.BuilderViewModel
import com.example.ui.screens.builder.SparkBuilderScreen
import com.example.ui.screens.main.ChatSidebarDrawer
import com.example.ui.screens.main.ChatViewModel
import com.example.ui.screens.main.GuestSignInBottomSheet
import com.example.ui.screens.main.MainScreen
import com.example.ui.screens.main.ScreenshotAssistantPopup
import com.example.ui.screens.main.SidebarArea
import com.example.ui.screens.main.resolveUserDisplayName
import android.net.Uri
import com.example.data.account.ProfilePhotoStorage
import com.example.ui.screens.splash.LocalSparkAnimatedVisibilityScope
import com.example.util.AppStartPreferences
import com.example.util.ScreenshotDetectionManager
import com.example.util.UiPrefs
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import java.io.File

object SparkDestinations {
    // Auth Graph Destinations
    object Auth {
        const val GRAPH_ROUTE = "auth_graph"
        const val WELCOME = "auth_welcome"
        const val LOGIN = "auth_login"
        const val SIGN_UP = "auth_signup"
    }

    // Main Graph Destinations
    object Main {
        const val GRAPH_ROUTE = "main_graph"
        const val MAIN_SCREEN = "main_screen"
        const val MAIN_SCREEN_WITH_CHAT_ID = "main_screen?chatId={chatId}"
        fun route(chatId: String? = null): String =
            if (!chatId.isNullOrBlank()) "main_screen?chatId=$chatId" else MAIN_SCREEN
    }

    object Chat {
        const val ROUTE = "chat?chatId={chatId}"
        fun route(chatId: String? = null): String =
            if (!chatId.isNullOrBlank()) "chat?chatId=$chatId" else "chat"
    }

    // Top-level Spark Builder Destination (PART A: route builder/{projectId})
    object Builder {
        const val ROUTE = "builder/{projectId}"
        fun route(projectId: String = "default"): String =
            "builder/${projectId.ifBlank { "default" }}"
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SparkNavGraph(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    startDestination: String? = null
) {
    val context = LocalContext.current

    // Resolve initial tab for MainScreen without any flash of Home on normal launches
    var initialMainTab by rememberSaveable {
        mutableStateOf(AppStartPreferences.resolveNormalStartTab(context))
    }
    var shouldLoadLastChatOnStart by rememberSaveable {
        mutableStateOf(AppStartPreferences.shouldOpenLastChatOnStart(context))
    }

    // Auto-login check: if a Firebase user is already signed in, open MainScreen directly on Chat (or configured start_screen)
    val resolvedStartDestination = remember(startDestination) {
        if (startDestination != null) {
            startDestination
        } else {
            val hasUser = try {
                Firebase.auth.currentUser != null
            } catch (_: Exception) {
                false
            }
            if (hasUser) {
                AppStartPreferences.markFirstHomeShown(context)
                initialMainTab = AppStartPreferences.resolveNormalStartTab(context)
                shouldLoadLastChatOnStart = AppStartPreferences.shouldOpenLastChatOnStart(context)
                SparkDestinations.Main.GRAPH_ROUTE
            } else {
                SparkDestinations.Auth.GRAPH_ROUTE
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = resolvedStartDestination,
        modifier = modifier,
        enterTransition = { fadeIn(animationSpec = tween(280)) },
        exitTransition = { fadeOut(animationSpec = tween(250)) },
        popEnterTransition = { fadeIn(animationSpec = tween(280)) },
        popExitTransition = { fadeOut(animationSpec = tween(250)) }
    ) {
        // -----------------------------------------------------------
        // Auth Graph: Welcome -> Login <-> SignUp
        // -----------------------------------------------------------
        navigation(
            route = SparkDestinations.Auth.GRAPH_ROUTE,
            startDestination = SparkDestinations.Auth.WELCOME
        ) {
            composable(route = SparkDestinations.Auth.WELCOME) {
                WelcomeScreen(
                    onNavigateToSignUp = {
                        navController.navigate(SparkDestinations.Auth.SIGN_UP)
                    },
                    onNavigateToLogin = {
                        navController.navigate(SparkDestinations.Auth.LOGIN)
                    },
                    onContinueToMain = {
                        // First guest entry opens Home once (first_home_shown); every later guest entry opens Chat
                        initialMainTab = AppStartPreferences.consumeSignUpOrFirstGuestTab(context)
                        shouldLoadLastChatOnStart = AppStartPreferences.shouldOpenLastChatOnStart(context)
                        navController.navigate(SparkDestinations.Main.GRAPH_ROUTE) {
                            popUpTo(SparkDestinations.Auth.GRAPH_ROUTE) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(route = SparkDestinations.Auth.LOGIN) {
                AppRoot(
                    appContent = {
                        LoginScreen(
                            onNavigateToSignUp = {
                                navController.navigate(SparkDestinations.Auth.SIGN_UP) {
                                    popUpTo(SparkDestinations.Auth.LOGIN) { inclusive = true }
                                }
                            },
                            onLoginSuccess = {
                                AppStartPreferences.markFirstHomeShown(context)
                                initialMainTab = AppStartPreferences.resolveNormalStartTab(context)
                                shouldLoadLastChatOnStart = AppStartPreferences.shouldOpenLastChatOnStart(context)
                                navController.navigate(SparkDestinations.Main.GRAPH_ROUTE) {
                                    popUpTo(SparkDestinations.Auth.GRAPH_ROUTE) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            onNavigateBack = {
                                navController.popBackStack()
                            }
                        )
                    }
                )
            }

            composable(route = SparkDestinations.Auth.SIGN_UP) {
                AppRoot(
                    appContent = {
                        SignUpScreen(
                            onNavigateToLogin = {
                                navController.navigate(SparkDestinations.Auth.LOGIN) {
                                    popUpTo(SparkDestinations.Auth.SIGN_UP) { inclusive = true }
                                }
                            },
                            onSignUpSuccess = {
                                initialMainTab = AppStartPreferences.consumeSignUpOrFirstGuestTab(context)
                                shouldLoadLastChatOnStart = AppStartPreferences.shouldOpenLastChatOnStart(context)
                                navController.navigate(SparkDestinations.Main.GRAPH_ROUTE) {
                                    popUpTo(SparkDestinations.Auth.GRAPH_ROUTE) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            onNavigateBack = {
                                navController.popBackStack()
                            }
                        )
                    }
                )
            }
        }

        // -----------------------------------------------------------
        // Main Graph: MainScreen (Home, Chat, Explore + Floating Bar)
        // -----------------------------------------------------------
        navigation(
            route = SparkDestinations.Main.GRAPH_ROUTE,
            startDestination = SparkDestinations.Main.MAIN_SCREEN_WITH_CHAT_ID
        ) {
            composable(
                route = SparkDestinations.Main.MAIN_SCREEN_WITH_CHAT_ID,
                arguments = listOf(
                    navArgument("chatId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { backStackEntry ->
                val routeChatId = backStackEntry.arguments?.getString("chatId")
                CompositionLocalProvider(LocalSparkAnimatedVisibilityScope provides this) {
                    MainScreen(
                        initialTab = if (!routeChatId.isNullOrBlank()) com.example.ui.screens.main.MainTab.CHAT else initialMainTab,
                        initialChatId = routeChatId,
                        shouldLoadLastChatOnStart = shouldLoadLastChatOnStart,
                        onOpenSparkBuilder = { projectId ->
                            navController.navigate(SparkDestinations.Builder.route(projectId)) {
                                launchSingleTop = true
                            }
                        }
                    )
                }
            }
        }

        // -----------------------------------------------------------
        // PART A & PART F: Top-level Spark Builder Destination (route builder/{projectId})
        // Separate screen outside Explore and MainScreen; light glass theme for sidebar,
        // popovers, and screenshot popup while Builder is open.
        // -----------------------------------------------------------
        composable(
            route = SparkDestinations.Builder.ROUTE,
            arguments = listOf(
                navArgument("projectId") {
                    type = NavType.StringType
                    defaultValue = "default"
                }
            )
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId") ?: "default"
            val activity = androidx.activity.compose.LocalActivity.current as? ComponentActivity
            val chatViewModel: ChatViewModel = if (activity != null) viewModel(activity) else viewModel()
            val builderViewModel: BuilderViewModel = if (activity != null) viewModel(activity) else viewModel()

            LaunchedEffect(context) {
                chatViewModel.initializeSessionSync(context)
                builderViewModel.initialize(context, projectId)
            }

            val sessions by chatViewModel.sessions.collectAsStateWithLifecycle()
            val currentSessionId by chatViewModel.currentSessionId.collectAsStateWithLifecycle()
            val pinnedSessionIds by chatViewModel.pinnedSessionIds.collectAsStateWithLifecycle()
            val pendingUndoSession by chatViewModel.pendingUndoSession.collectAsStateWithLifecycle()
            val isGenerating by chatViewModel.isGenerating.collectAsStateWithLifecycle()
            val hasPendingWrites by chatViewModel.hasPendingWrites.collectAsStateWithLifecycle()
            val builderProjects by builderViewModel.projects.collectAsStateWithLifecycle()
            val currentBuilderProject by builderViewModel.currentProject.collectAsStateWithLifecycle()
            val currentScreenshotEvent by ScreenshotDetectionManager.currentEvent.collectAsStateWithLifecycle()

            var isBuilderSidebarOpen by rememberSaveable { mutableStateOf(false) }
            var builderSidebarOpenProgress by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
            var showBuilderGuestSignInSheet by remember { mutableStateOf(false) }

            var authRefreshTick by remember { mutableIntStateOf(0) }
            var currentUser by remember {
                mutableStateOf(
                    try {
                        Firebase.auth.currentUser
                    } catch (_: Exception) {
                        null
                    }
                )
            }

            DisposableEffect(Unit) {
                val authInstance = try {
                    Firebase.auth
                } catch (_: Exception) {
                    null
                }
                val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                    currentUser = firebaseAuth.currentUser
                    authRefreshTick++
                    chatViewModel.initializeSessionSync(context)
                }
                authInstance?.addAuthStateListener(listener)
                onDispose {
                    authInstance?.removeAuthStateListener(listener)
                }
            }

            val uiPrefsState by UiPrefs.stateFlow.collectAsStateWithLifecycle()
            val customAvatarPath by ProfilePhotoStorage.customAvatarPath.collectAsStateWithLifecycle()

            LaunchedEffect(currentUser?.uid, context) {
                ProfilePhotoStorage.refreshForCurrentUser(context)
            }

            val builderCards = com.example.ui.sharing.rememberShareCardController(currentUser?.uid)
            androidx.compose.runtime.DisposableEffect(Unit) {
                ScreenshotDetectionManager.setMainScreenActive(true)
                onDispose { ScreenshotDetectionManager.setMainScreenActive(false) }
            }
            val isGuest = remember(currentUser, authRefreshTick) {
                currentUser == null || currentUser?.isAnonymous == true
            }
            val baseFirstName = remember(currentUser, authRefreshTick) {
                resolveUserDisplayName(currentUser)
            }
            val firstName = remember(baseFirstName, uiPrefsState.displayNameOverride) {
                uiPrefsState.displayNameOverride.trim().split(" ").firstOrNull()
                    ?.takeIf { it.isNotBlank() } ?: baseFirstName
            }
            val userEmail = remember(currentUser, authRefreshTick) {
                currentUser?.email.orEmpty()
            }
            val googlePhotoUrl = remember(currentUser, authRefreshTick) {
                currentUser?.photoUrl?.toString()
            }
            val photoUrl = remember(customAvatarPath, googlePhotoUrl) {
                val customFile = customAvatarPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
                if (customFile != null) Uri.fromFile(customFile).toString() else googlePhotoUrl
            }
            val initialLetter = remember(firstName) {
                firstName.firstOrNull()?.uppercaseChar()?.toString() ?: "S"
            }

            // Keep status & navigation bar icons dark while Builder is open
            val view = LocalView.current
            LaunchedEffect(view) {
                val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = true
                insetsController.isAppearanceLightNavigationBars = true
            }

            BackHandler(enabled = isBuilderSidebarOpen) {
                isBuilderSidebarOpen = false
            }

            CompositionLocalProvider(LocalSparkAnimatedVisibilityScope provides this) {
                AppRoot(
                    modifier = Modifier.fillMaxSize(),
                    hasExternalSheetOrSidebar = isBuilderSidebarOpen || builderSidebarOpenProgress > 0.01f || showBuilderGuestSignInSheet,
                    sidebarOpenProgress = builderSidebarOpenProgress,
                    isLightOverlayTheme = true,
                    appContent = {
                        SparkBuilderScreen(
                            initialProjectId = projectId,
                            onClose = {
                                navController.popBackStack()
                            },
                            onOpenSidebar = {
                                isBuilderSidebarOpen = true
                            },
                            viewModel = builderViewModel
                        )
                    },
                    overlayHostContent = {
                        // PART D & PART F: Shared AppSidebar defaulting to Builds in light glass variant
                        ChatSidebarDrawer(
                            isOpen = isBuilderSidebarOpen,
                            sessions = sessions,
                            currentSessionId = currentSessionId,
                            pinnedSessionIds = pinnedSessionIds,
                            pendingUndoSession = pendingUndoSession,
                            isGuest = isGuest,
                            userDisplayName = firstName,
                            userEmail = userEmail,
                            userPhotoUrl = photoUrl,
                            userInitial = initialLetter,
                            onClose = { isBuilderSidebarOpen = false },
                            onOpen = { isBuilderSidebarOpen = true },
                            onOpenProgressChanged = { builderSidebarOpenProgress = it },
                            onNewChatClick = {
                                chatViewModel.resetChat()
                                navController.popBackStack()
                            },
                            onSelectSession = { sessionId ->
                                chatViewModel.selectSession(sessionId, context)
                                navController.popBackStack()
                            },
                            onDeleteSession = { sessionId ->
                                chatViewModel.deleteSession(sessionId, context)
                            },
                            onUndoDelete = {
                                chatViewModel.undoDeleteSession(context)
                            },
                            onTogglePinSession = { sessionId ->
                                chatViewModel.togglePinSession(sessionId, context)
                            },
                            onRenameSession = { sessionId, newTitle ->
                                chatViewModel.renameSession(sessionId, newTitle, context)
                            },
                            onLazyRegenerateTitle = { session ->
                                chatViewModel.lazyRegenerateTitleIfNeeded(session, context)
                            },
                            onExportSession = { sessionId ->
                                chatViewModel.exportSessionById(sessionId, context)
                            },
                            onShareSession = { sessionId ->
                                chatViewModel.shareSessionById(sessionId, context)
                            },
                            onSignInClick = {
                                showBuilderGuestSignInSheet = true
                            },
                            onNavigateHome = {
                                navController.popBackStack()
                            },
                            onNavigateAccount = {
                                navController.popBackStack()
                            },
                            initialArea = SidebarArea.BUILDS,
                            isLightTheme = true,
                            builderProjects = builderProjects,
                            currentProjectId = currentBuilderProject.id,
                            isGenerating = isGenerating,
                            hasPendingWrites = hasPendingWrites,
                            onNewBuildClick = {
                                builderViewModel.createNewProject("Untitled Build")
                            },
                            onSelectBuild = { selectedProjectId ->
                                builderViewModel.selectProject(selectedProjectId)
                            },
                            onRenameBuild = { targetId, newTitle ->
                                builderViewModel.renameProjectById(targetId, newTitle)
                            },
                            onDuplicateBuild = { targetId ->
                                builderViewModel.duplicateProjectById(targetId)
                            },
                            onDeleteBuild = { targetId ->
                                builderViewModel.deleteProjectById(targetId)
                            },
                            onSelectTemplate = { templateName, prompt ->
                                builderViewModel.createNewBuildWithTemplate(
                                    context = context,
                                    templateName = templateName,
                                    prompt = prompt
                                )
                            }
                        )

                        if (showBuilderGuestSignInSheet) {
                            GuestSignInBottomSheet(
                                onDismiss = { showBuilderGuestSignInSheet = false },
                                onSignInSuccess = {
                                    showBuilderGuestSignInSheet = false
                                    currentUser = try {
                                        Firebase.auth.currentUser
                                    } catch (_: Exception) {
                                        null
                                    }
                                    authRefreshTick++
                                    chatViewModel.initializeSessionSync(context)
                                },
                                onStatusMessage = { msg ->
                                    builderViewModel.showToast(msg)
                                }
                            )
                        }

                        com.example.ui.sharing.SparkShareCardEditor(builderCards)
                        ScreenshotAssistantPopup(
                            event = currentScreenshotEvent?.takeIf { builderCards.selected == null },
                            onDismiss = { ScreenshotDetectionManager.dismissPopup() },
                            onCard = { builderCards.open(it.uri) }
                        )
                    }
                )
            }
        }
    }
}
