package com.example.data.workspace

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Categories of sensitive external actions that MUST obtain explicit user approval
 * before execution by Spark AI, Schedule, or Spark Automations.
 */
enum class SensitiveActionType(val label: String) {
    SEND_EMAIL("Send Email"),
    CREATE_OR_MODIFY_CALENDAR_EVENT("Calendar Change"),
    DELETE_CONNECTED_DATA("Delete Connected Data"),
    PUBLISH_EXTERNAL_CONTENT("Publish External Content"),
    EXTERNAL_MESSAGE("External Message")
}

enum class ApprovalDecisionStatus(val label: String) {
    PENDING("Pending Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    EXECUTED("Executed"),
    EXECUTION_FAILED("Execution Failed")
}

data class PendingActionApproval(
    val id: String = "apr_" + UUID.randomUUID().toString().replace("-", "").take(12),
    val ownerId: String = "local_guest",
    val sourceKind: String = "Automation", // "Schedule", "Automation", "Chat Plugin"
    val sourceId: String = "",
    val sourceTitle: String = "",
    val actionType: SensitiveActionType = SensitiveActionType.SEND_EMAIL,
    val proposedActionTitle: String,
    val connectedService: String,
    val targetSummary: String,
    val dataUsedPreview: String,
    val expectedOutcome: String,
    val payloadJson: String = "{}",
    val status: ApprovalDecisionStatus = ApprovalDecisionStatus.PENDING,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val decidedAtMillis: Long = 0L,
    val resultSummary: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("ownerId", ownerId)
        put("sourceKind", sourceKind)
        put("sourceId", sourceId)
        put("sourceTitle", sourceTitle)
        put("actionType", actionType.name)
        put("proposedActionTitle", proposedActionTitle)
        put("connectedService", connectedService)
        put("targetSummary", targetSummary)
        put("dataUsedPreview", dataUsedPreview)
        put("expectedOutcome", expectedOutcome)
        put("payloadJson", payloadJson)
        put("status", status.name)
        put("createdAtMillis", createdAtMillis)
        put("decidedAtMillis", decidedAtMillis)
        put("resultSummary", resultSummary)
    }

    companion object {
        fun fromJson(obj: JSONObject): PendingActionApproval? {
            return runCatching {
                PendingActionApproval(
                    id = obj.optString("id").ifBlank { "apr_${UUID.randomUUID().toString().take(8)}" },
                    ownerId = obj.optString("ownerId", "local_guest"),
                    sourceKind = obj.optString("sourceKind", "Automation"),
                    sourceId = obj.optString("sourceId", ""),
                    sourceTitle = obj.optString("sourceTitle", ""),
                    actionType = runCatching {
                        SensitiveActionType.valueOf(obj.optString("actionType"))
                    }.getOrDefault(SensitiveActionType.SEND_EMAIL),
                    proposedActionTitle = obj.optString("proposedActionTitle", "External Action"),
                    connectedService = obj.optString("connectedService", "Connected Service"),
                    targetSummary = obj.optString("targetSummary", ""),
                    dataUsedPreview = obj.optString("dataUsedPreview", ""),
                    expectedOutcome = obj.optString("expectedOutcome", ""),
                    payloadJson = obj.optString("payloadJson", "{}"),
                    status = runCatching {
                        ApprovalDecisionStatus.valueOf(obj.optString("status"))
                    }.getOrDefault(ApprovalDecisionStatus.PENDING),
                    createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                    decidedAtMillis = obj.optLong("decidedAtMillis", 0L),
                    resultSummary = obj.optString("resultSummary", "")
                )
            }.getOrNull()
        }
    }
}

/**
 * Persistent Action Approval Center engine.
 *
 * Guarantees that sensitive external actions (sending emails, modifying calendar events,
 * deleting connected data, publishing external content) are queued transparently for explicit
 * user Approve / Reject decisions, persisted locally and synced to Firestore when signed in.
 */
object ActionApprovalManager {

