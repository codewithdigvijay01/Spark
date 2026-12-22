package com.example.ui.screens.customize

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.security.PasswordStrengthLevel
import com.example.data.security.PasswordVaultManager
import com.example.data.security.SparkSecurityLockManager
import com.example.data.security.VaultPasswordEntry
import com.example.ui.components.SparkBackButton
import com.example.ui.components.SparkIconButton
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import kotlinx.coroutines.delay

@Composable
fun PasswordsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val lifecycleOwner = LocalLifecycleOwner.current

    val isUnlocked by PasswordVaultManager.isUnlocked.collectAsStateWithLifecycle()
    val entries by PasswordVaultManager.entries.collectAsStateWithLifecycle()
    val clipboardCountdown by PasswordVaultManager.clipboardCountdownSeconds.collectAsStateWithLifecycle()
    val hasSparkPassword by SparkSecurityLockManager.hasSparkPassword.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var gateError by remember { mutableStateOf<String?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSetSparkPasswordDialog by remember { mutableStateOf(false) }
    var showUnlockMethodDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<VaultPasswordEntry?>(null) }
    var showEntrySheet by remember { mutableStateOf(false) }
    var deletingEntry by remember { mutableStateOf<VaultPasswordEntry?>(null) }

    val revealedEntryIds = remember { mutableStateMapOf<String, Boolean>() }

    // Apply FLAG_SECURE to prevent screenshots and screen recordings while vault is visible
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        val hadFlagSecure = window != null &&
            (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        PasswordVaultManager.refreshMetadataCount(context)
        SparkSecurityLockManager.ensureLoaded(context)
        onDispose {
            if (window != null && !hadFlagSecure) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            PasswordVaultManager.lockVault()
        }
    }

    // Re-check 1-minute auto-lock whenever screen resumes or on periodic ticker while open
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> PasswordVaultManager.checkAutoLock()
                Lifecycle.Event.ON_STOP -> PasswordVaultManager.checkAutoLock()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isUnlocked) {
        if (isUnlocked) {
            while (true) {
                delay(5_000L)
                PasswordVaultManager.checkAutoLock()
            }
        } else {
            revealedEntryIds.clear()
        }
    }

    val performUnlock: () -> Unit = {
        val res = PasswordVaultManager.unlockVault(context)
        if (res.isSuccess) {
            gateError = null
        } else {
            gateError = res.exceptionOrNull()?.message ?: "Could not decrypt local vault."
        }
    }

    val filteredEntries = remember(entries, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) entries
        else entries.filter {
            it.serviceName.contains(q, ignoreCase = true) ||
                it.username.contains(q, ignoreCase = true) ||
                it.websiteUrl.contains(q, ignoreCase = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CustomizeColors.GroupedBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("passwords_screen")
    ) {
        // Header bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            SparkBackButton(
                onClick = {
                    SparkHaptics.tick(context)
                    PasswordVaultManager.lockVault()
                    onBack()
                },
                contentDescription = "Back",
                testTag = "passwords_back_button",
                modifier = Modifier.align(Alignment.CenterStart)
            )

            Text(
                text = "Passwords",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    letterSpacing = (-0.25).sp,
                    color = CustomizeColors.PrimaryText
                ),
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("passwords_screen_title")
            )

            if (isUnlocked) {
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SparkIconButton(
                        icon = Icons.Outlined.Lock,
                        contentDescription = "Lock vault",
                        onClick = {
                            SparkHaptics.tick(context)
                            PasswordVaultManager.lockVault()
                        },
                        testTag = "passwords_lock_now_button"
                    )
                    SparkIconButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Add password",
                        onClick = {
                            SparkHaptics.tick(context)
                            PasswordVaultManager.touchActivity()
                            editingEntry = null
                            showEntrySheet = true
                        },
                        testTag = "passwords_add_button"
                    )
                    Box {
                        SparkIconButton(
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = "Vault options",
                            onClick = {
                                SparkHaptics.tick(context)
                                PasswordVaultManager.touchActivity()
                                showOverflowMenu = true
                            }
                        )
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            modifier = Modifier
                                .background(CustomizeColors.CardBg)
                                .border(0.75.dp, CustomizeColors.HairlineBorder, RoundedCornerShape(16.dp))
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (hasSparkPassword) "Change Spark password" else "Set Spark password",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        color = CustomizeColors.PrimaryText
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showSetSparkPasswordDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Lock vault now",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        color = CustomizeColors.PrimaryText
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    PasswordVaultManager.lockVault()
                                }
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Honest local-only + uninstall warning banner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(CustomizeColors.CardBg)
                    .border(0.75.dp, CustomizeColors.HairlineBorder, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("passwords_uninstall_warning"),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = CustomizeColors.IconPersonality,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(18.dp)
                )
                Text(
                    text = "Encrypted with Android Keystore (AES-256-GCM) on this device only. Spark AI and cloud backups cannot read it — saved passwords are lost if you uninstall the app.",
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = CustomizeColors.SecondaryText,
                    modifier = Modifier.weight(1f)
                )
            }

            // 30s Clipboard countdown pill
            AnimatedVisibility(visible = clipboardCountdown > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CustomizeColors.PrimaryText)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("passwords_clipboard_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Password copied · clears in ${clipboardCountdown}s",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = Color.White
                    )
                    Text(
                        text = "Clear now",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color(0xFF60A5FA),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                SparkHaptics.tick(context)
                                PasswordVaultManager.clearClipboardNow(context)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (!isUnlocked) {
                // Locked gate screen
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val shape = RoundedCornerShape(28.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                            .shadow(
                                elevation = 2.dp,
                                shape = shape,
                                ambientColor = Color.Black.copy(alpha = 0.04f),
                                spotColor = Color.Black.copy(alpha = 0.06f)
                            )
                            .clip(shape)
                            .background(CustomizeColors.CardBg, shape)
                            .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(CustomizeColors.IconPasswords.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = CustomizeColors.IconPasswords,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Text(
                            text = "Vault is locked",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = CustomizeColors.PrimaryText
                        )

                        Text(
                            text = "Authenticate with your fingerprint, screen lock, or Spark password. Vault auto-locks after 1 minute.",
                            fontFamily = InterFont,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = CustomizeColors.SecondaryText
                        )

                        if (!gateError.isNullOrBlank()) {
                            Text(
                                text = gateError!!,
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                color = Color(0xFFFF3B30)
                            )
                        }

                        Button(
                            onClick = {
                                SparkHaptics.tick(context)
                                gateError = null
                                val canBio = SparkSecurityLockManager.canUseBiometricOrDeviceLock(context)
                                if (canBio && activity != null) {
                                    SparkSecurityLockManager.launchBiometricOrDeviceUnlock(
                                        activity = activity,
                                        title = "Unlock Passwords",
                                        subtitle = "Verify your identity to access saved credentials",
                                        onSuccess = { performUnlock() },
                                        onError = { msg ->
                                            if (msg.isNotBlank()) gateError = msg
                                        }
                                    )
                                } else {
                                    showUnlockMethodDialog = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CustomizeColors.PrimaryText,
                                contentColor = Color.White
                            ),
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("passwords_unlock_button")
                        ) {
                            Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Unlock vault", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = {
                                SparkHaptics.tick(context)
                                if (hasSparkPassword) {
                                    showUnlockMethodDialog = true
                                } else {
                                    showSetSparkPasswordDialog = true
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                text = if (hasSparkPassword) "Use Spark password" else "Set Spark password",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                color = CustomizeColors.PrimaryText
                            )
                        }
                    }
                }
            } else {
                // Unlocked Vault Content
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = {
                        PasswordVaultManager.touchActivity()
                        searchQuery = it
                    },
                    placeholder = {
                        Text("Search accounts or websites", fontFamily = InterFont, fontSize = 14.sp, color = CustomizeColors.SecondaryText)
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = CustomizeColors.SecondaryText)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = CustomizeColors.SecondaryText)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CustomizeColors.CardBg,
                        unfocusedContainerColor = CustomizeColors.CardBg,
                        focusedBorderColor = CustomizeColors.PrimaryText,
                        unfocusedBorderColor = CustomizeColors.HairlineBorder,
                        focusedTextColor = CustomizeColors.PrimaryText,
                        unfocusedTextColor = CustomizeColors.PrimaryText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("passwords_search_input")
                )

                if (filteredEntries.isEmpty()) {
                    val shape = RoundedCornerShape(28.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(CustomizeColors.CardBg, shape)
                            .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (entries.isEmpty()) "No passwords saved yet" else "No matching entries",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = CustomizeColors.PrimaryText
                        )
                        Text(
                            text = if (entries.isEmpty()) {
                                "Store logins safely on this device or generate strong random passwords."
                            } else {
                                "Try another service name or username."
                            },
                            fontFamily = InterFont,
                            fontSize = 14.sp,
                            color = CustomizeColors.SecondaryText
                        )
                        if (entries.isEmpty()) {
                            Button(
                                onClick = {
                                    SparkHaptics.tick(context)
                                    PasswordVaultManager.touchActivity()
                                    editingEntry = null
                                    showEntrySheet = true
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CustomizeColors.PrimaryText,
                                    contentColor = Color.White
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("passwords_empty_add_button")
                            ) {
                                Text("Add password", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filteredEntries, key = { it.id }) { entry ->
                            val isRevealed = revealedEntryIds[entry.id] == true
                            VaultPasswordCard(
                                entry = entry,
                                isRevealed = isRevealed,
                                onToggleReveal = {
                                    SparkHaptics.tick(context)
                                    PasswordVaultManager.touchActivity()
                                    revealedEntryIds[entry.id] = !isRevealed
                                },
                                onCopy = {
                                    SparkHaptics.success(context)
                                    PasswordVaultManager.copyPasswordWithAutoClear(context, entry.password)
                                },
                                onEdit = {
                                    SparkHaptics.tick(context)
                                    PasswordVaultManager.touchActivity()
                                    editingEntry = entry
                                    showEntrySheet = true
                                },
                                onDelete = {
                                    SparkHaptics.warning(context)
                                    PasswordVaultManager.touchActivity()
                                    deletingEntry = entry
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUnlockMethodDialog && !isUnlocked) {
        SparkSecurityUnlockDialog(
            title = "Unlock Passwords",
            subtitle = "Authenticate to view your local vault",
            onAuthenticated = {
                showUnlockMethodDialog = false
                performUnlock()
            },
            onDismiss = { showUnlockMethodDialog = false },
            autoLaunchBiometric = false
        )
    }

    if (showSetSparkPasswordDialog) {
        SetSparkPasswordDialog(
            onDismiss = { showSetSparkPasswordDialog = false },
            onSaved = { showSetSparkPasswordDialog = false }
        )
    }

    if (showEntrySheet && isUnlocked) {
        AddOrEditPasswordSheet(
            existing = editingEntry,
            onDismiss = { showEntrySheet = false },
            onSave = { service, user, pw, url, notes ->
                val res = PasswordVaultManager.addOrUpdateEntry(
                    context = context,
                    existingId = editingEntry?.id,
                    serviceName = service,
                    username = user,
                    password = pw,
                    websiteUrl = url,
                    notes = notes
                )
                if (res.isSuccess) {
                    showEntrySheet = false
                }
            }
        )
    }

    deletingEntry?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingEntry = null },
            containerColor = CustomizeColors.CardBg,
            title = {
                Text(
                    "Delete ${target.serviceName}?",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = CustomizeColors.PrimaryText
                )
            },
            text = {
                Text(
                    "This entry will be permanently removed from your device vault.",
                    fontFamily = InterFont,
                    fontSize = 14.sp,
                    color = CustomizeColors.SecondaryText
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        PasswordVaultManager.deleteEntry(context, target.id)
                        deletingEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFF3B30),
                        contentColor = Color.White
                    ),
                    shape = CircleShape
                ) {
                    Text("Delete", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingEntry = null }) {
                    Text("Cancel", fontFamily = InterFont, color = CustomizeColors.PrimaryText)
                }
            }
        )
    }
}

@Composable
private fun VaultPasswordCard(
    entry: VaultPasswordEntry,
    isRevealed: Boolean,
    onToggleReveal: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 2.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(shape)
            .background(CustomizeColors.CardBg, shape)
            .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
            .padding(18.dp)
            .testTag("vault_entry_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.serviceName,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = CustomizeColors.PrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.username.isNotBlank()) {
                    Text(
                        text = entry.username,
                        fontFamily = InterFont,
                        fontSize = 13.5.sp,
                        color = CustomizeColors.SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = "Edit entry",
                        tint = CustomizeColors.PrimaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete entry",
                        tint = Color(0xFFFF3B30),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CustomizeColors.GroupedBg)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (isRevealed) entry.password else "•".repeat(entry.password.length.coerceIn(8, 16)),
                fontFamily = if (isRevealed) FontFamily.Monospace else InterFont,
                fontSize = 14.sp,
                color = CustomizeColors.PrimaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row {
                IconButton(onClick = onToggleReveal, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (isRevealed) "Hide password" else "Reveal password",
                        tint = CustomizeColors.PrimaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onCopy, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Outlined.ContentCopy,
                        contentDescription = "Copy password",
                        tint = CustomizeColors.PrimaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddOrEditPasswordSheet(
    existing: VaultPasswordEntry?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var serviceName by remember { mutableStateOf(existing?.serviceName.orEmpty()) }
    var username by remember { mutableStateOf(existing?.username.orEmpty()) }
    var password by remember { mutableStateOf(existing?.password.orEmpty()) }
    var websiteUrl by remember { mutableStateOf(existing?.websiteUrl.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var showPassword by remember { mutableStateOf(false) }
    var showGenerator by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    var genLength by remember { mutableFloatStateOf(16f) }
    var genUpper by remember { mutableStateOf(true) }
    var genLower by remember { mutableStateOf(true) }
    var genDigits by remember { mutableStateOf(true) }
    var genSymbols by remember { mutableStateOf(true) }

    val strength = remember(password) { PasswordVaultManager.evaluateStrength(password) }
    val strengthFraction by animateFloatAsState(targetValue = strength.scoreFraction, label = "pw_strength")
    val strengthColor = when (strength.level) {
        PasswordStrengthLevel.WEAK -> Color(0xFFFF3B30)
        PasswordStrengthLevel.FAIR -> Color(0xFFFF9500)
        PasswordStrengthLevel.STRONG -> CustomizeColors.SparkBlue
        PasswordStrengthLevel.VERY_STRONG -> Color(0xFF34C759)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CustomizeColors.CardBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (existing == null) "Add password" else "Edit password",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = CustomizeColors.PrimaryText
            )

            OutlinedTextField(
                value = serviceName,
                onValueChange = {
                    PasswordVaultManager.touchActivity()
                    serviceName = it.take(120)
                    errorText = null
                },
                label = { Text("Service or app name", fontFamily = InterFont) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_field_service")
            )

            OutlinedTextField(
                value = username,
                onValueChange = {
                    PasswordVaultManager.touchActivity()
                    username = it.take(180)
                },
                label = { Text("Username or email", fontFamily = InterFont) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_field_username")
            )

            OutlinedTextField(
                value = password,
                onValueChange = {
                    PasswordVaultManager.touchActivity()
                    password = it.take(128)
                    errorText = null
                },
                label = { Text("Password", fontFamily = InterFont) },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                        IconButton(
                            onClick = {
                                SparkHaptics.tick(context)
                                PasswordVaultManager.touchActivity()
                                showGenerator = !showGenerator
                                if (password.isBlank()) {
                                    password = PasswordVaultManager.generateSecurePassword(
                                        length = genLength.toInt(),
                                        includeUppercase = genUpper,
                                        includeLowercase = genLower,
                                        includeDigits = genDigits,
                                        includeSymbols = genSymbols
                                    )
                                    showPassword = true
                                }
                            },
                            modifier = Modifier.testTag("vault_toggle_generator")
                        ) {
                            Icon(
                                Icons.Rounded.AutoFixHigh,
                                contentDescription = "Password generator",
                                tint = CustomizeColors.SparkBlue
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_field_password")
            )

            // Real-time password strength meter
            if (password.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Strength: ${strength.level.label}",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = strengthColor
                        )
                        Text(
                            text = "${strength.entropyBits}-bit entropy",
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = CustomizeColors.SecondaryText
                        )
                    }
                    LinearProgressIndicator(
                        progress = { strengthFraction },
                        color = strengthColor,
                        trackColor = CustomizeColors.GroupedBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
            }

            // SecureRandom Password Generator drawer inside sheet
            AnimatedVisibility(visible = showGenerator) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CustomizeColors.GroupedBg)
                        .border(0.75.dp, CustomizeColors.HairlineBorder, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Secure generator (${genLength.toInt()} chars)",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = CustomizeColors.PrimaryText
                        )
                        IconButton(
                            onClick = {
                                SparkHaptics.tick(context)
                                password = PasswordVaultManager.generateSecurePassword(
                                    length = genLength.toInt(),
                                    includeUppercase = genUpper,
                                    includeLowercase = genLower,
                                    includeDigits = genDigits,
                                    includeSymbols = genSymbols
                                )
                                showPassword = true
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate", tint = CustomizeColors.PrimaryText)
                        }
                    }

                    Slider(
                        value = genLength,
                        onValueChange = {
                            genLength = it
                            password = PasswordVaultManager.generateSecurePassword(
                                length = it.toInt(),
                                includeUppercase = genUpper,
                                includeLowercase = genLower,
                                includeDigits = genDigits,
                                includeSymbols = genSymbols
                            )
                            showPassword = true
                        },
                        valueRange = 8f..32f,
                        steps = 23,
                        colors = SliderDefaults.colors(
                            thumbColor = CustomizeColors.PrimaryText,
                            activeTrackColor = CustomizeColors.PrimaryText
                        )
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val chipColors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CustomizeColors.PrimaryText,
                            selectedLabelColor = Color.White
                        )
                        FilterChip(
                            selected = genUpper,
                            onClick = { genUpper = !genUpper },
                            label = { Text("A-Z") },
                            colors = chipColors
                        )
                        FilterChip(
                            selected = genLower,
                            onClick = { genLower = !genLower },
                            label = { Text("a-z") },
                            colors = chipColors
                        )
                        FilterChip(
                            selected = genDigits,
                            onClick = { genDigits = !genDigits },
                            label = { Text("0-9") },
                            colors = chipColors
                        )
                        FilterChip(
                            selected = genSymbols,
                            onClick = { genSymbols = !genSymbols },
                            label = { Text("!@#") },
                            colors = chipColors
                        )
                    }
                }
            }

            OutlinedTextField(
                value = websiteUrl,
                onValueChange = { websiteUrl = it.take(300) },
                label = { Text("Website (optional)", fontFamily = InterFont) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(500) },
                label = { Text("Notes (optional)", fontFamily = InterFont) },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (!errorText.isNullOrBlank()) {
                Text(
                    text = errorText!!,
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    color = Color(0xFFFF3B30)
                )
            }

            Button(
                onClick = {
                    when {
                        serviceName.trim().isEmpty() -> errorText = "Enter a service or website name."
                        password.isEmpty() -> errorText = "Enter or generate a password."
                        else -> {
                            SparkHaptics.success(context)
                            onSave(serviceName, username, password, websiteUrl, notes)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CustomizeColors.PrimaryText,
                    contentColor = Color.White
                ),
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("vault_save_entry_button")
            ) {
                Text("Save to vault", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
