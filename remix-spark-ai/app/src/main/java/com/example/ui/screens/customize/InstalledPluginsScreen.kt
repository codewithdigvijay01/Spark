package com.example.ui.screens.customize

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.plugins.PluginInstallationStatus
import com.example.data.plugins.PluginRuntimeState
import com.example.ui.components.SparkBackButton
import com.example.ui.screens.plugins.AuthenticPluginBrandIcon
import com.example.ui.screens.plugins.PluginViewModel
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics

/**
 * Customize -> Plugins screen showing ONLY installed / connected plugins.
 * Sidebar's Plugins entry keeps opening the full Plugins store, while empty state or
 * "Browse plugins" navigates to the existing full store.
 */
@Composable
fun InstalledPluginsScreen(
    pluginViewModel: PluginViewModel,
    onBack: () -> Unit,
    onManagePlugin: (PluginRuntimeState) -> Unit,
    onBrowsePlugins: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val state by pluginViewModel.uiState.collectAsStateWithLifecycle()
    val installedPlugins = state.installedPlugins

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CustomizeColors.GroupedBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("installed_plugins_screen")
    ) {
        // Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 10.dp)
        ) {
            SparkBackButton(
                onClick = onBack,
                contentDescription = "Back",
                testTag = "installed_plugins_back_button",
                modifier = Modifier.align(Alignment.CenterStart)
            )
            Text(
                text = "Plugins",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = CustomizeColors.PrimaryText
                ),
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (installedPlugins.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val emptyShape = RoundedCornerShape(28.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = 2.dp,
                            shape = emptyShape,
                            ambientColor = Color.Black.copy(alpha = 0.04f),
                            spotColor = Color.Black.copy(alpha = 0.06f)
                        )
                        .clip(emptyShape)
                        .background(CustomizeColors.CardBg, emptyShape)
                        .border(0.75.dp, CustomizeColors.HairlineBorder, emptyShape)
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(CustomizeColors.IconPlugins.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Extension,
                            contentDescription = null,
                            tint = CustomizeColors.IconPlugins,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Text(
                        text = "No plugins added yet",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = CustomizeColors.PrimaryText
                        ),
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Add Gmail, Calendar, Drive, or coding tools to use inside Spark chats.",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = CustomizeColors.SecondaryText
                        ),
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        onClick = {
                            SparkHaptics.tick(context)
                            onBrowsePlugins()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CustomizeColors.PrimaryText,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("installed_plugins_browse_button")
                    ) {
                        Text(
                            text = "Browse plugins",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    val cardShape = RoundedCornerShape(28.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(
                                elevation = 2.dp,
                                shape = cardShape,
                                ambientColor = Color.Black.copy(alpha = 0.04f),
                                spotColor = Color.Black.copy(alpha = 0.06f)
                            )
                            .clip(cardShape)
                            .background(CustomizeColors.CardBg, cardShape)
                            .border(0.75.dp, CustomizeColors.HairlineBorder, cardShape)
                            .testTag("installed_plugins_card")
                    ) {
                        installedPlugins.forEachIndexed { idx, plugin ->
                            InstalledPluginRow(
                                plugin = plugin,
                                onManage = { onManagePlugin(plugin) },
                                onDisconnect = {
                                    SparkHaptics.tick(context)
                                    if (plugin.spec.connectorDependencies.isNotEmpty()) {
                                        pluginViewModel.disconnectPluginIntegration(plugin.pluginId)
                                    } else {
                                        pluginViewModel.uninstallPlugin(plugin.pluginId)
                                    }
                                }
                            )
                            if (idx < installedPlugins.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 74.dp, end = 16.dp),
                                    thickness = 0.75.dp,
                                    color = CustomizeColors.HairlineBorder
                                )
                            }
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = {
                            SparkHaptics.tick(context)
                            onBrowsePlugins()
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, CustomizeColors.HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CustomizeColors.MainBg,
                            contentColor = CustomizeColors.PrimaryText
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("installed_plugins_store_button")
                    ) {
                        Text(
                            text = "Browse plugins store",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledPluginRow(
    plugin: PluginRuntimeState,
    onManage: () -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val hasIntegrationDependency = plugin.spec.connectorDependencies.isNotEmpty()
    val secondaryLine = when {
        !plugin.connectedAccountEmail.isNullOrBlank() -> plugin.connectedAccountEmail!!
        plugin.effectiveStatus == PluginInstallationStatus.DISABLED -> "Disabled"
        plugin.effectiveStatus == PluginInstallationStatus.AWAITING_AUTHORIZATION -> "Authorization needed"
        else -> "Active · ${plugin.spec.tools.size} tool(s)"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp)
            .clickable {
                SparkHaptics.tick(context)
                onManage()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("installed_plugin_row_${plugin.pluginId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AuthenticPluginBrandIcon(
            iconKey = plugin.spec.icon,
            size = 44.dp
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = plugin.name,
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = CustomizeColors.PrimaryText
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = secondaryLine,
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    color = CustomizeColors.SecondaryText
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box {
            IconButton(
                onClick = {
                    SparkHaptics.tick(context)
                    menuExpanded = true
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("installed_plugin_more_${plugin.pluginId}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "Plugin options for ${plugin.name}",
                    tint = CustomizeColors.SecondaryText
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = CustomizeColors.MainBg
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Manage",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            color = CustomizeColors.PrimaryText
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onManage()
                    },
                    modifier = Modifier.testTag("installed_plugin_manage_${plugin.pluginId}")
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (hasIntegrationDependency) "Disconnect" else "Uninstall",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFFF3B30)
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onDisconnect()
                    },
                    modifier = Modifier.testTag("installed_plugin_disconnect_${plugin.pluginId}")
                )
            }
        }
    }
}
