# Development

[Home](../README.md) · [Media and session files](media-and-files.md) · [Testing](testing.md)

## Project structure

Shared Kotlin and Compose code targets Android, desktop JVM, JavaScript and Wasm.
There is currently no iOS target.

| Module | Responsibility |
| --- | --- |
| `androidApp` | Android Activity, manifest, icons, signing, and app packaging |
| `composeApp` | Shared app UI, desktop/web entry points, and desktop packaging |
| `chat-session` | Editor, playback, navigation, and session repository |
| `ui-widget` | Chat rendering, portraits, particles, and animations |
| `ui-resource` | Shared artwork, icons, and Compose resources |
| `schema` | Chat session and message domain models |
| `schema-parser` | JSON serialization and Wire/protobuf generation |
| `mvi` | ViewModel state and reducer infrastructure |
| `task-state` | Progress, success, failure, and cancellation states |
| `utils` | Platform clipboard and application utilities |

Each project keeps playback snapshots in `TemporaryMemoryCache` while their
routes remain on the navigation stack. Favorite senders persist
through Multiplatform Settings. The feed editor keeps a separate in-memory project.
JSON supports custom senders, but custom avatar lookup is unfinished.

## Build and Compose versions

[Compose Multiplatform 1.13.0](https://github.com/JetBrains/compose-multiplatform/releases/tag/v1.13.0)
requires Kotlin 2.4.20 or newer for JS and Wasm. Kotlin and the Compose compiler
plugin use **2.4.21**. The project uses Material3 **1.13.0**, Adaptive **1.3.0**
and Compose Hot Reload **1.3.0**.

Gradle **9.3.1** and Android Gradle Plugin **9.1.1** build against Android SDK
**37.1**. `targetSdk` remains 36 and `minSdk` remains 24.

Use JDK 21 to run Gradle and package the desktop app. Android builds additionally
require Android SDK Platform 37.1 and Build Tools 36.0.0, configured through
`ANDROID_HOME` or `local.properties`. Google provides the
[official command-line tools](https://developer.android.com/studio#command-tools).
Install the Android SDK packages with the SDK Manager or the following command.

```sh
sdkmanager 'platforms;android-37.1' 'build-tools;36.0.0' 'platform-tools'
```

Run these commands from the repository root with JDK 21.

```sh
sh ./gradlew :composeApp:compileKotlinJvm :composeApp:compileKotlinJs :composeApp:compileKotlinWasmJs
sh ./gradlew jvmTest
sh ./gradlew :androidApp:assembleDebug
sh ./gradlew :composeApp:composeCompatibilityBrowserDistribution
```

The web distribution is in `composeApp/build/dist/composeWebCompatibility/productionExecutable/`.
Publish the entire directory, including the [on-demand video scripts](media-and-files.md).
The web loader prefers Wasm and falls back to JavaScript.

## Android integration

The Android entry point is separated from shared code following the
[official Android/KMP migration guide](https://kotlinlang.org/docs/multiplatform/multiplatform-project-agp-9-migration.html).
All nine KMP modules use `com.android.kotlin.multiplatform.library` and the
`kotlin.android` DSL provided by AGP 9.1.1. The Android application uses AGP's
built-in Kotlin support instead of `org.jetbrains.kotlin.android`. Compose modules explicitly enable
Android resources, and host tests are enabled. Android-specific `actual`
implementations remain in the shared modules. Select `androidApp` in Android
Studio's run configuration. Desktop and web commands still use `composeApp`.

The background selector uses Material3's `SelectableDropdownMenuItem`. Layout
selection uses `currentWindowAdaptiveInfoV2` with the medium-width breakpoint.
AGP 9.1.1 reports that it was tested through SDK 37.0. The 37.1 SDK is required
by Compose UI 1.13.0.
