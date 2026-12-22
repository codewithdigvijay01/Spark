package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.ui.screens.main.MainTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Core screen routes. Personal shortcuts are resolved independently of the navigation stack. */
data class SparkNavDestinationSpec(
    val tab: MainTab,
    val routeId: String,
    val accessibilityLabel: String,
    val testTag: String,
    val requiresInitialWarmup: Boolean = false
)

object SparkNavigationRegistry {
    val destinations: List<SparkNavDestinationSpec> = listOf(
        SparkNavDestinationSpec(
            tab = MainTab.CHAT,
            routeId = "spark_nav_chat",
            accessibilityLabel = "Chat",
            testTag = "spark_nav_item_chat",
            requiresInitialWarmup = false
        ),
        SparkNavDestinationSpec(
            tab = MainTab.AERA,
            routeId = "spark_nav_aera",
            accessibilityLabel = "Aera",
            testTag = "spark_nav_item_aera",
            requiresInitialWarmup = false
        ),
        SparkNavDestinationSpec(
            tab = MainTab.PROJECTS,
            routeId = "spark_nav_projects",
            accessibilityLabel = "Projects",
            testTag = "spark_nav_item_projects",
            requiresInitialWarmup = false
        ),
        SparkNavDestinationSpec(
            tab = MainTab.CODE,
            routeId = "spark_nav_code",
            accessibilityLabel = "Spark Code",
            testTag = "spark_nav_item_code",
            requiresInitialWarmup = false
        ),
        SparkNavDestinationSpec(
            tab = MainTab.HUB,
            routeId = "spark_nav_hub",
            accessibilityLabel = com.example.data.navigation.SparkPlace.HUB.label,
            testTag = "spark_nav_item_hub",
            requiresInitialWarmup = false
        )
    )

    fun specFor(tab: MainTab): SparkNavDestinationSpec =
        destinations.firstOrNull { it.tab == tab } ?: destinations.first()

    fun indexOf(tab: MainTab): Int =
        destinations.indexOfFirst { it.tab == tab }.coerceAtLeast(0)

    fun fromIndex(index: Int): MainTab =
        destinations.getOrElse(index.coerceIn(0, destinations.lastIndex)) { destinations.first() }.tab

    fun buildTalkBackDescription(tab: MainTab, isSelected: Boolean): String {
        val label = specFor(tab).accessibilityLabel
        return if (isSelected) "$label tab, selected" else "$label tab"
    }
}

/**
 * Progressive per-destination load state used to show a single anti-aliased fading tab icon
 * ONLY while an uncached destination warms up or while rapid continuous tab taps settle.
 */
sealed interface DestinationLoadState {
    data object Idle : DestinationLoadState
    data object Loading : DestinationLoadState
    data object Ready : DestinationLoadState
    data class Error(val message: String) : DestinationLoadState
}

/**
 * Single source of truth for bottom navigation visibility.
 *
 * Rules:
 * - Bottom navigation NEVER hides on scroll, list updates, screen transitions, loading,
 *   or sidebar open/close.
 * - Bottom navigation hides ONLY when:
 *   1. Chat's composer is actively expanded/focused for editing (intentional single exception), OR
 *   2. A full-screen blocking overlay or the Plus Workspace bottom sheet is open.
 */
object SparkBottomNavVisibilityPolicy {
    fun shouldShowBottomNav(
        activeTab: MainTab,
        isChatComposerExpandedFocused: Boolean,
        isBlockingOverlayOpen: Boolean
    ): Boolean {
        if (isBlockingOverlayOpen) return false
        if (activeTab == MainTab.CHAT && isChatComposerExpandedFocused) return false
        return true
    }
}

/**
 * Coordinates destination switching, state preservation keys, anti-hang rapid-switch debouncing,
 * off-main-thread warmup cancellation, and stale async result protection.
 *
 * Anti-hang rapid-switch guarantee:
 * - `activeTab` updates on frame 0 so the capsule & morphing icon respond instantaneously.
 * - `committedTab` is the single mounted screen in the host (never mounting 2 heavy tabs at once).
 * - When tapping rapidly (within [rapidTapWindowMs]) or opening an uncached heavy destination,
 *   a brief [rapidSwitchSettleMs] settle window displays the lightweight anti-aliased fading tab
 *   icon (`SparkTabFadeLoadingView`) and cancels intermediate tabs BEFORE they ever compose or
 *   run warmup work — eliminating jank and phone hangs during continuous rapid tab shifting.
 */
