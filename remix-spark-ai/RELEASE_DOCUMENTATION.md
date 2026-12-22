# Spark AI — Production Release Documentation

## 1. Architecture & Foundation Freeze

Spark AI is structured around a centralized, maintainable Android Jetpack Compose architecture with clear separation between UI, state/policy engines, local persistence, and cloud AI orchestration:

| Layer | Key Modules & Responsibility |
|---|---|
| **Design System & Motion** | `ui/theme/SparkDesignSystem.kt`, `ui/theme/Theme.kt`, `ui/components/GlassArchitecture.kt` — Centralized design tokens, `SparkSurfaceRole` / `SparkSurface`, `SparkMotionTokens`, reduced-motion awareness, transient blur clamps (`<= 4.dp`), and strict `SparkDismissalPolicy` (`> 70%` distance commit rule for sidebar & bottom sheets). |
| **Typography System** | `ui/theme/SparkTypographySystem.kt`, `ui/screens/settings/FontSettingsScreen.kt` — Bundled SIL OFL 1.1 fonts (`DM Sans` as Spark Sans, `Inter`, `Noto Sans Devanagari` for Hindi/Hinglish, `JetBrains Mono` for code) with independent UI, User Chat, AI Response, Headings, and Code typography profiles. |
| **4-Tab Floating Navigation & Home** | `ui/screens/main/MainScreen.kt`, `ui/screens/main/ChatTab.kt`, `data/workspace/SparkHomeWorkspaceStore.kt` — Four destinations (`Chat`, `Projects`, `Spark Code`, `Artifacts`), predictive back (`enableOnBackInvokedCallback="true"`), real AI lifecycle orb/ambient motion, and Home quick actions (`Write`, `Explain`, `Code`, `Research`, `Create Image`). |
| **Sidebar 2.0 & Automations** | `ui/screens/main/ChatSidebarDrawer.kt`, `data/automations/SparkAutomationsEngine.kt`, `ui/screens/automations/AutomationMissionControlScreen.kt` — Unified 3-section sidebar, strict `> 70%` swipe-to-close physics, and genuine Automation Health Score calculated exclusively from executed runs. |
| **Reasoning & Scoped Context** | `data/context/SparkThinkHarderStore.kt`, `data/context/DeviceContextManager.kt`, `data/engine/ChatOrchestrator.kt`, `ui/screens/main/ChatViewModel.kt` — Persistent / One-Message-Only Think Harder reasoning (`ReasoningIntensity.HIGH` when supported), strict separation of Web Search vs explicit user-selected Device Context. |
| **Advanced Coding Workspace** | `data/coding/CodingWorkspaceModels.kt`, `data/coding/CodingProjectZipManager.kt`, `data/coding/CodingWorkspaceEngine.kt`, `ui/screens/coding/CodingWorkspaceScreen.kt`, `ui/screens/coding/CodingWorkspaceExecutionTabs.kt` — Multi-file mobile IDE with isolated sandbox storage, honest `CodingRuntimeRegistry`, live isolated WebView preview & JS test runner, multi-stage AI coding orchestrator (pause/resume/cancel), granular permission gates, snapshots, unified diffs, and safe ZIP import/export. |
| **Optional Call Assistant** | `data/callassistant/CallAssistantManager.kt`, `ui/screens/settings/CallAssistantSettingsScreen.kt` — Disabled by default, explicit consent, Play-policy compliant `SparkCallScreeningService`, transparent non-impersonation AI script, and honest OS/offline capability disclosure. |
| **Persistence & Sync** | `data/local/ChatDatabase.kt` (Room) + Firebase Firestore & Auth — Local offline-first Room cache with authenticated cloud sync for chats, projects, memories, schedules, and settings. |

---

## 2. Feature Implementation Report

- **Centralized Design System & Theme Polish:** Unified dark (deep obsidian + graphite) and light (clean daylight white) tokens, `SparkSurface`, optical alignment, and reduced-motion / lite-glass adaptation.
- **Strict >70% Swipe-to-Close Gesture Physics:** Both `ChatSidebarDrawer` (horizontal swipe) and `GlassSheetInHost` (vertical drag) enforce `SparkDismissalPolicy` (`distanceFraction > 0.70f`). Velocity shapes spring smoothing only and can never bypass the 70% threshold; sub-threshold releases (`<= 70%`) reliably spring back open.
- **Final Plus (+) Menu & Composer Status Strip:** Clean attachment menu (`Create Image`, split `Photo | Camera`, `Document`, `Plugins`, `New Features` -> `Improve Prompt`, `Think Harder`, `Coding Workspace`, `Device Context`). Live `ComposerContextStatusStrip` shows active Think Harder, Device Context badge, Web Search On/Off state, and quick `Code IDE` launch.
- **Think Harder Deeper Reasoning:** Supports `Persistent` and `One-Message-Only` modes, verifies model capability, discloses token/usage impact honestly, elevates `ReasoningIntensity.HIGH` in `ChatViewModel`, and auto-resets after one message when configured.
- **Strict Web Search & Device Context Separation:** When Web Search is OFF, `ChatOrchestrator` strictly disables web search (`webSearchStrictlyDisabled = true`). Device Context accesses **only** files, photos, Spark Projects, or contacts explicitly picked by the user via Android SAF, Photo Picker, Room Projects, or `PickContact`, with Temporary vs Persistent scopes and instant `Revoke all`.
- **Advanced Coding AI Workspace:** Full 6-tab mobile IDE (`Workspace`, `Files`, `Terminal`, `Tests`, `Preview`, `Export`). Honestly inspects installed runtimes without faking execution for missing compilers/interpreters, executes live HTML/CSS/JS preview and unit tests in an isolated WebView (network blocked by default), supports pause/resume/cancel AI coding runs, granular permission approvals, snapshot creation/rollback, and verified ZIP export/import.
- **Automation Health Score:** Real execution-backed score in Mission Control. Shows `"No executions yet"` when 0 runs exist, never fabricates a score, and surfaces failure counts and latest error summaries clearly.
- **Optional AI Call Assistant:** Accessible under `Settings -> Assistant & permissions -> Call Assistant` and Settings Search. Strictly OFF by default, requires explicit consent, uses `RoleManager.ROLE_CALL_SCREENING` gracefully, never impersonates the user, never secretly records audio, and allows one-tap log deletion and full revocation.

