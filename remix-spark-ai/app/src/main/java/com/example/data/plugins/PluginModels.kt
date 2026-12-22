package com.example.data.plugins

import com.example.data.local.PluginExecutionLogEntity
import com.example.data.schedule.IntegrationServiceState

/**
 * Three supported Spark AI plugin configurations.
 * A single plugin may combine one, two, or all three.
 */
enum class PluginConfigurationType(val label: String, val badgeLabel: String) {
    SKILL("Skill Plugin", "SKILL"),
    TOOL("Tool Plugin", "TOOL"),
    CONNECTED_APP("Connected App Plugin", "CONNECTED APP")
}

/**
 * Categories in the Spark AI Plugin Marketplace.
 * Includes the 10 horizontally scrollable categories plus MEDIA_AND_CREATOR alias.
 */
enum class PluginCategory(val label: String, val showInFilterBar: Boolean = true) {
    ALL("All", true),
    PRODUCTIVITY("Productivity", true),
    RESEARCH_AND_WEB("Research & Web", true),
    DEVELOPER_AND_DATA("Developer & Data", true),
    COMMUNICATION("Communication", true),
    EDUCATION("Education", true),
    BUSINESS("Business", true),
    CREATIVITY("Creativity", true),
    STORAGE_AND_FILES("Storage & Files", true),
    CALENDAR_AND_SCHEDULING("Calendar & Scheduling", true),
    MEDIA_AND_CREATOR("Creativity & Media", false)
}

/**
 * Pricing & featured classifications.
 * Paid external services are never falsely labeled as free.
 */
enum class PluginPricingTier(val label: String, val isFree: Boolean, val requiresPaidExternalAccount: Boolean) {
    FREE("Free", isFree = true, requiresPaidExternalAccount = false),
    FEATURED_FREE("Featured · Free", isFree = true, requiresPaidExternalAccount = false),
    PREMIUM_PAID_SERVICE(
        "Premium · Paid Service Account Required",
        isFree = false,
        requiresPaidExternalAccount = true
    )
}

/**
 * Installation & dependency states.
 * Never shows INSTALLED when required dependencies or account authorizations remain incomplete.
 */
enum class PluginInstallationStatus(val label: String) {
    NOT_INSTALLED("Available"),
    VALIDATING_DEPENDENCIES("Validating Dependencies"),
    AWAITING_AUTHORIZATION("Permission required"),
    INSTALLED("Installed"),
    UPDATE_AVAILABLE("Update available"),
    DISABLED("Disconnected"),
    UNAVAILABLE("Unavailable")
}

/**
 * Reusable AI instruction, knowledge, template, or workflow provided by a Skill Plugin.
 */
data class PluginSkillSpec(
    val id: String,
    val name: String,
    val description: String,
    val systemInstructionTemplate: String,
    val samplePrompt: String = "",
    val workflowSteps: List<String> = emptyList()
)

/**
 * Input parameter schema for a plugin's MCP-compatible executable tool.
 */
data class PluginToolParameterSchema(
    val name: String,
    val type: String, // "string", "number", "boolean"
    val required: Boolean,
    val description: String
)

/**
 * Executable tool exposed through the Spark AI backend tool registry / MCP-compatible interface.
 */
data class PluginToolSpec(
    val id: String,
    val name: String,
    val description: String,
    val inputSchemaJson: String,
    val parameters: List<PluginToolParameterSchema> = emptyList(),
    val scopedPermissions: List<String> = emptyList(),
    val requiresSensitiveConfirmation: Boolean = false,
    val requiredConnectorId: String? = null,
    val safetyLevel: PluginActionSafetyLevel = if (requiresSensitiveConfirmation) {
        PluginActionSafetyLevel.DESTRUCTIVE
    } else {
        PluginActionSafetyLevel.READ
    }
)

/**
 * Developer & publisher metadata for a plugin.
 */
data class PluginDeveloperInfo(
    val name: String,
    val verifiedPublisher: Boolean,
    val website: String,
    val supportContact: String
)

/**
 * Privacy & data handling disclosures shown on the Plugin Detail Screen.
 */
data class PluginPrivacyInfo(
    val summary: String,
    val dataAccessed: List<String>,
    val dataRetentionPolicy: String,
    val externalEndpoints: List<String>,
    val arbitraryCodeExecutionAllowed: Boolean = false
)

/**
 * Package signing, server-side validation, and scoped permission security metadata.
 */
data class PluginPackageSecurity(
    val packageSignatureHash: String,
    val isServerSignedAndVerified: Boolean = true,
    val scopedPermissions: List<String>,
    val arbitraryCodeExecutionAllowed: Boolean = false
)

/**
 * Complete backend-controlled Plugin Store Catalog entry matching the required schema:
 * - pluginId, name, description, developer, version, icon, category, skills, tools,
 *   connectorDependencies, permissions, installationStatus, compatibility, manifestVersion,
 *   plus App Store-style detail page metadata (showcasePrompts, releaseDate, changelog, plainLanguagePermissions).
 */
