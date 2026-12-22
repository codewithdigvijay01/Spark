package com.example.data.builder

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.builderAgentDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "spark_builder_agent_prefs"
)

/**
 * PART C & PART B: Persists per-project model/thinking/switches/style selection in DataStore,
 * maintains rolling-average ETA durations, and persists the Spark Dock snap edge/position.
 */
object BuilderPreferencesStore {

    private fun modelKey(projectId: String) = stringPreferencesKey("proj_${projectId}_model")
    private fun thinkingKey(projectId: String) = stringPreferencesKey("proj_${projectId}_thinking")
    private fun planFirstKey(projectId: String) = booleanPreferencesKey("proj_${projectId}_plan_first")
    private fun parallelKey(projectId: String) = booleanPreferencesKey("proj_${projectId}_parallel")
    private fun autoFixKey(projectId: String) = booleanPreferencesKey("proj_${projectId}_auto_fix")
    private fun styleKey(projectId: String) = stringPreferencesKey("proj_${projectId}_style")
    private fun simulateErrorKey(projectId: String) = booleanPreferencesKey("proj_${projectId}_sim_error_once")

    private val dockEdgeKey = stringPreferencesKey("spark_dock_snap_edge")
    private val dockFractionKey = floatPreferencesKey("spark_dock_snap_fraction")
    private val coachOverlaySeenKey = booleanPreferencesKey("spark_builder_coach_overlay_seen")

    fun observeHasSeenCoachOverlay(context: Context): Flow<Boolean> {
        return context.applicationContext.builderAgentDataStore.data.map { prefs ->
            prefs[coachOverlaySeenKey] ?: false
        }
    }

    suspend fun markCoachOverlaySeen(context: Context) {
        context.applicationContext.builderAgentDataStore.edit { prefs ->
            prefs[coachOverlaySeenKey] = true
        }
    }

    private fun etaRollingKey(model: BuilderModelTier, thinking: BuilderThinkingLevel) =
        longPreferencesKey("eta_ms_${model.id}_${thinking.id}")

    fun defaultEtaMs(model: BuilderModelTier, thinking: BuilderThinkingLevel): Long {
        val baseSec = model.defaultEtaSeconds
        val adjustedSec = (baseSec * thinking.etaMultiplier).roundToInt().coerceAtLeast(8)
        return adjustedSec * 1000L
    }

    fun observeDockPosition(context: Context): Flow<DockPositionPref> {
        return context.applicationContext.builderAgentDataStore.data.map { prefs ->
            DockPositionPref(
                edge = DockSnapEdge.fromId(prefs[dockEdgeKey]),
                fractionAlongEdge = (prefs[dockFractionKey] ?: 0.5f).coerceIn(0.12f, 0.88f)
            )
        }
    }

    suspend fun saveDockPosition(context: Context, position: DockPositionPref) {
        context.applicationContext.builderAgentDataStore.edit { prefs ->
            prefs[dockEdgeKey] = position.edge.id
            prefs[dockFractionKey] = position.fractionAlongEdge.coerceIn(0.12f, 0.88f)
        }
    }

    fun observeProjectConfig(context: Context, projectId: String): Flow<ProjectAgentConfig> {
        return context.applicationContext.builderAgentDataStore.data.map { prefs ->
            readConfigFromPrefs(prefs, projectId)
        }
    }

    suspend fun getProjectConfig(context: Context, projectId: String): ProjectAgentConfig {
        val prefs = context.applicationContext.builderAgentDataStore.data.first()
        return readConfigFromPrefs(prefs, projectId)
    }

    private fun readConfigFromPrefs(prefs: Preferences, projectId: String): ProjectAgentConfig {
        return ProjectAgentConfig(
            model = BuilderModelTier.fromId(prefs[modelKey(projectId)]),
            thinking = BuilderThinkingLevel.fromId(prefs[thinkingKey(projectId)]),
            planFirst = prefs[planFirstKey(projectId)] ?: true,
            parallel = prefs[parallelKey(projectId)] ?: true,
            autoFix = prefs[autoFixKey(projectId)] ?: true, // Default ON per PART C
            style = BuilderStyleVibe.fromId(prefs[styleKey(projectId)]),
            simulateBuildErrorOnce = prefs[simulateErrorKey(projectId)] ?: false
        )
    }

    suspend fun saveProjectConfig(
        context: Context,
        projectId: String,
        config: ProjectAgentConfig
    ) {
        context.applicationContext.builderAgentDataStore.edit { prefs ->
            prefs[modelKey(projectId)] = config.model.id
            prefs[thinkingKey(projectId)] = config.thinking.id
            prefs[planFirstKey(projectId)] = config.planFirst
            prefs[parallelKey(projectId)] = config.parallel
            prefs[autoFixKey(projectId)] = config.autoFix
            prefs[styleKey(projectId)] = config.style.id
            prefs[simulateErrorKey(projectId)] = config.simulateBuildErrorOnce
        }
    }

    fun observeRollingEtaMap(context: Context): Flow<Map<String, Long>> {
        return context.applicationContext.builderAgentDataStore.data.map { prefs ->
            val result = mutableMapOf<String, Long>()
            for (model in BuilderModelTier.entries) {
                for (thinking in BuilderThinkingLevel.entries) {
                    val key = "${model.id}_${thinking.id}"
                    val stored = prefs[etaRollingKey(model, thinking)]
                    result[key] = stored ?: defaultEtaMs(model, thinking)
                }
            }
            result
        }
    }

    suspend fun recordCompletedRunDuration(
        context: Context,
        model: BuilderModelTier,
        thinking: BuilderThinkingLevel,
        durationMs: Long
    ) {
        if (durationMs <= 1000L) return
        context.applicationContext.builderAgentDataStore.edit { prefs ->
            val prefKey = etaRollingKey(model, thinking)
            val previous = prefs[prefKey] ?: defaultEtaMs(model, thinking)
            // Exponential moving average (70% previous, 30% latest run)
            val updated = ((previous * 0.70) + (durationMs * 0.30)).toLong()
            prefs[prefKey] = updated
        }
    }
}
