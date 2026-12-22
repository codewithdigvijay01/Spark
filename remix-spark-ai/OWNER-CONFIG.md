# Spark owner guide

## Use the current Firebase app

Open [Firebase Console](https://console.firebase.google.com/project/gen-lang-client-0432929933/firestore) with an authorized operator account. Select project **gen-lang-client-0432929933** and choose **Build → Firestore Database → Data**. In the database selector, choose **ai-studio-android-sparkai-3f05375d-7bba-42ba-9326-70de5c901745**. This named database is the one in `firebase.json`. Keep the Android registration `com.aistudio.applet.eshvtv`.

The release files include rules, Functions and Studio backend changes. A device installation alone leaves the live backend unchanged. Back up current rules and operator documents, run the emulator checks and review the changes with an authorized operator before deploying. From the repository root the Firebase CLI targets are `firebase deploy --project gen-lang-client-0432929933 --only firestore:rules,functions`. This command affects production and may require billing. Confirm the active project and named database before use. Deploy the Studio API and worker together as described in [the server guide](studio/README.md). They load `functions/navigation.cjs` from the same release tree. Give the trusted Firebase Admin workload identity read access to the two owner collections. Keep all admin credentials outside the app and source tree.

## Change tabs for the app

In the root collection **spark_config** create or edit the document **navigation**. Enter the fields as actual numbers, arrays and a map. A JSON string in a single field will fail validation. The example puts only Chat on the bar for newcomers and restricts Code to a pilot cohort.

```json
{
  "schema": 1,
  "revision": 1,
  "available": ["chat", "projects", "code", "hub", "settings", "schedule", "plugins", "customize", "images", "research", "share"],
  "defaults": ["chat"],
  "audiences": { "code": ["pilot"] }
}
```

* Keep `schema` at integer 1. Increment `revision` on each edit. Use integers from 0 to 9007199254740991. Replace all fields in one write. To roll back, restore the previous values with a new revision.
* `available` selects and orders known definitions. Always include `chat`, `hub` and `settings` so recovery stays accessible. Remove a tool here to disable it globally for signed-in clients and protected operations. Also remove it from `defaults`.
* `defaults` contains 1–5 unique IDs from `available`. Existing users with a personal order keep it. To change the starting order, edit this array.
* `audiences` is a map. An omitted ID is available across cohorts. An empty list for a tool grants it to nobody. Other lists hold at most 32 unique cohort names. Use 1–40 lowercase Latin letters, digits, underscores or hyphens per name. Keep essential entries outside the map. Avoid sensitive cohort labels because signed-in clients can read the policy.
* Missing policy means the built-in catalog and the order Chat, Projects, Code, Hub. Deleting the document therefore widens eligibility. To turn off Code, explicitly remove it or set its audience to an empty array. Invalid owner documents restrict the Android UI to recovery destinations once both snapshots arrive. Studio and Functions refuse malformed policy data.

| Stable ID | Destination |
| --- | --- |
| chat | Spark Chat |
| projects | Project folders, files and context |
| code | Spark Code, including GitHub and builds |
| hub | Spark Hub |
| settings | Settings |
| schedule | Scheduled tasks |
| plugins | Connected services and installed tools |
| customize | Personalisation |
| images | Image Studio |
| research | Web research |
| share | On-device share card |

Only allowlisted IDs can open code. The enum `SparkPlace` in `app/src/main/java/com/example/data/navigation/SparkPlaces.kt` supplies titles, including the Hub name. To introduce a new destination, ship its routing, server policy and tests in an app release before enabling it. Firebase documents cannot load executable code.

## Grant a user access

Find the UID in **Authentication → Users**. In the root collection **spark_access** use that exact UID as the document ID. Use a trusted operator account. An individual membership can be edited without changing the global policy.

```json
{
  "schema": 1,
  "cohort": "pilot",
  "denied": ["images"]
}
```

A missing membership uses cohort `public` and an empty denial list. Denials override cohort grants. Essential destinations cannot be denied. Family controls still apply. An owner invitation in the Studio service is also required for cloud work, independently of membership. Do not store provider keys, GitHub tokens, service accounts or the console login here.

## Personal pins and synchronization

Long-press a bottom tab or use **Settings → Tab bar**. Use **Spark Hub** to pin a tool. Move an entry with the up and down actions. Keep at least one and at most five. An unpinned tool remains reachable through the sidebar or Hub while eligible. A temporarily revoked ID is filtered. If no eligible personal entry remains, the app uses the applicable default or Chat. A reset clears the personal document.

Guest preferences stay on the device. A signed-in user's local copy is separated by UID. Edits update the bar immediately and queue a write to `users/{uid}/preferences/navigation` with `schema = 1`, a `tabs` array and a server timestamp in `updatedAt`. On reconnect the last successful write wins. This document never grants access. Do not edit another user's pins to grant a feature.

## Enforcement and checks

* Firestore rules block client writes to both owner collections, cross-user membership reads and invalid personal orders. Rules check access to project, schedule, plugin, integration and image records. Account cleanup and disconnect paths stay available.
* The Studio API validates Firebase identity, invitation and Code eligibility. It rechecks during long event streams. Workers and the GitHub monitor check permission between stages. Pause, cancellation, rejection and disconnection remain available. Previously dispatched GitHub Actions runs are external to Spark.
* Firebase Functions independently check supported Google integrations, image requests and scheduled execution. Server checks apply even when a modified client calls an endpoint directly.
* On-device preferences, screenshot rendering and direct web requests have no Spark server resource to authorize. The app hides and gates local entry points. No remote setting can retract already downloaded data or force compliance by a modified offline app. Cold or offline clients can show cached or built-in choices until the first valid snapshots. Guests have local tools only and cannot acquire protected server access by pinning them.
* Exercise a pilot and a public account. With the example policy, verify Code works only for the invited pilot, that changing pins never changes permissions and that denying Code pauses cloud work at the next safe boundary. Test offline edits, reconnect, sign-out and sign-in. Run `node --test functions/test/*.cjs`, the Firestore emulator suite, the Studio tests and `SparkNavigation*Test` before rollout.

## Connect live services

Set **Firebase Remote Config → Parameters → spark_studio_url** to the trusted HTTPS Studio API origin with no path or trailing `/v1`, then publish in Remote Config. A Gradle `sparkStudioUrl` override takes precedence. Keep that field empty for Remote Config. An authenticated personal download link is unsuitable as a mobile API endpoint.

Enable Google sign-in and Firebase AI Logic for this app. Confirm the selected 2.5 model is available to the project, verify App Check, allowed Android signing identities and Gemini quota. A successful sign-in alone does not confirm inference. In the operator console, configure separate new provider keys if using Studio or the optional text relay. Revoke any keys previously pasted into chat. Keep paid services disabled until explicitly authorized.

## Optional web editor

On a private HTTPS deployment of Studio with a secured operator sign-in, set `SPARK_MANAGE_NAVIGATION=yes` on the API and restart it. Leave preview mode disabled. Only enable this on a trusted host whose service identity is authorized to update the two owner collections in the named Firestore database. Admin SDK writes bypass client rules. Keep the console behind an identity-aware proxy and limit operator access. The temporary preview has no Firebase policy write access.

1. Go to **Access → App destinations → Manage destinations**. Set the default order, remove tabs down to Chat alone, or pin up to five. Change eligibility under Availability.
2. Select **Review destinations** and check the affected cohorts before **Apply changes**. The editor checks the version in a transaction. Reload if another operator changed it.
3. To control one account, enter its Firebase UID and select **Load account**. Choose a cohort or deny a tool, then review and apply. Spark Code also requires a Studio invitation.
4. To revert, restore the previous values as a new revision. Removing the environment flag and restarting turns off web editing without altering saved settings or user pins.

## Checkpoint 1 · diagnosing a connection

Keep the installed package, Google client and project unchanged for this build. The download website, an operator account and a mobile API have different jobs. Do not use the download site as a Firebase Remote Config value.

1. On an approved staging deployment, route the HTTPS origin to the Studio API. Test `GET /health` without credentials. Expect 200 JSON with `service=spark-studio` and `version=3`. A website, a redirect or an interactive login form cannot authenticate the app. Only use an origin controlled by the operator. Check the TLS certificate and proxy configuration. The sample Caddy file allows /health, /ready, /v1/* and the console. Restrict management paths to authorized operators separately.
2. In the same Firebase project, use a String named `spark_studio_url` with the bare origin only. Omit /console/#access, /v1, queries and fragments. The example domain in the server guide is illustrative. A build-time `sparkStudioUrl` takes precedence over activated Remote Config. On approved staging, publish the parameter and allow the existing update controller to fetch and activate it. Reopen Spark Code or refresh the connection after activation. Refresh rereads activated values and does not force a Remote Config network fetch.
3. In Firebase Authentication → Users, copy the signed-in test account's UID. In the private Studio console → Access, grant that exact UID. The UID differs from the Gmail address, project number and API key. Check Code eligibility in the named Firestore database as described above. A grant on the temporary console applies only to that temporary service. Keep tokens, credentials and operator passwords out of the URL and logs.
4. From an authorized client on that same host, check the signed routes below. Cross-check the ID shown by Spark Code's connection sheet with the API process's `studio.http` event. A request blocked at the proxy can have only the client ID. Compare the host, method, route, status and response type. Do not paste raw headers, bodies or personal data into support tickets. This build blocks private preview origins before requesting an ID token. Existing API hosts under a path prefix need a dedicated origin before use.
5. The Android and server changes ship together in the source archive. Installing this APK does not deploy a server. Never send user prompts as a health test. The no-cost baseline keeps paid chat disabled and does not issue any inference requests.

| Check | Interpretation |
| --- | --- |
| GET /ready | An invited, Code-eligible account reaches the API. 200 means an accepting worker heartbeat is present. 503 WORKER means offline or paused. No build or provider call is made. |
| GET /v1/tasks | 200 JSON with a tasks array validates workspace access. Empty arrays are valid. |
| GET /v1/models | 200 JSON contains models and worker status. Catalog availability does not establish inference. |
| GET /v1/chat/status | Invitation required. Checks the optional relay independently from Code. With the relay off this returns chat=false and an empty list without contacting a provider. No prompt. |
| 401, 403 | Check Firebase session and project first, then UID invitation, feature policy and the relevant capability. |
| 404, 3xx or HTML | Check API origin and routing. Redirects remain blocked. A browser sign-in cookie is not a Firebase ID token. |
| 429, 5xx or timeout | Check quotas, the recorded service code, worker, provider, proxy and connectivity separately. Avoid blind retries of writes. |

Normal chat uses Firebase AI Logic independently. The older inline execution client expects a separate /v1/workspaces contract. Studio 3 uses /v1/tasks. Never point one at the other based solely on a successful /health response. See [Checkpoint 1](studio/ops/checkpoint1/audit.md).
