package com.example.ui.screens.customize

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.customize.SparkContactsResolver
import com.example.ui.components.SparkBackButton
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics

@Composable
fun ContactsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val contactsState by SparkContactsResolver.state.collectAsStateWithLifecycle()

    LaunchedEffect(context) {
        SparkContactsResolver.refreshState(context)
    }

    // Refresh when returning from OS App Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                SparkContactsResolver.refreshState(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            SparkContactsResolver.markConnected(context)
        } else {
            SparkContactsResolver.markPermissionDenied(context, needsSettingsHint = true)
        }
    }

    CustomizeFrameMonitorEffect()

    CustomizePredictiveBackWrapper(onBack = onBack, modifier = modifier) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CustomizeColors.GroupedBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("contacts_screen")
    ) {
        // Top Header: SparkBackButton left + centered bold "Contacts"
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 10.dp)
        ) {
            SparkBackButton(
                onClick = onBack,
                contentDescription = "Back",
                testTag = "contacts_back_button",
                modifier = Modifier.align(Alignment.CenterStart)
            )

            Text(
                text = "Contacts",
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
                    .testTag("contacts_screen_title")
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (contactsState.isConnected) {
                DetailHeaderCard(
                    icon = Icons.Rounded.Contacts,
                    iconTint = CustomizeColors.IconContacts,
                    title = "Contacts",
                    statusLabel = "Connected",
                    statusTint = Color(0xFF34C759),
                    description = "On-device lookup is active for commands like \"Mail Rahul\", \"Call Rahul\", or \"Call him\". Only the requested contact match is read locally—your contact list is never uploaded.",
                    modifier = Modifier.testTag("contacts_connected_card")
                )

                CustomizeCard(
                    modifier = Modifier.testTag("contacts_disconnect_card"),
                    rows = listOf {
                        CustomizeRow(
                            icon = Icons.Rounded.LinkOff,
                            iconTint = Color(0xFFFF3B30),
                            title = "Disconnect",
                            valueText = null,
                            showChevron = false,
                            onClick = {
                                SparkContactsResolver.disconnect(context)
                            },
                            testTag = "contacts_disconnect_row"
                        )
                    }
                )
            } else {
                DetailHeaderCard(
                    icon = Icons.Rounded.Contacts,
                    iconTint = CustomizeColors.IconContacts,
                    title = "Contacts",
                    statusLabel = "Set up",
                    statusTint = CustomizeColors.SparkBlue,
                    description = "Allow Spark to look up a specific contact on your device when you say things like \"Mail Rahul\", \"Call Mom\", or \"Call him\". Your address book is never bulk-read or uploaded.",
                    modifier = Modifier.testTag("contacts_setup_card"),
                    footerContent = {
                        Button(
                            onClick = {
                                SparkHaptics.tick(context)
                                if (SparkContactsResolver.hasReadContactsPermission(context)) {
                                    SparkContactsResolver.markConnected(context)
                                } else {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CustomizeColors.PrimaryText,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("contacts_allow_button")
                        ) {
                            Text(
                                text = "Allow contacts",
                                style = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                            )
                        }
                    }
                )

                if (contactsState.permissionDeniedNeedsSettings) {
                    val warningShape = RoundedCornerShape(24.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .customizeErrorShakeAndBorder("contacts_denied", warningShape)
                            .clip(warningShape)
                            .background(CustomizeColors.CardBg, warningShape)
                            .border(0.75.dp, CustomizeColors.HairlineBorder, warningShape)
                            .padding(18.dp)
                            .testTag("contacts_denied_card"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                tint = CustomizeColors.SparkBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Contacts permission denied",
                                style = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = CustomizeColors.PrimaryText
                                )
                            )
                        }
                        Text(
                            text = "Spark needs Contacts access to resolve names for mail and Jarvis call actions. Open Settings to allow Contacts anytime.",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = CustomizeColors.SecondaryText
                            )
                        )
                        Button(
                            onClick = {
                                SparkHaptics.tick(context)
                                val settingsIntent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            context.startActivity(settingsIntent)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CustomizeColors.CardBg,
                                contentColor = CustomizeColors.PrimaryText
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .border(1.dp, CustomizeColors.HairlineBorder, RoundedCornerShape(14.dp))
                                .testTag("contacts_open_settings_button")
                        ) {
                            Text(
                                text = "Open settings",
                                style = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
    }
}
