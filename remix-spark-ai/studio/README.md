# Spark Studio 3 server

This service provides a persistent development queue for invited Spark users. Normal Android chat uses Firebase AI Logic. The API exposes a separate optional confirmed text relay. There is no production mock provider.

## Operating model

Use a private Linux host with Node 24.10 or later, an encrypted local SSD for database and WAL files, a TLS reverse proxy, and a dedicated rootless Docker daemon or user namespace remapping. Use an independent VM for these workloads. Never expose a Docker socket to an Android app, a project container, or a public network.

The API and workers run as separate processes on **one host**. SQLite WAL provides the transaction log, durable queue, checkpoints, event stream and leases. Workers heartbeat every 12 seconds and renew job leases every 8 seconds. Jobs can be reclaimed after 45 seconds. Keep the database, WAL and shared memory on the same local filesystem with one OS owner. Do not mount this database over NFS, use disconnected replicas, or deploy it on an ephemeral web function. Use SQLite's online backup API and protect backups like project code. For multi-host scaling, migrate the queue, event log and compare-and-set lease operations together.

The mobile client can switch apps or disconnect. A worker can persist pending instructions, pauses, approvals, repairs, logs, screenshots and checks. Execution requires live infrastructure. The requested window starts at the first claim and includes pauses, provider waits and approvals. A window is a cap, with no minimum running time.

| Depth | Maximum window | Token cap | Planned nodes |
| --- | --- | --- | --- |
| Quick edit | 15 min | 36,000 | 2 |
| Standard | 60 min | 120,000 | 8 |
| Deep | 120 min | 260,000 | 16 |
| Autonomous | 240 min | 480,000 | 36 |

A project has one writer. A graph assigns exact paths and earlier dependencies to each node. Independent nodes may run concurrently, and only the selected primary proposes patches. A committed revision can be edited manually after the task stops. Manual edits and confirmed restore invalidate prior verification. Additional instructions trigger replanning at a stage boundary. Checkpoints and follow-up context remain owner-scoped.

## Set up a private instance

Keep the project layout when installing. Both processes import `../functions/navigation.cjs` relative to this directory. Include that file in the server bundle. Install the Studio lockfile separately from the optional Firebase Functions package. The [owner guide](../OWNER-CONFIG.md) describes the shared policy.

### First launch with the operator website

For example, place the source at `/srv/spark` and prepare an empty, protected parent location for a new `/srv/spark-private`. Run the setup command as the service owner. Replace the example with the HTTPS origin you control. The command creates private local files. It makes no network changes.

```sh
cd /srv/spark/studio
npm ci --omit=dev --ignore-scripts
node ops/setup.mjs https://studio.example.org /srv/spark-private
node --env-file=/srv/spark-private/api.env ops/doctor.mjs api
```

Protect the generated `vault` file as an encryption key. Keep a separate protected backup of the file and database. Losing the key makes existing provider and GitHub grants unreadable. The separate `console` file contains the operator sign-in secret. Keep both off Android and out of chat. Use a TLS ingress such as `ops/Caddyfile.example` and restrict operator routes to trusted networks where practical. Review the two `ops/*.service.example` files for your directories and socket.

