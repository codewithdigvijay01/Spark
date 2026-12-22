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
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.customize.SparkLocationManager
import com.example.ui.components.SparkBackButton
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import kotlinx.coroutines.launch

@Composable
fun LocationScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val locationState by SparkLocationManager.state.collectAsStateWithLifecycle()

    LaunchedEffect(context) {
        val current = SparkLocationManager.refreshState(context)
        if (current.isActiveForHub) {
            SparkLocationManager.resolveApproximateCity(context)
        }
    }

    // Refresh immediately when returning from Android App Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val refreshed = SparkLocationManager.refreshState(context)
                if (refreshed.isActiveForHub) {
                    scope.launch { SparkLocationManager.resolveApproximateCity(context) }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val coarsePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            SparkLocationManager.setShareEnabled(context, true)
            scope.launch {
                SparkLocationManager.resolveApproximateCity(context)
            }
        } else {
            // Reverts switch back to OFF and shows Open settings hint
            SparkLocationManager.markPermissionDenied(context, needsSettingsHint = true)
        }
    }

    val statusText = when {
        locationState.isActiveForHub && !locationState.resolvedCityLabel.isNullOrBlank() ->
            "On · ${locationState.resolvedCityLabel}"
        locationState.isActiveForHub -> "On"
        else -> "Off"
    }

    CustomizeFrameMonitorEffect()

    CustomizePredictiveBackWrapper(onBack = onBack, modifier = modifier) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CustomizeColors.GroupedBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("location_screen")
    ) {
        // Top Header: SparkBackButton left + centered bold "Location"
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 10.dp)
        ) {
            SparkBackButton(
                onClick = onBack,
                contentDescription = "Back",
                testTag = "location_back_button",
                modifier = Modifier.align(Alignment.CenterStart)
            )

            Text(
                text = "Location",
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
                    .testTag("location_screen_title")
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            DetailHeaderCard(
                icon = Icons.Rounded.LocationOn,
                iconTint = CustomizeColors.IconLocation,
                title = "Location",
                statusLabel = statusText,
                statusTint = if (locationState.isActiveForHub) {
                    Color(0xFF34C759)
                } else {
                    CustomizeColors.SecondaryText
                },
                description = "Share your approximate city only when asking nearby, weather, or local questions."
            )

            CustomizeCard(
                modifier = Modifier.testTag("location_toggle_card"),
                rows = listOf {
                    SparkSwitchRow(
                        title = "Share my location",
                        subtitle = "Approximate area only; coordinates are never saved.",
                        checked = locationState.isShareEnabled,
                        onCheckedChange = { wantEnabled ->
                            if (wantEnabled) {
                                if (SparkLocationManager.hasCoarseOrFinePermission(context)) {
                                    SparkLocationManager.setShareEnabled(context, true)
                                    scope.launch {
                                        SparkLocationManager.resolveApproximateCity(context)
                                    }
                                } else {
                                    coarsePermissionLauncher.launch(
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                }
                            } else {
                                SparkLocationManager.setShareEnabled(context, false)
                            }
                        },
                        testTag = "location_share_row"
                    )
                }
            )

            if (locationState.permissionDeniedNeedsSettings) {
                val warningShape = RoundedCornerShape(24.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .customizeErrorShakeAndBorder("location_denied", warningShape)
                        .clip(warningShape)
                        .background(CustomizeColors.CardBg, warningShape)
                        .border(0.75.dp, CustomizeColors.HairlineBorder, warningShape)
                        .padding(18.dp),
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
                            text = "Location permission needed",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = CustomizeColors.PrimaryText
                            )
                        )
                    }
                    Text(
                        text = "Approximate location permission was denied. Enable Location in system Settings to allow local answers.",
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
                            .testTag("location_open_settings_button")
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

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
    }
}
