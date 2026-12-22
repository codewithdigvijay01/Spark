package com.example.ui.screens.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun SignUpScreen(
    onNavigateToLogin: () -> Unit, onSignUpSuccess: () -> Unit, onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) = EmailScreen(true, onNavigateToLogin, onSignUpSuccess, onNavigateBack, modifier)
