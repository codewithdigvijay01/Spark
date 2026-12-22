# Spark AI upgrade brief and repository audit

Saved December 19, 2026. This document records requested behavior and the starting point. See the engineering report for results. It contains no credentials.

## Product direction and acceptance criteria

Keep Spark AI's Android package, signing continuity, Google authentication, private data boundaries, local and cloud history, chat, file tools, voice, projects, settings, and working integrations. Continue the earlier Spark Studio 3 server, owner console, GitHub workspace, real build and APK delivery work. Prefer complete working journeys, an original Spark identity and honest unavailable states.

- Use reusable Compose themes with a warm ivory background, white surfaces, near-black type and a restrained coral accent. Retain a high-contrast OLED theme. Use compact icons inside accessible targets. Respect system bars, IME, large type and reduced motion.
- Keep Chat, Code, Projects, Hub, Settings and supported tools reachable. Personal pins must allow one to five entries, including Chat alone. Reorder, remove, and re-add from the Hub or tab menu. Cache by Firebase account, validate cloud data and separate owner eligibility/defaults from personal order. Enforce protected capabilities on the service too.
- Make the home quiet, the drawer searchable with pins and recent history, Projects searchable with attachments and context, Settings grouped and searchable. Use real loading, failure and retry states. Render cached conversations immediately.
- An intentional pull past the end of a conversation reveals New chat. Cancellation below threshold leaves the chat untouched. Completing a pull creates a fresh draft and preserves the previous scroll position. Keep Private Session an explicit option.
- Debounce OS screenshots and provide a local, manual share card editor with a Spark mark, placement controls, backgrounds including soft blur, preview, save and Android sharing. Link publication is separate and requires consent. Never automatically send images to the cloud.
- Stream real messages promptly and derive compact/expanded work, web sources, citations and limitations from actual evidence. Keep Hindi and English readable. Preserve stop/retry/reconnect.
- Keep exactly one selected coding primary, an independent read-only Meta QA companion when available, an approval gate for paid actions, persistent server execution, scope ownership, actual progress, terminal evidence, rollback and export. Chat continues to use Gemini 2.5 separately. Keep provider credentials off-device and never rotate keys to bypass limits.
- Use server-side GitHub App authorization. Require explicit review of private repository creation, source branches and GitHub Actions execution. Check run identity and artifact integrity before a download. Preserve the website for operator settings, API credentials, approvals, users and worker status.
- Deliver a signed Android debug APK, source archive, real screenshots, evidence and a report distinguishing verified behavior from provider, host and device dependencies. Measure physical-device performance only if hardware is available.

## Reference mapping

| Reference received | Spark application |
| --- | --- |
| Earlier chat errors in light and dark modes | Classify Firebase AI failures and preserve retry. |
| Earlier Studio landing, activity timeline and QA detail | Studio composer, controls, repository, task events and review evidence. |
| 1 · Quiet personalised home | Greeting and secondary line, compact corner actions, floating composer and selected-tab pill. |
| 2 · Context menu over tool grid | Pin, unpin and reorder with touch and accessibility actions. |
| 3 · Tools grid | Searchable Spark Hub with original tool icons, descriptions and real connection state. |
| 4 · Folder list | Project name, last change, real filters, create and search. No invented collaborators. |
| 5 · Attachment menu | System camera, picker, file and connector actions above the chat composer. |

## Starting point

The repository scan covered 570 source/configuration files including 375 production Kotlin files. Existing code uses Kotlin, Compose and Material 3, with a single Android activity, a Compose navigation graph, the MainScreen tab host, ChatViewModel and the existing sidebar and overlay callbacks. Room and per-user Firestore repositories persist history, projects and preferences. Firebase Auth and the named Firestore database must remain aligned with the existing registered app.

Chat uses Firebase AI Logic, typed errors, streaming text and separate search and citation engines. The prior large ChatTab has already been divided into focused files. Projects have real Room-backed context and file handling. The server is a separate Node service, SQLite WAL queue, authenticated API, SSE, docker worker, encrypted operator vault and restricted GitHub integration. Earlier checks produced a signed 1.2 build. One Android UI assertion in its GitHub preview flow remained unresolved at this audit.

Migration targets include the four fixed tabs and Artifacts placeholder, synthetic navigation warmup, a private-session pull gesture, old chat loading and scroll restoration, the screenshot assistant without a local card editor, and overlapping visual palettes. Personalization must migrate without deleting existing records. Work on the attached repository is local. The connected development account listed no accessible GitHub repositories at audit time.

## Implementation stages

1. Introduce a validated Firebase policy, per-user tab preferences and service authorization. Wire the existing navigation host to the new Hub and reordering controls.
2. Unify styling across home, Code, Hub, projects, sidebar and settings. Keep existing actions. Add intentional pull-to-new-chat and honest loading/retry.
3. Extend the existing screenshot detector with local composition and Android export. Improve live research, status, accessibility and GitHub command handoffs.
4. Exercise authentication rules, real server persistence, controlled execution, navigation, native Compose rendering, screenshot export and APK packaging. Record the limits of each check.