---

## 3. Dependency & License Inventory

| Component / Library | Purpose | License |
|---|---|---|
| **Plus Jakarta Sans** (Spark Sans), **Inter**, **Noto Sans Devanagari**, **JetBrains Mono** | Bundled local typography (`res/font/`) with Latin & Devanagari support | SIL Open Font License 1.1 (OFL-1.1) |
| **AndroidX Jetpack Compose, Material 3, Navigation, Activity, Core, Lifecycle, Room, WorkManager** | UI, state lifecycle, local persistence, background scheduling | Apache License 2.0 |
| **Kotlin Coroutines & Kotlinx Serialization** | Structured concurrency & type-safe serialization | Apache License 2.0 |
| **Firebase Auth, Firestore, AI Logic / App Check** | Cloud authentication, sync, and Gemini API invocation | Apache License 2.0 |
| **OkHttp / Retrofit / Coil** | Networking and image loading | Apache License 2.0 |
| **Robolectric & JUnit 4** | Local JVM unit and behavioral QA test suite | MIT / Eclipse Public License |

---

## 4. Security & Privacy Review

1. **Honest Encryption Disclosure (No False E2EE Claims):** Coding Workspace and app settings explicitly disclose that project files are stored in Android's private app-scoped sandbox (protected by OS file-based encryption at rest) and transmitted to cloud AI endpoints over **TLS in transit**. Spark does **not** falsely claim end-to-end encryption (E2EE) where cloud AI inference inspects prompt/code context.
2. **ZIP Import/Export Hardening (`CodingProjectZipManager`):**
   - **Export:** Automatically excludes sensitive secret files (`.env`, `*.pem`, `*.key`, `*.p12`, `*.jks`, `secrets.*`, `google-services.json`, `id_rsa`) and embeds a verifiable `spark-manifest.json` containing SHA-256 checksums for every exported file.
   - **Import:** Rejects path traversal entries (`../`, leading `/`), enforces file count and uncompressed byte limits (zip-bomb protection), blocks executable binaries (`.dex`, `.jar`, `.so`, `.apk`, `.exe`, `.sh`), previews a unified diff (`ADDED`, `MODIFIED`, `CONFLICT`), creates an automatic recoverable backup snapshot prior to applying changes, and preserves conflicting edits safely.
3. **Secret & Log Redaction (`CodingLogRedactor`):** Redacts API keys (`AIza...`, `sk-...`, `ghp_...`), Bearer tokens, and `password=` / `secret=` / `token=` patterns before persisting or rendering execution logs.
4. **Least-Privilege Media & Contact Access:** Uses Android Photo Picker (`PickVisualMedia`), Storage Access Framework (`OpenDocument`), and single-contact `PickContact` for Device Context and Call Assistant selection — no background scanning of photos, messages, or files.
5. **Call Assistant Privacy & Consent:** Disabled by default; `CallAssistantStore` enforces `enabled = rawNext.enabled && rawNext.consentAccepted` and `retainAudioRecordings = false` at the data layer so secret recording is structurally impossible.

---

## 5. Known Platform & Infrastructure Boundaries

- **Local Compiler/Runtime Availability on Android:** Standard unrooted Android devices do not ship local `python3`, `node`, `javac`, `kotlinc`, or `flutter` binaries inside an app sandbox. `CodingRuntimeRegistry` honestly reports `available = false` for absent runtimes and explains what is executable locally (HTML/CSS/JS live preview & WebView test harness) versus what requires an external/cloud runner.
- **Android Call Screening vs. Two-Way Telephony Audio:** `android.telecom.CallScreeningService` allows transparent call screening, notification, and optional unknown-caller silencing without replacing the system dialer, but Android does not allow `CallScreeningService` to inject two-way AI voice audio into carrier calls. Offline two-way AI voice answering is also unavailable without a bundled local telephony LLM. Both boundaries are disclosed transparently in UI and enforced in `CallAssistantPolicyEngine`.
- **Cloud AI Connectivity:** Gemini-powered reasoning, Think Harder, and AI coding generation require network connectivity; offline states degrade gracefully to local workspace tools, saved drafts, and normal system phone behavior.

---

## 6. Performance & Reliability Hardening

- **Motion & Blur Discipline:** Transient backdrop blur is strictly clamped (`<= 4.dp`), applied only during mid-transition where supported, and disabled automatically under reduced-motion, battery saver, or Lite Glass mode.
- **Process & Disk Guardrails:** `CodingWorkspaceEngine` enforces sandbox confinement (`resolveSafeFile`), workspace disk quota checks, command timeouts, and cooperative cancellation (`Job` cancellation on Pause/Cancel).
- **Automated Regression Protection:** Covered by local JVM Robolectric test suites (`SparkMasterReleaseQaTest`, `SparkSidebarTypographyAutomationTest`, `SparkPhase2ProductionValidationTest`, `SparkHomeNavigationUpgradeTest`, and `SparkBlocksV11Test`).
