package com.example.ui.screens.customize

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.security.SparkSecurityLockManager
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics

/**
 * Unified Pure Light authentication dialog supporting:
 * 1. Fingerprint / Biometric
 * 2. Device Screen Lock (PIN / Pattern / Password)
 * 3. Custom Spark App-Lock Password
 */
@Composable
fun SparkSecurityUnlockDialog(
    title: String,
    subtitle: String,
    onAuthenticated: () -> Unit,
    onDismiss: () -> Unit,
    autoLaunchBiometric: Boolean = true
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val hasSparkPassword by SparkSecurityLockManager.hasSparkPassword.collectAsStateWithLifecycle()
    val canBiometric = remember(context) { SparkSecurityLockManager.canUseBiometricOrDeviceLock(context) }

    var showPasswordEntry by remember(canBiometric, hasSparkPassword) {
        mutableStateOf(!canBiometric && hasSparkPassword)
    }
    var showCreateSparkPassword by remember(canBiometric, hasSparkPassword) {
        mutableStateOf(!canBiometric && !hasSparkPassword)
    }
    var passwordInput by remember { mutableStateOf("") }
    var confirmPasswordInput by remember { mutableStateOf("") }
    var showPlain by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // Apply FLAG_SECURE while unlock/PIN prompt is displayed
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        val hadFlag = window != null &&
            (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (window != null && !hadFlag) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    LaunchedEffect(Unit) {
        SparkSecurityLockManager.ensureLoaded(context)
        if (autoLaunchBiometric && canBiometric && activity != null) {
            SparkSecurityLockManager.launchBiometricOrDeviceUnlock(
                activity = activity,
                title = title,
                subtitle = subtitle,
                onSuccess = onAuthenticated,
                onError = { msg ->
                    if (msg.isNotBlank()) errorText = msg
                }
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CustomizeColors.CardBg,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CustomizeColors.GroupedBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = CustomizeColors.PrimaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CustomizeColors.PrimaryText
                    )
                    Text(
                        text = subtitle,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = CustomizeColors.SecondaryText
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (showCreateSparkPassword) {
                    Text(
                        text = "Set a Spark lock password (min 4 characters) to protect your locked chats on this device.",
                        fontFamily = InterFont,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = CustomizeColors.SecondaryText
                    )
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it.take(64)
                            errorText = null
                        },
                        label = { Text("New Spark password", fontFamily = InterFont) },
                        singleLine = true,
                        visualTransformation = if (showPlain) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPlain = !showPlain }) {
                                Icon(
                                    if (showPlain) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showPlain) "Hide password" else "Show password"
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CustomizeColors.PrimaryText,
                            unfocusedBorderColor = CustomizeColors.HairlineBorder,
                            focusedTextColor = CustomizeColors.PrimaryText,
                            unfocusedTextColor = CustomizeColors.PrimaryText
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("spark_lock_new_password_input")
                    )
                    OutlinedTextField(
                        value = confirmPasswordInput,
                        onValueChange = {
                            confirmPasswordInput = it.take(64)
                            errorText = null
                        },
                        label = { Text("Confirm password", fontFamily = InterFont) },
                        singleLine = true,
                        visualTransformation = if (showPlain) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CustomizeColors.PrimaryText,
                            unfocusedBorderColor = CustomizeColors.HairlineBorder,
                            focusedTextColor = CustomizeColors.PrimaryText,
                            unfocusedTextColor = CustomizeColors.PrimaryText
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (showPasswordEntry) {
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it.take(64)
                            errorText = null
                        },
                        label = { Text("Spark lock password", fontFamily = InterFont) },
                        singleLine = true,
                        visualTransformation = if (showPlain) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPlain = !showPlain }) {
                                Icon(
                                    if (showPlain) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showPlain) "Hide password" else "Show password"
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CustomizeColors.PrimaryText,
                            unfocusedBorderColor = CustomizeColors.HairlineBorder,
                            focusedTextColor = CustomizeColors.PrimaryText,
                            unfocusedTextColor = CustomizeColors.PrimaryText
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("spark_lock_password_input")
                    )
                } else {
                    Text(
                        text = "Choose how to unlock:",
                        fontFamily = InterFont,
                        fontSize = 13.5.sp,
                        color = CustomizeColors.SecondaryText
                    )
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText!!,
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = Color(0xFFFF3B30)
                    )
                }

                if (canBiometric && activity != null) {
                    Button(
                        onClick = {
                            SparkHaptics.tick(context)
                            errorText = null
                            SparkSecurityLockManager.launchBiometricOrDeviceUnlock(
                                activity = activity,
                                title = title,
                                subtitle = subtitle,
                                onSuccess = onAuthenticated,
                                onError = { msg ->
                                    if (msg.isNotBlank()) errorText = msg
                                }
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CustomizeColors.PrimaryText,
                            contentColor = Color.White
                        ),
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("spark_unlock_biometric_button")
                    ) {
                        Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            "Fingerprint or screen lock",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                }

                if (hasSparkPassword && !showPasswordEntry && !showCreateSparkPassword) {
                    OutlinedButton(
                        onClick = {
                            SparkHaptics.tick(context)
                            showPasswordEntry = true
                            errorText = null
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("spark_unlock_use_password_button")
                    ) {
                        Text(
                            "Use Spark password",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            color = CustomizeColors.PrimaryText
                        )
                    }
                } else if (!hasSparkPassword && !showCreateSparkPassword) {
                    TextButton(
                        onClick = {
                            SparkHaptics.tick(context)
                            showCreateSparkPassword = true
                            errorText = null
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            "Set a Spark password instead",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            color = CustomizeColors.SparkBlue
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (showCreateSparkPassword) {
                Button(
                    onClick = {
                        when {
                            passwordInput.trim().length < 4 -> errorText = "Password must be at least 4 characters."
                            passwordInput.trim() != confirmPasswordInput.trim() -> errorText = "Passwords do not match."
                            SparkSecurityLockManager.setSparkPassword(context, passwordInput) -> {
                                SparkHaptics.success(context)
                                onAuthenticated()
                            }
                            else -> errorText = "Could not save Spark password."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CustomizeColors.PrimaryText,
                        contentColor = Color.White
                    ),
                    shape = CircleShape
                ) {
                    Text("Save & Unlock", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                }
            } else if (showPasswordEntry) {
                Button(
                    onClick = {
                        if (SparkSecurityLockManager.verifySparkPassword(context, passwordInput)) {
                            SparkHaptics.success(context)
                            onAuthenticated()
                        } else {
                            SparkHaptics.warning(context)
                            errorText = "Incorrect Spark password."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CustomizeColors.PrimaryText,
                        contentColor = Color.White
                    ),
                    shape = CircleShape,
                    modifier = Modifier.testTag("spark_unlock_submit_password_button")
                ) {
                    Text("Unlock", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", fontFamily = InterFont, color = CustomizeColors.PrimaryText)
            }
        }
    )
}

/**
 * Reusable dialog to set or update the Spark App-Lock Password directly from Vault or Chat Lock settings.
 */
@Composable
fun SetSparkPasswordDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val hasExisting by SparkSecurityLockManager.hasSparkPassword.collectAsStateWithLifecycle()
    var currentPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirmPw by remember { mutableStateOf("") }
    var showPlain by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        val hadFlag = window != null &&
            (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (window != null && !hadFlag) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CustomizeColors.CardBg,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = if (hasExisting) "Change Spark password" else "Set Spark password",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = CustomizeColors.PrimaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Used as an optional unlock method for Passwords and locked chats alongside fingerprint or screen lock.",
                    fontFamily = InterFont,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = CustomizeColors.SecondaryText
                )
                if (hasExisting) {
                    OutlinedTextField(
                        value = currentPw,
                        onValueChange = { currentPw = it.take(64); errorText = null },
                        label = { Text("Current Spark password", fontFamily = InterFont) },
                        singleLine = true,
                        visualTransformation = if (showPlain) VisualTransformation.None else PasswordVisualTransformation(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = newPw,
                    onValueChange = { newPw = it.take(64); errorText = null },
                    label = { Text("New Spark password (min 4 chars)", fontFamily = InterFont) },
                    singleLine = true,
                    visualTransformation = if (showPlain) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPlain = !showPlain }) {
                            Icon(
                                if (showPlain) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPw,
                    onValueChange = { confirmPw = it.take(64); errorText = null },
                    label = { Text("Confirm new password", fontFamily = InterFont) },
                    singleLine = true,
                    visualTransformation = if (showPlain) VisualTransformation.None else PasswordVisualTransformation(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText!!,
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = Color(0xFFFF3B30)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (hasExisting && !SparkSecurityLockManager.verifySparkPassword(context, currentPw)) {
                        errorText = "Current Spark password is incorrect."
                        return@Button
                    }
                    if (newPw.trim().length < 4) {
                        errorText = "Password must be at least 4 characters."
                        return@Button
                    }
                    if (newPw.trim() != confirmPw.trim()) {
                        errorText = "Passwords do not match."
                        return@Button
                    }
                    if (SparkSecurityLockManager.setSparkPassword(context, newPw)) {
                        SparkHaptics.success(context)
                        onSaved()
                    } else {
                        errorText = "Unable to save password."
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CustomizeColors.PrimaryText,
                    contentColor = Color.White
                ),
                shape = CircleShape
            ) {
                Text("Save", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", fontFamily = InterFont, color = CustomizeColors.PrimaryText)
            }
        }
    )
}
