package com.example.data.schedule

import com.example.data.local.IntegrationConnectionEntity
import java.security.MessageDigest
import org.json.JSONArray

enum class IntegrationCategory(val id: String, val label: String) {
    ALL("ALL", "All"),
    GOOGLE("GOOGLE", "Google Workspace"),
    DEVELOPER("DEVELOPER", "Developer & Code"),
    PRODUCTIVITY("PRODUCTIVITY", "Productivity"),
    STORAGE("STORAGE", "Storage & Files"),
    VIDEO("VIDEO", "Video & Creator"),
    MESSAGING("MESSAGING", "Communication"),
    WEB("WEB", "Research & Web");

    companion object {
        fun fromString(raw: String?): IntegrationCategory {
            if (raw.isNullOrBlank()) return GOOGLE
            return entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) } ?: GOOGLE
        }
    }
}

enum class IntegrationConnectionStatus(val label: String) {
    CONNECTED("Connected"),
    AVAILABLE("Available"),
    NEEDS_ATTENTION("Needs Attention"),
    EXPIRED("Session Expired"),
    EXPIRED_OR_REAUTH_REQUIRED("Reconnect Required"),
    UNAVAILABLE_BACKEND("Backend Credential Required"),
    DISCONNECTED("Not Connected");

    companion object {
        fun fromString(raw: String?): IntegrationConnectionStatus {
            if (raw.isNullOrBlank()) return AVAILABLE
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: AVAILABLE
        }
    }
}

typealias IntegrationServiceState = IntegrationItemState

/**
 * Full specification of an external or built-in service in the Integrations Hub.
 */
data class IntegrationDefinition(
    val id: String,
    val name: String,
    val shortDescription: String,
    val category: IntegrationCategory,
    val iconKey: String,
    val requiresSignIn: Boolean,
    val usesOAuth2: Boolean,
    val isBuiltInReady: Boolean = false,
    val requiresExternalBackendConfig: Boolean = false,
    val externalConfigNote: String = "",
    val whatItEnables: List<String>,
    val accessedInformation: List<String>,
    val supportedActions: List<String>,
    val requestedScopes: List<String>,
    val disconnectInstructions: String,
    val developerPublisher: String = "Google LLC",
    val isVerifiedProvider: Boolean = true,
    val version: String = "2.4.0",
    val releaseDate: String = "Oct 24, 2026",
    val privacyPolicyUrl: String = "https://policies.google.com/privacy",
    val termsOfServiceUrl: String = "https://policies.google.com/terms",
    val plainLanguagePermissions: List<Pair<String, String>> = emptyList()
) {
    val title: String get() = name
    val requiresAccountConnection: Boolean get() = requiresSignIn
    val isBackendConfigured: Boolean get() = !requiresExternalBackendConfig
    val unavailableReason: String get() = externalConfigNote
    val leastPrivilegeScopes: List<String> get() = requestedScopes
}

/**
 * Runtime state of an integration combined with user connection metadata.
 * Note: Never stores raw OAuth access tokens in plain text. Only stores opaque `credentialReferenceId`.
 */