1. Start the API. Visit **/console/** on the configured origin. In **Access** grant the Firebase UID for the pilot. In **API keys** configure a fresh coding key. Set the separate chat key only when enabling the optional paid relay. The console supports replacing and disabling keys without returning stored values. The private download preview uses a separate temporary environment.
2. In **Agents** set enabled models, task admission, concurrency, requests per minute and repair limits. Review **Tasks**, **GitHub builds** and **Activity**. The website cannot approve a user's paid request on their behalf.
3. Set up the isolated worker as described below. Check `node --env-file=/srv/spark-private/worker.env ops/doctor.mjs worker` before starting it. Confirm worker health and the actual provider catalog on the website. A healthy API alone does not indicate an active worker.
4. Publish your verified HTTPS origin without a path as `spark_studio_url` in the existing Firebase Remote Config. The Android app obtains its own Firebase ID token. The operator password and the GitHub grant stay on the server.

### Runtime and deployment checks

1. Install dependencies with `npm ci --omit=dev --ignore-scripts` in this directory. Use the committed lockfile. Review the runner source before deploying. Build the local image with `docker build -t spark-runner:3 sandbox` using the daemon reserved for workers. The runner image excludes the rest of the project by construction. Network access is disabled during project execution.
2. Verify the Docker daemon has seccomp and delegated CPU, memory and PID controllers. Rootless Docker usually needs cgroup v2 and systemd delegation. Set `SPARK_DOCKER_SOCKET` to the absolute local Unix socket and `SPARK_RUNNER_IMAGE` to a reviewed local image name. The worker resolves its immutable image ID on startup and fails closed if a required control is absent.
3. Create a private directory on an encrypted local volume with mode 0700 and set `SPARK_STATE_DIR` to its absolute path. Run the API and worker as an unprivileged service user. Protect this folder from other local accounts. Never put credentials in the project or state archive.
4. Use the same `SPARK_FIREBASE_PROJECT` in both services. Both need workload identity and read access to the named Firestore database in `src/access.mjs`, including `spark_config/navigation` and `spark_access/{uid}`. These authorization reads fail closed. Prefer invitations in the operator console. For a static allowlist set the same comma-separated `SPARK_ALLOWED_UIDS` in both services. Anonymous sign-ins are rejected. For revocation checking, use `SPARK_CHECK_REVOKED=yes` and a workload identity with Firebase Authentication user-read access. Do not supply Android with service account credentials.
5. Alternatively, for host-managed keys, create fresh, spend-limited OpenRouter credentials. Use separate **coding** and **chat** secrets from an encrypted secret manager. Bind them as protected, read-only files using systemd `LoadCredentialEncrypted=coding:/etc/credstore.encrypted/spark-coding.cred` and optionally `LoadCredentialEncrypted=chat:/etc/credstore.encrypted/spark-chat.cred`. The server reads the resulting `CREDENTIALS_DIRECTORY`. A managed in-memory secret mount may instead set `SPARK_CODING_KEY_FILE` or `SPARK_CHAT_KEY_FILE` to the file paths. Files must be regular, non-symlink, owner-only and distinct. Values never go in a command line, environment variable, remote config, client or model prompt. Do not reuse credentials posted in chat. Only the API needs the optional chat credential.
6. Run `node ops/doctor.mjs api` and `node ops/doctor.mjs worker` in the respective service contexts. The command only checks local configuration. Configure a supervisor to run `node src/main.mjs api` and `node src/main.mjs worker` as long-lived services, with graceful termination and restart on failure. Confirm the encrypted volume is mounted before starting. Keep clock synchronization on.
7. Bind the API to loopback on port 8787 by default. Publish only behind a trusted HTTPS reverse proxy on 443. Preserve the authorization, idempotency and event ID headers. Use a request body limit of 9 MB, disable proxy buffering for event streams and allow timeouts over 130 s. Do not record tokens, request bodies, raw provider output or project paths in proxy logs. Set an IP limit before token verification. Limit service egress to Firebase/Google identity services, Firestore and OpenRouter. The API additionally needs GitHub and verified artifact hosts if you enable that integration. The API's public health path is `/health`. It reports API liveness only.
8. Use a private canary account. Check `GET /v1/models`, worker count, the selected model, its endpoint price, provider privacy conditions and each approval before processing a non-sensitive test repository. Configure the verified HTTPS origin in the Android app. Check the full flow with a device, including reconnection, cancellation, artifact hash and charge records. There is no built-in deployment or public publishing tool.

## GitHub and phone-initiated APK builds

Create a **GitHub App** under GitHub developer settings. Enable device flow. Use a dedicated installation in a personal account with only the repositories needed. Import requires access to metadata and contents. Writing branches needs contents write. For creation of private repositories, setup of the manual workflow, dispatch and artifact retrieval the app also needs the applicable administration, workflows and Actions write permissions. Review GitHub's permission and billing screens. Verify the installation can access each new repository. A restricted installation can leave a newly created repository waiting for authorization. Check GitHub before retrying. Do not grant organization administration.

Enter its **public** client ID and slug in **GitHub builds**. Replacing the configured app clears saved authorizations. Each Spark user must separately connect in Spark Code, review the username at github.com/login/device and authorize the app. A connector in an external chat does not grant Spark access. Grants are encrypted locally and expire within eight hours. Disconnect removes the local grant. Use GitHub settings to revoke the external grant.

| Spark Code composer | Effect |
| --- | --- |
| `/github` | Open connection, import and publication options. |
| `/android My App` | Prepare an Android starter workspace. |
| `/repo my-project` | Prepare a private repository review for the current project. |
| `/apk` | Review a manual build of a supported Spark-managed revision. |
| `/fix-build` | Inspect available build failures before sharing selected evidence with the coding model. |

Review each branch, file list, SHA and workflow before approving. Source publication uses fresh `spark/` branches. It never requests a force-push or deletes remote files. A combined publish and build still needs explicit GitHub Actions authorization. Check for any installed workflows triggered by pushes to an existing repository. Incomplete remote operations require checking the existing branch or repository before retry. The API polls authorized runs even while the phone is offline. Expired grants or removed eligibility can interrupt monitoring. Cancelling a Spark coding task does not cancel an already dispatched GitHub run.

The bundled manual workflow is for the supported Android starter toolchain and an `app` module. It verifies pinned tools, warms trusted dependencies and builds the approved project offline in a constrained container on a GitHub-hosted Linux runner. An arbitrary project's dependencies may be missing. Source import excludes secrets, binaries, external dependencies and unsafe paths. An APK download requires a successful matching run and a validated artifact. Debug signing on a new runner may differ from previous builds. This is a test distribution path. Protect any separate release key outside this workflow.

## Models and billing

- The approved primaries are `z-ai/glm-5.3:free`, `recursive/flint-v1.1:free` and `nvidia/nemotron-3-ultra-550b-a55b:free`. Catalog availability and endpoint status are checked at runtime. The selected model never silently changes. Gemma is reserved for future local inference.
- `meta/muse-ember-1.1` is the optional fixed, read-only reviewer. It is separately priced. Current clients can explicitly turn off independent review when the server reports `optionalQa`. With QA off, the primary still runs checks and repairs, and the task cannot receive an independently verified verdict. Screenshot review requires an image-capable reviewer. The API and worker enforce an explicit approval before paid QA, capped at USD 0.05 per task. Rejection cancels that task. Interrupted paid calls may need fresh confirmation within the existing cap. Caps use conservative estimates and are supplemented by provider-side account limits. Reconcile actual charges with the provider.
- Normal chat does not enter the queue. A paid OpenRouter Gemini 2.5 Flash-Lite text retry is optional, off by default and requires `SPARK_ENABLE_PAID_CHAT=yes`, a separate credential and explicit confirmation for the turn. The Android client excludes private turns, attachments, tool requests and protected accounts from this option.
- Settings include `SPARK_PARALLEL` (default 2, maximum 4), `SPARK_REPAIRS` (3, maximum 5) and `SPARK_RPM` (8, maximum 30 per coding model). The scheduler reserves tokens before calling, handles retry delays, and pauses on provider outages. There is no key rotation or quota bypass.
- Inspect projects and screenshots before sharing. Source screening and redaction are defense in depth, not a comprehensive privacy classifier. Only share data authorized for both the selected model and the reviewer. Review the provider's privacy terms independently. Network requests require the provider's no-data-collection routing setting.

## Execution limits and review

The service accepts up to 1,500 text files, 320,000 characters each and 6 MiB combined. Sensitive configuration, credentials, symlink semantics, generated binaries and dependency folders are excluded. Repository import uses a local source ZIP or an explicitly authorized GitHub connection. Search of documentation is scoped to repository documentation. The index is hash-based with heuristic symbol and dependency extraction. Review uses bounded context. A partial diff cannot earn a fully verified verdict.

The worker sends a snapshot through stdin, with no host mounts. It allows only build, test, lint and preview entry points. Each invocation uses a fresh read-only container with a non-root UID, dropped capabilities, no network, bounded temporary storage, CPU, memory, process, file-size, output and time limits. Commands in package scripts and Gradle projects are untrusted. Only run these in the isolated worker. Review host patching, tenant quotas, runtime isolation and backups before enabling untrusted multi-user traffic.

The standard runner supports static HTML/JS validation, node:test, offline package scripts, Python compile/unittest and Chromium screenshots of a root index.html. It does not install dependencies from user projects. Android checks require a separately provisioned image with the correct SDK, JDK, offline Gradle at `/opt/gradle/bin/gradle`, dependencies and a suitable resource envelope. Device rendering and delivery of a signed Android binary from a cloud task are not part of this image. The installed Spark APK is built separately. The optional GitHub Actions path above provides the phone-initiated starter APK build. Downloads include the real project source ZIP and available preview screenshots. Missing commands, zero tests, incomplete review, unavailable previews and lint gaps explicitly reduce confidence. Labels are engineering evidence for review, not independent security certification.

## Checks

```sh
npm ci --ignore-scripts
npm test
npm audit --omit=dev
node test/durability.mjs 122
FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9199 node test/firebase-emulator.mjs
node test/container.mjs
STUDIO_TEST_OUTPUT=/tmp/events.json STUDIO_REPLAY_OUTPUT=/tmp/replay.json node test/worker-container.mjs
```

Use a disposable Auth emulator with project ID `demo-no-project`. The last two commands use a reviewed, local `node:24-bookworm-slim` image and fixed test input. The worker integration test uses a scripted model adapter and runs actual isolated commands. Its failing first test and follow-up repair exercise orchestration without spending provider credits. The signed-in production API refuses Firebase emulator identities. Never enable the integration test adapter in production.