data class PluginCatalogSpec(
    val pluginId: String,
    val name: String,
    val description: String,
    val developer: PluginDeveloperInfo,
    val version: String,
    val latestAvailableVersion: String = version,
    val icon: String,
    val category: PluginCategory,
    val configurationTypes: Set<PluginConfigurationType>,
    val pricingTier: PluginPricingTier,
    val isFeatured: Boolean,
    val capabilities: List<String>,
    val skills: List<PluginSkillSpec>,
    val tools: List<PluginToolSpec>,
    val connectorDependencies: List<String>,
    val permissions: List<String>,
    val privacyInfo: PluginPrivacyInfo,
    val security: PluginPackageSecurity,
    val installationStatus: PluginInstallationStatus = PluginInstallationStatus.NOT_INSTALLED,
    val compatibility: String = "Spark AI Android 2.0+ (MCP Registry v2)",
    val manifestVersion: String = "2.0",
    val isNewAndNoteworthy: Boolean = true,
    val mentionHandle: String = "",
    val releaseDate: String = "Nov 04, 2026",
    val changelog: List<String> = listOf(
        "Added OAuth 2.0 + PKCE encrypted session support and multi-account switching.",
        "Added clickable visual showcase prompts with direct Spark AI Chat handoff."
    ),
    val showcasePrompts: List<String> = emptyList(),
    val showcaseGradientStartHex: Long = 0xFFEFF6FFL,
    val showcaseGradientEndHex: Long = 0xFFE0F2FEL,
    val plainLanguagePermissions: List<Pair<String, String>> = emptyList(),
    val termsOfServiceSummary: String = "Subject to Spark AI Plugin Terms and the provider's official API Terms of Service. Sensitive actions always require explicit user confirmation."
)

/**
 * Combined runtime state of a plugin for the current user, merging catalog spec,
 * installed database state, live connector health from Integrations, and Android permission status.
 */
data class PluginRuntimeState(
    val spec: PluginCatalogSpec,
    val effectiveStatus: PluginInstallationStatus,
    val installedVersion: String? = null,
    val isEnabled: Boolean = false,
    val connectorStates: List<IntegrationServiceState> = emptyList(),
    val missingConnectors: List<IntegrationServiceState> = emptyList(),
    val missingPermissions: List<String> = emptyList(),
    val registeredToolIds: List<String> = emptyList(),
    val installedAt: Long? = null,
    val updatedAt: Long? = null,
    val statusDetailMessage: String? = null
) {
    val pluginId: String get() = spec.pluginId
    val name: String get() = spec.name
    val isFullyInstalledAndReady: Boolean
        get() = (effectiveStatus == PluginInstallationStatus.INSTALLED ||
            effectiveStatus == PluginInstallationStatus.UPDATE_AVAILABLE) &&
            isEnabled &&
            missingConnectors.isEmpty() &&
            missingPermissions.isEmpty()

    val isConnectedIntegrationReady: Boolean
        get() = spec.connectorDependencies.isNotEmpty() && missingConnectors.isEmpty()

    val connectedAccountEmail: String?
        get() = connectorStates.firstOrNull { it.isConnected && it.accountLabel.isNotBlank() }?.accountLabel

    val hasUpdateAvailable: Boolean
        get() = (effectiveStatus == PluginInstallationStatus.INSTALLED ||
            effectiveStatus == PluginInstallationStatus.UPDATE_AVAILABLE) &&
            installedVersion != null &&
            installedVersion != spec.latestAvailableVersion

    /**
     * Authentic status label for cards & badges:
     * Connected, Installed, Available, Permission required, Update available, Disconnected, Unavailable.
     */
    val authenticBadgeLabel: String
        get() = when {
            hasUpdateAvailable -> "Update available"
            isFullyInstalledAndReady && spec.connectorDependencies.isNotEmpty() -> "Connected"
            isFullyInstalledAndReady -> "Installed"
            effectiveStatus == PluginInstallationStatus.AWAITING_AUTHORIZATION -> "Permission required"
            effectiveStatus == PluginInstallationStatus.DISABLED -> "Disconnected"
            effectiveStatus == PluginInstallationStatus.UNAVAILABLE -> "Unavailable"
            isConnectedIntegrationReady -> "Connected"
            else -> "Available"
        }
}

/**
 * Result of attempting to install or validate a plugin.
 */
sealed class PluginInstallResult {
    data class Installed(
        val runtimeState: PluginRuntimeState,
        val registeredTools: List<String>
    ) : PluginInstallResult()

    data class DependencyOrAuthorizationRequired(
        val pluginSpec: PluginCatalogSpec,
        val missingConnectors: List<IntegrationServiceState>,
        val missingPermissions: List<String>,
        val reason: String
    ) : PluginInstallResult()

    data class SecurityOrCompatibilityRejected(
        val pluginSpec: PluginCatalogSpec,
        val reason: String
    ) : PluginInstallResult()
}

/**
 * Audit log item for plugin tool executions.
 */
data class PluginExecutionLogItem(
    val logId: String,
    val ownerId: String,
    val pluginId: String,
    val pluginName: String,
    val toolId: String,
    val toolName: String,
    val inputSummary: String,
    val outputSummary: String,
    val status: String,
    val wasConfirmedByUser: Boolean,
    val executedAt: Long
) {
    fun toEntity(syncState: String = "pending"): PluginExecutionLogEntity {
        return PluginExecutionLogEntity(
            logId = logId,
            ownerId = ownerId,
            pluginId = pluginId,
            pluginName = pluginName,
            toolId = toolId,
            toolName = toolName,
            inputSummary = inputSummary,
            outputSummary = outputSummary,
            status = status,
            wasConfirmedByUser = wasConfirmedByUser,
            executedAt = executedAt,
            syncState = syncState
        )
    }

    companion object {
        fun fromEntity(entity: PluginExecutionLogEntity): PluginExecutionLogItem {
            return PluginExecutionLogItem(
                logId = entity.logId,
                ownerId = entity.ownerId,
                pluginId = entity.pluginId,
                pluginName = entity.pluginName,
                toolId = entity.toolId,
                toolName = entity.toolName,
                inputSummary = entity.inputSummary,
                outputSummary = entity.outputSummary,
                status = entity.status,
                wasConfirmedByUser = entity.wasConfirmedByUser,
                executedAt = entity.executedAt
            )
        }
    }
}