data class IntegrationItemState(
    val definition: IntegrationDefinition,
    val status: IntegrationConnectionStatus,
    val accountLabel: String = "",
    val grantedScopes: List<String> = emptyList(),
    val credentialReferenceId: String = "",
    val connectedAt: Long = 0L,
    val expiresAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    val spec: IntegrationDefinition get() = definition
    val connectedAccountLabel: String get() = accountLabel

    val isConnected: Boolean
        get() = status == IntegrationConnectionStatus.CONNECTED &&
            (expiresAt <= 0L || expiresAt > System.currentTimeMillis())

    val needsAttention: Boolean
        get() = status == IntegrationConnectionStatus.NEEDS_ATTENTION ||
            status == IntegrationConnectionStatus.EXPIRED ||
            status == IntegrationConnectionStatus.EXPIRED_OR_REAUTH_REQUIRED ||
            (status == IntegrationConnectionStatus.CONNECTED && expiresAt in 1 until System.currentTimeMillis())

    val isInConnectedSection: Boolean
        get() = isConnected && !needsAttention

    val isInNeedsAttentionSection: Boolean
        get() = needsAttention

    val isInAvailableSection: Boolean
        get() = !isConnected && !needsAttention

    fun effectiveSection(): String {
        return when {
            needsAttention -> "NEEDS_ATTENTION"
            isConnected -> "CONNECTED"
            else -> "AVAILABLE"
        }
    }

    fun toEntity(ownerId: String, syncState: String = "pending"): IntegrationConnectionEntity {
        val scopesArr = JSONArray()
        grantedScopes.forEach { scopesArr.put(it) }
        return IntegrationConnectionEntity(
            id = "${ownerId}_${definition.id}",
            integrationId = definition.id,
            ownerId = ownerId,
            serviceName = definition.name,
            category = definition.category.id,
            connectionStatus = if (needsAttention && status == IntegrationConnectionStatus.CONNECTED) {
                IntegrationConnectionStatus.EXPIRED.name
            } else {
                status.name
            },
            grantedScopesJson = scopesArr.toString(),
            accountLabel = accountLabel,
            credentialReferenceId = credentialReferenceId,
            connectedAt = connectedAt,
            expiresAt = expiresAt,
            updatedAt = updatedAt.coerceAtLeast(System.currentTimeMillis()),
            syncState = syncState
        )
    }

    fun toFirestoreMap(ownerId: String): Map<String, Any> {
        val resolvedStatus = if (needsAttention && status == IntegrationConnectionStatus.CONNECTED) {
            IntegrationConnectionStatus.EXPIRED.name
        } else {
            status.name
        }
        return mapOf(
            "integrationId" to definition.id,
            "ownerId" to ownerId,
            "serviceName" to definition.name.take(100),
            "category" to definition.category.id.take(40),
            "connectionStatus" to resolvedStatus,
            "grantedScopes" to grantedScopes.take(30),
            "accountLabel" to accountLabel.take(200),
            "credentialReferenceId" to credentialReferenceId.take(256),
            "connectedAt" to connectedAt,
            "expiresAt" to expiresAt,
            "updatedAt" to updatedAt.coerceAtLeast(System.currentTimeMillis())
        )
    }
}

/**
 * Reusable tool specification in the AI Task Execution Engine.
 */
data class SparkToolSpec(
    val toolId: String,
    val title: String,
    val description: String,
    val category: String,
    val requiredIntegrationId: String? = null,
    val requiredOAuthScopes: List<String> = emptyList(),
    val requiredAndroidPermissions: List<String> = emptyList(),
    val inputSchemaDescription: String,
    val outputSchemaDescription: String,
    val timeoutMillis: Long = 30_000L,
    val maxRetries: Int = 2,
    val requiresExplicitUserApprovalBeforeExternalAction: Boolean = false
)

object IntegrationRegistry {

    const val ID_GOOGLE_CALENDAR = "google_calendar"
    const val ID_GMAIL = "google_gmail"
    const val ID_GOOGLE_GMAIL = ID_GMAIL
    const val ID_GOOGLE_DRIVE = "google_drive"
    const val ID_GOOGLE_DOCS = "google_docs"
    const val ID_GITHUB = "github_rest_api"
    const val ID_NOTION = "notion_workspace"
    const val ID_SLACK = "slack_workspace"
    const val ID_DROPBOX = "dropbox_cloud"
    const val ID_OUTLOOK = "microsoft_outlook"
    const val ID_YOUTUBE = "youtube_data_api"
    const val ID_YOUTUBE_DATA = ID_YOUTUBE
    const val ID_WHATSAPP_BUSINESS = "whatsapp_business"
    const val ID_WHATSAPP = ID_WHATSAPP_BUSINESS
    const val ID_SPARK_WEB_RESEARCH = "spark_web_research"
    const val ID_WEB_RESEARCH = ID_SPARK_WEB_RESEARCH
    const val ID_WEBSITE_MONITOR = "website_change_monitor"

