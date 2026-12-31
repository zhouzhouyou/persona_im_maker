# Persona IM Maker
This project's idea is **stolen** (Phantom Thieves should steal things) from https://github.com/chris-horner/Persona-IM, 
I just make it multiplatform and configurable for users.


"Maker" is from super mario maker.

I don't have other devices, so I only test the project on my Windows.

## Project structure

The app edits and plays Persona-style chat sessions, with `.pim` file import/export,
custom senders, favorite senders, and animated backgrounds. Shared Kotlin and
Compose code targets Android, desktop JVM, JavaScript, and Wasm; no iOS target
is currently configured.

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

Sessions currently use `TemporaryMemoryCache`; favorite senders use
Multiplatform Settings. The session management navigation entry is unfinished
(`TODO()`), and existing meaningful tests focus on JSON round trips.
Custom avatar lookup still contains a `TODO()` branch; custom sender JSON conversion is supported.

## Writing, playback and media exports

Use **快速写对话 / Quick script** above the message list to append text in bulk.
Each nonblank line becomes a message (up to 140 characters). Select a sender chip
to set the current line's speaker, or type a localized name followed by `:` or
`：`. Use `Me:` or `我：` for your own messages. Unknown speakers and invalid
lengths show the line number and prevent a partial append.

```text
龙司：今天去哪？
我：去咖啡店吧！
杏：四点见！
```

Tap a message card to edit it. Its play button previews the conversation starting
at that message. The toolbar plays the entire conversation. Auto play waits for
a reply selection, then continues to the last message. The speed button cycles
through 0.5×, 1×, 1.5× and 2× reading speeds.

The overflow menu supports three local file exports. PIM retains the editable
session. PNG renders the entire conversation at 720 px wide (up to 32,000 px
high). MOV creates a silent 720 × 1280 QuickTime Photo-JPEG video.
Both exports capture the playback composables at 2×
density without controls or system insets. PNG lays out every settled message
including reply options. MOV records the real player in real time, including
scrolling, image reveals, typing and particles. Choose the reply for each prompt before
recording. The video highlights and sends the chosen replies without changing
the editable session. Video speed can be set independently of the preview.
Playback of MOV files requires Motion JPEG support. PNG shows every option
without selecting one. PNG prepares up to 16 million photo pixels at once.

The web client ships without FFmpeg. Its small file writer is dynamically
imported from the same site only after confirmation in the video settings.
The page shares one download, caches it for the page lifetime and offers
retry after failure. A worker is fetched only if OPFS requires synchronous
writes. Deploy both `movie-output.js` and `movie-writer.js` beside `index.html`.

Choose a video filename before recording. Each JPEG is written to a separate
MOV media-data atom as recording progresses. Only a frame, nearby photos and
the sample index are needed in addition to the open project. The final index
uses 64-bit chunk offsets for large files. Desktop stages the recording beside
the destination and replaces it on success. Android writes to the SAF document.
Supported browsers stream to a file picker handle. Without that picker, the
browser streams to temporary origin-private storage and downloads the file
after recording. That path requires OPFS and enough storage quota. Keep the
page active until recording and download finish. Cancelling stops recording
and attempts to remove the partial output.

## Image messages and session files

Choose **图片 / Image** when editing a message, then select a PNG or JPEG. The
editor previews the image and lets you replace it or switch back to text. Any
existing sender, including the player, can send images. Re-selecting identical
image bytes reuses an existing resource ID. Messages reference a session resource
table; image bytes are independent of the message objects.

Inputs are limited to 25 MiB and 32 million pixels before decoding. Oversized
images are scaled proportionally to a maximum edge of 2048 pixels. JPEG output
uses quality 85; PNG output preserves transparency. EXIF orientations, including
mirroring, are normalized. Small, correctly oriented files retain their original
bytes. Original full-size files are not retained separately. The shared image
cache uses 256-pixel editor thumbnails and bounded playback bitmaps. Session
resources are limited to 256 images and 100 MiB.

Playback shows the sender with a camera icon for 500 ms, then rotates and unfolds
the photo through a polygon mask over 420 ms. A black frame and lower-right
sender portrait remain for received photos. Player photos align right without
an avatar, matching sent text; the standalone underline has been removed.
Connecting-line shadows extend continuously from the line rather than floating
below it. Layout and scrolling follow the expansion;
advancing is blocked until it completes. Photos remain in the transcript. There
is no large-image viewer.

