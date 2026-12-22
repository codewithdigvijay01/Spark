package com.example.data.schedule

import android.content.Context
import com.example.R
import com.example.data.local.IntegrationConnectionEntity
import com.example.data.local.SparkDatabase
import com.example.data.local.TaskPermissionRecordEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray

/**
 * Unified repository for Spark AI Schedule & Integrations.
 *
 * - Supports Guest Mode (`guest_local`) for local reminders, local notifications, and basic task management.
 * - Supports Signed-In Mode (`Firebase.auth.currentUser.uid`) with Room local persistence + real-time Cloud Firestore sync
 *   against the provisioned named database (`R.string.firestore_database_id`).
 * - Never fabricates tasks or connections; starts completely clean.
 */
class ScheduleRepository(
    private val context: Context,
    private val explicitFirestore: FirebaseFirestore? = null,
    val quotaConfig: ScheduleQuotaConfig = ScheduleQuotaConfig()
) {
    private val appContext = context.applicationContext
    private val database = SparkDatabase.getInstance(appContext)
    private val scheduleDao = database.scheduleDao()
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val firestore: FirebaseFirestore? by lazy {
        explicitFirestore ?: try {
            val dbId = appContext.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val GUEST_OWNER_ID = "guest_local"
    }

    fun resolveCurrentOwnerId(): String {
        val uid = try {
            Firebase.auth.currentUser?.uid
        } catch (_: Exception) {
            null
        }
        return if (!uid.isNullOrBlank()) uid else GUEST_OWNER_ID
    }

    fun isSignedIn(): Boolean {
        return try {
            Firebase.auth.currentUser != null
        } catch (_: Exception) {
            false
        }
    }

    // -------------------------------------------------------------------------
    // Reactive Streams (Room -> UI)
    // -------------------------------------------------------------------------

    fun observeTasks(ownerId: String): Flow<List<ScheduledTaskItem>> {
        return scheduleDao.observeTasksForOwner(ownerId).map { entities ->
            entities.map { ScheduledTaskItem.fromEntity(it) }
        }
    }

    fun observeExecutionHistory(ownerId: String): Flow<List<TaskExecutionHistoryItem>> {
        return scheduleDao.observeExecutionHistoryForOwner(ownerId).map { entities ->
            entities.map { TaskExecutionHistoryItem.fromEntity(it) }
        }
    }

    fun observeHistoryForTask(taskId: String): Flow<List<TaskExecutionHistoryItem>> {
        return scheduleDao.observeExecutionHistoryForTask(taskId).map { entities ->
            entities.map { TaskExecutionHistoryItem.fromEntity(it) }
        }
    }

    fun observeIntegrations(ownerId: String): Flow<List<IntegrationServiceState>> {
        return scheduleDao.observeIntegrationsForOwner(ownerId).map { entities ->
            IntegrationRegistry.mergeWithSavedEntities(entities, System.currentTimeMillis())
        }
    }

    suspend fun getIntegrationsOnce(ownerId: String): List<IntegrationServiceState> {
        val entities = scheduleDao.getIntegrationsForOwnerOnce(ownerId)
        return IntegrationRegistry.mergeWithSavedEntities(entities, System.currentTimeMillis())
    }

    suspend fun getTaskById(taskId: String): ScheduledTaskItem? {
        return scheduleDao.getTaskById(taskId)?.let { ScheduledTaskItem.fromEntity(it) }
    }

    // -------------------------------------------------------------------------
    // Quota & Rate Limit Calculation
    // -------------------------------------------------------------------------

    suspend fun getQuotaUsage(ownerId: String): ScheduleQuotaUsage {
        val isGuest = ownerId == GUEST_OWNER_ID
        val tasks = scheduleDao.getTasksForOwnerOnce(ownerId).map { ScheduledTaskItem.fromEntity(it) }
        val activeCount = tasks.count { it.isActiveTabTask }
        val maxActive = if (isGuest) quotaConfig.maxActiveTasksGuest else quotaConfig.maxActiveTasksSignedInFree

        val zone = ZoneId.systemDefault()
        val startOfDayMillis = Instant.now().atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val executedTodayCount = tasks.count { it.lastExecutedAt >= startOfDayMillis }

        return ScheduleQuotaUsage(
            isGuest = isGuest,
            activeTaskCount = activeCount,
            maxActiveTasks = maxActive,
            todayExecutionsCount = executedTodayCount,
            maxDailyExecutions = quotaConfig.maxDailyExecutionsFree
        )
    }

    // -------------------------------------------------------------------------
    // Task Creation, Update, Pause, Resume, Duplicate, Delete, Run Now
    // -------------------------------------------------------------------------

    suspend fun createConfirmedTask(
        ownerId: String,
        title: String,
        description: String,
        actionPlan: TaskActionPlan,
        scheduleType: ScheduleType,
        scheduledAt: Long,
        timezone: String = ZoneId.systemDefault().id,
        recurrence: RecurrenceSpec = RecurrenceSpec(RecurrenceFrequency.NONE),
        requiredIntegrations: List<String> = emptyList(),
        approvalStatus: String = "APPROVED",
        notificationPreferences: NotificationPreferencesSpec = NotificationPreferencesSpec()
    ): Result<ScheduledTaskItem> {
        val quota = getQuotaUsage(ownerId)
        if (quota.isActiveTaskLimitReached) {
            val tierName = if (quota.isGuest) "Guest Mode (${quota.maxActiveTasks} active tasks)" else "Free Tier (${quota.maxActiveTasks} active tasks)"
            return Result.failure(
                IllegalStateException("Active task quota reached for $tierName. Pause or complete an existing task, or sign in to expand your limit.")
            )
        }

        val validatedRecurrence = if (
            recurrence.frequency == RecurrenceFrequency.CUSTOM_INTERVAL &&
            recurrence.intervalUnit.equals("MINUTES", ignoreCase = true) &&
            recurrence.intervalValue < quotaConfig.minRecurringIntervalMinutes
        ) {
            recurrence.copy(intervalValue = quotaConfig.minRecurringIntervalMinutes)
        } else {
            recurrence
        }

        val now = System.currentTimeMillis()
        val taskId = "task_" + UUID.randomUUID().toString().replace("-", "").take(16)
        val effectiveScheduledAt = scheduledAt.coerceAtLeast(now + 5_000L)

        val currentIntegrations = getIntegrationsOnce(ownerId).associateBy { it.spec.id }
        val externalRequired = requiredIntegrations.filter { id ->
            val spec = IntegrationRegistry.getServiceById(id)
            spec?.requiresAccountConnection == true
        }
        val missingIntegration = externalRequired.firstOrNull { id ->
            val state = currentIntegrations[id]
            state == null || state.status != IntegrationConnectionStatus.CONNECTED
        }

        val requiresSignIn = ownerId == GUEST_OWNER_ID && externalRequired.isNotEmpty()

        val initialStatus = when {
            requiresSignIn || missingIntegration != null -> TaskExecutionStatus.AWAITING_PERMISSION
            actionPlan.requiresUserApprovalBeforeSend && approvalStatus != "FINAL_SEND_APPROVED" -> TaskExecutionStatus.AWAITING_USER_APPROVAL
            else -> TaskExecutionStatus.SCHEDULED
        }

        val item = ScheduledTaskItem(
            taskId = taskId,
            ownerId = ownerId,
            title = title.trim().ifBlank { "Scheduled Task" }.take(200),
            description = description.trim().take(2000),
            actionPlan = actionPlan,
            scheduleType = scheduleType,
            scheduledAt = effectiveScheduledAt,
            timezone = timezone.ifBlank { ZoneId.systemDefault().id },
            recurrence = validatedRecurrence,
            executionStatus = initialStatus,
            requiredIntegrations = requiredIntegrations,
            approvalStatus = approvalStatus,
            notificationPreferences = notificationPreferences,
            createdAt = now,
            updatedAt = now,
            lastExecutedAt = 0L,
            nextExecutionAt = effectiveScheduledAt,
            idempotencyKey = ScheduledTaskItem.generateIdempotencyKey(taskId, effectiveScheduledAt)
        )

        scheduleDao.upsertTask(item.toEntity(syncState = if (ownerId == GUEST_OWNER_ID) "local" else "pending"))
        com.example.data.space.SpaceSearchEngine.indexScheduleAsync(
            context = appContext,
            uid = ownerId,
            taskId = item.taskId,
            title = item.title,
            description = item.description,
            updatedAt = item.updatedAt
        )
        if (item.executionStatus == TaskExecutionStatus.SCHEDULED) {
            ScheduleWorkAndAlarmScheduler.scheduleTask(appContext, item)
        }
        if (ownerId != GUEST_OWNER_ID) {
            try {
                saveScheduledTaskToCloud(ownerId, item)
                scheduleDao.upsertTask(item.toEntity(syncState = "synced"))
            } catch (_: Exception) {
            }
        }
        return Result.success(item)
    }

    suspend fun updateTask(updated: ScheduledTaskItem): Result<ScheduledTaskItem> {
        val now = System.currentTimeMillis()
        val refreshed = updated.copy(
            title = updated.title.trim().ifBlank { "Scheduled Task" }.take(200),
            description = updated.description.trim().take(2000),
            updatedAt = now,
            idempotencyKey = ScheduledTaskItem.generateIdempotencyKey(updated.taskId, updated.nextExecutionAt)
        )
        scheduleDao.upsertTask(refreshed.toEntity(syncState = if (refreshed.ownerId == GUEST_OWNER_ID) "local" else "pending"))
        com.example.data.space.SpaceSearchEngine.indexScheduleAsync(
            context = appContext,
            uid = refreshed.ownerId,
            taskId = refreshed.taskId,
            title = refreshed.title,
            description = refreshed.description,
            updatedAt = refreshed.updatedAt
        )
        ScheduleWorkAndAlarmScheduler.scheduleTask(appContext, refreshed)
        if (refreshed.ownerId != GUEST_OWNER_ID) {
            try {
                saveScheduledTaskToCloud(refreshed.ownerId, refreshed)
                scheduleDao.upsertTask(refreshed.toEntity(syncState = "synced"))
            } catch (_: Exception) {
            }
        }
        return Result.success(refreshed)
    }

    suspend fun pauseTask(taskId: String): Result<ScheduledTaskItem> {
        val current = getTaskById(taskId)
            ?: return Result.failure(IllegalArgumentException("Task not found"))
        val paused = current.copy(
            executionStatus = TaskExecutionStatus.PAUSED,
            updatedAt = System.currentTimeMillis()
        )
        ScheduleWorkAndAlarmScheduler.cancelScheduledTask(appContext, taskId)
        scheduleDao.upsertTask(paused.toEntity(syncState = if (paused.ownerId == GUEST_OWNER_ID) "local" else "pending"))
        if (paused.ownerId != GUEST_OWNER_ID) {
            try {
                saveScheduledTaskToCloud(paused.ownerId, paused)
                scheduleDao.upsertTask(paused.toEntity(syncState = "synced"))
            } catch (_: Exception) {
            }
        }
        return Result.success(paused)
    }

    suspend fun resumeTask(taskId: String): Result<ScheduledTaskItem> {
        val current = getTaskById(taskId)
            ?: return Result.failure(IllegalArgumentException("Task not found"))
        val now = System.currentTimeMillis()
        val nextTime = if (current.nextExecutionAt > now) {
            current.nextExecutionAt
        } else if (current.recurrence.frequency != RecurrenceFrequency.NONE) {
            ScheduleTimeCalculator.computeNextExecutionEpochMillis(
                baseEpochMillis = current.scheduledAt,
                recurrence = current.recurrence,
                timezoneId = current.timezone,
                afterEpochMillis = now
            ) ?: (now + 3600_000L)
        } else {
            now + 3600_000L
        }

        val resumed = current.copy(
            executionStatus = TaskExecutionStatus.SCHEDULED,
            nextExecutionAt = nextTime,
            updatedAt = now,
            idempotencyKey = ScheduledTaskItem.generateIdempotencyKey(taskId, nextTime)
        )
        scheduleDao.upsertTask(resumed.toEntity(syncState = if (resumed.ownerId == GUEST_OWNER_ID) "local" else "pending"))
        ScheduleWorkAndAlarmScheduler.scheduleTask(appContext, resumed)
        if (resumed.ownerId != GUEST_OWNER_ID) {
            try {
                saveScheduledTaskToCloud(resumed.ownerId, resumed)
                scheduleDao.upsertTask(resumed.toEntity(syncState = "synced"))
            } catch (_: Exception) {
            }
        }
        return Result.success(resumed)
    }

    suspend fun duplicateTask(taskId: String): Result<ScheduledTaskItem> {
        val source = getTaskById(taskId)
            ?: return Result.failure(IllegalArgumentException("Task not found"))
        val now = System.currentTimeMillis()
        val targetMillis = if (source.nextExecutionAt > now) source.nextExecutionAt else now + 3600_000L
        return createConfirmedTask(
            ownerId = source.ownerId,
            title = "${source.title} (Copy)",
            description = source.description,
            actionPlan = source.actionPlan,
            scheduleType = source.scheduleType,
            scheduledAt = targetMillis,
            timezone = source.timezone,
            recurrence = source.recurrence,
            requiredIntegrations = source.requiredIntegrations,
            approvalStatus = source.approvalStatus,
            notificationPreferences = source.notificationPreferences
        )
    }

    suspend fun deleteTask(taskId: String): Result<Unit> {
        val existing = getTaskById(taskId)
        ScheduleWorkAndAlarmScheduler.cancelScheduledTask(appContext, taskId)
        scheduleDao.deleteExecutionHistoryForTask(taskId)
        scheduleDao.deleteTaskById(taskId)
        existing?.let {
            com.example.data.space.SpaceSearchEngine.removeByKeyAsync(appContext, it.ownerId, "schedule:$taskId")
        }
        if (existing != null && existing.ownerId != GUEST_OWNER_ID) {
            try {
                deleteScheduledTaskFromCloud(existing.ownerId, taskId)
            } catch (_: Exception) {
            }
        }
        return Result.success(Unit)
    }

    suspend fun runTaskNow(taskId: String): Result<TaskExecutionOutcome> {
        val current = getTaskById(taskId)
            ?: return Result.failure(IllegalArgumentException("Task not found"))
        val outcome = TaskExecutionEngine.executeTask(appContext, current, forceManualRun = true)
        syncTaskAndHistoryToCloudIfSignedIn(outcome.updatedTask, outcome.historyRecord)
        if (outcome.updatedTask.executionStatus == TaskExecutionStatus.SCHEDULED) {
            ScheduleWorkAndAlarmScheduler.scheduleTask(appContext, outcome.updatedTask)
        }
        return Result.success(outcome)
    }

    suspend fun approveExternalSendAndRun(taskId: String): Result<TaskExecutionOutcome> {
        val current = getTaskById(taskId)
            ?: return Result.failure(IllegalArgumentException("Task not found"))
        val approved = current.copy(
            approvalStatus = "FINAL_SEND_APPROVED",
            executionStatus = TaskExecutionStatus.SCHEDULED,
            updatedAt = System.currentTimeMillis()
        )
        scheduleDao.upsertTask(approved.toEntity())
        val outcome = TaskExecutionEngine.executeTask(appContext, approved, forceManualRun = true)
        syncTaskAndHistoryToCloudIfSignedIn(outcome.updatedTask, outcome.historyRecord)
        return Result.success(outcome)
    }

    // -------------------------------------------------------------------------
    // Integrations Management (Connect, Reconnect, Expired, Disconnect)
    // -------------------------------------------------------------------------

    suspend fun connectIntegration(
        ownerId: String,
        integrationId: String,
        connectedAccountLabel: String,
        grantedScopes: List<String>? = null,
        expiresAtMillis: Long = 0L
    ): Result<IntegrationServiceState> {
        val spec = IntegrationRegistry.getServiceById(integrationId)
            ?: return Result.failure(IllegalArgumentException("Unknown integration: $integrationId"))

        if (!spec.isBackendConfigured) {
            return Result.failure(
                IllegalStateException("${spec.title} requires external business API credentials before live connection.")
            )
        }

        val now = System.currentTimeMillis()
        val effectiveScopes = grantedScopes ?: spec.leastPrivilegeScopes
        val scopesArr = JSONArray()
        effectiveScopes.forEach { scopesArr.put(it) }

        val opaqueRefId = IntegrationRegistry.generateCredentialReferenceId(ownerId, integrationId)

        val entity = IntegrationConnectionEntity(
            id = "${ownerId}_${integrationId}",
            integrationId = integrationId,
            ownerId = ownerId,
            serviceName = spec.title,
            category = spec.category.name,
            connectionStatus = IntegrationConnectionStatus.CONNECTED.name,
            accountLabel = connectedAccountLabel.ifBlank { "Connected Account" }.take(200),
            grantedScopesJson = scopesArr.toString(),
            credentialReferenceId = opaqueRefId,
            connectedAt = now,
            expiresAt = expiresAtMillis,
            updatedAt = now,
            syncState = if (ownerId == GUEST_OWNER_ID) "local" else "pending"
        )

        scheduleDao.upsertIntegration(entity)

        // Automatically unblock any tasks waiting on this integration
        val tasks = scheduleDao.getTasksForOwnerOnce(ownerId).map { ScheduledTaskItem.fromEntity(it) }
        tasks.filter {
            it.executionStatus == TaskExecutionStatus.AWAITING_PERMISSION &&
                integrationId in it.requiredIntegrations
        }.forEach { blockedTask ->
            val unblocked = blockedTask.copy(
                executionStatus = TaskExecutionStatus.SCHEDULED,
                lastErrorReason = "",
                updatedAt = now
            )
            scheduleDao.upsertTask(unblocked.toEntity())
            ScheduleWorkAndAlarmScheduler.scheduleTask(appContext, unblocked)
            if (ownerId != GUEST_OWNER_ID) {
                try {
                    saveScheduledTaskToCloud(ownerId, unblocked)
                } catch (_: Exception) {
                }
            }
        }

        if (ownerId != GUEST_OWNER_ID) {
            try {
                saveIntegrationToCloud(ownerId, entity)
                scheduleDao.upsertIntegration(entity.copy(syncState = "synced"))
            } catch (_: Exception) {
            }
        }

        runCatching {
            com.example.data.plugins.PluginRepository(appContext, explicitFirestore = explicitFirestore)
                .reconcilePluginsWithIntegrations(ownerId)
        }

        val updatedState = getIntegrationsOnce(ownerId).first { it.spec.id == integrationId }
        return Result.success(updatedState)
    }

    suspend fun markIntegrationNeedsReauth(
        ownerId: String,
        integrationId: String,
        reason: String = "Connection expired. Please reconnect your account."
    ): Result<IntegrationServiceState> {
        val spec = IntegrationRegistry.getServiceById(integrationId)
            ?: return Result.failure(IllegalArgumentException("Unknown integration: $integrationId"))
        val existing = scheduleDao.getIntegrationById(ownerId, integrationId)
        val now = System.currentTimeMillis()

        val entity = IntegrationConnectionEntity(
            id = "${ownerId}_${integrationId}",
            integrationId = integrationId,
            ownerId = ownerId,
            serviceName = spec.title,
            category = spec.category.name,
            connectionStatus = IntegrationConnectionStatus.EXPIRED.name,
            accountLabel = existing?.accountLabel ?: reason.take(200),
            grantedScopesJson = existing?.grantedScopesJson ?: "[]",
            credentialReferenceId = existing?.credentialReferenceId
                ?: IntegrationRegistry.generateCredentialReferenceId(ownerId, integrationId),
            connectedAt = existing?.connectedAt ?: now,
            expiresAt = now - 1_000L,
            updatedAt = now,
            syncState = if (ownerId == GUEST_OWNER_ID) "local" else "pending"
        )
        scheduleDao.upsertIntegration(entity)
        if (ownerId != GUEST_OWNER_ID) {
            try {
                saveIntegrationToCloud(ownerId, entity)
                scheduleDao.upsertIntegration(entity.copy(syncState = "synced"))
            } catch (_: Exception) {
            }
        }
        runCatching {
            com.example.data.plugins.PluginRepository(appContext, explicitFirestore = explicitFirestore)
                .reconcilePluginsWithIntegrations(ownerId)
        }
        val updatedState = getIntegrationsOnce(ownerId).first { it.spec.id == integrationId }
        return Result.success(updatedState)
    }

    suspend fun disconnectIntegration(
        ownerId: String,
        integrationId: String
    ): Result<IntegrationServiceState> {
        val spec = IntegrationRegistry.getServiceById(integrationId)
            ?: return Result.failure(IllegalArgumentException("Unknown integration: $integrationId"))
        val now = System.currentTimeMillis()

        val entity = IntegrationConnectionEntity(
            id = "${ownerId}_${integrationId}",
            integrationId = integrationId,
            ownerId = ownerId,
            serviceName = spec.title,
            category = spec.category.name,
            connectionStatus = IntegrationConnectionStatus.DISCONNECTED.name,
            accountLabel = "",
            grantedScopesJson = "[]",
            credentialReferenceId = "",
            connectedAt = 0L,
            expiresAt = 0L,
            updatedAt = now,
            syncState = if (ownerId == GUEST_OWNER_ID) "local" else "pending"
        )
        scheduleDao.upsertIntegration(entity)

        // Mark any scheduled tasks that depend on this integration as AWAITING_PERMISSION
        val tasks = scheduleDao.getTasksForOwnerOnce(ownerId).map { ScheduledTaskItem.fromEntity(it) }
        tasks.filter {
            it.isActiveTabTask && integrationId in it.requiredIntegrations
        }.forEach { dependentTask ->
            val pausedForPerm = dependentTask.copy(
                executionStatus = TaskExecutionStatus.AWAITING_PERMISSION,
                lastErrorReason = "${spec.title} was disconnected. Reconnect ${spec.title} to resume this task.",
                updatedAt = now
            )
            ScheduleWorkAndAlarmScheduler.cancelScheduledTask(appContext, dependentTask.taskId)
            scheduleDao.upsertTask(pausedForPerm.toEntity())
            if (ownerId != GUEST_OWNER_ID) {
                try {
                    saveScheduledTaskToCloud(ownerId, pausedForPerm)
                } catch (_: Exception) {
                }
            }
        }

        if (ownerId != GUEST_OWNER_ID) {
            try {
                saveIntegrationToCloud(ownerId, entity)
                scheduleDao.upsertIntegration(entity.copy(syncState = "synced"))
            } catch (_: Exception) {
            }
        }
        runCatching {
            com.example.data.plugins.PluginRepository(appContext, explicitFirestore = explicitFirestore)
                .reconcilePluginsWithIntegrations(ownerId)
        }

        val updatedState = getIntegrationsOnce(ownerId).first { it.spec.id == integrationId }
        return Result.success(updatedState)
    }

    // -------------------------------------------------------------------------
    // Permission Record Persistence
    // -------------------------------------------------------------------------

    suspend fun recordPermissionState(
        ownerId: String,
        permissionKey: String,
        status: String
    ): Result<TaskPermissionRecordEntity> {
        val now = System.currentTimeMillis()
        val permId = "perm_${permissionKey.lowercase()}"
        val validStatus = when (status.uppercase()) {
            "GRANTED" -> "GRANTED"
            "DENIED" -> "DENIED"
            "REQUIRES_SETTINGS" -> "REQUIRES_SETTINGS"
            else -> "NOT_REQUESTED"
        }
        val record = TaskPermissionRecordEntity(
            id = "${ownerId}_$permId",
            permissionId = permId.take(80),
            ownerId = ownerId,
            permissionType = permissionKey.take(80),
            status = validStatus,
            updatedAt = now
        )
        scheduleDao.upsertPermissionRecord(record)
        if (ownerId != GUEST_OWNER_ID) {
            try {
                savePermissionRecordToCloud(ownerId, record)
            } catch (_: Exception) {
            }
        }
        return Result.success(record)
    }

    // -------------------------------------------------------------------------
    // Guest -> Signed-In Migration & Cloud Firestore Sync
    // -------------------------------------------------------------------------

    suspend fun migrateGuestDataToSignedInUser(userId: String) {
        if (userId.isBlank() || userId == GUEST_OWNER_ID) return
        val guestTasks = scheduleDao.getTasksForOwnerOnce(GUEST_OWNER_ID)
        guestTasks.forEach { entity ->
            val migrated = ScheduledTaskItem.fromEntity(entity).copy(
                ownerId = userId,
                updatedAt = System.currentTimeMillis()
            )
            scheduleDao.upsertTask(migrated.toEntity(syncState = "pending"))
            try {
                saveScheduledTaskToCloud(userId, migrated)
                scheduleDao.upsertTask(migrated.toEntity(syncState = "synced"))
            } catch (_: Exception) {
            }
        }
    }

    suspend fun syncTaskAndHistoryToCloudIfSignedIn(
        task: ScheduledTaskItem,
        history: TaskExecutionHistoryItem?
    ) {
        if (task.ownerId == GUEST_OWNER_ID || task.ownerId.isBlank()) return
        try {
            saveScheduledTaskToCloud(task.ownerId, task)
            scheduleDao.upsertTask(task.toEntity(syncState = "synced"))
        } catch (_: Exception) {
        }
        if (history != null) {
            try {
                saveExecutionHistoryToCloud(history.ownerId, history)
                scheduleDao.upsertExecutionHistory(history.toEntity(syncState = "synced"))
            } catch (_: Exception) {
            }
        }
    }

    fun startCloudSyncListeners(userId: String): List<ListenerRegistration> {
        val db = firestore ?: return emptyList()
        if (userId.isBlank() || userId == GUEST_OWNER_ID) return emptyList()

        val registrations = mutableListOf<ListenerRegistration>()

        val tasksReg = db.collection("users")
            .document(userId)
            .collection("scheduledTasks")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                repoScope.launch {
                    for (doc in snapshot.documents) {
                        val data = doc.data ?: continue
                        val task = mapDocumentToScheduledTask(userId, doc.id, data) ?: continue
                        scheduleDao.upsertTask(task.toEntity(syncState = "synced"))
                        if (task.executionStatus == TaskExecutionStatus.SCHEDULED) {
                            ScheduleWorkAndAlarmScheduler.scheduleTask(appContext, task)
                        }
                    }
                }
            }
        registrations.add(tasksReg)

        val integrationsReg = db.collection("users")
            .document(userId)
            .collection("integrations")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                repoScope.launch {
                    for (doc in snapshot.documents) {
                        val data = doc.data ?: continue
                        val entity = mapDocumentToIntegrationEntity(userId, doc.id, data) ?: continue
                        scheduleDao.upsertIntegration(entity)
                    }
                }
            }
        registrations.add(integrationsReg)

        return registrations
    }

    // -------------------------------------------------------------------------
    // Direct Cloud Firestore Operations (also used by ScheduleRepositoryRuleTest)
    // -------------------------------------------------------------------------

    suspend fun saveScheduledTaskToCloud(userId: String, task: ScheduledTaskItem) {
        val db = firestore ?: throw IllegalStateException("Firestore unavailable")
        db.collection("users")
            .document(userId)
            .collection("scheduledTasks")
            .document(task.taskId)
            .set(task.toFirestoreMap())
            .await()
    }

    suspend fun getScheduledTaskFromCloud(userId: String, taskId: String): ScheduledTaskItem? {
        val db = firestore ?: throw IllegalStateException("Firestore unavailable")
        val snap = db.collection("users")
            .document(userId)
            .collection("scheduledTasks")
            .document(taskId)
            .get()
            .await()
        if (!snap.exists()) return null
        val data = snap.data ?: return null
        return mapDocumentToScheduledTask(userId, snap.id, data)
    }

    suspend fun deleteScheduledTaskFromCloud(userId: String, taskId: String) {
        val db = firestore ?: throw IllegalStateException("Firestore unavailable")
        db.collection("users")
            .document(userId)
            .collection("scheduledTasks")
            .document(taskId)
            .delete()
            .await()
    }

    suspend fun saveIntegrationToCloud(userId: String, entity: IntegrationConnectionEntity) {
        val db = firestore ?: throw IllegalStateException("Firestore unavailable")
        val scopesList = mutableListOf<String>()
        try {
            val arr = JSONArray(entity.grantedScopesJson)
            for (i in 0 until arr.length()) {
                val s = arr.optString(i)
                if (s.isNotBlank()) scopesList.add(s)
            }
        } catch (_: Exception) {
        }
        val firestoreConnectionStatus = when (entity.connectionStatus) {
            "CONNECTED" -> "CONNECTED"
            "AVAILABLE" -> "AVAILABLE"
            "NEEDS_ATTENTION" -> "NEEDS_ATTENTION"
            "EXPIRED", "EXPIRED_OR_REAUTH_REQUIRED" -> "EXPIRED"
            else -> "DISCONNECTED"
        }
        val payload = mapOf(
            "integrationId" to entity.integrationId.take(80),
            "ownerId" to userId,
            "serviceName" to entity.serviceName.take(100),
            "category" to entity.category.take(40),
            "connectionStatus" to firestoreConnectionStatus,
            "grantedScopes" to scopesList.take(30),
            "accountLabel" to entity.accountLabel.take(200),
            "credentialReferenceId" to entity.credentialReferenceId.take(256),
            "connectedAt" to entity.connectedAt,
            "expiresAt" to entity.expiresAt,
            "updatedAt" to entity.updatedAt
        )
        db.collection("users")
            .document(userId)
            .collection("integrations")
            .document(entity.integrationId)
            .set(payload)
            .await()
    }

    suspend fun saveExecutionHistoryToCloud(userId: String, history: TaskExecutionHistoryItem) {
        val db = firestore ?: throw IllegalStateException("Firestore unavailable")
        db.collection("users")
            .document(userId)
            .collection("executionHistory")
            .document(history.executionId)
            .set(history.toFirestoreMap())
            .await()
    }

    suspend fun savePermissionRecordToCloud(userId: String, record: TaskPermissionRecordEntity) {
        val db = firestore ?: throw IllegalStateException("Firestore unavailable")
        val validStatus = when (record.status.uppercase()) {
            "GRANTED" -> "GRANTED"
            "DENIED" -> "DENIED"
            "REQUIRES_SETTINGS" -> "REQUIRES_SETTINGS"
            else -> "NOT_REQUESTED"
        }
        val payload = mapOf(
            "permissionId" to record.permissionId.take(80),
            "ownerId" to userId,
            "permissionType" to record.permissionType.take(80),
            "status" to validStatus,
            "updatedAt" to record.updatedAt
        )
        db.collection("users")
            .document(userId)
            .collection("taskPermissions")
            .document(record.permissionId)
            .set(payload)
            .await()
    }

    private fun mapDocumentToScheduledTask(
        userId: String,
        docId: String,
        data: Map<String, Any>
    ): ScheduledTaskItem? {
        return try {
            val integrationsRaw = data["requiredIntegrations"] as? List<*> ?: emptyList<Any>()
            val integrations = integrationsRaw.mapNotNull { it as? String }
            ScheduledTaskItem(
                taskId = (data["taskId"] as? String)?.ifBlank { docId } ?: docId,
                ownerId = (data["ownerId"] as? String)?.ifBlank { userId } ?: userId,
                title = data["title"] as? String ?: "Scheduled Task",
                description = data["description"] as? String ?: "",
                actionPlan = TaskActionPlan.fromJsonString(data["actionPlan"] as? String),
                scheduleType = ScheduleType.fromString(data["scheduleType"] as? String),
                scheduledAt = (data["scheduledAt"] as? Number)?.toLong() ?: 0L,
                timezone = data["timezone"] as? String ?: ZoneId.systemDefault().id,
                recurrence = RecurrenceSpec.fromRawString(data["recurrence"] as? String),
                executionStatus = TaskExecutionStatus.fromString(data["executionStatus"] as? String),
                requiredIntegrations = integrations,
                approvalStatus = data["approvalStatus"] as? String ?: "APPROVED",
                notificationPreferences = NotificationPreferencesSpec.fromJsonString(data["notificationPreferences"] as? String),
                createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                lastExecutedAt = (data["lastExecutedAt"] as? Number)?.toLong() ?: 0L,
                nextExecutionAt = (data["nextExecutionAt"] as? Number)?.toLong() ?: 0L,
                idempotencyKey = data["idempotencyKey"] as? String ?: "",
                lastResultSummary = data["lastResultSummary"] as? String ?: "",
                lastErrorReason = data["lastErrorReason"] as? String ?: "",
                retryCount = (data["retryCount"] as? Number)?.toInt() ?: 0
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun mapDocumentToIntegrationEntity(
        userId: String,
        docId: String,
        data: Map<String, Any>
    ): IntegrationConnectionEntity? {
        return try {
            val scopesRaw = data["grantedScopes"] as? List<*> ?: emptyList<Any>()
            val scopesArr = JSONArray()
            scopesRaw.mapNotNull { it as? String }.forEach { scopesArr.put(it) }
            val integrationId = (data["integrationId"] as? String)?.ifBlank { docId } ?: docId
            IntegrationConnectionEntity(
                id = "${userId}_$integrationId",
                integrationId = integrationId,
                ownerId = (data["ownerId"] as? String)?.ifBlank { userId } ?: userId,
                serviceName = data["serviceName"] as? String ?: docId,
                category = data["category"] as? String ?: "WEB",
                connectionStatus = data["connectionStatus"] as? String ?: "DISCONNECTED",
                accountLabel = data["accountLabel"] as? String ?: "",
                grantedScopesJson = scopesArr.toString(),
                credentialReferenceId = data["credentialReferenceId"] as? String ?: "",
                connectedAt = (data["connectedAt"] as? Number)?.toLong() ?: 0L,
                expiresAt = (data["expiresAt"] as? Number)?.toLong() ?: 0L,
                updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                syncState = "synced"
            )
        } catch (_: Exception) {
            null
        }
    }
}