    val allDefinitions: List<IntegrationDefinition> = listOf(
        IntegrationDefinition(
            id = ID_GMAIL,
            name = "Gmail",
            shortDescription = "Read, search, summarize unread threads, and draft or send emails with explicit approval.",
            category = IntegrationCategory.GOOGLE,
            iconKey = "mail",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            developerPublisher = "Spark DK",
            isVerifiedProvider = true,
            version = "3.2.0",
            releaseDate = "Nov 02, 2026",
            privacyPolicyUrl = "https://policies.google.com/privacy",
            termsOfServiceUrl = "https://policies.google.com/terms",
            whatItEnables = listOf(
                "Summarize unread and high-priority emails in plain language",
                "Search messages by sender, subject, or date range",
                "Create professional email drafts or send replies after your explicit confirmation"
            ),
            accessedInformation = listOf(
                "Authenticated Google account email address and profile",
                "Message headers, snippets, and draft composition metadata"
            ),
            requestedScopes = listOf(
                "https://www.googleapis.com/auth/gmail.readonly",
                "https://www.googleapis.com/auth/gmail.compose"
            ),
            plainLanguagePermissions = listOf(
                "Read & summarize emails" to "Allows Spark AI to search and summarize your inbox threads when you ask.",
                "Create drafts & send with approval" to "Allows Spark AI to prepare email drafts; sending always requires your confirmation."
            ),
            supportedActions = listOf(
                "Summarize unread emails",
                "Search important messages & pending replies",
                "Create email draft",
                "Dispatch user-approved scheduled email"
            ),
            disconnectInstructions = "Tap Disconnect below or visit Google Account Security > Third-party access to revoke Gmail access."
        ),
        IntegrationDefinition(
            id = ID_GOOGLE_CALENDAR,
            name = "Google Calendar",
            shortDescription = "Read upcoming events, detect free/busy slots, and create or update calendar meetings.",
            category = IntegrationCategory.GOOGLE,
            iconKey = "calendar",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            developerPublisher = "Spark DK",
            isVerifiedProvider = true,
            version = "3.1.4",
            releaseDate = "Oct 29, 2026",
            privacyPolicyUrl = "https://policies.google.com/privacy",
            termsOfServiceUrl = "https://policies.google.com/terms",
            whatItEnables = listOf(
                "Create calendar events from natural-language schedules and chat requests",
                "Verify upcoming meeting conflicts and find free slots before scheduling tasks",
                "Attach structured agenda notes to scheduled events"
            ),
            accessedInformation = listOf(
                "Calendar event titles, start/end times, and timezone metadata",
                "Primary calendar identifier for your connected Google account"
            ),
            supportedActions = listOf(
                "Read today's & tomorrow's agenda",
                "Check free/busy availability",
                "Create calendar event with user confirmation",
                "Prepare calendar invite handoff and reminders"
            ),
            requestedScopes = listOf(
                "https://www.googleapis.com/auth/calendar.events"
            ),
            plainLanguagePermissions = listOf(
                "View calendar events & availability" to "Lets Spark AI read your upcoming schedule and find open time slots.",
                "Create & update calendar events" to "Lets Spark AI add or modify events when you ask."
            ),
            disconnectInstructions = "Tap Disconnect below at any time to revoke Spark AI's calendar event scope and remove the encrypted credential reference."
        ),
        IntegrationDefinition(
            id = ID_GOOGLE_DRIVE,
            name = "Google Drive",
            shortDescription = "Search files, read document metadata, and export AI reports or study notes to Drive.",
            category = IntegrationCategory.GOOGLE,
            iconKey = "drive",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            developerPublisher = "Spark DK",
            isVerifiedProvider = true,
            version = "3.0.8",
            releaseDate = "Oct 21, 2026",
            privacyPolicyUrl = "https://policies.google.com/privacy",
            termsOfServiceUrl = "https://policies.google.com/terms",
            whatItEnables = listOf(
                "Search and inspect recent PDFs, spreadsheets, and documents in your Drive",
                "Export scheduled AI reports and weekly summaries to Drive files",
                "Store structured markdown and document outputs in your workspace"
            ),
            accessedInformation = listOf(
                "File names, MIME types, modification timestamps, and files created/opened by Spark AI"
            ),
            supportedActions = listOf(
                "Search Drive files & PDFs",
                "Create document in Google Drive",
                "Update task report file created by Spark AI"
            ),
            requestedScopes = listOf(
                "https://www.googleapis.com/auth/drive.readonly"
            ),
            plainLanguagePermissions = listOf(
                "Search file names & metadata" to "Lets Spark AI locate PDFs, docs, and folders in your Google Drive.",
                "Create & save Spark AI files" to "Lets Spark AI export reports and summaries into your Drive."
            ),
            disconnectInstructions = "Tap Disconnect below to stop saving or searching files in Google Drive. Existing files in your Drive remain untouched."
        ),
        IntegrationDefinition(
            id = ID_GOOGLE_DOCS,
            name = "Google Docs",
            shortDescription = "Read document content, summarize long docs, and generate structured Google Docs.",
            category = IntegrationCategory.GOOGLE,
            iconKey = "docs",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            developerPublisher = "Spark DK",
            isVerifiedProvider = true,
            version = "2.6.0",
            releaseDate = "Nov 01, 2026",
            privacyPolicyUrl = "https://policies.google.com/privacy",
            termsOfServiceUrl = "https://policies.google.com/terms",
            whatItEnables = listOf(
                "Summarize long research documents, meeting notes, and project specs",
                "Author new formatted Google Docs directly from Spark AI Chat"
            ),
            accessedInformation = listOf(
                "Document title, body text, and heading structure for authorized documents"
            ),
            supportedActions = listOf(
                "Read & summarize Google Doc",
                "Create new structured Google Doc",
                "Append AI executive summary to document"
            ),
            requestedScopes = listOf(
                "https://www.googleapis.com/auth/documents.readonly",
                "https://www.googleapis.com/auth/drive.file"
            ),
            plainLanguagePermissions = listOf(
                "Read authorized Google Docs" to "Lets Spark AI read and summarize document content when requested.",
                "Create new Google Docs" to "Lets Spark AI generate new formatted documents in your account."
            ),
            disconnectInstructions = "Tap Disconnect below to revoke Google Docs access immediately."
        ),
        IntegrationDefinition(
            id = ID_GITHUB,
            name = "GitHub",
            shortDescription = "Inspect repositories, search open issues, review pull requests, and create issues via GitHub REST API.",
            category = IntegrationCategory.DEVELOPER,
            iconKey = "github",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            developerPublisher = "GitHub, Inc.",
            isVerifiedProvider = true,
            version = "2.8.1",
            releaseDate = "Nov 05, 2026",
            privacyPolicyUrl = "https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement",
            termsOfServiceUrl = "https://docs.github.com/en/site-policy/github-terms/github-terms-of-service",
            whatItEnables = listOf(
                "Fetch live repository metadata, stars, branches, and recent activity via api.github.com",
                "List and search open issues and pull requests across repositories",
                "Draft and open new GitHub issues with explicit confirmation"
            ),
            accessedInformation = listOf(
                "Public and authorized repository metadata, issue threads, and pull request summaries"
            ),
            supportedActions = listOf(
                "List & search repositories",
                "Inspect open issues & bug reports",
                "Review open pull requests",
                "Create new issue (requires confirmation)"
            ),
            requestedScopes = listOf(
                "repo:status",
                "public_repo",
                "read:user"
            ),
            plainLanguagePermissions = listOf(
                "Read repositories, issues & PRs" to "Allows Spark AI to inspect repositories, open issues, and pull requests.",
                "Create issues with confirmation" to "Allows Spark AI to draft and submit new GitHub issues when you approve."
            ),
            disconnectInstructions = "Tap Disconnect below or revoke the OAuth token in GitHub Settings > Applications."
        ),
        IntegrationDefinition(
            id = ID_NOTION,
            name = "Notion",
            shortDescription = "Search workspace pages, summarize knowledge bases, and export structured notes.",
            category = IntegrationCategory.PRODUCTIVITY,
            iconKey = "notion",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            requiresExternalBackendConfig = false,
            externalConfigNote = "Configure NOTION_OAUTH_CLIENT_ID in Secrets for live Notion workspace OAuth, or connect your workspace identity.",
            developerPublisher = "Notion Labs, Inc.",
            isVerifiedProvider = true,
            version = "2.2.0",
            releaseDate = "Oct 18, 2026",
            privacyPolicyUrl = "https://www.notion.so/Privacy-Policy-3468d120cf614d4c9014c09f6adc9091",
            termsOfServiceUrl = "https://www.notion.so/Terms-and-Privacy-28ffdd083dc3473e9c2da6ec011b58ac",
            whatItEnables = listOf(
                "Search Notion pages, wikis, and databases shared with Spark AI",
                "Convert chat research and study notes into structured Notion blocks"
            ),
            accessedInformation = listOf(
                "Pages and databases explicitly shared with the Spark AI Notion integration"
            ),
            supportedActions = listOf(
                "Search Notion pages & databases",
                "Summarize wiki page content",
                "Create structured Notion page"
            ),
            requestedScopes = listOf(
                "notion.content.read",
                "notion.content.insert"
            ),
            plainLanguagePermissions = listOf(
                "Read shared Notion pages" to "Lets Spark AI read pages you explicitly share with the integration.",
                "Create & append page blocks" to "Lets Spark AI export notes and action items into Notion."
            ),
            disconnectInstructions = "Tap Disconnect below to remove Notion workspace access."
        ),
        IntegrationDefinition(
            id = ID_SLACK,
            name = "Slack",
            shortDescription = "Summarize channel threads, draft team updates, and post approved announcements.",
            category = IntegrationCategory.MESSAGING,
            iconKey = "slack",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            developerPublisher = "Slack Technologies, LLC",
            isVerifiedProvider = true,
            version = "2.1.5",
            releaseDate = "Oct 14, 2026",
            privacyPolicyUrl = "https://slack.com/trust/privacy/privacy-policy",
            termsOfServiceUrl = "https://slack.com/terms-of-service",
            whatItEnables = listOf(
                "Catch up on missed Slack channel discussions with concise AI summaries",
                "Draft and post standup updates or release notes with explicit confirmation"
            ),
            accessedInformation = listOf(
                "Public channel names and message threads where Spark AI is invited"
            ),
            supportedActions = listOf(
                "Summarize channel discussions",
                "Draft & post team update (with confirmation)"
            ),
            requestedScopes = listOf(
                "channels:history",
                "chat:write"
            ),
            plainLanguagePermissions = listOf(
                "Read channel message history" to "Lets Spark AI summarize threads in channels you select.",
                "Post messages with confirmation" to "Lets Spark AI send updates only after you approve the message preview."
            ),
            disconnectInstructions = "Tap Disconnect below to revoke Slack workspace credentials."
        ),
        IntegrationDefinition(
            id = ID_DROPBOX,
            name = "Dropbox",
            shortDescription = "Search cloud folders, inspect shared files, and archive Spark AI generated exports.",
            category = IntegrationCategory.STORAGE,
            iconKey = "dropbox",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            developerPublisher = "Dropbox, Inc.",
            isVerifiedProvider = true,
            version = "2.0.4",
            releaseDate = "Oct 11, 2026",
            privacyPolicyUrl = "https://www.dropbox.com/privacy",
            termsOfServiceUrl = "https://www.dropbox.com/terms",
            whatItEnables = listOf(
                "Search files and folders across your connected Dropbox account",
                "Upload generated reports, markdown summaries, and study archives"
            ),
            accessedInformation = listOf(
                "File metadata and Spark AI app folder contents in Dropbox"
            ),
            supportedActions = listOf(
                "Search Dropbox files & folders",
                "Save AI report to Dropbox"
            ),
            requestedScopes = listOf(
                "files.metadata.read",
                "files.content.write"
            ),
            plainLanguagePermissions = listOf(
                "View Dropbox file metadata" to "Lets Spark AI search file names and paths in your Dropbox.",
                "Save exported files" to "Lets Spark AI upload generated documents to your Dropbox folder."
            ),
            disconnectInstructions = "Tap Disconnect below to unlink your Dropbox account."
        ),
        IntegrationDefinition(
            id = ID_OUTLOOK,
            name = "Microsoft Outlook",
            shortDescription = "Summarize Outlook inbox threads, check Microsoft 365 calendar events, and draft replies.",
            category = IntegrationCategory.PRODUCTIVITY,
            iconKey = "outlook",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            developerPublisher = "Microsoft Corporation",
            isVerifiedProvider = true,
            version = "2.3.2",
            releaseDate = "Oct 26, 2026",
            privacyPolicyUrl = "https://privacy.microsoft.com/en-us/privacystatement",
            termsOfServiceUrl = "https://www.microsoft.com/en-us/servicesagreement",
            whatItEnables = listOf(
                "Summarize unread Microsoft 365 / Outlook emails and action items",
                "Check upcoming Outlook calendar meetings and draft email replies"
            ),
            accessedInformation = listOf(
                "Outlook mail headers, snippets, and calendar event metadata"
            ),
            supportedActions = listOf(
                "Summarize unread Outlook mail",
                "Check Outlook calendar schedule",
                "Create Outlook email draft"
            ),
            requestedScopes = listOf(
                "Mail.Read",
                "Mail.ReadWrite",
                "Calendars.Read"
            ),
            plainLanguagePermissions = listOf(
                "Read Outlook mail & calendar" to "Lets Spark AI summarize your inbox and check upcoming meetings.",
                "Create email drafts" to "Lets Spark AI prepare replies in your Outlook Drafts folder."
            ),
            disconnectInstructions = "Tap Disconnect below to revoke Microsoft Graph OAuth tokens."
        ),
        IntegrationDefinition(
            id = ID_YOUTUBE,
            name = "YouTube Data API",
            shortDescription = "Prepare video titles, descriptions, metadata, and upload reminders.",
            category = IntegrationCategory.VIDEO,
            iconKey = "youtube",
            requiresSignIn = true,
            usesOAuth2 = true,
            isBuiltInReady = false,
            developerPublisher = "Google LLC",
            isVerifiedProvider = true,
            version = "2.5.0",
            releaseDate = "Oct 20, 2026",
            whatItEnables = listOf(
                "Generate SEO-ready video titles, descriptions, chapters, and tags on schedule",
                "Read basic channel metadata and prepare scheduled video publication checklists"
            ),
            accessedInformation = listOf(
                "Channel title, public upload playlist metadata, and video draft templates"
            ),
            supportedActions = listOf(
                "Prepare video metadata & upload package",
                "Schedule upload reminder & publication checklist"
            ),
            requestedScopes = listOf(
                "https://www.googleapis.com/auth/youtube.readonly",
                "https://www.googleapis.com/auth/youtube.upload"
            ),
            plainLanguagePermissions = listOf(
                "Read channel & video metadata" to "Lets Spark AI inspect your YouTube channel playlists and video details.",
                "Prepare upload packages" to "Lets Spark AI stage video titles, chapters, and tags."
            ),
            disconnectInstructions = "Tap Disconnect below to revoke YouTube Data API access and clear your channel reference."
        ),
        IntegrationDefinition(
            id = ID_WHATSAPP_BUSINESS,
            name = "WhatsApp Business & Messaging",
            shortDescription = "Prepare scheduled messages with mandatory approval or official Business API.",
            category = IntegrationCategory.MESSAGING,
            iconKey = "message",
            requiresSignIn = true,
            usesOAuth2 = false,
            isBuiltInReady = false,
            requiresExternalBackendConfig = true,
            externalConfigNote = "Standard consumer WhatsApp does not permit silent background third-party sending. Spark AI supports official WhatsApp Business Cloud API credentials or verified user-confirmed message handoff.",
            developerPublisher = "Meta Platforms, Inc.",
            isVerifiedProvider = false,
            version = "1.4.2",
            releaseDate = "Sep 30, 2026",
            whatItEnables = listOf(
                "Prepare scheduled messages for selected recipients with full message preview",
                "Trigger user-confirmed WhatsApp / SMS handoff at the scheduled time, or dispatch via configured WhatsApp Business Cloud API"
            ),
            accessedInformation = listOf(
                "Recipient label and message body explicitly provided in your scheduled task"
            ),
            supportedActions = listOf(
                "Prepare message & request final send approval",
                "Open verified WhatsApp handoff with pre-filled message"
            ),
            requestedScopes = listOf(
                "whatsapp.business.messaging"
            ),
            plainLanguagePermissions = listOf(
                "Prepare WhatsApp message handoff" to "Stages message text and opens confirmation before any message is sent."
            ),
            disconnectInstructions = "Tap Disconnect below to disable WhatsApp Business messaging and revert to local reminder notifications."
        ),
        IntegrationDefinition(
            id = ID_SPARK_WEB_RESEARCH,
            name = "Spark AI Web Research",
            shortDescription = "Autonomous live web search, synthesis, and multi-source verification.",
            category = IntegrationCategory.WEB,
            iconKey = "globe",
            requiresSignIn = false,
            usesOAuth2 = false,
            isBuiltInReady = true,
            developerPublisher = "Spark AI Core Team",
            isVerifiedProvider = true,
            version = "2.9.0",
            releaseDate = "Nov 08, 2026",
            whatItEnables = listOf(
                "Run scheduled deep research on topics, news, competitors, or technical subjects",
                "Synthesize live web findings into structured reports before notifying you"
            ),
            accessedInformation = listOf(
                "Public web pages and search queries defined in your scheduled task"
            ),
            supportedActions = listOf(
                "Execute autonomous web research",
                "Summarize findings into structured markdown report"
            ),
            requestedScopes = listOf(
                "spark.web.search.read"
            ),
            plainLanguagePermissions = listOf(
                "Query public web sources" to "Allows Spark AI to fetch and verify live public web pages."
            ),
            disconnectInstructions = "Built-in Spark AI service. Can be toggled per task in the Schedule composer."
        ),
        IntegrationDefinition(
            id = ID_WEBSITE_MONITOR,
            name = "Website Change Monitor",
            shortDescription = "Conditional scheduling when a monitored public web page updates.",
            category = IntegrationCategory.WEB,
            iconKey = "monitor",
            requiresSignIn = false,
            usesOAuth2 = false,
            isBuiltInReady = true,
            developerPublisher = "Spark AI Automation Labs",
            isVerifiedProvider = true,
            version = "1.8.4",
            releaseDate = "Oct 19, 2026",
            whatItEnables = listOf(
                "Check a public URL on a recurring interval and trigger your workflow when content changes",
                "Compare page content hashes to avoid duplicate alerts"
            ),
            accessedInformation = listOf(
                "Publicly accessible HTTP response body of the URL you specify"
            ),
            supportedActions = listOf(
                "Check website for content changes",
                "Trigger conditional task workflow on update"
            ),
            requestedScopes = listOf(
                "spark.web.monitor.http"
            ),
            plainLanguagePermissions = listOf(
                "Monitor target public URLs" to "Allows Spark AI to poll user-specified public URLs for changes."
            ),
            disconnectInstructions = "Built-in conditional monitoring service. Pause or delete any conditional task to stop URL checks."
        )
    )