    private const val PREFS_NAME = "spark_action_approvals_v1"
    private const val KEY_ITEMS = "approval_items_json"
    private const val MAX_ITEMS = 120

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _approvals = MutableStateFlow<List<PendingActionApproval>>(emptyList())
    val approvals: StateFlow<List<PendingActionApproval>> = _approvals.asStateFlow()

    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            _approvals.value = loadLocal(context.applicationContext)
            initialized = true
        }
    }

    fun pendingCount(): Int = _approvals.value.count { it.status == ApprovalDecisionStatus.PENDING }

    fun enqueueApproval(
        context: Context,
        request: PendingActionApproval
    ): PendingActionApproval {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        val uid = currentOwnerId()
        val stamped = request.copy(
            ownerId = request.ownerId.takeUnless { it.isBlank() || it == "local_guest" } ?: uid,
            status = ApprovalDecisionStatus.PENDING,
            createdAtMillis = if (request.createdAtMillis > 0L) request.createdAtMillis else System.currentTimeMillis()
        )
        // Deduplicate pending identical sourceId + actionType requests
        val updated = (listOf(stamped) + _approvals.value.filterNot {
            it.status == ApprovalDecisionStatus.PENDING &&
                it.sourceId.isNotBlank() &&
                it.sourceId == stamped.sourceId &&
                it.actionType == stamped.actionType
        }).take(MAX_ITEMS)
        _approvals.value = updated
        persistLocal(appCtx, updated)
        syncItemToFirestoreIfSignedIn(appCtx, stamped)
        return stamped
    }

    fun markApprovedAndExecuted(
        context: Context,
        approvalId: String,
        resultSummary: String
    ) {
        updateStatus(
            context = context,
            approvalId = approvalId,
            newStatus = ApprovalDecisionStatus.EXECUTED,
            resultSummary = resultSummary
        )
    }

    fun markApproved(
        context: Context,
        approvalId: String,
        resultSummary: String = "Approved by user."
    ) {
        updateStatus(
            context = context,
            approvalId = approvalId,
            newStatus = ApprovalDecisionStatus.APPROVED,
            resultSummary = resultSummary
        )
    }

    fun markExecutionFailed(
        context: Context,
        approvalId: String,
        errorSummary: String
    ) {
        updateStatus(
            context = context,
            approvalId = approvalId,
            newStatus = ApprovalDecisionStatus.EXECUTION_FAILED,
            resultSummary = errorSummary
        )
    }

    fun rejectApproval(
        context: Context,
        approvalId: String,
        reason: String = "Rejected by user."
    ) {
        updateStatus(
            context = context,
            approvalId = approvalId,
            newStatus = ApprovalDecisionStatus.REJECTED,
            resultSummary = reason
        )
    }

    fun clearCompletedHistory(context: Context) {
        ensureInitialized(context)
        val pendingOnly = _approvals.value.filter { it.status == ApprovalDecisionStatus.PENDING }
        _approvals.value = pendingOnly
        persistLocal(context.applicationContext, pendingOnly)
    }

    private fun updateStatus(
        context: Context,
        approvalId: String,
        newStatus: ApprovalDecisionStatus,
        resultSummary: String
    ) {
        ensureInitialized(context)
        val now = System.currentTimeMillis()
        var modifiedItem: PendingActionApproval? = null
        val updated = _approvals.value.map { item ->
            if (item.id == approvalId) {
                val next = item.copy(
                    status = newStatus,
                    decidedAtMillis = now,
                    resultSummary = resultSummary
                )
                modifiedItem = next
                next
            } else {
                item
            }
        }
        _approvals.value = updated
        persistLocal(context.applicationContext, updated)
        modifiedItem?.let { syncItemToFirestoreIfSignedIn(context.applicationContext, it) }
    }

    private fun currentOwnerId(): String {
        return runCatching { Firebase.auth.currentUser?.uid }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "local_guest"
    }

    private fun loadLocal(context: Context): List<PendingActionApproval> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, "[]")
            .orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    PendingActionApproval.fromJson(obj)?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistLocal(context: Context, items: List<PendingActionApproval>) {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, arr.toString())
            .apply()
    }

    private fun syncItemToFirestoreIfSignedIn(context: Context, item: PendingActionApproval) {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return
        if (user.isAnonymous || item.ownerId != user.uid) return
        ioScope.launch {
            runCatching {
                val data = hashMapOf(
                    "id" to item.id,
                    "sourceKind" to item.sourceKind,
                    "sourceId" to item.sourceId,
                    "sourceTitle" to item.sourceTitle,
                    "actionType" to item.actionType.name,
                    "proposedActionTitle" to item.proposedActionTitle,
                    "connectedService" to item.connectedService,
                    "targetSummary" to item.targetSummary,
                    "expectedOutcome" to item.expectedOutcome,
                    "status" to item.status.name,
                    "createdAtMillis" to item.createdAtMillis,
                    "decidedAtMillis" to item.decidedAtMillis,
                    "resultSummary" to item.resultSummary.take(400)
                )
                Firebase.firestore(context.getString(com.example.R.string.firestore_database_id))
                    .collection("users")
                    .document(user.uid)
                    .collection("action_approvals")
                    .document(item.id)
                    .set(data)
            }
        }
    }
}
