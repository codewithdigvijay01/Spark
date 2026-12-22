# Connection and rendering paths

The single Android app uses Kotlin and Compose. The navigation graph hosts MainScreen and the separate Builder host. The Chat screen, Projects, Hub and Studio reuse their existing state holders. Room supplies local history and Firestore supplies account-bound updates. No database or Firebase project changes.

| Path | Implementation | Boundary |
| --- | --- | --- |
| Ordinary chat | ChatViewModel → GeminiRestClient → FirebaseChatStream → Firebase AI Logic | Independent of Studio URL. Offline errors, tool setup, auth and quotas require separate evidence. |
| Optional confirmed text retry | SparkChatRelay → SparkTaskSpineClient → GET /v1/chat/status | Eligible turns only. Paid POST /v1/chat remains separately gated and was not used for inference. |
| Inline coding | InlineAgentOrchestrator → InlineCodeExecutionEngine | Some actions use the local engine or Gemini. The optional remote command adapter has its own /v1/workspaces protocol. |
| Spark Code | StudioWorkspace.discover → concurrent GET /v1/tasks and /v1/models | Firebase bearer, invitation and server Code policy. Keeps both results when one fails. Local project access remains separate. |
| Server | studio/src/api.mjs → Firebase identity, invited UID, access policy, SQLite and optional worker | Public liveness and protected dispatch readiness are distinct. Worker heartbeats do not verify inference or build success. |
| Admin | Private /console/ and the existing Firebase setup | Browser authentication is separate from Android credentials. |
| Drawer | SparkDrawerMotion → visibility thresholds in composition, transform in graphicsLayer and icon/scrim in draw | Main Chat uses the same value without a per-frame effect. The separate Builder retains its callback through one snapshotFlow. |

The origin is selected by build override then activated Remote Config. Request failures show safe diagnostic fields, never a remote response body. Discovery calls have a 25-second call timeout after Firebase token acquisition. A 15-second connect limit still applies. The main REST client retains its longer read budget for other operations. Redirects are disabled. SSE requires text/event-stream. Downloads keep digest checks. The API correlates canonical UUIDs using X-Request-ID, omits cookies, request bodies and query values, and records templated routes on close.

## Migration and rollback

Use a private test environment with billing and inference disabled. Confirm the API root, compatible proxy and role policy before changing the activated parameter. Retain the previous operator configuration and a backup. Restore the prior origin and server revision if necessary. Keep local storage intact. For an Android rollback, build a compatible update signed by the same owner with an increased version code. Do not uninstall to work around signing problems. No later checkpoint is started.
