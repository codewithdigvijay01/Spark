package com.example.ui.screens.coding

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONObject
import java.util.Locale

/** A user can authorize either a specific budget or the exact server-staged patch.
 * Unknown request types never inherit a paid approval or an edit confirmation.
 */
@Composable
internal fun StudioApproval(approval: JSONObject, busy: Boolean, decide: (String, JSONObject) -> Unit) {
    val id = approval.optionalText("id")
    val kind = approval.optionalText("kind")
    val digest = approval.optionalText("digest")
    val patch = approval.optionalText("patch")
    val usd = approval.optDouble("usd", Double.NaN)
    val edit = kind == "protected_edit" && digest.matches(Regex("[0-9a-f]{64}")) && patch.length in 1..48000
    val paid = kind in setOf("", "paid_qa") && approval.optionalText("model") == META_ID &&
        usd.isFinite() && usd > 0 && usd <= 0.05
    var open by remember(id, digest) { mutableStateOf(false) }
    fun send(action: String) {
        if (busy || id.isBlank()) return
        val body = JSONObject().put("approvalId", id)
        if (edit) body.put("digest", digest)
        open = false
        decide(action, body)
    }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(18.dp))
        .background(ink.paper).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val title = when {
            edit -> "Review file changes"
            paid -> "Meta QA needs approval"
            else -> "Approval unavailable"
        }
        Text(title, color = ink.text, fontWeight = FontWeight.SemiBold)
        when {
            edit -> {
                val reasons = approval.optJSONArray("reasons").entries()
                for (item in reasons.take(3)) HelpText(item.optionalText("path") + " · " + item.optionalText("reason"))
                if (reasons.size > 3) HelpText("Plus " + (reasons.size - 3) + " protected files")
                HelpText("Review the full diff before writing. Rejecting stops the task and keeps your current files.")
            }
            paid -> {
                if (approval.optBoolean("unconfirmed")) {
                    HelpText("The last review was interrupted and may have been charged. Reapproving keeps the original spending cap.")
                }
                HelpText("Allow Meta Muse Ember 1.1 to review this project for up to USD " +
                    String.format(Locale.US, "%.2f", usd) + " in total? Rejecting stops the task.")
            }
            else -> HelpText("The approval could not be verified. Check for updates before continuing.")
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (edit) StudioPill("Review diff", strong = true, enabled = !busy && id.isNotBlank()) { open = true }
            if (paid) StudioPill("Approve", strong = true, enabled = !busy && id.isNotBlank()) { send("approve") }
            StudioPill("Reject", enabled = !busy && id.isNotBlank()) { send("reject") }
        }
    }
    if (edit && open) {
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(ink.iosBackground).systemBarsPadding().padding(16.dp)
                .testTag("studio_approval_patch"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { open = false }) { Icon(Icons.Outlined.Close, "Close diff", tint = ink.text) }
                    Text("Proposed changes", color = ink.text, fontWeight = FontWeight.SemiBold)
                }
                HelpText("Approving applies this exact patch and creates a checkpoint first.")
                Box(Modifier.fillMaxWidth().weight(1f)) { StudioSource(patch, true) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudioPill("Approve changes", strong = true, enabled = !busy) { send("approve") }
                    StudioPill("Reject", enabled = !busy) { send("reject") }
                }
            }
        }
    }
}
