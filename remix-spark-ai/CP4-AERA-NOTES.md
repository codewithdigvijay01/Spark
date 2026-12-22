# Spark AI — Checkpoint 4 (Aera) Implementation Notes

## Scope Delivered (CP4 Only, CP3 Preserved)
- Preserved package name, Firebase configuration, signing, Google sign-in, Spark Chat, Projects, Spark Code, Hub, pinned tabs, and shared composer.
- Added **Aera** (`SparkPlace.AERA` / `MainTab.AERA`) as a fixed, pinnable bottom-nav tab with a custom morphing cloud-face icon.
- Added pure Jetpack Compose Aera screens & single-session live voice layer matching the supplied reference screenshots (no screenshot backgrounds, no copied brand mascot).
- Hard limit: **₹0 new spend** — no paid Cloud Live voice host, paid TTS, or paid asset hosting enabled.

## Added Files
- `app/src/main/java/com/example/data/aera/AeraModels.kt`
- `app/src/main/java/com/example/data/aera/AeraRepository.kt`
- `app/src/main/java/com/example/data/aera/AeraCapabilityRegistry.kt`
- `app/src/main/java/com/example/data/aera/AeraCallController.kt`
- `app/src/main/java/com/example/ui/screens/aera/AeraCharacterArt.kt`
- `app/src/main/java/com/example/ui/screens/aera/AeraCallUi.kt`
- `app/src/main/java/com/example/ui/screens/aera/AeraScreens.kt`

## Modified Files
- `app/src/main/java/com/example/data/navigation/SparkPlaces.kt`
- `app/src/main/java/com/example/ui/navigation/SparkDestinations.kt`
- `app/src/main/java/com/example/ui/navigation/SparkNavigationIcons.kt`
- `app/src/main/java/com/example/ui/navigation/SparkNavigationModels.kt`
- `app/src/main/java/com/example/ui/navigation/SparkHubScreen.kt`
- `app/src/main/java/com/example/util/AppStartPreferences.kt`
- `app/src/main/java/com/example/ui/screens/main/MainScreen.kt`
- `app/src/main/AndroidManifest.xml` (added `WAKE_LOCK` for proximity screen-off wake lock)

## Verification Note
- Static XML & balanced Kotlin lexer checks: **PASS** across all 14 added/modified files.
- Gradle/APK compilation (`./gradlew assembleDebug`), live Cloud Live provider, and physical Redmi 70+ FPS benchmarks: **NOT VERIFIED** in this sandbox (no Android SDK/Gradle/device or authorized live voice host available).

## Build on Your Machine
1. Extract `Spark-CP4-source.zip` and open `remix-spark-ai/` in Android Studio.
2. Sync Gradle (`File → Sync Project with Gradle Files`).
3. Run `./gradlew assembleDebug` (or Build → Build APK(s)).
4. Test Google Voice mode, torch, alarm, WhatsApp draft handoff, and proximity wake lock on your physical Android device.