    val toolRegistry: List<SparkToolSpec> = listOf(
        SparkToolSpec(
            toolId = "device_notification",
            title = "Local Reminder & Notification",
            description = "Delivers a timely system notification on your device.",
            category = "Notifications",
            requiredIntegrationId = null,
            requiredAndroidPermissions = listOf("android.permission.POST_NOTIFICATIONS"),
            inputSchemaDescription = "{ title: String, message: String }",
            outputSchemaDescription = "{ delivered: Boolean, timestamp: Long }",
            timeoutMillis = 10_000L,
            maxRetries = 1
        ),
        SparkToolSpec(
            toolId = "web_research",
            title = "Autonomous Web Research",
            description = "Researches a topic using Spark AI and grounding sources.",
            category = "Web research",
            requiredIntegrationId = ID_SPARK_WEB_RESEARCH,
            inputSchemaDescription = "{ query: String, depth: String }",
            outputSchemaDescription = "{ summary: String, keyPoints: List<String> }",
            timeoutMillis = 45_000L,
            maxRetries = 2
        ),
        SparkToolSpec(
            toolId = "website_monitor",
            title = "Website Change Detector",
            description = "Checks whether a target web page has changed since the last snapshot.",
            category = "Browser navigation",
            requiredIntegrationId = ID_WEBSITE_MONITOR,
            inputSchemaDescription = "{ url: String, condition: String }",
            outputSchemaDescription = "{ changed: Boolean, contentHash: String, snippet: String }",
            timeoutMillis = 25_000L,
            maxRetries = 2
        ),
        SparkToolSpec(
            toolId = "document_generator",
            title = "AI Report & Document Generator",
            description = "Generates structured reports, video ideas, study notes, or project updates.",
            category = "Document generation",
            requiredIntegrationId = null,
            inputSchemaDescription = "{ prompt: String, format: String }",
            outputSchemaDescription = "{ documentTitle: String, markdownBody: String }",
            timeoutMillis = 45_000L,
            maxRetries = 2
        ),
        SparkToolSpec(
            toolId = "google_calendar_event",
            title = "Google Calendar Event Creator",
            description = "Prepares or records a scheduled calendar event.",
            category = "Calendar",
            requiredIntegrationId = ID_GOOGLE_CALENDAR,
            requiredOAuthScopes = listOf("https://www.googleapis.com/auth/calendar.events"),
            inputSchemaDescription = "{ title: String, startEpochMillis: Long, durationMinutes: Int }",
            outputSchemaDescription = "{ eventStatus: String, summary: String }",
            timeoutMillis = 25_000L,
            maxRetries = 2
        ),
        SparkToolSpec(
            toolId = "gmail_composer",
            title = "Gmail Draft & Dispatch",
            description = "Prepares a structured email draft or approved dispatch.",
            category = "Email",
            requiredIntegrationId = ID_GMAIL,
            requiredOAuthScopes = listOf("https://www.googleapis.com/auth/gmail.compose"),
            inputSchemaDescription = "{ recipient: String, subject: String, body: String }",
            outputSchemaDescription = "{ draftStatus: String, preview: String }",
            timeoutMillis = 25_000L,
            maxRetries = 2,
            requiresExplicitUserApprovalBeforeExternalAction = true
        ),
        SparkToolSpec(
            toolId = "google_drive_export",
            title = "Google Drive Document Export",
            description = "Saves generated workflow reports to Google Drive.",
            category = "File operations",
            requiredIntegrationId = ID_GOOGLE_DRIVE,
            requiredOAuthScopes = listOf("https://www.googleapis.com/auth/drive.file"),
            inputSchemaDescription = "{ fileName: String, markdownContent: String }",
            outputSchemaDescription = "{ savedFileReference: String }",
            timeoutMillis = 25_000L,
            maxRetries = 2
        ),
        SparkToolSpec(
            toolId = "google_docs_author",
            title = "Google Docs Reader & Author",
            description = "Summarizes existing Google Docs or creates formatted documents.",
            category = "Document generation",
            requiredIntegrationId = ID_GOOGLE_DOCS,
            requiredOAuthScopes = listOf("https://www.googleapis.com/auth/documents.readonly"),
            inputSchemaDescription = "{ documentTitle: String, content: String }",
            outputSchemaDescription = "{ docId: String, summary: String }",
            timeoutMillis = 25_000L,
            maxRetries = 2
        ),
        SparkToolSpec(
            toolId = "github_repo_inspector",
            title = "GitHub Repository, Issues & PR Tool",
            description = "Queries live GitHub repositories, open issues, and pull requests via api.github.com.",
            category = "Developer & Data",
            requiredIntegrationId = ID_GITHUB,
            requiredOAuthScopes = listOf("public_repo", "read:user"),
            inputSchemaDescription = "{ repository: String, queryType: String }",
            outputSchemaDescription = "{ items: List<String> }",
            timeoutMillis = 25_000L,
            maxRetries = 2
        ),
        SparkToolSpec(
            toolId = "youtube_automation",
            title = "YouTube Video Metadata & Upload Assistant",
            description = "Prepares YouTube titles, descriptions, tags, and upload checklists.",
            category = "YouTube",
            requiredIntegrationId = ID_YOUTUBE,
            requiredOAuthScopes = listOf("https://www.googleapis.com/auth/youtube.readonly"),
            inputSchemaDescription = "{ topic: String, actionType: String }",
            outputSchemaDescription = "{ videoTitle: String, description: String, tags: List<String> }",
            timeoutMillis = 35_000L,
            maxRetries = 2
        ),
        SparkToolSpec(
            toolId = "messaging_dispatch",
            title = "Verified Messaging & WhatsApp Handoff",
            description = "Prepares message for recipient and requests user send approval.",
            category = "Messaging",
            requiredIntegrationId = ID_WHATSAPP_BUSINESS,
            inputSchemaDescription = "{ recipient: String, messageText: String }",
            outputSchemaDescription = "{ approvalStatus: String, preparedMessage: String }",
            timeoutMillis = 20_000L,
            maxRetries = 1,
            requiresExplicitUserApprovalBeforeExternalAction = true
        )
    )

