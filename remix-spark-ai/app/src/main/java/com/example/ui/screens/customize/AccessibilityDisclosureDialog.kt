package com.example.ui.screens.customize

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics

/**
 * Mandatory Google Play Prominent Disclosure shown strictly BEFORE opening
 * Android's Accessibility Settings (`Settings.ACTION_ACCESSIBILITY_SETTINGS`).
 */
@Composable
fun AccessibilityDisclosureDialog(
    onDismiss: () -> Unit,
    onContinueToSettings: () -> Unit
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(26.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(shape)
                .background(CustomizeColors.CardBg, shape)
                .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
                .padding(22.dp)
                .testTag("accessibility_disclosure_dialog"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(CustomizeColors.SparkBlue.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccessibilityNew,
                        contentDescription = null,
                        tint = CustomizeColors.SparkBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Accessibility Permission Disclosure",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            color = CustomizeColors.PrimaryText
                        )
                    )
                    Text(
                        text = "Optional · Used only when you ask",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = CustomizeColors.SecondaryText
                        )
                    )
                }
            }

            Text(
                text = "Spark AI uses Accessibility Service strictly for explicit commands you ask for—such as toggling Quick Settings tiles (Wi-Fi, Bluetooth, Mobile Data, Airplane Mode, Hotspot, Location, NFC, Dark Mode, Battery Saver) or taking a screenshot / locking the screen.",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = CustomizeColors.PrimaryText
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CustomizeColors.GroupedBg)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = Color(0xFF34C759),
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(18.dp)
                )
                Text(
                    text = "Strict privacy guarantee: Spark ignores all passive screen events and NEVER reads, stores, or logs text or content from your apps.",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = CustomizeColors.PrimaryText
                    )
                )
            }

            Text(
                text = "On Android 13+, if this setting appears greyed out on a sideloaded APK, open App info -> More menu (⋮) -> Allow restricted settings, then return here.",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = CustomizeColors.SecondaryText
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        SparkHaptics.tick(context)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CustomizeColors.HairlineBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = CustomizeColors.PrimaryText
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("accessibility_disclosure_cancel")
                ) {
                    Text(
                        text = "Not now",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    )
                }

                Button(
                    onClick = {
                        SparkHaptics.tick(context)
                        onContinueToSettings()
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CustomizeColors.PrimaryText,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("accessibility_disclosure_continue")
                ) {
                    Text(
                        text = "Continue to Settings",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