@Stable
class SparkNavigationController(
    initialTab: MainTab = MainTab.CHAT,
    private val rapidSwitchSettleMs: Long = DEFAULT_RAPID_SETTLE_MS,
    private val rapidTapWindowMs: Long = DEFAULT_RAPID_TAP_WINDOW_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    var activeTab by mutableStateOf(initialTab)
        private set

    var committedTab by mutableStateOf(initialTab)
        private set

    var previousTab by mutableStateOf(initialTab)
        private set

    var loadGeneration by mutableLongStateOf(0L)
        private set

    private var lastSwitchTimestampMs: Long = 0L

    private val _destinationStates = mutableStateMapOf<MainTab, DestinationLoadState>().apply {
        put(MainTab.CHAT, DestinationLoadState.Ready)
        put(MainTab.HUB, DestinationLoadState.Ready)
        put(initialTab, DestinationLoadState.Ready)
    }

    private var activeLoadJob: Job? = null

    val isTransitioningTab: Boolean
        get() = activeTab != committedTab || isActiveDestinationLoading()

    fun loadStateFor(tab: MainTab): DestinationLoadState =
        _destinationStates[tab] ?: DestinationLoadState.Idle

    fun isDestinationCached(tab: MainTab): Boolean =
        _destinationStates[tab] is DestinationLoadState.Ready

    fun isActiveDestinationLoading(): Boolean =
        _destinationStates[activeTab] is DestinationLoadState.Loading

    fun markReady(tab: MainTab) {
        _destinationStates[tab] = DestinationLoadState.Ready
        if (activeTab == tab) {
            committedTab = tab
        }
    }

    /**
     * Switches immediately to [target] in the bottom bar (`activeTab`) and commits content mounting
     * (`committedTab`) cleanly without ever mounting two heavy screens simultaneously.
     *
     * Cancels any in-flight load/settle from a previously selected destination so rapid tab tapping
     * never freezes the device, never mounts skipped intermediate screens, and never lets stale
     * async results overwrite the latest tab.
     */
    fun selectDestination(
        target: MainTab,
        scope: CoroutineScope? = null,
        warmup: (suspend () -> Unit)? = null
    ) {
        if (target == activeTab) {
            if (_destinationStates[target] !is DestinationLoadState.Ready && warmup == null) {
                _destinationStates[target] = DestinationLoadState.Ready
                committedTab = target
            }
            return
        }

        val now = clockMs()
        val isRapidTap = lastSwitchTimestampMs > 0L && (now - lastSwitchTimestampMs) <= rapidTapWindowMs
        lastSwitchTimestampMs = now

        val current = activeTab
        previousTab = current
        activeTab = target

        // Cancel obsolete pending destination settle/load immediately
        activeLoadJob?.cancel()
        activeLoadJob = null
        if (_destinationStates[current] is DestinationLoadState.Loading) {
            _destinationStates[current] = DestinationLoadState.Idle
        }

        loadGeneration += 1L
        val myGeneration = loadGeneration
        val alreadyCached = _destinationStates[target] is DestinationLoadState.Ready

        // Synchronous path (e.g., direct state restore or scope-less calls)
        if (scope == null || (warmup == null && rapidSwitchSettleMs == 0L)) {
            _destinationStates[target] = DestinationLoadState.Ready
            committedTab = target
            return
        }

        // Idle tap to an already-cached destination: commit immediately with zero artificial wait
        if (alreadyCached && !isRapidTap) {
            committedTab = target
            return
        }

        // Uncached destination OR rapid consecutive tab tapping:
        // Hold mounting behind the lightweight anti-aliased fading tab icon until taps settle
        // and any off-main-thread warmup completes.
        val needsWarmup = !alreadyCached && warmup != null
        if (!alreadyCached) {
            _destinationStates[target] = DestinationLoadState.Loading
        }

        activeLoadJob = scope.launch {
            try {
                if (rapidSwitchSettleMs > 0L && (isRapidTap || !alreadyCached)) {
                    delay(rapidSwitchSettleMs)
                }
                if (myGeneration != loadGeneration || activeTab != target) return@launch

                if (needsWarmup) {
                    warmup?.invoke()
                }
                if (myGeneration == loadGeneration && activeTab == target) {
                    _destinationStates[target] = DestinationLoadState.Ready
                    committedTab = target
                }
            } catch (ce: CancellationException) {
                if (myGeneration == loadGeneration && _destinationStates[target] is DestinationLoadState.Loading) {
                    _destinationStates[target] = DestinationLoadState.Idle
                }
                throw ce
            } catch (t: Throwable) {
                if (myGeneration == loadGeneration && activeTab == target) {
                    _destinationStates[target] = DestinationLoadState.Error(
                        t.message ?: "Unable to load destination."
                    )
                    committedTab = target
                }
            }
        }
    }

    /**
     * Handles back navigation at the destination shell level.
     * Returns true if back was consumed (e.g., returned from Projects/Code/Artifacts to Chat).
     */
    fun handleDestinationBack(): Boolean {
        if (activeTab != MainTab.CHAT) {
            selectDestination(MainTab.CHAT)
            return true
        }
        return false
    }

    fun cancelPendingLoads() {
        activeLoadJob?.cancel()
        activeLoadJob = null
    }

    companion object {
        const val DEFAULT_RAPID_SETTLE_MS: Long = 0L
        const val DEFAULT_RAPID_TAP_WINDOW_MS: Long = 360L

        val Saver: Saver<SparkNavigationController, String> = Saver(
            save = { it.activeTab.name },
            restore = { savedName ->
                val restoredTab = runCatching { if (savedName == "ARTIFACTS") MainTab.HUB else MainTab.valueOf(savedName) }.getOrDefault(MainTab.CHAT)
                SparkNavigationController(initialTab = restoredTab)
            }
        )
    }
}

@Composable
fun rememberSparkNavigationController(
    initialTab: MainTab = MainTab.CHAT
): SparkNavigationController {
    return rememberSaveable(saver = SparkNavigationController.Saver) {
        SparkNavigationController(initialTab = initialTab)
    }
}