    val allServices: List<IntegrationDefinition>
        get() = allDefinitions

    fun definitionById(id: String): IntegrationDefinition? {
        return allDefinitions.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
    }

    fun getServiceById(id: String): IntegrationDefinition? = definitionById(id)

    fun toolById(toolId: String): SparkToolSpec {
        return toolRegistry.firstOrNull { it.toolId.equals(toolId.trim(), ignoreCase = true) }
            ?: toolRegistry.first()
    }

    fun getToolById(toolId: String): SparkToolSpec? {
        return toolRegistry.firstOrNull { it.toolId.equals(toolId.trim(), ignoreCase = true) }
            ?: toolRegistry.first()
    }

    /**
     * Generates a non-reversible opaque credential reference ID (never stores raw OAuth tokens).
     */
    fun createOpaqueCredentialReference(ownerId: String, integrationId: String, accountEmail: String = ""): String {
        val raw = "spark_vault:$ownerId:$integrationId:$accountEmail:${System.currentTimeMillis() / 60000L}"
        return try {
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            "cred_ref_" + digest.take(16).joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            "cred_ref_${integrationId}_${ownerId.take(8)}"
        }
    }

    fun generateCredentialReferenceId(ownerId: String, integrationId: String): String =
        createOpaqueCredentialReference(ownerId, integrationId)

