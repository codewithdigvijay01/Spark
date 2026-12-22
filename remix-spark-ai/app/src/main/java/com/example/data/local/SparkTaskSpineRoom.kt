package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.data.taskspine.SparkArtifactKind
import com.example.data.taskspine.SparkTaskArtifactRecord
import com.example.data.taskspine.SparkTaskEventRecord
import com.example.data.taskspine.SparkTaskEventType
import com.example.data.taskspine.SparkTaskRecord
import com.example.data.taskspine.SparkTaskState
import com.example.data.taskspine.SparkTaskType
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "spark_tasks",
    indices = [
        Index(value = ["uid", "updatedAtMs"]),
        Index(value = ["uid", "conversationId", "updatedAtMs"]),
        Index(value = ["uid", "idempotencyKey"]),
        Index(value = ["uid", "state"])
    ]
)
data class SparkTaskEntity(
    @PrimaryKey val taskId: String,
    val uid: String,
    val conversationId: String,
    val messageId: String? = null,
    val projectId: String? = null,
    val type: String,
    val state: String,
    val title: String,
    val activeStageLabel: String = "Queued",
    val idempotencyKey: String = "",
    val backendTaskId: String? = null,
    val modelId: String = "",
    val reasoningLevel: String = "medium",
    val latestSequence: Long = 0L,
    val errorMessage: String? = null,
    val canRetry: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = createdAtMs,
    val completedAtMs: Long? = null
) {
    fun toModel(): SparkTaskRecord = SparkTaskRecord(
        taskId = taskId,
        uid = uid,
        conversationId = conversationId,
        messageId = messageId,
        projectId = projectId,
        type = SparkTaskType.fromWireName(type),
        state = SparkTaskState.fromName(state),
        title = title,
        activeStageLabel = activeStageLabel,
        idempotencyKey = idempotencyKey,
        backendTaskId = backendTaskId,
        modelId = modelId,
        reasoningLevel = reasoningLevel,
        latestSequence = latestSequence,
        errorMessage = errorMessage,
        canRetry = canRetry,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        completedAtMs = completedAtMs
    )

    companion object {
        fun fromModel(model: SparkTaskRecord): SparkTaskEntity = SparkTaskEntity(
            taskId = model.taskId,
            uid = model.uid,
            conversationId = model.conversationId,
            messageId = model.messageId,
            projectId = model.projectId,
            type = model.type.wireName,
            state = model.state.name,
            title = model.title,
            activeStageLabel = model.activeStageLabel,
            idempotencyKey = model.idempotencyKey,
            backendTaskId = model.backendTaskId,
            modelId = model.modelId,
            reasoningLevel = model.reasoningLevel,
            latestSequence = model.latestSequence,
            errorMessage = model.errorMessage,
            canRetry = model.canRetry,
            createdAtMs = model.createdAtMs,
            updatedAtMs = model.updatedAtMs,
            completedAtMs = model.completedAtMs
        )
    }
}

@Entity(
    tableName = "spark_task_events",
    indices = [
        Index(value = ["taskId", "sequence"], unique = true),
        Index(value = ["uid", "taskId", "sequence"])
    ]
)
data class SparkTaskEventEntity(
    @PrimaryKey val eventId: String,
    val uid: String,
    val taskId: String,
    val sequence: Long,
    val type: String,
    val stageLabel: String = "",
    val actor: String = "orchestrator",
    val toolName: String = "",
    val message: String = "",
    val payloadJson: String = "{}",
    val createdAtMs: Long = System.currentTimeMillis()
) {
    fun toModel(): SparkTaskEventRecord = SparkTaskEventRecord(
        eventId = eventId,
        uid = uid,
        taskId = taskId,
        sequence = sequence,
        type = SparkTaskEventType.fromWireName(type),
        stageLabel = stageLabel,
        actor = actor,
        toolName = toolName,
        message = message,
        payloadJson = payloadJson,
        createdAtMs = createdAtMs
    )

    companion object {
        fun fromModel(model: SparkTaskEventRecord): SparkTaskEventEntity = SparkTaskEventEntity(
            eventId = model.eventId,
            uid = model.uid,
            taskId = model.taskId,
            sequence = model.sequence,
            type = model.type.wireName,
            stageLabel = model.stageLabel,
            actor = model.actor,
            toolName = model.toolName,
            message = model.message,
            payloadJson = model.payloadJson,
            createdAtMs = model.createdAtMs
        )
    }
}

@Entity(
    tableName = "spark_task_artifacts",
    indices = [
        Index(value = ["uid", "taskId", "createdAtMs"]),
        Index(value = ["uid", "kind"])
    ]
)
data class SparkTaskArtifactEntity(
    @PrimaryKey val artifactId: String,
    val uid: String,
    val taskId: String,
    val kind: String,
    val title: String,
    val mimeType: String = "application/octet-stream",
    val pathOrUrl: String,
    val sha256Checksum: String = "",
    val byteSize: Long = 0L,
    val metadataJson: String = "{}",
    val createdAtMs: Long = System.currentTimeMillis()
) {
    fun toModel(): SparkTaskArtifactRecord = SparkTaskArtifactRecord(
        artifactId = artifactId,
        uid = uid,
        taskId = taskId,
        kind = SparkArtifactKind.fromWireName(kind),
        title = title,
        mimeType = mimeType,
        pathOrUrl = pathOrUrl,
        sha256Checksum = sha256Checksum,
        byteSize = byteSize,
        metadataJson = metadataJson,
        createdAtMs = createdAtMs
    )

    companion object {
        fun fromModel(model: SparkTaskArtifactRecord): SparkTaskArtifactEntity = SparkTaskArtifactEntity(
            artifactId = model.artifactId,
            uid = model.uid,
            taskId = model.taskId,
            kind = model.kind.wireName,
            title = model.title,
            mimeType = model.mimeType,
            pathOrUrl = model.pathOrUrl,
            sha256Checksum = model.sha256Checksum,
            byteSize = model.byteSize,
            metadataJson = model.metadataJson,
            createdAtMs = model.createdAtMs
        )
    }
}

