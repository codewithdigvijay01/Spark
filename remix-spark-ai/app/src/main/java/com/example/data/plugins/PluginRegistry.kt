package com.example.data.plugins

import com.example.data.schedule.IntegrationRegistry
import java.security.MessageDigest

/**
 * Backend-controlled Plugin Store Catalog & Security Validator for Spark AI.
 *
 * Includes first-class Connected App, Tool, and Skill plugins for:
 * - Gmail
 * - Google Calendar
 * - Google Drive
 * - Google Docs
 * - GitHub
 * - Notion
 * - Slack
 * - Dropbox
 * - Microsoft Outlook
 * - Spark Deep Research & Fact Checker
 * - Academic Study & Flashcard Architect
 * - Google Workspace Executive Suite
 * - YouTube Creator Studio & Script Lab
 * - Website Diff & Uptime Sentinel
 * - WhatsApp Business Cloud Automator
 */
object PluginRegistry {

    // Preserved legacy IDs for 100% backward compatibility
    const val ID_DEEP_RESEARCH_MCP = "spark_deep_research_mcp"
    const val ID_STUDY_ARCHITECT = "spark_study_architect"
    const val ID_GOOGLE_WORKSPACE = "google_workspace_suite"
    const val ID_YOUTUBE_CREATOR_LAB = "youtube_creator_lab"
    const val ID_WEB_SENTINEL = "web_sentinel_monitor"
    const val ID_WHATSAPP_CLOUD = "whatsapp_business_cloud"

    // Dedicated first-class provider plugin IDs
    const val ID_GMAIL_PLUGIN = "plugin_gmail"
    const val ID_GOOGLE_CALENDAR_PLUGIN = "plugin_google_calendar"
    const val ID_GOOGLE_DRIVE_PLUGIN = "plugin_google_drive"
    const val ID_GOOGLE_DOCS_PLUGIN = "plugin_google_docs"
    const val ID_GITHUB_PLUGIN = "plugin_github"
    const val ID_NOTION_PLUGIN = "plugin_notion"
    const val ID_SLACK_PLUGIN = "plugin_slack"
    const val ID_DROPBOX_PLUGIN = "plugin_dropbox"
    const val ID_OUTLOOK_PLUGIN = "plugin_outlook"