    fun mergeWithSavedEntities(
        entities: List<IntegrationConnectionEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<IntegrationItemState> = mergeDefinitionsWithEntities(entities, nowMillis)

    fun mergeDefinitionsWithEntities(
        entities: List<IntegrationConnectionEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<IntegrationItemState> {
        val byId = entities.associateBy { it.integrationId }
        return allDefinitions.map { def ->
            val entity = byId[def.id]
            if (entity != null) {
                val scopes = mutableListOf<String>()
                try {
                    val arr = JSONArray(entity.grantedScopesJson)
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i)
                        if (s.isNotBlank()) scopes.add(s)
                    }
                } catch (_: Exception) {
                }
                val rawStatus = IntegrationConnectionStatus.fromString(entity.connectionStatus)
                val effectiveStatus = if (
                    rawStatus == IntegrationConnectionStatus.CONNECTED &&
                    entity.expiresAt in 1 until nowMillis
                ) {
                    IntegrationConnectionStatus.EXPIRED_OR_REAUTH_REQUIRED
                } else {
                    rawStatus
                }
                IntegrationItemState(
                    definition = def,
                    status = effectiveStatus,
                    accountLabel = entity.accountLabel,
                    grantedScopes = scopes.ifEmpty { def.requestedScopes },
                    credentialReferenceId = entity.credentialReferenceId,
                    connectedAt = entity.connectedAt,
                    expiresAt = entity.expiresAt,
                    updatedAt = entity.updatedAt
                )
            } else if (def.requiresExternalBackendConfig) {
                IntegrationItemState(
                    definition = def,
                    status = IntegrationConnectionStatus.UNAVAILABLE_BACKEND,
                    accountLabel = "",
                    grantedScopes = emptyList(),
                    credentialReferenceId = "",
                    connectedAt = 0L,
                    expiresAt = 0L,
                    updatedAt = 0L
                )
            } else {
                IntegrationItemState(
                    definition = def,
                    status = IntegrationConnectionStatus.DISCONNECTED,
                    accountLabel = "",
                    grantedScopes = emptyList(),
                    credentialReferenceId = "",
                    connectedAt = 0L,
                    expiresAt = 0L,
                    updatedAt = 0L
                )
            }
        }
    }
}
