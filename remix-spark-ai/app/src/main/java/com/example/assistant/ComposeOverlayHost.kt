package com.example.assistant

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Provides LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner,
 * HasDefaultViewModelProviderFactory, and OnBackPressedDispatcherOwner for any
 * non-Activity window or overlay (e.g., VoiceInteractionSession, WindowManager bubble).
 */
class OverlayOwners(
    context: Context,
    private val onDismissFallback: () -> Unit
) : LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner,
    HasDefaultViewModelProviderFactory,
    OnBackPressedDispatcherOwner {

    private val appContext = context.applicationContext
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    override val onBackPressedDispatcher: OnBackPressedDispatcher =
        OnBackPressedDispatcher {
            onDismissFallback()
        }

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory by lazy {
        val app = appContext as? Application
        if (app != null) {
            SavedStateViewModelFactory(app, this)
        } else {
            ViewModelProvider.NewInstanceFactory()
        }
    }

    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras().apply {
            (appContext as? Application)?.let { app ->
                set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app)
            }
            set(androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY, this@OverlayOwners)
            set(androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY, this@OverlayOwners)
        }

    init {
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null as Bundle?)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    fun install(view: View, extraRoots: List<View?> = emptyList()) {
        val targets = linkedSetOf<View>()
        targets.add(view)
        var parent = view.parent
        while (parent is View) {
            targets.add(parent)
            parent = parent.parent
        }
        view.rootView?.let { targets.add(it) }
        extraRoots.filterNotNull().forEach { root ->
            targets.add(root)
            root.rootView?.let { targets.add(it) }
        }
        for (target in targets) {
            target.setViewTreeLifecycleOwner(this)
            target.setViewTreeSavedStateRegistryOwner(this)
            target.setViewTreeViewModelStoreOwner(this)
            target.setViewTreeOnBackPressedDispatcherOwner(this)
        }
    }

    fun moveToStartedResumed() {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.INITIALIZED)) {
            lifecycleRegistry.currentState = Lifecycle.State.STARTED
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }
    }

    fun moveToStopped() {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
        }
    }

    fun moveToDestroyed() {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        store.clear()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    }
}

/**
 * Shared Compose host for VoiceInteractionSession and any WindowManager overlay.
 * Installs all four ViewTree owners BEFORE calling setContent, provides them via
 * CompositionLocalProvider, intercepts hardware BACK keys, and disposes cleanly.
 */
class ComposeOverlayHost(
    private val context: Context,
    private val onDismiss: () -> Unit
) {
    val owners: OverlayOwners = OverlayOwners(
        context = context,
        onDismissFallback = onDismiss
    )

    private var rootFrame: FrameLayout? = null
    private var composeView: ComposeView? = null
    private var isDestroyed = false

    val view: View?
        get() = rootFrame

    val innerComposeView: ComposeView?
        get() = composeView

    fun createView(
        extraRootViews: List<View?> = emptyList(),
        content: @Composable (OverlayOwners) -> Unit
    ): View {
        val existingFrame = rootFrame
        val existingCompose = composeView
        if (existingFrame != null && existingCompose != null && !isDestroyed) {
            owners.install(existingCompose, extraRootViews + existingFrame)
            return existingFrame
        }

        val container = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
                if (event != null && event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                        owners.onBackPressedDispatcher.onBackPressed()
                    }
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isFocusable = true
            isFocusableInTouchMode = true
        }

        val cv = ComposeView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        }

        container.addView(cv)

        // Install all 4 ViewTree owners on ComposeView AND container/window decor BEFORE setContent
        owners.install(cv, extraRootViews + container)

        cv.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (!isDestroyed) {
                    owners.install(v, extraRootViews + container + v.rootView)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                // Handled by onHide / onDestroy
            }
        })

        cv.setContent {
            CompositionLocalProvider(
                LocalLifecycleOwner provides owners,
                LocalSavedStateRegistryOwner provides owners,
                androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides owners,
                LocalOnBackPressedDispatcherOwner provides owners
            ) {
                content(owners)
            }
        }

        rootFrame = container
        composeView = cv
        return container
    }

    fun reinstallOwners(extraRootViews: List<View?> = emptyList()) {
        val cv = composeView ?: return
        owners.install(cv, extraRootViews + rootFrame)
    }

    fun onShow(extraRootViews: List<View?> = emptyList()) {
        if (isDestroyed) return
        reinstallOwners(extraRootViews)
        owners.moveToStartedResumed()
        rootFrame?.requestFocus()
    }

    fun onHide() {
        if (isDestroyed) return
        owners.moveToStopped()
    }

    fun dispatchBackPressed() {
        if (isDestroyed) return
        owners.onBackPressedDispatcher.onBackPressed()
    }

    fun onDestroy() {
        if (isDestroyed) return
        isDestroyed = true
        try {
            composeView?.disposeComposition()
        } catch (_: Exception) {
        }
        owners.moveToDestroyed()
        try {
            rootFrame?.removeAllViews()
            (rootFrame?.parent as? ViewGroup)?.removeView(rootFrame)
        } catch (_: Exception) {
        }
        composeView = null
        rootFrame = null
    }
}