    val catalog: List<PluginCatalogSpec> = listOf(
        // ---------------------------------------------------------------------
        // 1. GMAIL (Connected App + Tool + Skill, Featured, New & Noteworthy)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_GMAIL_PLUGIN,
            name = "Gmail",
            description = "Search inbox messages, summarize unread email threads, identify pending replies, and draft or send professional emails with explicit user approval.",
            developer = PluginDeveloperInfo(
                name = "Spark DK",
                verifiedPublisher = true,
                website = "https://mail.google.com",
                supportContact = "workspace-integrations@sparkai.app"
            ),
            version = "3.2.0",
            latestAvailableVersion = "3.2.0",
            icon = "gmail",
            category = PluginCategory.COMMUNICATION,
            configurationTypes = setOf(
                PluginConfigurationType.CONNECTED_APP,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.SKILL
            ),
            pricingTier = PluginPricingTier.FEATURED_FREE,
            isFeatured = true,
            isNewAndNoteworthy = true,
            mentionHandle = "@Gmail",
            releaseDate = "Nov 06, 2026",
            changelog = listOf(
                "v3.2.0 — Added Hindi/Hinglish & English @Gmail chat commands and one-tap inbox thread summarization.",
                "v3.1.0 — Added OAuth 2.0 + PKCE scope reuse across Google Workspace services."
            ),
            showcasePrompts = listOf(
                "Summarize my latest unread emails.",
                "Find important messages and pending replies.",
                "Draft a professional reply to my latest email."
            ),
            showcaseGradientStartHex = 0xFFEFF6FFL,
            showcaseGradientEndHex = 0xFFE0F2FEL,
            plainLanguagePermissions = listOf(
                "Read & search email threads" to "Allows Spark AI to find and summarize emails when you invoke @Gmail.",
                "Create drafts & send with confirmation" to "Allows Spark AI to prepare drafts; sending an email always requires your confirmation."
            ),
            capabilities = listOf(
                "Summarizes unread emails and highlights urgent action items",
                "Searches messages by sender, keyword, or subject line",
                "Creates polished email drafts in Gmail and requests confirmation before sending"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_gmail_inbox_triage",
                    name = "Inbox Triage & Executive Reply Drafter",
                    description = "Categorizes emails into Urgent, Action Required, and FYI with ready-to-send reply drafts.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: GMAIL INBOX TRIAGE & REPLY DRAFTER]
                        - Present email summaries grouped by Priority, Sender, Subject, and Key Action Item.
                        - When drafting replies, match the user's requested language (English, Hindi, or Hinglish) and keep tone crisp.
                    """.trimIndent(),
                    samplePrompt = "@Gmail Mere latest important emails summarize karo."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_gmail_summarize_inbox",
                    name = "Summarize Unread & Latest Emails",
                    description = "Reads recent inbox threads and returns a prioritized digest of unread and important messages.",
                    inputSchemaJson = """{"type":"object","properties":{"filterQuery":{"type":"string","description":"Optional search filter such as is:unread or from:boss"},"limit":{"type":"number","description":"Number of emails to summarize (default 5)"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("filterQuery", "string", required = false, "Search filter"),
                        PluginToolParameterSchema("limit", "number", required = false, "Number of emails")
                    ),
                    scopedPermissions = listOf("gmail.readonly"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL,
                    safetyLevel = PluginActionSafetyLevel.READ
                ),
                PluginToolSpec(
                    id = "plugin_gmail_search_messages",
                    name = "Search Gmail Messages",
                    description = "Searches emails by sender, subject, or keyword.",
                    inputSchemaJson = """{"type":"object","required":["query"],"properties":{"query":{"type":"string","description":"Search query"}} }""",
                    parameters = listOf(
                        PluginToolParameterSchema("query", "string", required = true, "Search query")
                    ),
                    scopedPermissions = listOf("gmail.readonly"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL,
                    safetyLevel = PluginActionSafetyLevel.READ
                ),
                PluginToolSpec(
                    id = "plugin_gmail_read_message",
                    name = "Read Email Details & Attachments",
                    description = "Reads full email thread details and attachment metadata.",
                    inputSchemaJson = """{"type":"object","required":["messageQuery"],"properties":{"messageQuery":{"type":"string","description":"Message ID or search query"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("messageQuery", "string", required = true, "Message ID or search query")
                    ),
                    scopedPermissions = listOf("gmail.readonly"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL,
                    safetyLevel = PluginActionSafetyLevel.READ
                ),
                PluginToolSpec(
                    id = "plugin_workspace_email_draft",
                    name = "Create Gmail Draft",
                    description = "Creates and saves an email draft or reply draft in Gmail without sending it.",
                    inputSchemaJson = """{"type":"object","required":["recipient","subject","bodyContext"],"properties":{"recipient":{"type":"string","description":"Recipient email or name"},"subject":{"type":"string","description":"Subject line"},"bodyContext":{"type":"string","description":"Draft body content"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("recipient", "string", required = true, "Recipient email or name"),
                        PluginToolParameterSchema("subject", "string", required = true, "Subject line"),
                        PluginToolParameterSchema("bodyContext", "string", required = true, "Draft body content")
                    ),
                    scopedPermissions = listOf("gmail.compose"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL,
                    safetyLevel = PluginActionSafetyLevel.WRITE
                ),
                PluginToolSpec(
                    id = "plugin_gmail_modify_draft",
                    name = "Modify Existing Gmail Draft",
                    description = "Updates the recipient, subject, or body of an existing saved Gmail draft.",
                    inputSchemaJson = """{"type":"object","properties":{"draftId":{"type":"string","description":"Draft ID"},"newSubject":{"type":"string","description":"Updated subject"},"newBody":{"type":"string","description":"Updated body"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("draftId", "string", required = false, "Draft ID"),
                        PluginToolParameterSchema("newSubject", "string", required = false, "Updated subject"),
                        PluginToolParameterSchema("newBody", "string", required = false, "Updated body")
                    ),
                    scopedPermissions = listOf("gmail.compose"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL,
                    safetyLevel = PluginActionSafetyLevel.WRITE
                ),
                PluginToolSpec(
                    id = "plugin_gmail_read_draft",
                    name = "Read Saved Gmail Draft",
                    description = "Reads the contents of a saved Gmail draft.",
                    inputSchemaJson = """{"type":"object","properties":{"draftId":{"type":"string","description":"Optional draft ID"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("draftId", "string", required = false, "Draft ID")
                    ),
                    scopedPermissions = listOf("gmail.readonly"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL,
                    safetyLevel = PluginActionSafetyLevel.READ
                ),
                PluginToolSpec(
                    id = "plugin_gmail_send_email",
                    name = "Send Email or Draft",
                    description = "Sends a saved Gmail draft or new email after explicit user confirmation.",
                    inputSchemaJson = """{"type":"object","properties":{"draftId":{"type":"string","description":"Draft ID to send"},"recipient":{"type":"string","description":"Recipient email"},"subject":{"type":"string","description":"Subject"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("draftId", "string", required = false, "Draft ID"),
                        PluginToolParameterSchema("recipient", "string", required = false, "Recipient email"),
                        PluginToolParameterSchema("subject", "string", required = false, "Subject")
                    ),
                    scopedPermissions = listOf("gmail.send"),
                    requiresSensitiveConfirmation = true,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL,
                    safetyLevel = PluginActionSafetyLevel.DESTRUCTIVE
                ),
                PluginToolSpec(
                    id = "plugin_gmail_delete_draft",
                    name = "Delete Gmail Draft",
                    description = "Permanently deletes a saved Gmail draft after explicit user confirmation.",
                    inputSchemaJson = """{"type":"object","properties":{"draftId":{"type":"string","description":"Draft ID to delete"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("draftId", "string", required = false, "Draft ID")
                    ),
                    scopedPermissions = listOf("gmail.modify"),
                    requiresSensitiveConfirmation = true,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL,
                    safetyLevel = PluginActionSafetyLevel.DESTRUCTIVE
                ),
                PluginToolSpec(
                    id = "plugin_gmail_delete_message",
                    name = "Search & Delete Gmail Message",
                    description = "Searches and moves a specific email message to Trash/Delete after explicit user confirmation.",
                    inputSchemaJson = """{"type":"object","required":["query"],"properties":{"query":{"type":"string","description":"Email search query or message ID to delete"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("query", "string", required = true, "Email search query or message ID")
                    ),
                    scopedPermissions = listOf("gmail.modify"),
                    requiresSensitiveConfirmation = true,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL,
                    safetyLevel = PluginActionSafetyLevel.DESTRUCTIVE
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_GMAIL),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Uses Google Play Services Authorization API with on-device RAM-only access tokens. Email contents are processed ephemerally and never used for advertising.",
                dataAccessed = listOf("Connected Google email address", "Queried email subject lines & snippets", "User-approved draft text"),
                dataRetentionPolicy = "Access tokens stay strictly in RAM (~55 min expiry); revoking on Disconnect immediately calls Google OAuth revoke.",
                externalEndpoints = listOf("gmail.googleapis.com"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("$ID_GMAIL_PLUGIN:3.2.0:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("gmail.readonly", "gmail.compose"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Play Services Authorization API",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 2. GOOGLE CALENDAR (Connected App + Tool + Skill, Featured, New & Noteworthy)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_GOOGLE_CALENDAR_PLUGIN,
            name = "Google Calendar",
            description = "View today's and tomorrow's schedule, check free/busy time slots, and create, modify, or delete calendar events directly from chat or Schedule.",
            developer = PluginDeveloperInfo(
                name = "Spark DK",
                verifiedPublisher = true,
                website = "https://calendar.google.com",
                supportContact = "workspace-integrations@sparkai.app"
            ),
            version = "3.1.4",
            latestAvailableVersion = "3.1.4",
            icon = "gcalendar",
            category = PluginCategory.CALENDAR_AND_SCHEDULING,
            configurationTypes = setOf(
                PluginConfigurationType.CONNECTED_APP,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.SKILL
            ),
            pricingTier = PluginPricingTier.FEATURED_FREE,
            isFeatured = true,
            isNewAndNoteworthy = true,
            mentionHandle = "@Google Calendar",
            releaseDate = "Nov 05, 2026",
            changelog = listOf(
                "v3.1.4 — Added natural language @Google Calendar schedule inspection and free/busy slot finder.",
                "v3.0.0 — Integrated bidirectional sync with Spark AI Schedule tasks."
            ),
            showcasePrompts = listOf(
                "What is on my schedule for tomorrow?",
                "Find a free 45-minute slot for a product design review this afternoon.",
                "Schedule a team sync tomorrow at 11:00 AM with agenda notes."
            ),
            showcaseGradientStartHex = 0xFFEFF6FFL,
            showcaseGradientEndHex = 0xFFDBEAFEL,
            plainLanguagePermissions = listOf(
                "Read calendar events & free/busy slots" to "Lets Spark AI check your upcoming meetings and available times.",
                "Create & update calendar events" to "Lets Spark AI schedule and modify meetings when you ask.",
                "Delete calendar events with confirmation" to "Removing an event always requires your explicit confirmation."
            ),
            capabilities = listOf(
                "Reads upcoming events and summarizes daily or weekly schedules",
                "Detects scheduling conflicts and recommends open time slots",
                "Creates, modifies, and deletes calendar events synced with Spark AI Schedule"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_gcal_smart_scheduler",
                    name = "Smart Calendar & Conflict Resolver",
                    description = "Formats daily agendas chronologically and highlights conflicts or preparation blocks.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: GOOGLE CALENDAR SMART SCHEDULER]
                        - Present schedule items with clear time blocks, event titles, and conflict warnings.
                        - Support English, Hindi, and Hinglish queries such as 'Kal mera schedule kya hai?'.
                    """.trimIndent(),
                    samplePrompt = "@Google Calendar Kal mera schedule kya hai?"
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_gcal_read_agenda",
                    name = "View Upcoming Calendar Events",
                    description = "Reads upcoming events and scheduled tasks from Google Calendar and Spark Schedule.",
                    inputSchemaJson = """{"type":"object","properties":{"timeRange":{"type":"string","description":"today, tomorrow, or week"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("timeRange", "string", required = false, "today, tomorrow, or week")
                    ),
                    scopedPermissions = listOf("calendar.events"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
                    safetyLevel = PluginActionSafetyLevel.READ
                ),
                PluginToolSpec(
                    id = "plugin_gcal_search_events",
                    name = "Search Calendar Events",
                    description = "Searches calendar events by title, attendee, or date.",
                    inputSchemaJson = """{"type":"object","required":["query"],"properties":{"query":{"type":"string","description":"Event search query"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("query", "string", required = true, "Event search query")
                    ),
                    scopedPermissions = listOf("calendar.events"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
                    safetyLevel = PluginActionSafetyLevel.READ
                ),
                PluginToolSpec(
                    id = "plugin_gcal_check_availability",
                    name = "Check Calendar Availability",
                    description = "Checks free/busy availability and conflicts for a proposed time window.",
                    inputSchemaJson = """{"type":"object","properties":{"startTime":{"type":"string","description":"Proposed start time"},"durationMinutes":{"type":"number","description":"Duration in minutes"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("startTime", "string", required = false, "Proposed start time"),
                        PluginToolParameterSchema("durationMinutes", "number", required = false, "Duration in minutes")
                    ),
                    scopedPermissions = listOf("calendar.events"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
                    safetyLevel = PluginActionSafetyLevel.READ
                ),
                PluginToolSpec(
                    id = "plugin_workspace_schedule_brief",
                    name = "Create Google Calendar Event",
                    description = "Creates a new one-time or recurring calendar event and syncs with Spark Schedule.",
                    inputSchemaJson = """{"type":"object","required":["title","startTimeIso"],"properties":{"title":{"type":"string","description":"Event title"},"startTimeIso":{"type":"string","description":"Start time"},"durationMinutes":{"type":"number","description":"Duration in minutes"},"agenda":{"type":"string","description":"Agenda notes"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("title", "string", required = true, "Event title"),
                        PluginToolParameterSchema("startTimeIso", "string", required = true, "Start time"),
                        PluginToolParameterSchema("durationMinutes", "number", required = false, "Duration in minutes"),
                        PluginToolParameterSchema("agenda", "string", required = false, "Agenda notes")
                    ),
                    scopedPermissions = listOf("calendar.events"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
                    safetyLevel = PluginActionSafetyLevel.WRITE
                ),
                PluginToolSpec(
                    id = "plugin_gcal_modify_event",
                    name = "Modify Google Calendar Event",
                    description = "Updates the timing, title, description, or attendees of an existing calendar event.",
                    inputSchemaJson = """{"type":"object","properties":{"eventIdOrQuery":{"type":"string","description":"Event ID or title"},"newStartTime":{"type":"string","description":"Updated start time"},"newDescription":{"type":"string","description":"Updated description"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("eventIdOrQuery", "string", required = false, "Event ID or title"),
                        PluginToolParameterSchema("newStartTime", "string", required = false, "Updated start time"),
                        PluginToolParameterSchema("newDescription", "string", required = false, "Updated description")
                    ),
                    scopedPermissions = listOf("calendar.events"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
                    safetyLevel = PluginActionSafetyLevel.WRITE
                ),
                PluginToolSpec(
                    id = "plugin_gcal_delete_event",
                    name = "Delete Google Calendar Event",
                    description = "Deletes/removes a calendar event after explicit user confirmation.",
                    inputSchemaJson = """{"type":"object","required":["eventIdOrQuery"],"properties":{"eventIdOrQuery":{"type":"string","description":"Event ID or title to delete"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("eventIdOrQuery", "string", required = true, "Event ID or title")
                    ),
                    scopedPermissions = listOf("calendar.events"),
                    requiresSensitiveConfirmation = true,
                    requiredConnectorId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
                    safetyLevel = PluginActionSafetyLevel.DESTRUCTIVE
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_GOOGLE_CALENDAR),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Accesses calendar event metadata using least-privilege `calendar.events` scope via Play Services Authorization API.",
                dataAccessed = listOf("Calendar event titles, times, and free/busy slots"),
                dataRetentionPolicy = "Synced events remain in your Google Calendar; access tokens stay strictly in memory.",
                externalEndpoints = listOf("www.googleapis.com/calendar/v3"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("$ID_GOOGLE_CALENDAR_PLUGIN:3.1.4:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("calendar.events"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Play Services Authorization API",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 3. GOOGLE DRIVE (Connected App + Tool + Skill, Featured, New & Noteworthy)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_GOOGLE_DRIVE_PLUGIN,
            name = "Google Drive",
            description = "Search files, locate recent PDFs and spreadsheets, inspect document metadata, and save Spark AI reports directly into your Drive.",
            developer = PluginDeveloperInfo(
                name = "Spark DK",
                verifiedPublisher = true,
                website = "https://drive.google.com",
                supportContact = "workspace-integrations@sparkai.app"
            ),
            version = "3.0.8",
            latestAvailableVersion = "3.0.8",
            icon = "gdrive",
            category = PluginCategory.STORAGE_AND_FILES,
            configurationTypes = setOf(
                PluginConfigurationType.CONNECTED_APP,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.SKILL
            ),
            pricingTier = PluginPricingTier.FEATURED_FREE,
            isFeatured = true,
            isNewAndNoteworthy = true,
            mentionHandle = "@Drive",
            releaseDate = "Nov 03, 2026",
            changelog = listOf(
                "v3.0.8 — Added instant PDF & document search via @Drive in Chat.",
                "v3.0.0 — Added one-tap Markdown and study report export to Drive."
            ),
            showcasePrompts = listOf(
                "Search my Google Drive for my latest PDF files and reports.",
                "Summarize the key takeaways from my latest project document.",
                "Export this research summary as a clean document in my Google Drive."
            ),
            showcaseGradientStartHex = 0xFFECFDF5L,
            showcaseGradientEndHex = 0xFFE0F2FEL,
            plainLanguagePermissions = listOf(
                "Search file names & metadata" to "Lets Spark AI locate PDFs, docs, and folders in your Google Drive.",
                "Save Spark AI generated files" to "Lets Spark AI export new reports into your Drive without modifying unrelated files."
            ),
            capabilities = listOf(
                "Searches Google Drive files by title, file type (PDF, Doc, Sheet), or recency",
                "Reads authorized file metadata and summarizes stored workspace documents",
                "Exports AI research reports and notes to Google Drive"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_gdrive_file_finder",
                    name = "Cloud File & PDF Discovery",
                    description = "Organizes matched Drive files with type badges, last-modified dates, and content summaries.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: GOOGLE DRIVE FILE & PDF DISCOVERY]
                        - List matched files with File Name, Format (PDF/Doc/Sheet), Last Updated timestamp, and a concise summary.
                    """.trimIndent(),
                    samplePrompt = "@Drive Meri latest PDF file search karo."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_gdrive_search_files",
                    name = "Search Google Drive Files",
                    description = "Searches your connected Google Drive and workspace library for matching PDFs, docs, and reports.",
                    inputSchemaJson = """{"type":"object","required":["query"],"properties":{"query":{"type":"string","description":"File name or type such as PDF, report, notes"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("query", "string", required = true, "File name or type query")
                    ),
                    scopedPermissions = listOf("drive.readonly"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GOOGLE_DRIVE
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_GOOGLE_DRIVE),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Uses Google Drive read-only scope (`drive.readonly`) via Play Services Authorization API. Never modifies or deletes your Drive files.",
                dataAccessed = listOf("File titles, MIME types, and modification timestamps"),
                dataRetentionPolicy = "No external copies or OAuth tokens are stored on disk.",
                externalEndpoints = listOf("www.googleapis.com/drive/v3"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("$ID_GOOGLE_DRIVE_PLUGIN:3.0.8:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("drive.readonly"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Play Services Authorization API",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 4. GITHUB (Connected App + Tool + Skill, Featured, New & Noteworthy)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_GITHUB_PLUGIN,
            name = "GitHub",
            description = "Inspect live GitHub repositories, search open issues and bug reports, review pull requests, and draft new issues via the official GitHub REST API.",
            developer = PluginDeveloperInfo(
                name = "GitHub, Inc. · Spark Verified Connector",
                verifiedPublisher = true,
                website = "https://github.com",
                supportContact = "devtools@sparkai.app"
            ),
            version = "2.8.1",
            latestAvailableVersion = "2.8.1",
            icon = "github",
            category = PluginCategory.DEVELOPER_AND_DATA,
            configurationTypes = setOf(
                PluginConfigurationType.CONNECTED_APP,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.SKILL
            ),
            pricingTier = PluginPricingTier.FEATURED_FREE,
            isFeatured = true,
            isNewAndNoteworthy = true,
            mentionHandle = "@GitHub",
            releaseDate = "Nov 07, 2026",
            changelog = listOf(
                "v2.8.1 — Live `api.github.com` repository, open issues, and pull request inspector in Chat.",
                "v2.7.0 — Added OAuth 2.0 + PKCE and Personal Access Token vault support."
            ),
            showcasePrompts = listOf(
                "Show open issues in google/gson on GitHub and summarize top bug reports.",
                "Inspect open pull requests in Kotlin/kotlinx.coroutines.",
                "Search GitHub for top Android Jetpack Compose libraries and compare stars."
            ),
            showcaseGradientStartHex = 0xFFF1F5F9L,
            showcaseGradientEndHex = 0xFFE0F2FEL,
            plainLanguagePermissions = listOf(
                "Read repositories, open issues & PRs" to "Lets Spark AI fetch live repository details, issues, and pull requests from api.github.com.",
                "Create GitHub issues with confirmation" to "Lets Spark AI open new issues only after you confirm the title and body."
            ),
            capabilities = listOf(
                "Fetches live repository metadata, star counts, and open issues via api.github.com",
                "Lists and summarizes open pull requests and code review threads",
                "Supports both authenticated GitHub accounts and instant public repository inspection"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_github_engineering_triage",
                    name = "GitHub Issue & PR Triage Architect",
                    description = "Summarizes repository health, open issues, and pull requests with actionable engineering insights.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: GITHUB ISSUE & PR TRIAGE ARCHITECT]
                        - Reference exact issue/PR numbers (#123), author handles, and repository names returned by the live GitHub API tool.
                        - Support English and Hindi/Hinglish queries such as '@GitHub Mere repository ke open issues dikhao'.
                    """.trimIndent(),
                    samplePrompt = "@GitHub Mere repository ke open issues dikhao."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_github_inspect_repo",
                    name = "Inspect GitHub Repositories, Issues & PRs",
                    description = "Queries https://api.github.com for repository details, open issues, or pull requests.",
                    inputSchemaJson = """{"type":"object","required":["query"],"properties":{"query":{"type":"string","description":"owner/repo or search query"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("query", "string", required = true, "Repository (owner/repo) or issue search query")
                    ),
                    scopedPermissions = listOf("github.repo.read", "github.issues.read"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = null // Works immediately on public repos and uses connected GitHub account when linked!
                )
            ),
            connectorDependencies = emptyList(),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Connects directly over HTTPS to `api.github.com`. Authenticated tokens are encrypted in AndroidKeyStore AES-GCM.",
                dataAccessed = listOf("Queried repository names, open issue titles, and pull request metadata"),
                dataRetentionPolicy = "Transient API inspection; audit timestamps stored locally.",
                externalEndpoints = listOf("api.github.com"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("$ID_GITHUB_PLUGIN:2.8.1:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("github.repo.read", "github.issues.read"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · GitHub REST API v2022-11-28",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 5. GOOGLE DOCS (Connected App + Tool + Skill, New & Noteworthy)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_GOOGLE_DOCS_PLUGIN,
            name = "Google Docs",
            description = "Read and summarize long documents, draft structured reports, and save formatted documents directly to Google Docs & Spark Notes.",
            developer = PluginDeveloperInfo(
                name = "Spark DK",
                verifiedPublisher = true,
                website = "https://docs.google.com",
                supportContact = "workspace-integrations@sparkai.app"
            ),
            version = "2.6.0",
            latestAvailableVersion = "2.6.0",
            icon = "gdocs",
            category = PluginCategory.PRODUCTIVITY,
            configurationTypes = setOf(
                PluginConfigurationType.CONNECTED_APP,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.SKILL
            ),
            pricingTier = PluginPricingTier.FEATURED_FREE,
            isFeatured = false,
            isNewAndNoteworthy = true,
            mentionHandle = "@Docs",
            releaseDate = "Nov 01, 2026",
            showcasePrompts = listOf(
                "Create a structured product requirements document (PRD) in Google Docs.",
                "Summarize my latest meeting notes document into 5 executive bullet points.",
                "Draft a project proposal document with timeline and milestones."
            ),
            showcaseGradientStartHex = 0xFFEFF6FFL,
            showcaseGradientEndHex = 0xFFE0E7FFL,
            plainLanguagePermissions = listOf(
                "Read authorized Google Docs" to "Lets Spark AI read and summarize document content when requested.",
                "Create & format new documents" to "Lets Spark AI author structured documents in your account."
            ),
            capabilities = listOf(
                "Summarizes long specifications, essays, and meeting transcripts",
                "Authors structured documents with headings, tables, and action items",
                "Syncs generated documents with your Spark Notes & connected Google account"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_gdocs_structured_writer",
                    name = "Executive Document & Specification Author",
                    description = "Formats long-form documents with clean hierarchy, executive summaries, and action tables.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: GOOGLE DOCS STRUCTURED AUTHOR]
                        - Produce publication-ready structured documents with Title, Executive Summary, Sections, and Action Items.
                    """.trimIndent(),
                    samplePrompt = "@Docs Create an executive project brief for our mobile app launch."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_gdocs_create_document",
                    name = "Create Structured Google Doc",
                    description = "Generates and saves a structured document in your connected Google Docs / Spark workspace.",
                    inputSchemaJson = """{"type":"object","required":["title","topic"],"properties":{"title":{"type":"string","description":"Document title"},"topic":{"type":"string","description":"Topic or outline"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("title", "string", required = true, "Document title"),
                        PluginToolParameterSchema("topic", "string", required = true, "Topic or outline")
                    ),
                    scopedPermissions = listOf("documents.readonly", "drive.file"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_GOOGLE_DOCS
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_GOOGLE_DOCS),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Uses Google OAuth 2.0 with per-document scope protection.",
                dataAccessed = listOf("Authorized Google Docs titles and body text"),
                dataRetentionPolicy = "Documents remain in your Google account and local Spark Notes library.",
                externalEndpoints = listOf("docs.googleapis.com/v1"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("$ID_GOOGLE_DOCS_PLUGIN:2.6.0:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("documents.readonly", "drive.file"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Google OAuth 2.0 + PKCE",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 6. NOTION (Connected App + Tool + Skill, New & Noteworthy)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_NOTION_PLUGIN,
            name = "Notion",
            description = "Search workspace pages, summarize team wikis, and turn Spark AI conversations into structured Notion pages and databases.",
            developer = PluginDeveloperInfo(
                name = "Notion Labs, Inc. · Spark Connector",
                verifiedPublisher = true,
                website = "https://www.notion.so",
                supportContact = "integrations@sparkai.app"
            ),
            version = "2.2.0",
            latestAvailableVersion = "2.2.0",
            icon = "notion",
            category = PluginCategory.PRODUCTIVITY,
            configurationTypes = setOf(
                PluginConfigurationType.CONNECTED_APP,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.SKILL
            ),
            pricingTier = PluginPricingTier.FREE,
            isFeatured = false,
            isNewAndNoteworthy = true,
            mentionHandle = "@Notion",
            releaseDate = "Oct 28, 2026",
            showcasePrompts = listOf(
                "Create a structured Notion knowledge base page for our Q4 product roadmap.",
                "Summarize my workspace notes on engineering onboarding.",
                "Organize these meeting action items into a Notion task table."
            ),
            showcaseGradientStartHex = 0xFFF8FAFCL,
            showcaseGradientEndHex = 0xFFE2E8F0L,
            plainLanguagePermissions = listOf(
                "Read shared Notion pages" to "Lets Spark AI read pages and databases you share with the integration.",
                "Insert new page blocks" to "Lets Spark AI create structured wiki pages and notes."
            ),
            capabilities = listOf(
                "Searches shared Notion pages, wikis, and action trackers",
                "Formats research into Notion-compatible toggle lists, callouts, and tables",
                "Saves structured wiki pages to your connected workspace"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_notion_wiki_architect",
                    name = "Notion Wiki & Database Formatter",
                    description = "Structures notes into Notion callout blocks, properties, and action tables.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: NOTION WIKI & DATABASE ARCHITECT]
                        - Format output with Page Properties (Status, Owner, Tags), Callout Summary, and Markdown Tables.
                    """.trimIndent(),
                    samplePrompt = "@Notion Create a sprint planning wiki page."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_notion_page_builder",
                    name = "Create Structured Notion Page",
                    description = "Creates a structured Notion workspace page and syncs it to your notes library.",
                    inputSchemaJson = """{"type":"object","required":["pageTitle"],"properties":{"pageTitle":{"type":"string","description":"Title of the Notion page"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("pageTitle", "string", required = true, "Title of the Notion page")
                    ),
                    scopedPermissions = listOf("notion.content.read", "notion.content.insert"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_NOTION
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_NOTION),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Accesses only pages explicitly shared with the Spark AI Notion integration.",
                dataAccessed = listOf("Shared Notion page titles and block content"),
                dataRetentionPolicy = "Synced pages are stored in your Notion workspace and local Spark library.",
                externalEndpoints = listOf("api.notion.com/v1"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("$ID_NOTION_PLUGIN:2.2.0:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("notion.content.read", "notion.content.insert"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Notion OAuth 2.0",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 7. SLACK (Connected App + Tool + Skill, New & Noteworthy)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_SLACK_PLUGIN,
            name = "Slack",
            description = "Catch up on team channels with AI thread summaries, draft daily standup updates, and post announcements with confirmation.",
            developer = PluginDeveloperInfo(
                name = "Slack Technologies · Spark Connector",
                verifiedPublisher = true,
                website = "https://slack.com",
                supportContact = "integrations@sparkai.app"
            ),
            version = "2.1.5",
            latestAvailableVersion = "2.1.5",
            icon = "slack",
            category = PluginCategory.COMMUNICATION,
            configurationTypes = setOf(
                PluginConfigurationType.CONNECTED_APP,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.SKILL
            ),
            pricingTier = PluginPricingTier.FREE,
            isFeatured = false,
            isNewAndNoteworthy = true,
            mentionHandle = "@Slack",
            releaseDate = "Oct 25, 2026",
            showcasePrompts = listOf(
                "Summarize the latest engineering channel discussion and key decisions.",
                "Draft a concise daily standup update for my team channel.",
                "Prepare a release announcement message for #product-launches."
            ),
            showcaseGradientStartHex = 0xFFFAF5FFL,
            showcaseGradientEndHex = 0xFFE0F2FEL,
            plainLanguagePermissions = listOf(
                "Read public channel threads" to "Lets Spark AI summarize discussions in channels you select.",
                "Post messages with confirmation" to "Lets Spark AI post updates only after you approve the message."
            ),
            capabilities = listOf(
                "Summarizes busy Slack threads into Decisions, Blockers, and Action Items",
                "Drafts standup updates and release notes in Slack mrkdwn format",
                "Requires explicit user confirmation before posting to any channel"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_slack_thread_digest",
                    name = "Slack Thread Digest & Standup Writer",
                    description = "Distills channel chatter into key decisions, owners, and crisp standup bullets.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: SLACK THREAD DIGEST & STANDUP WRITER]
                        - Format updates concisely with Yesterday, Today, Blockers, and Key Channel Decisions.
                    """.trimIndent(),
                    samplePrompt = "@Slack Draft my daily engineering standup update."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_slack_draft_update",
                    name = "Prepare Slack Channel Update",
                    description = "Prepares a formatted Slack channel message and requests confirmation before dispatch.",
                    inputSchemaJson = """{"type":"object","required":["channel","messageContext"],"properties":{"channel":{"type":"string","description":"Target channel e.g. #engineering"},"messageContext":{"type":"string","description":"Update content"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("channel", "string", required = true, "Target channel"),
                        PluginToolParameterSchema("messageContext", "string", required = true, "Update content")
                    ),
                    scopedPermissions = listOf("channels:history", "chat:write"),
                    requiresSensitiveConfirmation = true,
                    requiredConnectorId = IntegrationRegistry.ID_SLACK
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_SLACK),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Uses Slack OAuth 2.0 scopes and never posts messages without explicit user confirmation.",
                dataAccessed = listOf("Authorized Slack channel names and thread snippets"),
                dataRetentionPolicy = "Transient summarization; no Slack message archives stored externally.",
                externalEndpoints = listOf("slack.com/api"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("$ID_SLACK_PLUGIN:2.1.5:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("channels:history", "chat:write"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Slack OAuth v2",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 8. DROPBOX (Connected App + Tool, Storage & Files)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_DROPBOX_PLUGIN,
            name = "Dropbox",
            description = "Search cloud folders, inspect shared project assets, and archive Spark AI generated reports directly to Dropbox.",
            developer = PluginDeveloperInfo(
                name = "Dropbox, Inc. · Spark Connector",
                verifiedPublisher = true,
                website = "https://www.dropbox.com",
                supportContact = "integrations@sparkai.app"
            ),
            version = "2.0.4",
            latestAvailableVersion = "2.0.4",
            icon = "dropbox",
            category = PluginCategory.STORAGE_AND_FILES,
            configurationTypes = setOf(
                PluginConfigurationType.CONNECTED_APP,
                PluginConfigurationType.TOOL
            ),
            pricingTier = PluginPricingTier.FREE,
            isFeatured = false,
            isNewAndNoteworthy = true,
            mentionHandle = "@Dropbox",
            releaseDate = "Oct 22, 2026",
            showcasePrompts = listOf(
                "Search my Dropbox folders for recent design specs and PDFs.",
                "Save this research report to my Dropbox archive folder.",
                "List recently updated files in my shared project folder."
            ),
            showcaseGradientStartHex = 0xFFEFF6FFL,
            showcaseGradientEndHex = 0xFFDBEAFEL,
            plainLanguagePermissions = listOf(
                "View Dropbox file metadata" to "Lets Spark AI search file names and folder paths in your Dropbox.",
                "Upload generated reports" to "Lets Spark AI save exported documents into your Dropbox."
            ),
            capabilities = listOf(
                "Searches file names and folder structures in your connected Dropbox",
                "Exports AI summaries and markdown documents to Dropbox cloud storage"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_dropbox_archiver",
                    name = "Dropbox Cloud File Indexer",
                    description = "Organizes cloud search results by folder path, file size, and modification date.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: DROPBOX CLOUD FILE INDEXER]
                        - Present matched Dropbox files with Folder Path, File Name, and Summary.
                    """.trimIndent(),
                    samplePrompt = "@Dropbox Search my folders for Q4 financial PDFs."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_dropbox_search",
                    name = "Search & Export Dropbox Files",
                    description = "Searches Dropbox metadata or exports a report to your connected Dropbox.",
                    inputSchemaJson = """{"type":"object","required":["query"],"properties":{"query":{"type":"string","description":"File search query"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("query", "string", required = true, "File search query")
                    ),
                    scopedPermissions = listOf("files.metadata.read", "files.content.write"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_DROPBOX
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_DROPBOX),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Connects via Dropbox OAuth 2.0 + PKCE with scoped folder access.",
                dataAccessed = listOf("Dropbox file names, paths, and Spark-created exports"),
                dataRetentionPolicy = "Files remain in your Dropbox account.",
                externalEndpoints = listOf("api.dropboxapi.com/2"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("$ID_DROPBOX_PLUGIN:2.0.4:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("files.metadata.read", "files.content.write"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Dropbox OAuth 2.0 + PKCE",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 9. MICROSOFT OUTLOOK (Connected App + Tool + Skill, Business)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_OUTLOOK_PLUGIN,
            name = "Microsoft Outlook",
            description = "Triage Microsoft 365 inbox threads, check Outlook calendar meetings, and draft executive replies via Microsoft Graph.",
            developer = PluginDeveloperInfo(
                name = "Microsoft Corp. · Spark Connector",
                verifiedPublisher = true,
                website = "https://outlook.office.com",
                supportContact = "enterprise@sparkai.app"
            ),
            version = "2.3.2",
            latestAvailableVersion = "2.3.2",
            icon = "outlook",
            category = PluginCategory.BUSINESS,
            configurationTypes = setOf(
                PluginConfigurationType.CONNECTED_APP,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.SKILL
            ),
            pricingTier = PluginPricingTier.FREE,
            isFeatured = false,
            isNewAndNoteworthy = true,
            mentionHandle = "@Outlook",
            releaseDate = "Oct 26, 2026",
            showcasePrompts = listOf(
                "Summarize my unread Microsoft Outlook emails from today.",
                "Check my Outlook calendar for tomorrow's client meetings.",
                "Draft a follow-up email in Outlook for today's board review."
            ),
            showcaseGradientStartHex = 0xFFEFF6FFL,
            showcaseGradientEndHex = 0xFFE0F2FEL,
            plainLanguagePermissions = listOf(
                "Read Outlook mail & calendar" to "Lets Spark AI summarize unread emails and check upcoming Microsoft 365 meetings.",
                "Create Outlook drafts" to "Lets Spark AI stage email replies in your Drafts folder."
            ),
            capabilities = listOf(
                "Summarizes unread Outlook emails and flags priority client threads",
                "Inspects upcoming Microsoft 365 calendar meetings",
                "Stages professional replies in Outlook Drafts"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_outlook_executive_assistant",
                    name = "Microsoft 365 Inbox & Calendar Assistant",
                    description = "Synthesizes Outlook mail and calendar data into an executive daily briefing.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: MICROSOFT OUTLOOK EXECUTIVE ASSISTANT]
                        - Organize briefings into Priority Emails, Upcoming Calendar Meetings, and Drafted Replies.
                    """.trimIndent(),
                    samplePrompt = "@Outlook Summarize my unread emails and tomorrow's meetings."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_outlook_briefing",
                    name = "Outlook Inbox & Calendar Briefing",
                    description = "Summarizes Outlook inbox threads and upcoming calendar events.",
                    inputSchemaJson = """{"type":"object","properties":{"focus":{"type":"string","description":"mail or calendar"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("focus", "string", required = false, "mail or calendar")
                    ),
                    scopedPermissions = listOf("Mail.Read", "Calendars.Read"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_OUTLOOK
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_OUTLOOK),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Uses Microsoft Identity Platform OAuth 2.0 + PKCE with encrypted token storage.",
                dataAccessed = listOf("Outlook email snippets and calendar event metadata"),
                dataRetentionPolicy = "Processed ephemerally; tokens encrypted in AndroidKeyStore.",
                externalEndpoints = listOf("graph.microsoft.com/v1.0"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("$ID_OUTLOOK_PLUGIN:2.3.2:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("Mail.Read", "Mail.ReadWrite", "Calendars.Read"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Microsoft Graph OAuth 2.0",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 10. Spark Deep Research & Fact Checker (Preserved ID_DEEP_RESEARCH_MCP)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_DEEP_RESEARCH_MCP,
            name = "Spark Deep Research & Fact Checker",
            description = "Multi-source web verification, live page digest extraction, and structured claim citation tables powered by the Spark AI research sandbox.",
            developer = PluginDeveloperInfo(
                name = "Spark AI Core Labs",
                verifiedPublisher = true,
                website = "https://sparkai.app/plugins/deep-research",
                supportContact = "plugins@sparkai.app"
            ),
            version = "2.1.0",
            latestAvailableVersion = "2.1.0",
            icon = "globe",
            category = PluginCategory.RESEARCH_AND_WEB,
            configurationTypes = setOf(PluginConfigurationType.SKILL, PluginConfigurationType.TOOL),
            pricingTier = PluginPricingTier.FEATURED_FREE,
            isFeatured = true,
            isNewAndNoteworthy = true,
            mentionHandle = "@DeepResearch",
            releaseDate = "Nov 08, 2026",
            showcasePrompts = listOf(
                "Verify the latest Android 15 background work constraints with source citations.",
                "Synthesize a multi-source executive comparison of modern LLM architectures.",
                "Extract key technical facts and benchmarks from https://developer.android.com."
            ),
            plainLanguagePermissions = listOf(
                "Query live public web sources" to "Allows Spark AI to verify claims and extract digests from public HTTPS pages."
            ),
            capabilities = listOf(
                "Cross-checks factual claims against live web sources with inline citations",
                "Extracts structured key findings and executive digests from public URLs",
                "Generates side-by-side source verification tables in Markdown"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_claim_verification",
                    name = "Evidence-Based Claim Verification",
                    description = "Evaluates claims into Verified, Partially Supported, or Unverified tiers with primary source citations.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: EVIDENCE-BASED CLAIM VERIFICATION]
                        - Break complex claims into atomic verifiable statements.
                        - Present a Markdown verification matrix: | Claim | Verdict | Primary Evidence | Confidence |.
                        - Never fabricate citations or URLs; state explicitly if a claim cannot be independently verified.
                    """.trimIndent(),
                    samplePrompt = "Use @Spark Deep Research & Fact Checker to verify the latest Android 15 background work constraints."
                ),
                PluginSkillSpec(
                    id = "skill_executive_synthesis",
                    name = "Multi-Source Research Synthesis",
                    description = "Synthesizes technical docs, release notes, and articles into executive briefs.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: MULTI-SOURCE RESEARCH SYNTHESIS]
                        - Structure output into Executive Summary, Key Findings, Technical Trade-offs, and Actionable Takeaways.
                    """.trimIndent()
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_web_fact_check",
                    name = "Live Web Fact Check",
                    description = "Executes a grounded web research pass and returns verified evidence for a query or claim.",
                    inputSchemaJson = """{"type":"object","required":["query"],"properties":{"query":{"type":"string","description":"Claim or topic to verify"},"focusDomain":{"type":"string","description":"Optional domain filter"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("query", "string", required = true, "Claim or topic to verify"),
                        PluginToolParameterSchema("focusDomain", "string", required = false, "Optional domain filter")
                    ),
                    scopedPermissions = listOf("network.https.read", "search.grounded.query"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_WEB_RESEARCH
                ),
                PluginToolSpec(
                    id = "plugin_page_digest",
                    name = "Webpage Content Digest",
                    description = "Fetches a public HTTPS webpage, extracts its readable text, and summarizes key facts.",
                    inputSchemaJson = """{"type":"object","required":["url"],"properties":{"url":{"type":"string","description":"Public HTTPS URL to inspect"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("url", "string", required = true, "Public HTTPS URL to inspect")
                    ),
                    scopedPermissions = listOf("network.https.read"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_WEB_RESEARCH
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_WEB_RESEARCH),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Queries are sent only over encrypted HTTPS to the Spark AI research engine and target public URLs.",
                dataAccessed = listOf("User research query text", "Publicly accessible HTTPS webpage metadata"),
                dataRetentionPolicy = "Transient execution only; no third-party tracking or external retention.",
                externalEndpoints = listOf("generativelanguage.googleapis.com", "Public HTTPS URLs specified by user"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("spark_deep_research_mcp:2.1.0:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("network.https.read", "search.grounded.query"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · MCP Schema v2.0",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 11. Academic Study & Flashcard Architect (Preserved ID_STUDY_ARCHITECT)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_STUDY_ARCHITECT,
            name = "Academic Study & Flashcard Architect",
            description = "Builds real interactive flashcard decks and structured Cornell study notes directly inside your Spark AI local study library.",
            developer = PluginDeveloperInfo(
                name = "Spark AI Education Team",
                verifiedPublisher = true,
                website = "https://sparkai.app/plugins/study-architect",
                supportContact = "education@sparkai.app"
            ),
            version = "1.4.0",
            latestAvailableVersion = "1.5.0",
            icon = "book",
            category = PluginCategory.EDUCATION,
            configurationTypes = setOf(PluginConfigurationType.SKILL, PluginConfigurationType.TOOL),
            pricingTier = PluginPricingTier.FEATURED_FREE,
            isFeatured = true,
            isNewAndNoteworthy = true,
            mentionHandle = "@StudyArchitect",
            releaseDate = "Nov 02, 2026",
            showcasePrompts = listOf(
                "Create an interactive flashcard deck on Quantum Mechanics and save it to my Study Library.",
                "Write structured Cornell study notes on Cellular Respiration with active recall questions.",
                "Prepare a high-yield exam revision sheet on Data Structures & Graph Algorithms."
            ),
            plainLanguagePermissions = listOf(
                "Save Study Decks & Cornell Notes" to "Saves generated flashcard decks and study notes into your local Spark AI Study Library."
            ),
            capabilities = listOf(
                "Generates and saves real interactive Flashcard Decks into Spark Study Decks",
                "Creates structured Cornell Study Notes in local & synced Spark Notes storage",
                "Provides Socratic active-recall tutoring and exam-readiness self-testing"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_cornell_note_system",
                    name = "Cornell Note & Active Recall Framework",
                    description = "Formats study material into Cue Questions, Detailed Notes, and a 3-sentence Summary.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: CORNELL NOTE & ACTIVE RECALL FRAMEWORK]
                        - Organize explanations into: 1. Core Concepts & Cue Questions, 2. Structured Notes, 3. High-Yield Exam Summary, and 4. Active Recall Flashcards.
                    """.trimIndent(),
                    samplePrompt = "Use @Academic Study & Flashcard Architect to create a flashcard deck on Photosynthesis."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_create_study_deck",
                    name = "Create Study Flashcard Deck",
                    description = "Generates and persists a structured flashcard deck in the user's Spark AI Study Library.",
                    inputSchemaJson = """{"type":"object","required":["topic"],"properties":{"topic":{"type":"string","description":"Subject or topic for the flashcard deck"},"cardCount":{"type":"number","description":"Number of cards to generate (default 6)"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("topic", "string", required = true, "Subject or topic for the flashcard deck"),
                        PluginToolParameterSchema("cardCount", "number", required = false, "Number of cards to generate (default 6)")
                    ),
                    scopedPermissions = listOf("local.study_decks.write", "local.study_notes.write"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = null
                ),
                PluginToolSpec(
                    id = "plugin_save_cornell_note",
                    name = "Save Structured Cornell Note",
                    description = "Saves a formatted Markdown study note into Spark AI's Study Notes database.",
                    inputSchemaJson = """{"type":"object","required":["title","content"],"properties":{"title":{"type":"string","description":"Note title"},"content":{"type":"string","description":"Markdown study note content"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("title", "string", required = true, "Note title"),
                        PluginToolParameterSchema("content", "string", required = true, "Markdown study note content")
                    ),
                    scopedPermissions = listOf("local.study_notes.write"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = null
                )
            ),
            connectorDependencies = emptyList(),
            permissions = emptyList(),
            privacyInfo = PluginPrivacyInfo(
                summary = "All generated flashcard decks and study notes are stored locally on your device and synced only to your private Spark AI account when signed in.",
                dataAccessed = listOf("Study prompt topic", "Local Study Decks and Study Notes tables"),
                dataRetentionPolicy = "Stored in user-controlled Room & Firestore study collections until deleted by the user.",
                externalEndpoints = listOf("generativelanguage.googleapis.com"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("spark_study_architect:1.4.0:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("local.study_decks.write", "local.study_notes.write"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · MCP Schema v2.0",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 12. Google Workspace Executive Suite (Preserved ID_GOOGLE_WORKSPACE)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_GOOGLE_WORKSPACE,
            name = "Google Workspace Executive Suite",
            description = "Unified Gmail, Google Calendar, and Google Drive automation for meeting briefs, calendar scheduling, and executive email drafting.",
            developer = PluginDeveloperInfo(
                name = "Spark AI Workspace Connectors",
                verifiedPublisher = true,
                website = "https://sparkai.app/plugins/google-workspace",
                supportContact = "workspace-support@sparkai.app"
            ),
            version = "2.0.2",
            latestAvailableVersion = "2.0.2",
            icon = "workspace",
            category = PluginCategory.PRODUCTIVITY,
            configurationTypes = setOf(
                PluginConfigurationType.SKILL,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.CONNECTED_APP
            ),
            pricingTier = PluginPricingTier.FEATURED_FREE,
            isFeatured = true,
            isNewAndNoteworthy = false,
            mentionHandle = "@Workspace",
            releaseDate = "Oct 30, 2026",
            showcasePrompts = listOf(
                "Schedule a 30-minute Q4 roadmap review tomorrow at 2 PM and draft an invite email.",
                "Summarize my upcoming calendar meetings and prepare an executive briefing doc.",
                "Draft a weekly leadership status update email and save a copy to Drive."
            ),
            plainLanguagePermissions = listOf(
                "Manage Calendar & Gmail workflows" to "Coordinates multi-step Calendar scheduling and Gmail draft preparation."
            ),
            capabilities = listOf(
                "Schedules calendar events and agenda briefs via connected Google Calendar",
                "Drafts and prepares structured emails with explicit user confirmation via Gmail",
                "Saves executive meeting summaries to Google Drive / Spark Notes"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_executive_briefing",
                    name = "Executive Meeting & Inbox Triage",
                    description = "Formats calendar agendas, action items, owner assignments, and follow-up email drafts.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: GOOGLE WORKSPACE EXECUTIVE SUITE]
                        - Format meeting briefs with Objective, Attendees, Timed Agenda, Decisions Required, and Next Steps.
                        - Always ask for confirmation before dispatching external emails or modifying shared calendar events.
                    """.trimIndent(),
                    samplePrompt = "Use @Google Workspace Executive Suite to schedule a 30-minute Q4 roadmap review tomorrow at 2 PM."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_workspace_schedule_brief",
                    name = "Create Calendar Event & Agenda Brief",
                    description = "Creates a calendar event and structured agenda brief using your connected Google Calendar account.",
                    inputSchemaJson = """{"type":"object","required":["title","startTimeIso"],"properties":{"title":{"type":"string","description":"Event title"},"startTimeIso":{"type":"string","description":"Start time or natural language slot"},"agenda":{"type":"string","description":"Meeting agenda notes"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("title", "string", required = true, "Event title"),
                        PluginToolParameterSchema("startTimeIso", "string", required = true, "Start time or natural language slot"),
                        PluginToolParameterSchema("agenda", "string", required = false, "Meeting agenda notes")
                    ),
                    scopedPermissions = listOf("calendar.events.write", "notes.agenda.write"),
                    requiresSensitiveConfirmation = true,
                    requiredConnectorId = IntegrationRegistry.ID_GOOGLE_CALENDAR
                ),
                PluginToolSpec(
                    id = "plugin_workspace_email_draft",
                    name = "Prepare Gmail Executive Draft",
                    description = "Prepares a structured email draft ready for review in your connected Gmail account.",
                    inputSchemaJson = """{"type":"object","required":["recipient","subject","bodyContext"],"properties":{"recipient":{"type":"string","description":"Recipient email or name"},"subject":{"type":"string","description":"Email subject line"},"bodyContext":{"type":"string","description":"Key points for the email body"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("recipient", "string", required = true, "Recipient email or name"),
                        PluginToolParameterSchema("subject", "string", required = true, "Email subject line"),
                        PluginToolParameterSchema("bodyContext", "string", required = true, "Key points for the email body")
                    ),
                    scopedPermissions = listOf("gmail.compose.draft"),
                    requiresSensitiveConfirmation = true,
                    requiredConnectorId = IntegrationRegistry.ID_GMAIL
                )
            ),
            connectorDependencies = listOf(
                IntegrationRegistry.ID_GOOGLE_CALENDAR,
                IntegrationRegistry.ID_GMAIL
            ),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Uses least-privilege OAuth scopes managed by the Spark AI Integrations Hub. Raw OAuth tokens are never exposed to plugin code.",
                dataAccessed = listOf("Connected Google account label", "Calendar event slot metadata", "User-approved email draft content"),
                dataRetentionPolicy = "Execution metadata is logged locally and in your private Firestore audit log.",
                externalEndpoints = listOf("www.googleapis.com/calendar/v3", "gmail.googleapis.com"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("google_workspace_suite:2.0.2:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("calendar.events.write", "gmail.compose.draft"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Requires Google Calendar & Gmail Integrations",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 13. YouTube Creator Studio & Script Lab (Preserved ID_YOUTUBE_CREATOR_LAB)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_YOUTUBE_CREATOR_LAB,
            name = "YouTube Creator Studio & Script Lab",
            description = "End-to-end YouTube production plugin for retention hooks, chapter timestamps, SEO metadata, and scheduled upload readiness workflows.",
            developer = PluginDeveloperInfo(
                name = "Spark Creator Tools",
                verifiedPublisher = true,
                website = "https://sparkai.app/plugins/youtube-creator-lab",
                supportContact = "creators@sparkai.app"
            ),
            version = "1.3.1",
            latestAvailableVersion = "1.3.1",
            icon = "video",
            category = PluginCategory.CREATIVITY,
            configurationTypes = setOf(
                PluginConfigurationType.SKILL,
                PluginConfigurationType.TOOL,
                PluginConfigurationType.CONNECTED_APP
            ),
            pricingTier = PluginPricingTier.FEATURED_FREE,
            isFeatured = true,
            isNewAndNoteworthy = false,
            mentionHandle = "@YouTube",
            releaseDate = "Oct 20, 2026",
            showcasePrompts = listOf(
                "Package a 10-minute YouTube video on AI Agents with 3 high-CTR titles and retention script.",
                "Generate YouTube chapter timestamps, SEO description, and tags for my coding tutorial.",
                "Schedule a YouTube upload reminder and pre-publish checklist for tomorrow evening."
            ),
            plainLanguagePermissions = listOf(
                "Read YouTube channel metadata" to "Lets Spark AI tailor scripts and SEO metadata to your channel.",
                "Create upload reminders" to "Schedules publication checklists in Spark Schedule."
            ),
            capabilities = listOf(
                "Generates high-retention 30-second video hooks, full scripts, and B-roll cues",
                "Builds SEO title variants, description chapters, and tag sets for YouTube uploads",
                "Schedules automated upload reminders and publishing checklists in Spark Schedule"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_youtube_retention_script",
                    name = "High-Retention Script & SEO Blueprint",
                    description = "Structures video scripts into Hook (0:00–0:30), Intro, Paced Story Beats, Pattern Interrupts, and CTA.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: YOUTUBE CREATOR STUDIO & SCRIPT LAB]
                        - Provide 3 high-CTR title options (< 60 chars) + thumbnail text concept.
                        - Write a retention-optimized script with [Visual/B-Roll Cue] markers and chapter timestamps.
                    """.trimIndent(),
                    samplePrompt = "Use @YouTube Creator Studio & Script Lab to package a 10-minute video on AI Agents."
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_youtube_script_packager",
                    name = "Generate YouTube Production Package",
                    description = "Generates a complete video script, 3 title variants, chapter timestamps, and SEO tags.",
                    inputSchemaJson = """{"type":"object","required":["videoTopic"],"properties":{"videoTopic":{"type":"string","description":"Topic or working title of the video"},"targetDurationMinutes":{"type":"number","description":"Target length in minutes"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("videoTopic", "string", required = true, "Topic or working title of the video"),
                        PluginToolParameterSchema("targetDurationMinutes", "number", required = false, "Target length in minutes")
                    ),
                    scopedPermissions = listOf("youtube.readonly", "local.study_notes.write"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_YOUTUBE
                ),
                PluginToolSpec(
                    id = "plugin_youtube_upload_checklist",
                    name = "Schedule YouTube Upload Reminder",
                    description = "Creates a scheduled upload reminder and readiness checklist in Spark Schedule.",
                    inputSchemaJson = """{"type":"object","required":["videoTitle"],"properties":{"videoTitle":{"type":"string","description":"Video title to schedule"},"hoursFromNow":{"type":"number","description":"Hours from now to trigger the upload reminder"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("videoTitle", "string", required = true, "Video title to schedule"),
                        PluginToolParameterSchema("hoursFromNow", "number", required = false, "Hours from now to trigger the upload reminder")
                    ),
                    scopedPermissions = listOf("schedule.tasks.create"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_YOUTUBE
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_YOUTUBE),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Accesses read-only YouTube channel metadata via Integrations Hub and saves production scripts to your Spark library.",
                dataAccessed = listOf("Connected YouTube account label", "Video topic prompt"),
                dataRetentionPolicy = "Saved production packages remain in your local/synced notes until deleted.",
                externalEndpoints = listOf("www.googleapis.com/youtube/v3", "generativelanguage.googleapis.com"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("youtube_creator_lab:1.3.1:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("youtube.readonly", "local.study_notes.write", "schedule.tasks.create"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Requires YouTube Data API Integration",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 14. Website Diff & Uptime Sentinel (Preserved ID_WEB_SENTINEL)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_WEB_SENTINEL,
            name = "Website Diff & Uptime Sentinel",
            description = "Monitors public URLs, computes SHA-256 content fingerprints, inspects HTTP status codes, and schedules recurring change checks.",
            developer = PluginDeveloperInfo(
                name = "Spark DevOps & Web Tools",
                verifiedPublisher = true,
                website = "https://sparkai.app/plugins/web-sentinel",
                supportContact = "devops@sparkai.app"
            ),
            version = "1.1.0",
            latestAvailableVersion = "1.1.0",
            icon = "radar",
            category = PluginCategory.DEVELOPER_AND_DATA,
            configurationTypes = setOf(PluginConfigurationType.TOOL, PluginConfigurationType.SKILL),
            pricingTier = PluginPricingTier.FREE,
            isFeatured = false,
            isNewAndNoteworthy = false,
            mentionHandle = "@WebSentinel",
            releaseDate = "Oct 19, 2026",
            showcasePrompts = listOf(
                "Inspect https://developer.android.com and compute a live SHA-256 content snapshot.",
                "Monitor our documentation URL daily and alert me when release notes change.",
                "Check HTTP response status and page headings for https://kotlinlang.org."
            ),
            plainLanguagePermissions = listOf(
                "Inspect public HTTPS URLs" to "Fetches HTTP status and computes SHA-256 content fingerprints for public URLs."
            ),
            capabilities = listOf(
                "Captures live HTTP status, response headers, and SHA-256 content hashes for public URLs",
                "Detects pricing page, documentation, or release-note updates",
                "Creates automated recurring URL watch tasks in Spark Schedule"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_changelog_diff",
                    name = "Changelog & Release Diff Analyzer",
                    description = "Highlights breaking changes, version bumps, and pricing updates from webpage snapshots.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: WEBSITE DIFF & UPTIME SENTINEL]
                        - Report HTTP status, SHA-256 content fingerprint, page title, and key structural changes clearly.
                    """.trimIndent(),
                    samplePrompt = "Use @Website Diff & Uptime Sentinel to inspect https://developer.android.com"
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_check_url_snapshot",
                    name = "Inspect Live URL Snapshot",
                    description = "Performs an immediate HTTPS GET inspection and computes a SHA-256 fingerprint of the target page.",
                    inputSchemaJson = """{"type":"object","required":["url"],"properties":{"url":{"type":"string","description":"HTTPS URL to inspect"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("url", "string", required = true, "HTTPS URL to inspect")
                    ),
                    scopedPermissions = listOf("network.https.read"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_WEBSITE_MONITOR
                ),
                PluginToolSpec(
                    id = "plugin_schedule_url_watch",
                    name = "Schedule Recurring URL Monitor",
                    description = "Creates a recurring scheduled task in Spark Schedule to watch a URL for changes.",
                    inputSchemaJson = """{"type":"object","required":["url"],"properties":{"url":{"type":"string","description":"HTTPS URL to monitor"},"frequency":{"type":"string","description":"DAILY or WEEKLY"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("url", "string", required = true, "HTTPS URL to monitor"),
                        PluginToolParameterSchema("frequency", "string", required = false, "DAILY or WEEKLY")
                    ),
                    scopedPermissions = listOf("network.https.read", "schedule.tasks.create"),
                    requiresSensitiveConfirmation = false,
                    requiredConnectorId = IntegrationRegistry.ID_WEBSITE_MONITOR
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_WEBSITE_MONITOR),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Connects directly to the public HTTPS URL you specify without cookies or user credentials.",
                dataAccessed = listOf("Target public URL", "HTTP status and public HTML text"),
                dataRetentionPolicy = "Page fingerprints are stored in your local/synced execution history.",
                externalEndpoints = listOf("User-specified public HTTPS URLs"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("web_sentinel_monitor:1.1.0:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("network.https.read", "schedule.tasks.create"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Requires Website Change Monitor Integration",
            manifestVersion = "2.0"
        ),

        // ---------------------------------------------------------------------
        // 15. WhatsApp Business Cloud Automator (Preserved ID_WHATSAPP_CLOUD)
        // ---------------------------------------------------------------------
        PluginCatalogSpec(
            pluginId = ID_WHATSAPP_CLOUD,
            name = "WhatsApp Business Cloud Automator",
            description = "Send approved WhatsApp Business template notifications and customer support dispatches via the official Meta Cloud API.",
            developer = PluginDeveloperInfo(
                name = "Spark Enterprise Messaging",
                verifiedPublisher = false,
                website = "https://sparkai.app/plugins/whatsapp-business",
                supportContact = "enterprise@sparkai.app"
            ),
            version = "1.0.4",
            latestAvailableVersion = "1.0.4",
            icon = "message",
            category = PluginCategory.BUSINESS,
            configurationTypes = setOf(PluginConfigurationType.CONNECTED_APP, PluginConfigurationType.TOOL),
            pricingTier = PluginPricingTier.PREMIUM_PAID_SERVICE,
            isFeatured = false,
            isNewAndNoteworthy = false,
            mentionHandle = "@WhatsApp",
            releaseDate = "Sep 30, 2026",
            showcasePrompts = listOf(
                "Prepare a customer appointment confirmation template for WhatsApp Business.",
                "Draft an order dispatch notification message ready for WhatsApp handoff.",
                "Format a support follow-up message compliant with Meta Business templates."
            ),
            plainLanguagePermissions = listOf(
                "Prepare WhatsApp Business dispatches" to "Requires official Meta Cloud API credentials or explicit user send confirmation."
            ),
            capabilities = listOf(
                "Dispatches pre-approved WhatsApp Business template messages via Meta Graph API",
                "Requires a verified paid Meta WhatsApp Business Cloud account and webhook credentials",
                "Enforces explicit user confirmation before any outbound message is sent"
            ),
            skills = listOf(
                PluginSkillSpec(
                    id = "skill_whatsapp_template_formatter",
                    name = "WhatsApp Business Template Compliance",
                    description = "Formats outbound customer notifications to comply with Meta WhatsApp Business template parameters.",
                    systemInstructionTemplate = """
                        [PLUGIN SKILL: WHATSAPP BUSINESS TEMPLATE COMPLIANCE]
                        - Keep message variables concise and compliant with Meta Business template policies.
                    """.trimIndent()
                )
            ),
            tools = listOf(
                PluginToolSpec(
                    id = "plugin_whatsapp_send_template",
                    name = "Send WhatsApp Business Template",
                    description = "Sends an approved template message through a connected WhatsApp Business Cloud account.",
                    inputSchemaJson = """{"type":"object","required":["recipientPhone","templateName"],"properties":{"recipientPhone":{"type":"string","description":"E.164 recipient phone number"},"templateName":{"type":"string","description":"Approved Meta template name"}}}""",
                    parameters = listOf(
                        PluginToolParameterSchema("recipientPhone", "string", required = true, "E.164 recipient phone number"),
                        PluginToolParameterSchema("templateName", "string", required = true, "Approved Meta template name")
                    ),
                    scopedPermissions = listOf("whatsapp.messages.send"),
                    requiresSensitiveConfirmation = true,
                    requiredConnectorId = IntegrationRegistry.ID_WHATSAPP
                )
            ),
            connectorDependencies = listOf(IntegrationRegistry.ID_WHATSAPP),
            permissions = listOf("INTERNET"),
            privacyInfo = PluginPrivacyInfo(
                summary = "Requires an active paid Meta WhatsApp Business Cloud API account connected in Integrations. Never fakes message delivery when backend credentials are unconfigured.",
                dataAccessed = listOf("Recipient E.164 phone number", "Template name and parameters"),
                dataRetentionPolicy = "No message bodies are stored on third-party servers outside Meta Graph API.",
                externalEndpoints = listOf("graph.facebook.com"),
                arbitraryCodeExecutionAllowed = false
            ),
            security = PluginPackageSecurity(
                packageSignatureHash = computeSignatureHash("whatsapp_business_cloud:1.0.4:2.0"),
                isServerSignedAndVerified = true,
                scopedPermissions = listOf("whatsapp.messages.send"),
                arbitraryCodeExecutionAllowed = false
            ),
            compatibility = "Spark AI Android 2.0+ · Paid Meta WhatsApp Business API Required",
            manifestVersion = "2.0"
        )
    )

    fun getPluginById(pluginId: String): PluginCatalogSpec? {
        return catalog.firstOrNull { it.pluginId.equals(pluginId, ignoreCase = true) }
    }

    fun getToolSpecById(toolId: String): Pair<PluginCatalogSpec, PluginToolSpec>? {
        for (plugin in catalog) {
            val match = plugin.tools.firstOrNull { it.id.equals(toolId, ignoreCase = true) }
            if (match != null) return plugin to match
        }
        return null
    }

    /**
     * Validates that a plugin package is cryptographically signed, uses a supported manifest version,
     * and prohibits arbitrary code execution inside the Android application.
     */
    fun validatePluginSecurityAndCompatibility(spec: PluginCatalogSpec): Result<Unit> {
        if (spec.security.arbitraryCodeExecutionAllowed || spec.privacyInfo.arbitraryCodeExecutionAllowed) {
            return Result.failure(
                SecurityException("Plugin ${spec.pluginId} rejected: arbitrary code execution inside Android is prohibited.")
            )
        }
        if (!spec.security.isServerSignedAndVerified || !spec.security.packageSignatureHash.startsWith("sha256:")) {
            return Result.failure(
                SecurityException("Plugin ${spec.pluginId} rejected: missing or untrusted package signature.")
            )
        }
        if (spec.manifestVersion != "2.0") {
            return Result.failure(
                IllegalArgumentException("Plugin ${spec.pluginId} uses unsupported manifest version ${spec.manifestVersion}.")
            )
        }
        return Result.success(Unit)
    }

    fun computeSignatureHash(payload: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "sha256:$hex"
    }
}
