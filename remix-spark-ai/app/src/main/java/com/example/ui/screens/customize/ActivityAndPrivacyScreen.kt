package com.example.ui.screens.customize

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.data.customize.ActionReversibility
import com.example.data.customize.ActivityLogCategory
import com.example.data.customize.SparkActivityLogEntry
import com.example.data.customize.SparkActivityLogManager
import com.example.data.plugins.PluginOAuthManager
import com.example.device.DeviceCapabilityRegistry
import com.example.util.SparkHaptics
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

@Composable
fun ActivityAndPrivacyScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(Unit) {
        SparkActivityLogManager.initializeIfNeeded(context)
        DeviceCapabilityRegistry.refreshAll(context)
        PluginOAuthManager.ensureInitialized(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                DeviceCapabilityRegistry.refreshAll(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    CustomizeFrameMonitorEffect()

    val entries by SparkActivityLogManager.entries.collectAsState()
    val deviceStatuses by DeviceCapabilityRegistry.statuses.collectAsState()
    val connectedAccounts by PluginOAuthManager.connectedAccountsFlow.collectAsState()

    var selectedCategory by remember { mutableStateOf<ActivityLogCategory?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successTriggerKey by remember { mutableStateOf(0L) }
    var showClearLogDialog by remember { mutableStateOf(false) }
    var showDeleteAllDataDialog by remember { mutableStateOf(false) }
    var isDeletingData by remember { mutableStateOf(false) }

    val filteredEntries = remember(entries, selectedCategory) {
        if (selectedCategory == null) entries
        else entries.filter { it.category == selectedCategory }
    }

    val listState = rememberLazyListState()
    val collapseFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 130f).coerceIn(0f, 1f)
        }
    }

    CustomizePredictiveBackWrapper(onBack = onBack) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("activity_and_privacy_screen"),
            containerColor = CustomizePalette.Background,
            topBar = {
                CustomizeCollapsibleLargeTitleBar(
                    title = "Activity & privacy",
                    collapseFractionProvider = { collapseFraction },
                    onBack = onBack,
                    trailingContent = {
                        DrawOnCheckmarkBadge(triggerKey = successTriggerKey)
                        if (entries.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, CustomizePalette.CardBorder),
                                modifier = Modifier
                                    .customizePressScale097()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        SparkHaptics.lightTap(view)
                                        showClearLogDialog = true
                                    }
                                    .testTag("activity_clear_all_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteSweep,
                                        contentDescription = null,
                                        tint = CustomizePalette.PrimaryText,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Clear all",
                                        color = CustomizePalette.PrimaryText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CustomizeMorphingHeaderIcon(
                            icon = Icons.Default.History,
                            tint = Color(0xFF0F766E),
                            containerColor = Color(0xFFCCFBF1)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            CustomizeLargeTitleHeaderItem(
                                title = "Activity & privacy",
                                subtitle = "Local-only action log with instant Undo, permission audit, and data controls.",
                                collapseFractionProvider = { collapseFraction }
                            )
                        }
                    }
                }

                // Local-only privacy guarantee card
                item(key = "privacy_guarantee") {
                    CustomizeGroupCard(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .customizeStaggeredEntry(index = 0)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color(0xFFDCFCE7)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = Color(0xFF15803D),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Stored only on this device",
                                    color = CustomizePalette.PrimaryText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Activity entries are never uploaded to servers and are automatically deleted after 30 days.",
                                    color = CustomizePalette.SecondaryText,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }

                if (!statusMessage.isNullOrBlank() || !errorMessage.isNullOrBlank()) {
                    item(key = "feedback_banner") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (errorMessage != null) Color(0xFFFEF2F2) else Color(0xFFF0FDF4),
                            border = BorderStroke(
                                1.dp,
                                if (errorMessage != null) Color(0xFFFECACA) else Color(0xFFBBF7D0)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .customizeErrorShakeAndBorder(errorMessage)
                        ) {
                            Text(
                                text = errorMessage ?: statusMessage.orEmpty(),
                                color = if (errorMessage != null) Color(0xFFB91C1C) else Color(0xFF15803D),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                // Category filter row
                item(key = "category_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val allSelected = selectedCategory == null
                        FilterPill(
                            label = "All (${entries.size})",
                            selected = allSelected,
                            onClick = {
                                SparkHaptics.selectionTick(view)
                                selectedCategory = null
                            }
                        )
                        ActivityLogCategory.entries.forEach { cat ->
                            val count = entries.count { it.category == cat }
                            FilterPill(
                                label = "${cat.label} ($count)",
                                selected = selectedCategory == cat,
                                onClick = {
                                    SparkHaptics.selectionTick(view)
                                    selectedCategory = cat
                                }
                            )
                        }
                    }
                }

                // Activity Log entries or Empty state
                if (filteredEntries.isEmpty()) {
                    item(key = "empty_log") {
                        CustomizeGroupCard(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .customizeStaggeredEntry(index = 1)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = CustomizePalette.ChevronTint,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No activity recorded yet",
                                    color = CustomizePalette.PrimaryText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Real actions Spark takes — phone controls, Gmail reads/drafts, Calendar updates, and memory saves — appear here with verified results and Undo.",
                                    color = CustomizePalette.SecondaryText,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(filteredEntries, key = { _, e -> e.id }) { idx, entry ->
                        ActivityLogEntryCard(
                            entry = entry,
                            index = idx,
                            onUndo = {
                                SparkHaptics.selectionTick(view)
                                errorMessage = null
                                scope.launch {
                                    val res = SparkActivityLogManager.performUndo(context, entry.id)
                                    if (res.success) {
                                        statusMessage = res.message
                                        successTriggerKey = System.currentTimeMillis()
                                    } else {
                                        errorMessage = res.message
                                    }
                                }
                            }
                        )
                    }
                }

                // Permission Status Section
                item(key = "permissions_section") {
                    val callGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CALL_PHONE
                    ) == PackageManager.PERMISSION_GRANTED
                    val contactsGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.READ_CONTACTS
                    ) == PackageManager.PERMISSION_GRANTED
                    val locationGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    val writeSettingsGranted = deviceStatuses.firstOrNull { it.spec.id == "brightness" }?.isReady == true ||
                        DeviceCapabilityRegistry.canWriteSystemSettings(context)
                    val dndGranted = deviceStatuses.firstOrNull { it.spec.id == "dnd" }?.isReady == true ||
                        DeviceCapabilityRegistry.hasNotificationPolicyAccess(context)
                    val accessibilityGranted = deviceStatuses.firstOrNull { it.spec.id == "wifi" }?.isReady == true

                    CustomizeGroupCard(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .customizeStaggeredEntry(index = 3)
                            .testTag("activity_permissions_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = null,
                                    tint = CustomizePalette.AccentBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Permission Status",
                                    color = CustomizePalette.PrimaryText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            PermissionStatusRow("Phone calls (CALL_PHONE)", callGranted)
                            PermissionStatusRow("Contacts lookup (READ_CONTACTS)", contactsGranted)
                            PermissionStatusRow("Modify System Settings (Brightness/Rotate)", writeSettingsGranted)
                            PermissionStatusRow("Do Not Disturb Policy", dndGranted)
                            PermissionStatusRow("Accessibility Quick Settings", accessibilityGranted)
                            PermissionStatusRow("Approximate Location", locationGranted)
                        }
                    }
                }

                // Connected Accounts Section
                item(key = "connected_accounts_section") {
                    val gmailAcc = connectedAccounts.firstOrNull { it.integrationId == "google_gmail" && it.isPrimary }
                        ?: connectedAccounts.firstOrNull { it.integrationId == "google_gmail" }
                    val calendarAcc = connectedAccounts.firstOrNull { it.integrationId == "google_calendar" && it.isPrimary }
                        ?: connectedAccounts.firstOrNull { it.integrationId == "google_calendar" }
                    val firebaseEmail = remember {
                        try {
                            Firebase.auth.currentUser?.email
                        } catch (_: Exception) {
                            null
                        }
                    }

                    CustomizeGroupCard(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .customizeStaggeredEntry(index = 4)
                            .testTag("activity_connected_accounts_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = Color(0xFF0F766E),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Connected Accounts",
                                    color = CustomizePalette.PrimaryText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            AccountStatusRow(
                                label = "Spark Cloud Account",
                                statusText = firebaseEmail ?: "Guest (local session)"
                            )
                            AccountStatusRow(
                                label = "Gmail Plugin",
                                statusText = gmailAcc?.accountEmail?.ifBlank { "Connected" } ?: "Not connected"
                            )
                            AccountStatusRow(
                                label = "Google Calendar Plugin",
                                statusText = calendarAcc?.accountEmail?.ifBlank { "Connected" } ?: "Not connected"
                            )
                        }
                    }
                }

                // Delete my Spark data card
                item(key = "delete_spark_data_card") {
                    CustomizeGroupCard(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .customizeStaggeredEntry(index = 5)
                            .testTag("delete_spark_data_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Text(
                                text = "Delete my Spark data",
                                color = Color(0xFFDC2626),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Permanently deletes your saved memories, memory summary, personality & voice settings, Spark modes, password vault, connected Google tokens, and local activity log.",
                                color = CustomizePalette.SecondaryText,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = {
                                    SparkHaptics.selectionTick(view)
                                    showDeleteAllDataDialog = true
                                },
                                enabled = !isDeletingData,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, Color(0xFFFECACA)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = Color(0xFFFEF2F2),
                                    contentColor = Color(0xFFDC2626)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("delete_my_spark_data_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteForever,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isDeletingData) "Deleting Spark data..." else "Delete my Spark data",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearLogDialog) {
        AlertDialog(
            onDismissRequest = { showClearLogDialog = false },
            containerColor = Color.White,
            title = {
                Text(
                    text = "Clear activity log?",
                    color = CustomizePalette.PrimaryText,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This removes all local activity entries from this device. Past actions will no longer show Undo chips.",
                    color = CustomizePalette.SecondaryText
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        SparkActivityLogManager.clearAll(context)
                        showClearLogDialog = false
                        statusMessage = "Local activity log cleared."
                        successTriggerKey = System.currentTimeMillis()
                    }
                ) {
                    Text("Clear all", color = Color(0xFFDC2626), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogDialog = false }) {
                    Text("Cancel", color = CustomizePalette.SecondaryText)
                }
            }
        )
    }

    if (showDeleteAllDataDialog) {
        AlertDialog(
            onDismissRequest = { if (!isDeletingData) showDeleteAllDataDialog = false },
            containerColor = Color.White,
            title = {
                Text(
                    text = "Delete all Spark data?",
                    color = Color(0xFFDC2626),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This permanently deletes your cloud memories, settings, Spark modes, connected Gmail/Calendar tokens, on-device password vault, chat history, and activity log. This cannot be undone.",
                    color = CustomizePalette.SecondaryText
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isDeletingData = true
                        scope.launch {
                            val res = SparkActivityLogManager.deleteAllUserSparkData(context)
                            isDeletingData = false
                            showDeleteAllDataDialog = false
                            if (res.success) {
                                statusMessage = res.message
                                successTriggerKey = System.currentTimeMillis()
                            } else {
                                errorMessage = res.message
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text("Delete everything", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAllDataDialog = false },
                    enabled = !isDeletingData
                ) {
                    Text("Cancel", color = CustomizePalette.SecondaryText)
                }
            }
        )
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) CustomizePalette.PrimaryText else Color.White,
        border = BorderStroke(1.dp, if (selected) CustomizePalette.PrimaryText else CustomizePalette.CardBorder),
        modifier = Modifier
            .customizePressScale097()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else CustomizePalette.PrimaryText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun ActivityLogEntryCard(
    entry: SparkActivityLogEntry,
    index: Int,
    onUndo: () -> Unit
) {
    val iconVector: ImageVector = when (entry.category) {
        ActivityLogCategory.PHONE_CONTROL -> Icons.Default.PhoneAndroid
        ActivityLogCategory.GMAIL -> Icons.Default.Email
        ActivityLogCategory.CALENDAR -> Icons.Default.CalendarMonth
        ActivityLogCategory.MEMORY -> Icons.Default.Memory
        ActivityLogCategory.MODE -> Icons.Default.Bolt
    }
    val iconTint: Color = when (entry.category) {
        ActivityLogCategory.PHONE_CONTROL -> Color(0xFF2563EB)
        ActivityLogCategory.GMAIL -> Color(0xFFDC2626)
        ActivityLogCategory.CALENDAR -> Color(0xFF0284C7)
        ActivityLogCategory.MEMORY -> Color(0xFF7C3AED)
        ActivityLogCategory.MODE -> Color(0xFF0D9488)
    }

    CustomizeGroupCard(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .customizeStaggeredEntry(index = index, playOncePerOpen = false)
            .testTag("activity_log_item_${entry.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(iconTint.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = entry.title,
                            color = CustomizePalette.PrimaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = entry.formattedTimestamp(),
                            color = CustomizePalette.SecondaryText,
                            fontSize = 11.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = entry.summary,
                        color = CustomizePalette.SecondaryText,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Verified result pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (entry.isSuccess) Color(0xFFF0FDF4) else Color(0xFFFEF2F2),
                    border = BorderStroke(
                        1.dp,
                        if (entry.isSuccess) Color(0xFFBBF7D0) else Color(0xFFFECACA)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (entry.isSuccess) Color(0xFF16A34A) else Color(0xFFDC2626),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (entry.reversibility == ActionReversibility.UNDONE && entry.undoVerificationSummary.isNotBlank()) {
                                "Undone · ${entry.undoVerificationSummary}"
                            } else {
                                "Verified: ${entry.verifiedResult}"
                            },
                            color = if (entry.isSuccess) Color(0xFF15803D) else Color(0xFFB91C1C),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Undo chip OR Undone badge OR Can't undo badge
                when {
                    entry.canUndoNow -> {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = CustomizePalette.PrimaryText,
                            modifier = Modifier
                                .customizePressScale097()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onUndo)
                                .testTag("activity_undo_chip_${entry.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = "Undo",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Undo",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    entry.reversibility == ActionReversibility.UNDONE -> {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFFF1F5F9)
                        ) {
                            Text(
                                text = "Undone",
                                color = CustomizePalette.SecondaryText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    entry.reversibility == ActionReversibility.CANNOT_UNDO -> {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, CustomizePalette.CardBorder)
                        ) {
                            Text(
                                text = entry.cannotUndoReason.ifBlank { "Can't undo" },
                                color = CustomizePalette.SecondaryText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    granted: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = CustomizePalette.PrimaryText,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (granted) Color(0xFFDCFCE7) else Color(0xFFF1F5F9)
        ) {
            Text(
                text = if (granted) "Allowed" else "Not granted",
                color = if (granted) Color(0xFF15803D) else CustomizePalette.SecondaryText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun AccountStatusRow(
    label: String,
    statusText: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = CustomizePalette.PrimaryText,
            fontSize = 13.sp
        )
        SlideCrossfadeValueText(
            text = statusText,
            color = CustomizePalette.SecondaryText,
            fontSizeSp = 12,
            fontWeight = FontWeight.SemiBold
        )
    }
}
