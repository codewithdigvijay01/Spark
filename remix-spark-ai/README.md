# Spark AI for Android

This tree contains Spark AI and the Spark Studio 3 workspace. The Android app keeps its existing application ID, Google sign-in, local project store, light and OLED palettes, and chat history. Studio can open and edit local projects without a server. Cloud tasks require the [separate API and worker](studio/README.md).

See the [owner guide](OWNER-CONFIG.md) for the exact Firestore documents, per-account pins and deployment checks. The [upgrade brief](SPARK-UPGRADE.md) records the starting audit and screen references.

## Build

Use JDK 21, Android SDK Platform 36.1 and Build Tools 36.0.0. Open this directory in Android Studio or run the included wrapper.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Android 8.0 or newer is required. This source archive contains no signing key. Local Gradle builds use the supplied debug key when present or Android's local debug identity. Android permits an in-place update only with the same package and compatible signing certificate. Keep the existing signing key securely backed up. Never remove an installed app just to resolve a signature conflict without protecting its local data.

## Firebase and normal chat

1. Keep the existing Android app registration for `com.aistudio.applet.eshvtv`. Use the matching public `app/google-services.json`. Register each authorized signing SHA-1 and SHA-256 under that app. Use `./gradlew :app:signingReport` or `apksigner verify --print-certs` for the actual identity. A new Firebase project or broad Firestore access is unnecessary.
2. Confirm Google is enabled in Firebase Authentication. Keep the named database in `firebase.json` and `firebase_applet_config.xml` aligned. Review rules and emulator results before any live change. Installing the APK does not deploy rules or functions.
3. Enable Firebase AI Logic with the Gemini Developer API for this same project. Check app restrictions, App Check, quota and model eligibility separately from sign-in. See [Firebase AI Logic setup](https://firebase.google.com/docs/ai-logic/get-started) and [Google's model schedule](https://ai.google.dev/gemini-api/docs/deprecations). The app requests Gemini 2.5 Flash-Lite to stay on the requested 2.5 family. Google requires prior 2.5 access for this endpoint. Both Spark chat presets use this endpoint and expose reasoning intensity. Neither invokes the coding worker.
4. Keep provider credentials, admin credentials, OAuth secrets and personal tokens out of the client. The Firebase mobile config identifies a public app. Restrict it to the app and required APIs. The optional `.env.example` fields are public OAuth client IDs. Plugin permissions remain scoped to the action and require user consent. Replace any credentials previously disclosed in conversation.
5. For Studio set an operator-controlled HTTPS base origin in Firebase Remote Config under `spark_studio_url`, or build with `-PsparkStudioUrl=https://studio.example.org` using your real domain. Do not append `/v1`. The build value takes precedence. A download page cannot serve as a worker. Check **Spark Studio → Server & usage** after activation.

## Source map

| Area | Entry point |
| --- | --- |
| Chat state, thread, composer and message rows | `app/src/main/java/com/example/ui/screens/main/` |
| Firebase stream, classified errors and confirmed relay | `app/src/main/java/com/example/data/gemini/` |
| Local projects and authenticated event client | `data/vibe/VibeProjectStore.kt`, `data/taskspine/SparkTaskSpineClient.kt` under the same package |
| Studio home, composer, activity, preview, files and logs | `app/src/main/java/com/example/ui/screens/coding/` |
| API, queue, worker, QA and container entry point | `studio/src/`, `studio/sandbox/` |
| Existing Firebase services | `functions/index.js`, `firestore.rules`, `firestore.test.js` |

## Verification

Spark Code tests run with `./gradlew :app:testDebugUnitTest --tests 'com.example.SparkStudio*'`. The optional recorded event replay and screenshot outputs use `-Pstudio.replay=/absolute/path/replay.json` and `-Pstudio.screenshots=/absolute/path/screens`. Generate replay data from the real container fixture as described in the [server guide](studio/README.md).

Firebase Android integration tests use Auth and Firestore on loopback with the demo project `demo-no-project`. Configure ports with `-Pspark.test.firestorePort=8085 -Pspark.test.authPort=9099` if necessary. The Node Firestore tests require `@firebase/rules-unit-testing`, `firebase` and a local Firestore emulator with this project's rules. Run `FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 node --test firestore.test.js` in the configured test environment. Never point tests at a live project.
