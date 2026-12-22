package com.example.ui.screens.builder

import androidx.compose.runtime.Composable
import com.example.ui.screens.coding.CodingWorkspaceScreen

@Composable
fun SparkBuilderScreen(
    initialProjectId: String = "default",
    onClose: () -> Unit = {},
    onOpenSidebar: () -> Unit = {},
    viewModel: BuilderViewModel
) {
    CodingWorkspaceScreen(
        onBack = onClose,
        isEmbeddedTab = false,
        onOpenSidebar = onOpenSidebar
    )
}
