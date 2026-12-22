# Spark Studio 3 · Checkpoint 1

This checkpoint covers the Android connection failure and UI responsiveness. Source identity is recorded in the accompanying manifest. The original 1.4 build with version code 5 completed as a debug candidate. It had no production backend or device performance certification. The current tree matched all 607 entries of its completed workspace manifest before editing. This checkpoint retains application ID, signing identity, Firebase registration, databases, bottom composer, tabs, projects, account policies and storage. No production data migration. The full 35-reference brief is a roadmap. Later product changes remain deferred.

## Prioritized findings

| Priority | Evidence and action | Remaining check |
| --- | --- | --- |
| P0 · API routing | The download proxy serves 200 HTML at /console/ and 404 HTML at /health, /ready, /v1/tasks and /v1/models. A console path or a /v1 suffix can also create incorrect paths. Reject these configurations before authentication. Validate response media, structure and redirect classes. | The device's exact activated origin, network and HTTP status are unknown. Test on authorized staging. |
| P0 · Authentication and availability | Test identities and local Firebase emulators separate unauthenticated, uninvited and eligible clients. Readiness now checks worker dispatch without issuing a task. | Confirm actual UID, project, policies, TLS and worker enrollment. |
| P0 · Responsiveness | The old drawer read animation values at the drawer root, restarted an effect each frame, then sent the fraction through the parent into Chat. Move reads to graphics layers, scrim drawing and menu canvas. Limit composition to meaningful visibility thresholds. | Physical Redmi traces, sustained jank, RAM, GC, keyboard and accessibility checks remain open. |
| P1 · Optional relay | Previous discovery used the Code-gated /v1/models even for chat-only clients. Separate status route preserves invitation, consent, cost and age gates. A JSON 404 from an older service permits the existing catalog check. | No live model completion or provider quota proof. |
| P1 · Inline execution | The older command client expects POST /v1/workspaces. Studio 3 returned 404 for that contract in a local probe. No /v1/agent route exists here either. | Requires its own compatible service or a separately reviewed protocol migration. No fake adapter was added. |

## Scope and acceptance

Existing shell, drawer, local history, shared composer, streaming rows, Code protocol and client errors are regression targets. Login changes, signup, billing, data migrations, new screens, new agent services, branding and gesture redesign are outside this checkpoint. No public deployment or credential changes. See architecture.md, openapi.yaml, test-plan.md and the packaged gate report for outcomes.