Export first asks the user to confirm/edit the filename. Android/JVM then
open a native save dialog. JS/Wasm use showSaveFilePicker when available in a
secure context; unsupported browsers display an explicit download-settings
notice and require confirmation before starting a download. Cancelling a picker
does not fall back to an automatic download. Package bytes are prepared before
confirmation, so the browser picker is invoked directly within the confirm
click's user-activation scope. See the
[save picker API requirements](https://developer.mozilla.org/en-US/docs/Web/API/Window/showSaveFilePicker). Android uses SAF `ACTION_CREATE_DOCUMENT` for saving and
`ACTION_OPEN_DOCUMENT` for importing through FileKit 0.12.0. Returned content
URIs are read/written with `ContentResolver` streams, not filesystem paths;
no broad storage permission is required. The Compose picker initializes its
ActivityResultRegistry from the hosting ComponentActivity. Import opens a file
picker. Both use `.pim` files rather than the
clipboard. After all resources have been validated and processed, import replaces
the name, background, messages and image resources together. Cancellation or a
failed import preserves the current session. Processing blocks duplicate actions.
Sessions still use the existing in-memory repository; export to retain a session
across restarts. Favorite senders keep their existing settings serialization.

A `.pim` file is a ZIP container with `session.json` (`formatVersion: 1`) and
binary `images/<resourceId>.jpg` or `.png` entries. Shared resources are written
once. The implementation is common Kotlin across Android/JVM/JS/Wasm. Version 1
uses only unencrypted **STORE** entries, including the manifest; ZIP64,
DEFLATE, streamed entries and multipart archives are rejected. No legacy JSON or
Base64 session compatibility is maintained. CRC checks, bounded entry counts,
1 MiB manifest/100 MiB package limits, safe paths, duplicate IDs/paths and exact
resource references are checked before applying imported data. ZIP paths are
never extracted onto the filesystem.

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
Use the included Android CLI to install the required packages:

```sh
android sdk install 'platforms/android-37.1'
android sdk install 'build-tools/36.0.0'
android sdk install 'platform-tools'
```

From the project root, run:

```sh
sh ./gradlew :composeApp:compileKotlinJvm :composeApp:compileKotlinJs :composeApp:compileKotlinWasmJs
sh ./gradlew jvmTest
sh ./gradlew :androidApp:assembleDebug
```

The Android entry point is separated from shared code following the
[official Android/KMP migration guide](https://kotlinlang.org/docs/multiplatform/multiplatform-project-agp-9-migration.html).
All nine KMP modules use `com.android.kotlin.multiplatform.library` and the
`kotlin.android` DSL provided by AGP 9.1.1. The Android application uses AGP's
built-in Kotlin support instead of `org.jetbrains.kotlin.android`. Compose modules explicitly enable
Android resources, and host tests are enabled. Android-specific `actual`
implementations remain in the shared modules. Select `androidApp` in Android
Studio's run configuration; desktop and web commands still use `composeApp`.

The background selector uses Material3's `SelectableDropdownMenuItem`. Layout
selection uses `currentWindowAdaptiveInfoV2` with the medium-width breakpoint.
AGP 9.1.1 reports that it was tested through SDK 37.0. The 37.1 SDK is required
by Compose UI 1.13.0.

Validation for Compose 1.13.0 on December 27, 2026 with JDK 21 included JVM
tests, JS and Wasm compilation, and Android debug APK assembly.

Validation on October 5, 2026 with Temurin JDK 21.0.12.1:

- JVM, JS, and Wasm Kotlin compilation completed successfully.
- `composeApp:jvmTest` passed.
- Full `jvmTest` passed after updating `schema-parser`'s `JsonTest` fixture with
  the required `backgroundParticle` argument; the serialization round-trip also
  verifies that the selected particle is preserved.
- `androidApp:assembleDebug` passed and generated
  `androidApp/build/outputs/apk/debug/androidApp-debug.apk`; its APK signature was
  verified using Build Tools' `apksigner`.
- Wasm browser development build and UI smoke checks passed at 1280×720 and
  390×844: Chinese fonts and avatars, background selection, message editing and
  saving, adding a message, scrolling the character picker, desktop two-pane
  playback, and mobile single-pane playback. Edited content appeared in playback
  and cherry-blossom particles animated. No browser console warnings or errors
  were captured during these checks. Import/export, persistence across restarts,
  and Android device UI were not covered by this browser check.

Image-message and session-package validation on October 6, 2026:

- JVM tests, Android debug assembly, and JVM/JS/Wasm compilation passed.
- Package tests cover mixed messages, one binary copy per resource, name/background
  round trips, missing references, invalid metadata, duplicate IDs, unsupported
  versions, CRC failures, truncated packages, unexpected entries and invalid paths.
- JVM image tests cover all eight EXIF orientations (pixel and dimension checks),
  transparent PNG resizing, unchanged small images and corrupt input rejection.
- Wasm UI checks covered image selection, editing, saving, replacement failures,
  camera/reveal animation, received/self images, connecting lines, scroll updates,
  and file import restoring the name/background/messages/resources. A 3100×1700
  EXIF-rotated JPEG was normalized on import and previewed with the correct aspect.
- The browser-exported `.pim` was found in Downloads, checked with Python ZIP
  CRC validation, and successfully reimported in Wasm: name, background and both
  image messages were restored from one normalized binary resource.
- JVM native file write/read tests passed using FileKit, including a complete
  session round trip and reading the output with Java's standard ZipFile.
  A desktop application distribution was built and launched; native open/save
  dialogs were observed. Full desktop dialog round-trip UI validation remains
  incomplete because native automation timed out after closing the open dialog
  and coordinate actions reported no available window.
- A follow-up Wasm playback check verified received photos with portraits,
  right-aligned player photos without portraits, removal of the extra underline,
  and attached shadows on image/image and image/text connections.
- Android SAF CreateDocument/OpenDocument contracts, URI stream reads/writes
  and ActivityResultRegistry initialization were verified against the installed
  FileKit version's source. Android dialogs and animations have not been checked
  on a device.

### Copyright

©ATLUS ©SEGA

All art and character designs in this repository are the property of Atlus Co., Ltd. Material is used for educational purposes only.
## License

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.

Export confirmation follow-up: Android/JVM/JS/Wasm compilation passed. The
Wasm filename confirmation and save-location action were checked in the in-app
browser. Completing the native save dialog was not automated because access
to the Codex host window is prohibited by the computer-use tool.
