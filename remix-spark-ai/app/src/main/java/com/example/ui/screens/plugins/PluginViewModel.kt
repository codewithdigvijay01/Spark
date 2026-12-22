package com.example.ui.screens.plugins

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.plugins.ConnectedProviderAccount
import com.example.data.plugins.GoogleAuthLaunchOutcome
import com.example.data.plugins.GooglePluginAuthManager
import com.example.data.plugins.GooglePluginConnectionUiStatus
import com.example.data.plugins.GooglePluginUiConnectionState
import com.example.data.plugins.IntegrationConnectionEvent
import com.example.data.plugins.PluginCategory
import com.example.data.plugins.PluginExecutionLogItem
import com.example.data.plugins.PluginInstallResult
import com.example.data.plugins.PluginInstallationStatus
import com.example.data.plugins.PluginOAuthManager
import com.example.data.plugins.PluginRegistry
import com.example.data.plugins.PluginRepository
import com.example.data.plugins.PluginRuntimeState
import com.example.data.schedule.ScheduleRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PluginMarketplaceSection(val label: String) {
    DISCOVER("Discover"),
    INSTALLED("Installed"),
    FEATURED("Featured"),
    CATEGORIES("Categories")
}

enum class PluginSortOption(val label: String) {
    FEATURED("Featured"),
    CONNECTED_FIRST("Connected First"),
    INSTALLED_FIRST("Installed First"),
    NAME_ASC("Name A–Z"),
    FREE_FIRST("Free First")
}

data class PluginMarketplaceUiState(
    val ownerId: String = ScheduleRepository.GUEST_OWNER_ID,
    val isSignedIn: Boolean = false,
    val signedInEmail: String = "",
    val selectedSection: PluginMarketplaceSection = PluginMarketplaceSection.DISCOVER,
    val searchQuery: String = "",
    val selectedCategory: PluginCategory = PluginCategory.ALL,
    val sortOption: PluginSortOption = PluginSortOption.FEATURED,
    val plugins: List<PluginRuntimeState> = PluginRegistry.catalog.map {
        PluginRuntimeState(spec = it, effectiveStatus = PluginInstallationStatus.NOT_INSTALLED)
    },
    val connectedAccounts: List<ConnectedProviderAccount> = emptyList(),
    val connectionHistory: List<IntegrationConnectionEvent> = emptyList(),
    val executionLogs: List<PluginExecutionLogItem> = emptyList(),
    val selectedPluginDetail: PluginRuntimeState? = null,
    val connectSheetTarget: PluginRuntimeState? = null,
    val showExecutionLogsSheet: Boolean = false,
    val statusBannerMessage: String? = null,
    val errorBannerMessage: String? = null,
    val isBusy: Boolean = false,
    val googlePluginStates: Map<String, GooglePluginUiConnectionState> = GooglePluginAuthManager.uiStates.value,
    val pendingGoogleAuthResolution: GoogleAuthLaunchOutcome.NeedsResolution? = null
) {
    val installedPlugins: List<PluginRuntimeState>
        get() = plugins.filter {
            it.effectiveStatus == PluginInstallationStatus.INSTALLED ||
                it.effectiveStatus == PluginInstallationStatus.UPDATE_AVAILABLE ||
                it.effectiveStatus == PluginInstallationStatus.DISABLED ||
                it.effectiveStatus == PluginInstallationStatus.AWAITING_AUTHORIZATION ||
                it.isConnectedIntegrationReady
        }

    val connectedAndInstalledPlugins: List<PluginRuntimeState>
        get() = plugins.filter { it.isFullyInstalledAndReady || it.isConnectedIntegrationReady }

    val featuredPlugins: List<PluginRuntimeState>
        get() = plugins.filter { it.spec.isFeatured }

    val newAndNoteworthyPlugins: List<PluginRuntimeState>
        get() = plugins.filter { it.spec.isNewAndNoteworthy }

    val activeInstalledCount: Int
        get() = plugins.count { it.isFullyInstalledAndReady || it.isConnectedIntegrationReady }

    val filteredPlugins: List<PluginRuntimeState>
        get() {
            val sectionBase = when (selectedSection) {
                PluginMarketplaceSection.DISCOVER -> plugins
                PluginMarketplaceSection.INSTALLED -> installedPlugins
                PluginMarketplaceSection.FEATURED -> plugins.filter { it.spec.isFeatured }
                PluginMarketplaceSection.CATEGORIES -> plugins
            }

            val categoryFiltered = if (selectedCategory == PluginCategory.ALL) {
                sectionBase
            } else {
                sectionBase.filter { it.spec.category == selectedCategory }
            }

            val q = searchQuery.trim().lowercase(Locale.US)
            val searchFiltered = if (q.isEmpty()) {
                categoryFiltered
            } else {
                categoryFiltered.filter { state ->
                    val s = state.spec
                    s.name.lowercase(Locale.US).contains(q) ||
                        s.description.lowercase(Locale.US).contains(q) ||
                        s.category.label.lowercase(Locale.US).contains(q) ||
                        s.developer.name.lowercase(Locale.US).contains(q) ||
                        s.mentionHandle.lowercase(Locale.US).contains(q) ||
                        s.tools.any { t -> t.name.lowercase(Locale.US).contains(q) || t.id.lowercase(Locale.US).contains(q) } ||
                        s.skills.any { sk -> sk.name.lowercase(Locale.US).contains(q) }
                }
            }

            return when (sortOption) {
                PluginSortOption.FEATURED -> searchFiltered.sortedWith(
                    compareByDescending<PluginRuntimeState> { it.spec.isFeatured }
                        .thenByDescending { it.isFullyInstalledAndReady || it.isConnectedIntegrationReady }
                        .thenBy { it.spec.name }
                )
                PluginSortOption.CONNECTED_FIRST -> searchFiltered.sortedWith(
                    compareByDescending<PluginRuntimeState> { it.isConnectedIntegrationReady || it.isFullyInstalledAndReady }
                        .thenByDescending { it.spec.isFeatured }
                        .thenBy { it.spec.name }
                )
                PluginSortOption.NAME_ASC -> searchFiltered.sortedBy { it.spec.name.lowercase(Locale.US) }
                PluginSortOption.FREE_FIRST -> searchFiltered.sortedWith(
                    compareByDescending<PluginRuntimeState> { it.spec.pricingTier.isFree }
                        .thenByDescending { it.spec.isFeatured }
                        .thenBy { it.spec.name }
                )
                PluginSortOption.INSTALLED_FIRST -> searchFiltered.sortedWith(
                    compareByDescending<PluginRuntimeState> { it.isFullyInstalledAndReady || it.isConnectedIntegrationReady }
                        .thenByDescending { it.effectiveStatus != PluginInstallationStatus.NOT_INSTALLED }
                        .thenBy { it.spec.name }
                )
            }
        }
}

class PluginViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val repository = PluginRepository(appContext)

    private val _uiState = MutableStateFlow(PluginMarketplaceUiState())
    val uiState: StateFlow<PluginMarketplaceUiState> = _uiState.asStateFlow()

    private var pluginsJob: Job? = null
    private var logsJob: Job? = null
    private var accountsJob: Job? = null
    private var historyJob: Job? = null
    private var callbackBannerJob: Job? = null
    private var googleAuthStatesJob: Job? = null
    private var cloudListeners: List<ListenerRegistration> = emptyList()

    init {
        PluginOAuthManager.ensureInitialized(appContext)
        refreshAuthStateAndObservers()
    }

    fun refreshAuthStateAndObservers() {
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }
        val signedIn = user != null
        val ownerId = user?.uid?.takeIf { it.isNotBlank() } ?: ScheduleRepository.GUEST_OWNER_ID
        val email = user?.email?.takeIf { it.isNotBlank() }
            ?: PluginOAuthManager.findReusableGoogleAccount(appContext)?.accountEmail
            ?: ""

        _uiState.update {
            it.copy(ownerId = ownerId, isSignedIn = signedIn, signedInEmail = email)
        }
        GooglePluginAuthManager.startFirestoreStatusSync(appContext, ownerId)

        pluginsJob?.cancel()
        logsJob?.cancel()
        accountsJob?.cancel()
        historyJob?.cancel()
        callbackBannerJob?.cancel()
        googleAuthStatesJob?.cancel()
        cloudListeners.forEach {
            try {
                it.remove()
            } catch (_: Exception) {
            }
        }
        cloudListeners = if (signedIn) {
            repository.startCloudSyncListeners(ownerId)
        } else {
            emptyList()
        }

        googleAuthStatesJob = viewModelScope.launch {
            GooglePluginAuthManager.uiStates.collectLatest { states ->
                val anyConnecting = states.values.any { it.status == GooglePluginConnectionUiStatus.CONNECTING }
                _uiState.update {
                    it.copy(
                        googlePluginStates = states,
                        isBusy = anyConnecting
                    )
                }
            }
        }

        pluginsJob = viewModelScope.launch {
            repository.observePluginStates(ownerId).collectLatest { list ->
                val updatedSelected = _uiState.value.selectedPluginDetail?.let { sel ->
                    list.firstOrNull { it.pluginId == sel.pluginId }
                }
                val updatedConnectTarget = _uiState.value.connectSheetTarget?.let { target ->
                    list.firstOrNull { it.pluginId == target.pluginId }
                }
                _uiState.update {
                    it.copy(
                        plugins = list,
                        selectedPluginDetail = updatedSelected,
                        connectSheetTarget = updatedConnectTarget
                    )
                }
            }
        }

        logsJob = viewModelScope.launch {
            repository.observeExecutionLogs(ownerId).collectLatest { logs ->
                _uiState.update { it.copy(executionLogs = logs) }
            }
        }

        accountsJob = viewModelScope.launch {
            PluginOAuthManager.connectedAccountsFlow.collectLatest { accounts ->
                _uiState.update { it.copy(connectedAccounts = accounts) }
            }
        }

        historyJob = viewModelScope.launch {
            PluginOAuthManager.connectionHistoryFlow.collectLatest { history ->
                _uiState.update { it.copy(connectionHistory = history) }
            }
        }

        callbackBannerJob = viewModelScope.launch {
            launch {
                PluginOAuthManager.lastOAuthCallbackBanner.collectLatest { msg ->
                    if (!msg.isNullOrBlank()) {
                        _uiState.update { it.copy(statusBannerMessage = msg) }
                        PluginOAuthManager.clearBanner()
                    }
                }
            }
            launch {
                PluginOAuthManager.lastOAuthCallbackError.collectLatest { err ->
                    if (!err.isNullOrBlank()) {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                connectSheetTarget = null,
                                errorBannerMessage = err
                            )
                        }
                        PluginOAuthManager.clearBanner()
                    }
                }
            }
            launch {
                PluginOAuthManager.oauthCompletionEvents.collectLatest { completion ->
                    val matchingPlugin = PluginRegistry.catalog.firstOrNull { spec ->
                        completion.integrationId in spec.connectorDependencies
                    }
                    if (matchingPlugin != null) {
                        repository.authorizeConnectorsAndInstallPlugin(
                            ownerId = _uiState.value.ownerId,
                            pluginId = matchingPlugin.pluginId,
                            accountEmail = completion.accountEmail,
                            authMethod = if (completion.tokenExchangedLive) {
                                "OAuth 2.0 + PKCE (Server Vault)"
                            } else {
                                "OAuth 2.0 + PKCE (S256)"
                            },
                            grantedScopesOverride = completion.grantedScopes
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            connectSheetTarget = null,
                            statusBannerMessage = completion.summaryMessage
                        )
                    }
                }
            }
        }
    }

    /**
     * Handles `spark://oauth/callback?code=...&state=...` directly in the ViewModel
     * (including GitHub OAuth flow with Client ID `Ov23liZkoCnrnaOMFs9i` and Google OAuth flow),
     * performing PKCE token exchange and repository/account verification.
     */
    fun handleOAuthCallbackUri(uri: android.net.Uri): Boolean {
        return PluginOAuthManager.handleOAuthCallbackUri(
            context = appContext,
            uri = uri
        ) { integrationId, accountLabel, _ ->
            viewModelScope.launch {
                val matchingPlugin = PluginRegistry.catalog.firstOrNull { spec ->
                    integrationId in spec.connectorDependencies
                }
                if (matchingPlugin != null) {
                    repository.authorizeConnectorsAndInstallPlugin(
                        ownerId = _uiState.value.ownerId,
                        pluginId = matchingPlugin.pluginId,
                        accountEmail = accountLabel,
                        authMethod = "OAuth 2.0 + PKCE (S256)"
                    )
                }
            }
        }
    }

    /**
     * Explicitly manages the GitHub OAuth callback flow using Client ID `Ov23liZkoCnrnaOMFs9i`,
     * exchanging the authorization code for an access token and verifying repository access.
     */
    fun handleGitHubOAuthCallback(code: String, state: String) {
        val uri = android.net.Uri.parse(
            "${PluginOAuthManager.REDIRECT_URI}?code=${ java.net.URLEncoder.encode(code, "UTF-8") }&state=${ java.net.URLEncoder.encode(state, "UTF-8") }"
        )
        handleOAuthCallbackUri(uri)
    }

    fun selectSection(section: PluginMarketplaceSection) {
        _uiState.update { it.copy(selectedSection = section) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectCategory(category: PluginCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun selectSortOption(sortOption: PluginSortOption) {
        _uiState.update { it.copy(sortOption = sortOption) }
    }

    fun openPluginDetail(plugin: PluginRuntimeState?) {
        _uiState.update { it.copy(selectedPluginDetail = plugin) }
    }

    fun openConnectSheet(plugin: PluginRuntimeState?) {
        _uiState.update { it.copy(connectSheetTarget = plugin) }
    }

    fun setShowExecutionLogsSheet(visible: Boolean) {
        _uiState.update { it.copy(showExecutionLogsSheet = visible) }
    }

    fun clearBanners() {
        _uiState.update { it.copy(statusBannerMessage = null, errorBannerMessage = null) }
    }

    /**
     * Initiates installation or opens the native OAuth connection sheet when the plugin
     * requires external account authorization.
     */
    fun installPlugin(pluginId: String, installInitialVersionForUpdateDemo: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusBannerMessage = null, errorBannerMessage = null) }
            val ownerId = _uiState.value.ownerId
            when (
                val result = repository.installPlugin(
                    ownerId = ownerId,
                    pluginId = pluginId,
                    installInitialVersion = installInitialVersionForUpdateDemo
                )
            ) {
                is PluginInstallResult.Installed -> {
                    val toolCount = result.registeredTools.size
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusBannerMessage = "Activated ${result.runtimeState.name} ($toolCount AI tool(s) ready in Chat)."
                        )
                    }
                }
                is PluginInstallResult.DependencyOrAuthorizationRequired -> {
                    val target = _uiState.value.plugins.firstOrNull { it.pluginId == pluginId }
                    val hasUnavailableBackend = result.missingConnectors.any { !it.spec.isBackendConfigured }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            connectSheetTarget = if (!hasUnavailableBackend) target else null,
                            errorBannerMessage = if (hasUnavailableBackend) result.reason else null,
                            statusBannerMessage = if (!hasUnavailableBackend) {
                                "Connect your ${result.missingConnectors.joinToString(", ") { c -> c.spec.title }} account to activate ${result.pluginSpec.name}."
                            } else null
                        )
                    }
                }
                is PluginInstallResult.SecurityOrCompatibilityRejected -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorBannerMessage = result.reason
                        )
                    }
                }
            }
        }
    }

    /**
     * Initiates authorization via Google Identity Authorization API (`Identity.getAuthorizationClient`)
     * for Google plugins, or OAuth 2.0 + PKCE for non-Google connectors (e.g., GitHub).
     */
    fun authorizeAndConnectPlugin(
        pluginId: String,
        accountEmail: String,
        authMethod: String = "OAuth 2.0 + PKCE (S256)",
        launchBrowserIfClientConfigured: Boolean = false,
        requestedScopesOverride: List<String>? = null,
        forceAccountPicker: Boolean = true,
        isIncrementalGrant: Boolean = false
    ) {
        viewModelScope.launch {
            val target = _uiState.value.plugins.firstOrNull { it.pluginId == pluginId } ?: return@launch
            val depId = target.spec.connectorDependencies.firstOrNull()
            val scopes = requestedScopesOverride?.takeIf { it.isNotEmpty() }
                ?: if (GooglePluginAuthManager.isGooglePlugin(pluginId)) {
                    GooglePluginAuthManager.defaultRequestedScopesForPlugin(pluginId)
                } else {
                    target.connectorStates.flatMap { it.spec.requestedScopes }.distinct()
                        .ifEmpty { target.spec.security.scopedPermissions }
                }

            if (GooglePluginAuthManager.isGooglePlugin(pluginId) ||
                (depId != null && PluginOAuthManager.isGoogleIntegration(depId))
            ) {
                _uiState.update {
                    it.copy(
                        connectSheetTarget = null,
                        errorBannerMessage = null,
                        statusBannerMessage = null
                    )
                }
                val outcome = GooglePluginAuthManager.beginAuthorization(
                    context = appContext,
                    ownerId = _uiState.value.ownerId,
                    pluginIdOrIntegrationId = pluginId,
                    requestedScopes = scopes,
                    isIncrementalGrant = isIncrementalGrant
                )
                when (outcome) {
                    is GoogleAuthLaunchOutcome.NeedsResolution -> {
                        _uiState.update { it.copy(pendingGoogleAuthResolution = outcome) }
                    }
                    is GoogleAuthLaunchOutcome.VerifiedImmediate -> {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                statusBannerMessage = "${target.name} connected (${outcome.accountEmail})."
                            )
                        }
                    }
                    is GoogleAuthLaunchOutcome.Failed -> {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                errorBannerMessage = outcome.userMessage
                            )
                        }
                    }
                    null -> Unit // Double-tap ignored while CONNECTING
                }
                return@launch
            }

            if (launchBrowserIfClientConfigured && depId != null) {
                val (authUrl, _) = PluginOAuthManager.buildAndRecordPkceAuthorizationUrl(
                    context = appContext,
                    integrationId = depId,
                    providerName = target.name,
                    requestedScopes = scopes,
                    loginHintEmail = accountEmail.takeIf { it.contains("@") }
                )
                if (!authUrl.isNullOrBlank() && PluginOAuthManager.launchBrowserOAuth(appContext, authUrl)) {
                    _uiState.update {
                        it.copy(
                            isBusy = true,
                            connectSheetTarget = null,
                            statusBannerMessage = "Complete authorization in browser for ${target.name}."
                        )
                    }
                    return@launch
                }
            }

            _uiState.update { it.copy(isBusy = true, connectSheetTarget = null, errorBannerMessage = null) }
            val ownerId = _uiState.value.ownerId
            when (
                val result = repository.authorizeConnectorsAndInstallPlugin(
                    ownerId = ownerId,
                    pluginId = pluginId,
                    accountEmail = accountEmail.ifBlank { _uiState.value.signedInEmail },
                    authMethod = authMethod
                )
            ) {
                is PluginInstallResult.Installed -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusBannerMessage = "${result.runtimeState.name} connected and ready in Chat."
                        )
                    }
                }
                is PluginInstallResult.DependencyOrAuthorizationRequired -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorBannerMessage = result.reason
                        )
                    }
                }
                is PluginInstallResult.SecurityOrCompatibilityRejected -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorBannerMessage = result.reason
                        )
                    }
                }
            }
        }
    }

    fun handleGoogleResolutionResult(resultCode: Int, data: Intent?) {
        val pending = _uiState.value.pendingGoogleAuthResolution ?: return
        _uiState.update { it.copy(pendingGoogleAuthResolution = null) }
        viewModelScope.launch {
            val outcome = GooglePluginAuthManager.handleResolutionActivityResult(
                context = appContext,
                ownerId = _uiState.value.ownerId,
                pendingRequest = pending.pendingRequest,
                resultCode = resultCode,
                data = data
            )
            when (outcome) {
                is GoogleAuthLaunchOutcome.VerifiedImmediate -> {
                    val name = _uiState.value.plugins.firstOrNull { it.pluginId == outcome.pluginId }?.name ?: "Google"
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorBannerMessage = null,
                            statusBannerMessage = "$name connected (${outcome.accountEmail})."
                        )
                    }
                }
                is GoogleAuthLaunchOutcome.Failed -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorBannerMessage = outcome.userMessage
                        )
                    }
                }
                else -> Unit
            }
        }
    }

    fun grantSingleCapabilityScope(pluginId: String, scope: String) {
        authorizeAndConnectPlugin(
            pluginId = pluginId,
            accountEmail = "",
            authMethod = "Google Identity Authorization API",
            launchBrowserIfClientConfigured = false,
            requestedScopesOverride = listOf(scope),
            isIncrementalGrant = true
        )
    }

    fun retryGooglePluginConnection(pluginId: String) {
        val currentScopes = _uiState.value.googlePluginStates[pluginId]?.grantedScopes?.toList().orEmpty()
        authorizeAndConnectPlugin(
            pluginId = pluginId,
            accountEmail = "",
            authMethod = "Google Identity Authorization API",
            launchBrowserIfClientConfigured = false,
            requestedScopesOverride = currentScopes.ifEmpty { null },
            isIncrementalGrant = false
        )
    }

    fun changeGooglePluginAccount(pluginId: String) {
        viewModelScope.launch {
            val existingScopes = _uiState.value.googlePluginStates[pluginId]?.grantedScopes?.toList().orEmpty()
            GooglePluginAuthManager.disconnectPlugin(appContext, _uiState.value.ownerId, pluginId)
            authorizeAndConnectPlugin(
                pluginId = pluginId,
                accountEmail = "",
                authMethod = "Google Identity Authorization API",
                launchBrowserIfClientConfigured = false,
                requestedScopesOverride = existingScopes.ifEmpty { null },
                isIncrementalGrant = false
            )
        }
    }

    fun setStatusBannerMessage(message: String) {
        _uiState.update { it.copy(statusBannerMessage = message) }
    }

    fun disconnectPluginIntegration(pluginId: String) {
        viewModelScope.launch {
            val ownerId = _uiState.value.ownerId
            val name = _uiState.value.plugins.firstOrNull { it.pluginId == pluginId }?.name ?: "Integration"
            repository.disconnectPluginIntegration(ownerId, pluginId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            statusBannerMessage = "Disconnected $name and revoked access."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorBannerMessage = err.message) }
                }
        }
    }

    fun switchPrimaryAccount(integrationId: String, accountId: String) {
        PluginOAuthManager.switchPrimaryAccount(appContext, integrationId, accountId)
        val acc = PluginOAuthManager.getPrimaryAccountForIntegration(appContext, integrationId)
        if (acc != null) {
            _uiState.update {
                it.copy(statusBannerMessage = "Switched active ${acc.providerName} account to ${acc.accountEmail}.")
            }
        }
    }

    fun updatePlugin(pluginId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusBannerMessage = null, errorBannerMessage = null) }
            val ownerId = _uiState.value.ownerId
            when (val result = repository.updatePlugin(ownerId, pluginId)) {
                is PluginInstallResult.Installed -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusBannerMessage = "Updated ${result.runtimeState.name} to v${result.runtimeState.installedVersion}."
                        )
                    }
                }
                is PluginInstallResult.DependencyOrAuthorizationRequired -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorBannerMessage = result.reason
                        )
                    }
                }
                is PluginInstallResult.SecurityOrCompatibilityRejected -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorBannerMessage = result.reason
                        )
                    }
                }
            }
        }
    }

    fun togglePluginEnabled(pluginId: String, enabled: Boolean) {
        viewModelScope.launch {
            val ownerId = _uiState.value.ownerId
            repository.setPluginEnabled(ownerId, pluginId, enabled)
                .onSuccess { updated ->
                    _uiState.update {
                        it.copy(
                            statusBannerMessage = if (enabled) {
                                "${updated.name} enabled and tools registered."
                            } else {
                                "${updated.name} disabled and tools unregistered."
                            }
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorBannerMessage = err.message) }
                }
        }
    }

    fun uninstallPlugin(pluginId: String) {
        viewModelScope.launch {
            val ownerId = _uiState.value.ownerId
            val name = _uiState.value.plugins.firstOrNull { it.pluginId == pluginId }?.name ?: "Plugin"
            repository.uninstallPlugin(ownerId, pluginId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            statusBannerMessage = "Uninstalled $name and unregistered its tools."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorBannerMessage = err.message) }
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        cloudListeners.forEach {
            try {
                it.remove()
            } catch (_: Exception) {
            }
        }
    }
}