/**
 * Defensive BackHandler wrapper that works inside both ComponentActivity and OverlayOwners,
 * and safely no-ops instead of throwing IllegalStateException if no dispatcher owner exists.
 */
@Composable
fun SparkBackHandler(
    enabled: Boolean = true,
    onBack: () -> Unit
) {
    val dispatcherOwner = LocalOnBackPressedDispatcherOwner.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnBack by rememberUpdatedState(onBack)

    if (dispatcherOwner != null) {
        val callback = remember {
            object : OnBackPressedCallback(enabled) {
                override fun handleOnBackPressed() {
                    currentOnBack()
                }
            }
        }
        DisposableEffect(enabled) {
            callback.isEnabled = enabled
            onDispose { }
        }
        DisposableEffect(dispatcherOwner, lifecycleOwner) {
            val dispatcher = dispatcherOwner.onBackPressedDispatcher
            if (lifecycleOwner != null) {
                dispatcher.addCallback(lifecycleOwner, callback)
            } else {
                dispatcher.addCallback(callback)
            }
            onDispose {
                callback.remove()
            }
        }
    }
}

data class OverlaySelfTestReport(
    val passed: Boolean,
    val totalCycles: Int,
    val completedCycles: Int,
    val allFourOwnersVerified: Boolean,
    val viewDetachedCleanly: Boolean,
    val failureMessage: String? = null
)

object OverlaySelfTestRunner {
    /**
     * Runs [cycles] show -> back -> hide -> destroy cycles on [ComposeOverlayHost]
     * to verify all four ViewTree owners are present and no leaks or crashes occur.
     */
    fun runSelfTestCycles(
        context: Context,
        cycles: Int = 20,
        onCycleProgress: (Int) -> Unit = {}
    ): OverlaySelfTestReport {
        var completed = 0
        var ownersOk = true
        var detachedOk = true

        return try {
            for (i in 1..cycles) {
                var dismissed = false
                val host = ComposeOverlayHost(
                    context = context,
                    onDismiss = { dismissed = true }
                )
                val parentWindowDecor = FrameLayout(context)
                val rootView = host.createView(extraRootViews = listOf(parentWindowDecor)) {
                    BackHandler(enabled = true) {
                        dismissed = true
                    }
                }
                parentWindowDecor.addView(rootView)
                host.onShow(extraRootViews = listOf(parentWindowDecor))

                val cv = host.innerComposeView
                val hasLifecycle = cv?.findViewTreeLifecycleOwner() != null
                val hasSavedState = cv?.findViewTreeSavedStateRegistryOwner() != null
                val hasViewModelStore = cv?.findViewTreeViewModelStoreOwner() != null
                val hasBackDispatcher = cv?.findViewTreeOnBackPressedDispatcherOwner() != null

                if (!hasLifecycle || !hasSavedState || !hasViewModelStore || !hasBackDispatcher) {
                    ownersOk = false
                    return OverlaySelfTestReport(
                        passed = false,
                        totalCycles = cycles,
                        completedCycles = completed,
                        allFourOwnersVerified = false,
                        viewDetachedCleanly = false,
                        failureMessage = "Missing ViewTree owner at cycle $i"
                    )
                }

                host.dispatchBackPressed()
                host.onHide()
                host.onDestroy()

                if (parentWindowDecor.childCount != 0 || host.view != null) {
                    detachedOk = false
                }
                completed = i
                onCycleProgress(i)
            }
            OverlaySelfTestReport(
                passed = ownersOk && detachedOk && completed == cycles,
                totalCycles = cycles,
                completedCycles = completed,
                allFourOwnersVerified = ownersOk,
                viewDetachedCleanly = detachedOk
            )
        } catch (t: Throwable) {
            OverlaySelfTestReport(
                passed = false,
                totalCycles = cycles,
                completedCycles = completed,
                allFourOwnersVerified = ownersOk,
                viewDetachedCleanly = detachedOk,
                failureMessage = "${t::class.simpleName}: ${t.message}"
            )
        }
    }
}
