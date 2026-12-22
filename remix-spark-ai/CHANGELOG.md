# Spark AI — Production Foundation Upgrade Changelog

## Phase 1 — Web Search Engine & Adaptive Research Planner
- Rebuilt `SearchService` with resilient multi-provider fallback (DuckDuckGo HTML/Lite/Instant Answer, Wikipedia Search API, Google News RSS, HackerNews Algolia, Reddit JSON, arXiv Atom), exponential backoff with jitter, HTTP 429 `Retry-After` cooldowns, per-provider circuit breaker, in-flight query deduplication, and canonical URL deduplication.
- Fixed `SearchAgent`, `ResearchSandbox`, and `DeepResearchEngine` so failed search executions record honest `ExecutionStatus.FAILED` diagnostics and never fabricate citations or remain stuck in `RUNNING`.
- Added `AdaptiveResearchEngine` (`ResearchDepthTier`: Quick, Standard, Deep, Extensive, Long-running) replacing hardcoded search caps with complexity-driven query/round budgets, contradiction detection, and atomic checkpoint persistence (`ResearchCheckpointStore`).

## Phase 2 — Web Search Controls & One-Time Think Harder Mode
- Added `WebSearchControlPolicy` cleanly separating Global Web Search preference, per-message Web Search overrides (`AUTO` / `FORCE_ON` / `FORCE_OFF`), Deep Think / Think Harder mode (never auto-enables web search), and Research intensity.
- Hardened `IntentDetectionService` and `WebSearchControlPolicy` so simple greetings and pure arithmetic never trigger external web calls even when Web Search is ON, and offline live-fact prompts receive an explicit web-disabled notice.
- Added `TASK_SCOPED` mode to `SparkThinkHarderStore` and wired a selectable **Think Harder** control directly into the Home composer `+` menu so it applies cleanly to the active task without leaking into unrelated new chats.

## Phase 3 — Unified AI Execution Engine, Context Manager, Verification & Task Persistence
- Added `SparkExecutionPipeline`: DAG `SparkTaskPlanner` (parallel/sequential waves), token-budgeted `SparkContextManager` (recent verbatim retention + relevance retrieval + history compression), deterministic `SparkResultVerifier`, and atomic `SparkPersistentTaskOrchestrator` with startup crash recovery.
- Wired the full pipeline into `ChatOrchestrator` with clean error separation between web search and response generation and a `finally` guard preventing stuck activity events.

## Phase 4 — Coding Agent, File Intelligence, Workflow Automation & Artifact Generation
- Added `SparkFileIntelligenceEngine` supporting Images, PDF, TXT, DOCX, CSV, JSON, ZIP archives, and source code with magic-byte MIME detection, pure-JVM text extraction, zip-slip traversal blocking, and attachment staging readiness verification.
- Added `SparkArtifactGenerator` producing real downloadable ZIP archives (automatically excluding `.env`/keys and blocking path traversal), Markdown research reports, CSV tables, and JSON analysis exports with SHA-256 checksums and persistent manifests.
- Extended `CodingWorkspaceEngine` with `detectProjectDependencies`, `reviewProjectCode`, and explicit user-permission gating (`requestExternalRuntimeInstallPermission`) before Python/external runtime installation.

## Phase 5 & Phase 6 — Streaming Scroll Anchoring & Minimal Working Summary UI
- Fixed chat scroll jumping in `ChatTab`: newly sent user messages anchor cleanly near the top of the viewport once while execution activity and streaming output unfold below, without forcing scroll back to bottom during streaming or recomposition; deduplicated message IDs in `LazyColumn`.
- Added minimal Claude-inspired `SparkWorkingSummaryBar` and `SparkWorkingSummaryBottomSheet` with contextual activity labels (replacing `"Spark AI"` during thinking), genuine wall-clock elapsed duration (`Worked for 12s`, `Worked for 10 min`, `Worked for 1 hr 24 min`), genuine backend state badges, expandable error diagnostics, and functional Retry.

## Phase 7 & Phase 8 — Production Reliability, Startup Recovery & 20-Case Verification Suite
- Added `SparkReliabilityMonitor` for redacted crash reporting, structured JSON logs, provider latency/rate-limit monitoring, request deduplication, sliding-window rate limiting, and startup consistency recovery of stuck Room streaming rows and interrupted orchestrator tasks (`MainActivity.onCreate`).
- Added `SparkProductionFoundationTest` covering all 20 end-to-end acceptance scenarios under Robolectric.
