package com.example.data.plugins

import android.content.Context
import android.util.Log
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.IntegrationConnectionEntity
import com.example.data.local.PluginDao
import com.example.data.local.PluginExecutionLogEntity
import com.example.data.local.ScheduleDao
import com.example.data.local.SparkDatabase
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.IntegrationServiceState
import com.example.data.schedule.ScheduleRepository
import com.google.firebase.Firebase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Repository managing the Spark AI Plugin Marketplace:
 * - Backend catalog + local Room persistence + Cloud Firestore sync
 * - Dependency & integration authorization validation before installation
 * - OAuth 2.0 + PKCE account connection & multi-service Google scope reuse
 * - Tool registration with the shared AI execution engine
 * - Execution logging, plugin updates, disable/enable controls, and uninstallation
 */
class PluginRepository(
    context: Context,
    private val pluginDao: PluginDao = SparkDatabase.getInstance(context.applicationContext).pluginDao(),
    private val scheduleDao: ScheduleDao = SparkDatabase.getInstance(context.applicationContext).scheduleDao(),
    private val explicitFirestore: FirebaseFirestore? = null
) {
    private val appContext = context.applicationContext
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        PluginOAuthManager.ensureInitialized(appContext)
    }

    private fun resolveFirestore(): FirebaseFirestore? {
        if (explicitFirestore != null) return explicitFirestore
        return try {
            val resId = appContext.resources.getIdentifier(
                "firestore_database_id",
                "string",
                appContext.packageName
            )
            if (resId != 0) {
                val dbId = appContext.getString(resId)
                Firebase.firestore(dbId)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Firestore not initialized: ${e.message}")
            null
        }
    }

    /**
     * Observes all catalog plugins merged with the user's installed records and live integration health.
     * Never reports a plugin as INSTALLED if required connector dependencies are disconnected or expired.
     */
    fun observePluginStates(ownerId: String): Flow<List<PluginRuntimeState>> {
        return combine(
            pluginDao.observeInstalledPluginsForOwner(ownerId),
            scheduleDao.observeIntegrationsForOwner(ownerId)
        ) { installedEntities, integrationEntities ->
            val integrationStates = IntegrationRegistry.mergeWithSavedEntities(integrationEntities)
            mergeCatalogWithState(installedEntities, integrationStates)
        }
    }

    suspend fun getPluginStatesOnce(ownerId: String): List<PluginRuntimeState> = withContext(Dispatchers.IO) {
        val installedEntities = pluginDao.getInstalledPluginsForOwnerOnce(ownerId)
        val integrationEntities = scheduleDao.getIntegrationsForOwnerOnce(ownerId)
        val integrationStates = IntegrationRegistry.mergeWithSavedEntities(integrationEntities)
        mergeCatalogWithState(installedEntities, integrationStates)
    }

    suspend fun getInstalledAndReadyPluginsOnce(ownerId: String): List<PluginRuntimeState> = withContext(Dispatchers.IO) {
        getPluginStatesOnce(ownerId).filter { it.isFullyInstalledAndReady || it.isConnectedIntegrationReady }
    }

    fun observeExecutionLogs(ownerId: String): Flow<List<PluginExecutionLogItem>> {
        return pluginDao.observePluginExecutionLogsForOwner(ownerId).map { list ->
            list.map { PluginExecutionLogItem.fromEntity(it) }
        }
    }

    suspend fun getExecutionLogsOnce(ownerId: String): List<PluginExecutionLogItem> = withContext(Dispatchers.IO) {
        pluginDao.getPluginExecutionLogsForOwnerOnce(ownerId).map { PluginExecutionLogItem.fromEntity(it) }
    }

    private fun mergeCatalogWithState(
        installedEntities: List<InstalledPluginEntity>,
        integrationStates: List<IntegrationServiceState>
    ): List<PluginRuntimeState> {
        val installedById = installedEntities.associateBy { it.pluginId }
        val integrationById = integrationStates.associateBy { it.spec.id }

        return PluginRegistry.catalog.map { spec ->
            val installed = installedById[spec.pluginId]
            val connectorStates = spec.connectorDependencies.mapNotNull { depId ->
                integrationById[depId]
            }
            val missingConnectors = connectorStates.filter { state ->
                state.status != IntegrationConnectionStatus.CONNECTED
            }

            if (installed == null) {
                // If this is a single-provider Connected App plugin and the user already connected
                // the underlying integration in Integrations Hub, surface its Connected state!
                val allConnectorsAlreadyConnected =
                    spec.connectorDependencies.isNotEmpty() && missingConnectors.isEmpty()

                PluginRuntimeState(
                    spec = spec,
                    effectiveStatus = if (allConnectorsAlreadyConnected) {
                        PluginInstallationStatus.INSTALLED
                    } else {
                        PluginInstallationStatus.NOT_INSTALLED
                    },
                    installedVersion = if (allConnectorsAlreadyConnected) spec.latestAvailableVersion else null,
                    isEnabled = allConnectorsAlreadyConnected,
                    connectorStates = connectorStates,
                    missingConnectors = missingConnectors,
                    missingPermissions = emptyList(),
                    registeredToolIds = if (allConnectorsAlreadyConnected) spec.tools.map { it.id } else emptyList(),
                    installedAt = if (allConnectorsAlreadyConnected) {
                        connectorStates.maxOfOrNull { it.connectedAt }
                    } else null,
                    updatedAt = if (allConnectorsAlreadyConnected) {
                        connectorStates.maxOfOrNull { it.updatedAt }
                    } else null,
                    statusDetailMessage = if (missingConnectors.isNotEmpty()) {
                        "Connect ${missingConnectors.joinToString(", ") { it.spec.title }} to activate"
                    } else {
                        null
                    }
                )
            } else {
                val rawStatus = try {
                    PluginInstallationStatus.valueOf(installed.installationStatus)
                } catch (_: Exception) {
                    PluginInstallationStatus.INSTALLED
                }

                // CRITICAL REQUIREMENT: Do not show Installed when required dependencies or authorization remain incomplete.
                val effectiveStatus = when {
                    !installed.isEnabled || rawStatus == PluginInstallationStatus.DISABLED ->
                        PluginInstallationStatus.DISABLED
                    missingConnectors.isNotEmpty() || rawStatus == PluginInstallationStatus.AWAITING_AUTHORIZATION ->
                        PluginInstallationStatus.AWAITING_AUTHORIZATION
                    installed.installedVersion != spec.latestAvailableVersion ->
                        PluginInstallationStatus.UPDATE_AVAILABLE
                    else ->
                        PluginInstallationStatus.INSTALLED
                }

                val registeredTools = if (
                    (effectiveStatus == PluginInstallationStatus.INSTALLED ||
                        effectiveStatus == PluginInstallationStatus.UPDATE_AVAILABLE) &&
                    installed.isEnabled &&
                    missingConnectors.isEmpty()
                ) {
                    parseJsonStringArray(installed.registeredToolIdsJson).ifEmpty {
                        spec.tools.map { it.id }
                    }
                } else {
                    emptyList()
                }

                val detailMsg = when (effectiveStatus) {
                    PluginInstallationStatus.AWAITING_AUTHORIZATION -> {
                        if (missingConnectors.isNotEmpty()) {
                            "Authorization required: Connect ${missingConnectors.joinToString(", ") { it.spec.title }}"
                        } else {
                            "Authorization required before this plugin can activate"
                        }
                    }
                    PluginInstallationStatus.UPDATE_AVAILABLE ->
                        "Update v${spec.latestAvailableVersion} available (installed v${installed.installedVersion})"
                    PluginInstallationStatus.DISABLED ->
                        "Plugin is currently disconnected / disabled"
                    else -> null
                }

                PluginRuntimeState(
                    spec = spec,
                    effectiveStatus = effectiveStatus,
                    installedVersion = installed.installedVersion,
                    isEnabled = installed.isEnabled,
                    connectorStates = connectorStates,
                    missingConnectors = missingConnectors,
                    missingPermissions = emptyList(),
                    registeredToolIds = registeredTools,
                    installedAt = installed.installedAt,
                    updatedAt = installed.updatedAt,
                    statusDetailMessage = detailMsg
                )
            }
        }
    }

    /**
     * Records verified non-secret OAuth connection metadata (returned by real OAuth flow or backend
     * status) and activates the plugin in Room/Firestore. Never fabricates client tokens.
     */
    suspend fun authorizeConnectorsAndInstallPlugin(
        ownerId: String,
        pluginId: String,
        accountEmail: String,
        authMethod: String = "OAuth 2.0 + PKCE (Server Vault)",
        grantedScopesOverride: List<String>? = null
    ): PluginInstallResult = withContext(Dispatchers.IO) {
        val spec = PluginRegistry.getPluginById(pluginId)
            ?: return@withContext PluginInstallResult.SecurityOrCompatibilityRejected(
                pluginSpec = PluginRegistry.catalog.first(),
                reason = "Unknown plugin ID: $pluginId"
            )

        val now = System.currentTimeMillis()
        val expiresAt = now + 30L * 24L * 3600L * 1000L
        val syncState = if (ownerId == ScheduleRepository.GUEST_OWNER_ID) "local_guest" else "pending"

        for (depId in spec.connectorDependencies) {
            val def = IntegrationRegistry.definitionById(depId) ?: continue
            if (def.requiresExternalBackendConfig) continue

            val existingAccount = PluginOAuthManager.getPrimaryAccountForIntegration(appContext, depId)
            val isGoogle = GooglePluginAuthManager.isGooglePlugin(depId) || PluginOAuthManager.isGoogleIntegration(depId)
            val googleConnected = GooglePluginAuthManager.uiStates.value[GooglePluginAuthManager.canonicalPluginId(depId)]?.status ==
                GooglePluginConnectionUiStatus.CONNECTED
            if (isGoogle && existingAccount == null && !googleConnected) {
                return@withContext PluginInstallResult.DependencyOrAuthorizationRequired(
                    pluginSpec = spec,
                    missingConnectors = emptyList(),
                    missingPermissions = emptyList(),
                    reason = "Authorize ${spec.name} with Google inside Spark before activating."
                )
            }

            val resolvedEmail = existingAccount?.accountEmail?.takeIf { it.isNotBlank() } ?: accountEmail
            val resolvedScopes = grantedScopesOverride?.takeIf { it.isNotEmpty() }
                ?: existingAccount?.grantedScopes?.takeIf { it.isNotEmpty() }
                ?: def.requestedScopes

            val credRef = IntegrationRegistry.createOpaqueCredentialReference(ownerId, depId, resolvedEmail)
            val entity = IntegrationConnectionEntity(
                id = "${ownerId}_$depId",
                integrationId = depId,
                ownerId = ownerId,
                serviceName = def.name,
                category = def.category.id,
                connectionStatus = IntegrationConnectionStatus.CONNECTED.name,
                grantedScopesJson = encodeJsonStringArray(resolvedScopes),
                accountLabel = resolvedEmail,
                credentialReferenceId = credRef,
                connectedAt = now,
                expiresAt = expiresAt,
                updatedAt = now,
                syncState = syncState
            )
            scheduleDao.upsertIntegration(entity)

            if (!isGoogle && existingAccount == null) {
                PluginOAuthManager.registerConnectedAccount(
                    context = appContext,
                    integrationId = depId,
                    providerName = def.name,
                    accountEmail = resolvedEmail,
                    grantedScopes = resolvedScopes,
                    accessToken = null,
                    authMethod = authMethod
                )
            }
        }

        installPlugin(ownerId = ownerId, pluginId = pluginId, installInitialVersion = false)
    }

    /**
     * Disconnects a plugin's underlying OAuth integration(s) and revokes its encrypted token.
     */
    suspend fun disconnectPluginIntegration(
        ownerId: String,
        pluginId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val spec = PluginRegistry.getPluginById(pluginId) ?: return@runCatching
            val now = System.currentTimeMillis()
            for (depId in spec.connectorDependencies) {
                val def = IntegrationRegistry.definitionById(depId)
                val existing = scheduleDao.getIntegrationById(ownerId, depId)
                if (existing != null) {
                    scheduleDao.upsertIntegration(
                        existing.copy(
                            connectionStatus = IntegrationConnectionStatus.DISCONNECTED.name,
                            grantedScopesJson = "[]",
                            accountLabel = "",
                            credentialReferenceId = "",
                            expiresAt = 0L,
                            updatedAt = now
                        )
                    )
                }
                PluginOAuthManager.revokeAndDisconnectIntegration(
                    context = appContext,
                    integrationId = depId,
                    providerName = def?.name ?: spec.name
                )
            }
            pluginDao.deleteInstalledPlugin(ownerId, pluginId)
            reconcilePluginsWithIntegrations(ownerId)
        }
    }

    /**
     * Complete 9-step Installation Flow:
     * 1. User selects a plugin -> 2. Opens plugin details -> 3. Reviews capabilities & permissions ->
     * 4. Clicks Install -> 5. Spark AI validates package signature, compatibility & dependencies ->
     * 6. Requests required account authorization if needed (blocks INSTALLED status until authorized) ->
     * 7. Installs the plugin -> 8. Registers its supported tools with the AI engine ->
     * 9. Displays Installed status.
     */
    suspend fun installPlugin(
        ownerId: String,
        pluginId: String,
        installInitialVersion: Boolean = false
    ): PluginInstallResult = withContext(Dispatchers.IO) {
        val spec = PluginRegistry.getPluginById(pluginId)
            ?: return@withContext PluginInstallResult.SecurityOrCompatibilityRejected(
                pluginSpec = PluginRegistry.catalog.first(),
                reason = "Unknown plugin ID: $pluginId"
            )

        // Step 5a: Validate package signature, manifest version, and no-arbitrary-code-execution
        val securityCheck = PluginRegistry.validatePluginSecurityAndCompatibility(spec)
        if (securityCheck.isFailure) {
            return@withContext PluginInstallResult.SecurityOrCompatibilityRejected(
                pluginSpec = spec,
                reason = securityCheck.exceptionOrNull()?.message ?: "Plugin security verification failed."
            )
        }

        // Step 5b & 6: Validate connector dependencies against Integrations Hub
        val integrationEntities = scheduleDao.getIntegrationsForOwnerOnce(ownerId)
        val integrationStates = IntegrationRegistry.mergeWithSavedEntities(integrationEntities)
        val integrationById = integrationStates.associateBy { it.spec.id }

        val connectorStates = spec.connectorDependencies.mapNotNull { depId -> integrationById[depId] }
        val missingConnectors = connectorStates.filter { it.status != IntegrationConnectionStatus.CONNECTED }

        if (missingConnectors.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val pendingEntity = InstalledPluginEntity(
                id = "${ownerId}_${spec.pluginId}",
                pluginId = spec.pluginId,
                ownerId = ownerId,
                name = spec.name,
                installedVersion = if (installInitialVersion) spec.version else spec.latestAvailableVersion,
                manifestVersion = spec.manifestVersion,
                installationStatus = PluginInstallationStatus.AWAITING_AUTHORIZATION.name,
                isEnabled = false,
                registeredToolIdsJson = "[]",
                grantedPermissionsJson = "[]",
                packageSignatureHash = spec.security.packageSignatureHash,
                installedAt = now,
                updatedAt = now,
                syncState = if (ownerId == ScheduleRepository.GUEST_OWNER_ID) "local_guest" else "pending"
            )
            pluginDao.upsertInstalledPlugin(pendingEntity)
            if (ownerId != ScheduleRepository.GUEST_OWNER_ID) {
                runCatching { saveInstalledPluginToCloud(ownerId, pendingEntity) }
            }

            val unavailableBackend = missingConnectors.firstOrNull { !it.spec.isBackendConfigured }
            val reasonText = if (unavailableBackend != null) {
                "${spec.name} requires ${unavailableBackend.spec.title}, which is currently unavailable (${unavailableBackend.spec.unavailableReason})."
            } else {
                "${spec.name} requires account authorization for ${missingConnectors.joinToString(", ") { it.spec.title }}. Connect your account to finish activation."
            }

            return@withContext PluginInstallResult.DependencyOrAuthorizationRequired(
                pluginSpec = spec,
                missingConnectors = missingConnectors,
                missingPermissions = emptyList(),
                reason = reasonText
            )
        }

        // Step 7 & 8: Install plugin and register its supported tools with the AI engine
        val now = System.currentTimeMillis()
        val versionToInstall = if (installInitialVersion) spec.version else spec.latestAvailableVersion
        val toolIds = spec.tools.map { it.id }
        val grantedPerms = spec.security.scopedPermissions + spec.permissions

        val installedEntity = InstalledPluginEntity(
            id = "${ownerId}_${spec.pluginId}",
            pluginId = spec.pluginId,
            ownerId = ownerId,
            name = spec.name,
            installedVersion = versionToInstall,
            manifestVersion = spec.manifestVersion,
            installationStatus = PluginInstallationStatus.INSTALLED.name,
            isEnabled = true,
            registeredToolIdsJson = encodeJsonStringArray(toolIds),
            grantedPermissionsJson = encodeJsonStringArray(grantedPerms),
            packageSignatureHash = spec.security.packageSignatureHash,
            installedAt = now,
            updatedAt = now,
            syncState = if (ownerId == ScheduleRepository.GUEST_OWNER_ID) "local_guest" else "pending"
        )

        pluginDao.upsertInstalledPlugin(installedEntity)
        if (ownerId != ScheduleRepository.GUEST_OWNER_ID) {
            runCatching { saveInstalledPluginToCloud(ownerId, installedEntity) }
        }

        val updatedState = getPluginStatesOnce(ownerId).first { it.pluginId == spec.pluginId }
        PluginInstallResult.Installed(
            runtimeState = updatedState,
            registeredTools = toolIds
        )
    }

    /**
     * Updates an installed plugin to its latest catalog version and refreshes registered tools.
     */
    suspend fun updatePlugin(ownerId: String, pluginId: String): PluginInstallResult = withContext(Dispatchers.IO) {
        installPlugin(ownerId = ownerId, pluginId = pluginId, installInitialVersion = false)
    }

    /**
     * Enables or disables an installed plugin. Disabling unregisters its tools from active AI execution.
     */
    suspend fun setPluginEnabled(ownerId: String, pluginId: String, enabled: Boolean): Result<PluginRuntimeState> =
        withContext(Dispatchers.IO) {
            runCatching {
                val existing = pluginDao.getInstalledPluginById(ownerId, pluginId)
                    ?: throw IllegalStateException("Plugin is not installed")
                val spec = PluginRegistry.getPluginById(pluginId)
                    ?: throw IllegalStateException("Plugin not found in catalog")

                val nextStatus = if (enabled) {
                    PluginInstallationStatus.INSTALLED.name
                } else {
                    PluginInstallationStatus.DISABLED.name
                }
                val nextTools = if (enabled) spec.tools.map { it.id } else emptyList()
                val updated = existing.copy(
                    isEnabled = enabled,
                    installationStatus = nextStatus,
                    registeredToolIdsJson = encodeJsonStringArray(nextTools),
                    updatedAt = System.currentTimeMillis()
                )
                pluginDao.upsertInstalledPlugin(updated)
                if (ownerId != ScheduleRepository.GUEST_OWNER_ID) {
                    runCatching { saveInstalledPluginToCloud(ownerId, updated) }
                }
                getPluginStatesOnce(ownerId).first { it.pluginId == pluginId }
            }
        }

    /**
     * Uninstalls a plugin and unregisters all of its tools from the AI engine.
     */
    suspend fun uninstallPlugin(ownerId: String, pluginId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            pluginDao.deleteInstalledPlugin(ownerId, pluginId)
            if (ownerId != ScheduleRepository.GUEST_OWNER_ID) {
                runCatching { deleteInstalledPluginFromCloud(ownerId, pluginId) }
            }
        }
    }

    /**
     * Re-evaluates all installed/pending plugins whenever an integration is connected or disconnected
     * in the Integrations Hub.
     * - If all required connectors for an AWAITING_AUTHORIZATION plugin become CONNECTED, completes its installation!
     * - If a required connector for an INSTALLED plugin is disconnected, transitions it to AWAITING_AUTHORIZATION!
     */
    suspend fun reconcilePluginsWithIntegrations(ownerId: String) = withContext(Dispatchers.IO) {
        val installedList = pluginDao.getInstalledPluginsForOwnerOnce(ownerId)
        if (installedList.isEmpty()) return@withContext

        val integrationEntities = scheduleDao.getIntegrationsForOwnerOnce(ownerId)
        val integrationById = IntegrationRegistry.mergeWithSavedEntities(integrationEntities)
            .associateBy { it.spec.id }

        val now = System.currentTimeMillis()
        for (entity in installedList) {
            val spec = PluginRegistry.getPluginById(entity.pluginId) ?: continue
            val missing = spec.connectorDependencies.any { depId ->
                integrationById[depId]?.status != IntegrationConnectionStatus.CONNECTED
            }

            if (missing && entity.installationStatus == PluginInstallationStatus.INSTALLED.name) {
                val downgraded = entity.copy(
                    installationStatus = PluginInstallationStatus.AWAITING_AUTHORIZATION.name,
                    registeredToolIdsJson = "[]",
                    updatedAt = now
                )
                pluginDao.upsertInstalledPlugin(downgraded)
                if (ownerId != ScheduleRepository.GUEST_OWNER_ID) {
                    runCatching { saveInstalledPluginToCloud(ownerId, downgraded) }
                }
            } else if (!missing && entity.installationStatus == PluginInstallationStatus.AWAITING_AUTHORIZATION.name) {
                val promoted = entity.copy(
                    installationStatus = PluginInstallationStatus.INSTALLED.name,
                    isEnabled = true,
                    registeredToolIdsJson = encodeJsonStringArray(spec.tools.map { it.id }),
                    updatedAt = now
                )
                pluginDao.upsertInstalledPlugin(promoted)
                if (ownerId != ScheduleRepository.GUEST_OWNER_ID) {
                    runCatching { saveInstalledPluginToCloud(ownerId, promoted) }
                }
            }
        }
    }

    /**
     * Records a plugin tool execution audit log locally and in Cloud Firestore.
     */
    suspend fun recordExecutionLog(
        ownerId: String,
        pluginId: String,
        pluginName: String,
        toolId: String,
        toolName: String,
        inputSummary: String,
        outputSummary: String,
        status: String,
        wasConfirmedByUser: Boolean
    ): PluginExecutionLogItem = withContext(Dispatchers.IO) {
        val item = PluginExecutionLogItem(
            logId = "plog_" + UUID.randomUUID().toString().replace("-", "").take(12),
            ownerId = ownerId,
            pluginId = pluginId,
            pluginName = pluginName,
            toolId = toolId,
            toolName = toolName,
            inputSummary = inputSummary.take(4000),
            outputSummary = outputSummary.take(8000),
            status = status,
            wasConfirmedByUser = wasConfirmedByUser,
            executedAt = System.currentTimeMillis()
        )
        pluginDao.upsertPluginExecutionLog(
            item.toEntity(syncState = if (ownerId == ScheduleRepository.GUEST_OWNER_ID) "local_guest" else "pending")
        )
        com.example.data.account.AccountUsageRepository.recordPluginAction(appContext, ownerId)
        if (ownerId != ScheduleRepository.GUEST_OWNER_ID) {
            runCatching { savePluginExecutionLogToCloud(ownerId, item) }
        }
        item
    }

    // -------------------------------------------------------------------------
    // Cloud Firestore Sync
    // -------------------------------------------------------------------------

    suspend fun saveInstalledPluginToCloud(ownerId: String, entity: InstalledPluginEntity) {
        val db = resolveFirestore() ?: return
        val payload = hashMapOf<String, Any>(
            "pluginId" to entity.pluginId,
            "ownerId" to ownerId,
            "name" to entity.name,
            "installedVersion" to entity.installedVersion,
            "manifestVersion" to entity.manifestVersion,
            "installationStatus" to entity.installationStatus,
            "isEnabled" to entity.isEnabled,
            "registeredToolIds" to parseJsonStringArray(entity.registeredToolIdsJson),
            "grantedPermissions" to parseJsonStringArray(entity.grantedPermissionsJson),
            "packageSignatureHash" to entity.packageSignatureHash,
            "installedAt" to entity.installedAt,
            "updatedAt" to entity.updatedAt
        )
        db.collection("users")
            .document(ownerId)
            .collection("installedPlugins")
            .document(entity.pluginId)
            .set(payload, SetOptions.merge())
            .await()
    }

    suspend fun getInstalledPluginFromCloud(ownerId: String, pluginId: String): InstalledPluginEntity? {
        val db = resolveFirestore() ?: return null
        val snap = db.collection("users")
            .document(ownerId)
            .collection("installedPlugins")
            .document(pluginId)
            .get()
            .await()
        if (!snap.exists()) return null
        val d = snap.data ?: return null
        val tools = (d["registeredToolIds"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val perms = (d["grantedPermissions"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        return InstalledPluginEntity(
            id = "${ownerId}_$pluginId",
            pluginId = d["pluginId"] as? String ?: pluginId,
            ownerId = d["ownerId"] as? String ?: ownerId,
            name = d["name"] as? String ?: "",
            installedVersion = d["installedVersion"] as? String ?: "1.0.0",
            manifestVersion = d["manifestVersion"] as? String ?: "2.0",
            installationStatus = d["installationStatus"] as? String ?: PluginInstallationStatus.INSTALLED.name,
            isEnabled = d["isEnabled"] as? Boolean ?: true,
            registeredToolIdsJson = encodeJsonStringArray(tools),
            grantedPermissionsJson = encodeJsonStringArray(perms),
            packageSignatureHash = d["packageSignatureHash"] as? String ?: "",
            installedAt = (d["installedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            updatedAt = (d["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            syncState = "synced"
        )
    }

    suspend fun deleteInstalledPluginFromCloud(ownerId: String, pluginId: String) {
        val db = resolveFirestore() ?: return
        db.collection("users")
            .document(ownerId)
            .collection("installedPlugins")
            .document(pluginId)
            .delete()
            .await()
    }

    suspend fun savePluginExecutionLogToCloud(ownerId: String, item: PluginExecutionLogItem) {
        val db = resolveFirestore() ?: return
        val payload = hashMapOf<String, Any>(
            "logId" to item.logId,
            "ownerId" to ownerId,
            "pluginId" to item.pluginId,
            "pluginName" to item.pluginName,
            "toolId" to item.toolId,
            "toolName" to item.toolName,
            "inputSummary" to item.inputSummary.take(4500),
            "outputSummary" to item.outputSummary.take(9500),
            "status" to item.status,
            "wasConfirmedByUser" to item.wasConfirmedByUser,
            "executedAt" to item.executedAt
        )
        db.collection("users")
            .document(ownerId)
            .collection("pluginExecutionLogs")
            .document(item.logId)
            .set(payload, SetOptions.merge())
            .await()
    }

    fun startCloudSyncListeners(ownerId: String): List<ListenerRegistration> {
        if (ownerId.isBlank() || ownerId == ScheduleRepository.GUEST_OWNER_ID) return emptyList()
        val db = resolveFirestore() ?: return emptyList()
        val registrations = mutableListOf<ListenerRegistration>()

        registrations += db.collection("users")
            .document(ownerId)
            .collection("installedPlugins")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val entities = snapshot.documents.mapNotNull { doc ->
                    val d = doc.data ?: return@mapNotNull null
                    val pId = d["pluginId"] as? String ?: doc.id
                    val tools = (d["registeredToolIds"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                    val perms = (d["grantedPermissions"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                    InstalledPluginEntity(
                        id = "${ownerId}_$pId",
                        pluginId = pId,
                        ownerId = ownerId,
                        name = d["name"] as? String ?: "",
                        installedVersion = d["installedVersion"] as? String ?: "1.0.0",
                        manifestVersion = d["manifestVersion"] as? String ?: "2.0",
                        installationStatus = d["installationStatus"] as? String ?: PluginInstallationStatus.INSTALLED.name,
                        isEnabled = d["isEnabled"] as? Boolean ?: true,
                        registeredToolIdsJson = encodeJsonStringArray(tools),
                        grantedPermissionsJson = encodeJsonStringArray(perms),
                        packageSignatureHash = d["packageSignatureHash"] as? String ?: "",
                        installedAt = (d["installedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                        updatedAt = (d["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                        syncState = "synced"
                    )
                }
                bgScope.launch {
                    pluginDao.upsertInstalledPlugins(entities)
                }
            }

        return registrations
    }

    private fun encodeJsonStringArray(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun parseJsonStringArray(json: String): List<String> {
        return try {
            val arr = JSONArray(json)
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val v = arr.optString(i)
                if (v.isNotBlank()) list.add(v)
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val TAG = "PluginRepository"
    }
}