@Dao
interface SparkTaskSpineDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: SparkTaskEntity)

    @Query("SELECT * FROM spark_tasks WHERE uid = :uid AND taskId = :taskId LIMIT 1")
    suspend fun getTaskForUser(uid: String, taskId: String): SparkTaskEntity?

    @Query(
        """
        SELECT * FROM spark_tasks
        WHERE uid = :uid AND idempotencyKey = :idempotencyKey AND createdAtMs >= :minCreatedAtMs
        ORDER BY createdAtMs DESC
        LIMIT 1
        """
    )
    suspend fun findRecentByIdempotencyKeyForUser(
        uid: String,
        idempotencyKey: String,
        minCreatedAtMs: Long
    ): SparkTaskEntity?

    @Query("SELECT * FROM spark_tasks WHERE uid = :uid AND conversationId = :conversationId ORDER BY updatedAtMs DESC LIMIT :limit")
    fun observeTasksForConversation(uid: String, conversationId: String, limit: Int = 50): Flow<List<SparkTaskEntity>>

    @Query("SELECT * FROM spark_tasks WHERE uid = :uid ORDER BY updatedAtMs DESC LIMIT :limit")
    suspend fun listTasksForUser(uid: String, limit: Int = 100): List<SparkTaskEntity>

    @Query(
        """
        SELECT * FROM spark_tasks
        WHERE uid = :uid AND state IN ('QUEUED', 'PLANNING', 'RUNNING', 'AWAITING_APPROVAL', 'VERIFYING')
        ORDER BY updatedAtMs DESC
        """
    )
    suspend fun getInFlightTasksForUser(uid: String): List<SparkTaskEntity>

    @Query(
        """
        UPDATE spark_tasks
        SET state = :state,
            activeStageLabel = :activeStageLabel,
            latestSequence = CASE WHEN :latestSequence > latestSequence THEN :latestSequence ELSE latestSequence END,
            errorMessage = :errorMessage,
            canRetry = :canRetry,
            updatedAtMs = :updatedAtMs,
            completedAtMs = :completedAtMs
        WHERE uid = :uid AND taskId = :taskId
        """
    )
    suspend fun updateTaskStateForUser(
        uid: String,
        taskId: String,
        state: String,
        activeStageLabel: String,
        latestSequence: Long,
        errorMessage: String?,
        canRetry: Boolean,
        updatedAtMs: Long,
        completedAtMs: Long?
    )

    @Query("UPDATE spark_tasks SET latestSequence = :sequence, updatedAtMs = :updatedAtMs WHERE uid = :uid AND taskId = :taskId AND :sequence > latestSequence")
    suspend fun advanceLatestSequenceForUser(uid: String, taskId: String, sequence: Long, updatedAtMs: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvent(event: SparkTaskEventEntity): Long

    @Query(
        """
        SELECT * FROM spark_task_events
        WHERE uid = :uid AND taskId = :taskId AND sequence > :afterSequence
        ORDER BY sequence ASC
        """
    )
    suspend fun getEventsAfterSequenceForUser(
        uid: String,
        taskId: String,
        afterSequence: Long
    ): List<SparkTaskEventEntity>

    @Query(
        """
        SELECT * FROM spark_task_events
        WHERE uid = :uid AND taskId = :taskId
        ORDER BY sequence ASC
        """
    )
    fun observeEventsForTask(uid: String, taskId: String): Flow<List<SparkTaskEventEntity>>

    @Query("SELECT COALESCE(MAX(sequence), 0) FROM spark_task_events WHERE uid = :uid AND taskId = :taskId")
    suspend fun getMaxSequenceForTask(uid: String, taskId: String): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtifact(artifact: SparkTaskArtifactEntity)

    @Query(
        """
        SELECT * FROM spark_task_artifacts
        WHERE uid = :uid AND taskId = :taskId
        ORDER BY createdAtMs ASC
        """
    )
    suspend fun getArtifactsForTask(uid: String, taskId: String): List<SparkTaskArtifactEntity>

    @Query(
        """
        SELECT * FROM spark_task_artifacts
        WHERE uid = :uid AND taskId = :taskId
        ORDER BY createdAtMs ASC
        """
    )
    fun observeArtifactsForTask(uid: String, taskId: String): Flow<List<SparkTaskArtifactEntity>>

    @Query("DELETE FROM spark_task_artifacts WHERE uid = :uid")
    suspend fun deleteArtifactsForUser(uid: String)

    @Query("DELETE FROM spark_task_events WHERE uid = :uid")
    suspend fun deleteEventsForUser(uid: String)

    @Query("DELETE FROM spark_tasks WHERE uid = :uid")
    suspend fun deleteTasksForUser(uid: String)
}
