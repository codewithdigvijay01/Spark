package com.example.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.navigation.*
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkTabEditor(
    pins: List<SparkPlace>,
    access: SparkAccess,
    sync: TabSync,
    focus: SparkPlace?,
    reduceMotion: Boolean,
    onChange: (List<SparkPlace>?) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    val t = LocalSparkTokens.current
    val status = when (sync) {
        TabSync.LOCAL -> "Saved on this device"
        TabSync.CHECKING -> "Checking account preferences"
        TabSync.SAVING -> "Saved locally · Sync pending"
        TabSync.SYNCED -> "Synced with your account"
        TabSync.OFFLINE -> "Offline · Using saved tabs"
        TabSync.UNAVAILABLE -> "Saved locally · Sync unavailable"
        TabSync.INVALID -> "Some settings are invalid · Using safe tabs"
    }
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.iosInputBackground, contentColor = t.iosPrimaryText,
        modifier = Modifier.testTag("spark_tab_editor")
    ) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tab bar", style = SparkStyle.title, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Done", color = t.accentInk, fontWeight = FontWeight.SemiBold) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${pins.size} of 5  ·  $status", style = SparkStyle.hint, color = t.iosSecondaryText,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                if (sync in listOf(TabSync.OFFLINE, TabSync.INVALID, TabSync.UNAVAILABLE, TabSync.SAVING))
                    TextButton(onRetry) { Text("Retry", color = t.accentInk) }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).padding(top = 10.dp),
                contentPadding = PaddingValues(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                itemsIndexed(pins, key = { _, p -> p.id }) { i, p ->
                    Row(Modifier.then(if (reduceMotion) Modifier else Modifier.animateItem())
                        .fillMaxWidth().background(if (p == focus) t.brand.copy(alpha = .10f) else t.iosBackground,
                            RoundedCornerShape(17.dp)).padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
                        .testTag("pinned_${p.id}"), verticalAlignment = Alignment.CenterVertically) {
                        Icon(p.icon, null, Modifier.size(19.dp))
                        Text(p.label, style = SparkStyle.row, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                        IconButton(onClick = { onChange(PinnedTabs.move(pins, i, -1)) }, enabled = i > 0,
                            modifier = Modifier.testTag("earlier_${p.id}")) {
                            Icon(Icons.Outlined.KeyboardArrowUp, "Move ${p.label} earlier")
                        }
                        IconButton(onClick = { onChange(PinnedTabs.move(pins, i, 1)) }, enabled = i < pins.lastIndex,
                            modifier = Modifier.testTag("later_${p.id}")) {
                            Icon(Icons.Outlined.KeyboardArrowDown, "Move ${p.label} later")
                        }
                        IconButton(onClick = { onChange(PinnedTabs.remove(pins, p)) }, enabled = pins.size > 1,
                            modifier = Modifier.testTag("unpin_${p.id}")) {
                            Icon(Icons.Outlined.RemoveCircleOutline, "Unpin ${p.label}", Modifier.size(20.dp),
                                tint = if (pins.size > 1) t.accentInk else t.iosSecondaryText.copy(alpha = .35f))
                        }
                    }
                }
                item("hint") {
                    Text(when (pins.size) {
                        1 -> "Keep at least one tab. Other tools are still in ${SparkPlace.HUB.label}."
                        5 -> "Remove a tab to make room for another."
                        else -> "Also available"
                    }, color = t.iosSecondaryText, style = SparkStyle.hint, modifier = Modifier.padding(vertical = 10.dp))
                }
                items(access.available.filter { it !in pins }, key = { it.id }) { p ->
                    Row(Modifier.then(if (reduceMotion) Modifier else Modifier.animateItem())
                        .padding(start = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(p.icon, null, Modifier.size(19.dp))
                        Text(p.label, style = SparkStyle.row, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                        IconButton({ onChange(PinnedTabs.add(pins, p)) }, enabled = pins.size < 5,
                            modifier = Modifier.testTag("pin_${p.id}")) {
                            Icon(Icons.Outlined.AddCircleOutline, "Pin ${p.label} to tab bar", Modifier.size(22.dp))
                        }
                    }
                }
                item("defaults") {
                    TextButton(onClick = { onChange(null) }) {
                        Text("Use default tabs", color = t.accentInk)
                    }
                }
            }
        }
    }
}
