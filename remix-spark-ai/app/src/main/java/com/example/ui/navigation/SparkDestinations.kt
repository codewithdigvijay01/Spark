package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.navigation.SparkAccess
import com.example.data.navigation.SparkPlace
import com.example.ui.screens.main.MainTab

val LocalSparkAccess = staticCompositionLocalOf { SparkAccess() }
val SparkPlace.screen: MainTab?
    get() = when (this) {
        SparkPlace.CHAT -> MainTab.CHAT
        SparkPlace.AERA -> MainTab.AERA
        SparkPlace.PROJECTS -> MainTab.PROJECTS
        SparkPlace.CODE -> MainTab.CODE
        SparkPlace.HUB -> MainTab.HUB
        else -> null
    }

val MainTab.place: SparkPlace
    get() = when (this) {
        MainTab.CHAT -> SparkPlace.CHAT
        MainTab.AERA -> SparkPlace.AERA
        MainTab.CODE -> SparkPlace.CODE
        MainTab.PROJECTS -> SparkPlace.PROJECTS
        MainTab.HUB -> SparkPlace.HUB
    }

val SparkPlace.icon: ImageVector
    get() = when (this) {
        SparkPlace.CHAT -> SparkNavigationIcons.ChatOutlined
        SparkPlace.AERA -> SparkNavigationIcons.AeraOutlined
        SparkPlace.CODE -> SparkNavigationIcons.CodeOutlined
        SparkPlace.PROJECTS -> Icons.Outlined.Folder
        SparkPlace.HUB -> SparkNavigationIcons.HubOutlined
        SparkPlace.SETTINGS -> Icons.Outlined.Settings
        SparkPlace.SCHEDULE -> Icons.Outlined.EventNote
        SparkPlace.PLUGINS -> Icons.Outlined.Extension
        SparkPlace.CUSTOMIZE -> Icons.Outlined.Tune
        SparkPlace.IMAGES -> Icons.Outlined.Photo
        SparkPlace.RESEARCH -> Icons.Outlined.Public
        SparkPlace.SHARE -> Icons.Outlined.PhotoSizeSelectActual
    }
