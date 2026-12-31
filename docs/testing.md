# Testing

[Home](../README.md) · [Development](development.md) · [Media and session files](media-and-files.md)

## Automated checks

Run from the project root with JDK 21 and Node.js.

```sh
sh ./gradlew jvmTest
node --test composeApp/src/webTest/movie-output.test.mjs
```

## December 31, 2026 · Editor, playback and media exports

- 29 JVM tests and two browser module tests passed. Android debug assembly and
  JS and Wasm webpack builds passed.
- Chromium exported the 14-message demo through the browser storage fallback on
  both web targets. The downloaded files decoded all 247 JS and 292 Wasm frames.
  Both runs made zero video module requests before confirmation and one after.
- Simulated a failed module request, retried and cancelled a recording. The
  browser removed its temporary files after cancellation.
- The desktop streaming test wrote a 68 MiB MOV. All 128 frames decoded.
  Cancellation and simulated write failure preserved the original destination.
- Android device dialogs and the Safari storage worker still need device checks.

## December 27, 2026 · Compose 1.13.0

Validation for Compose 1.13.0 on December 27, 2026 with JDK 21 included JVM
tests, JS and Wasm compilation, and Android debug APK assembly.

## October 6, 2026 · Image messages and session packages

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
  CRC validation, and successfully reimported in Wasm. The name, background and both
  image messages were restored from one normalized binary resource.
- JVM native file write/read tests passed using FileKit, including a complete
  session round trip and reading the output with Java's standard ZipFile.
  A desktop application distribution was built and launched. Native open/save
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

### Export confirmation

Android, JVM, JS and Wasm compilation passed. The browser filename confirmation
and save-location action were checked. Native save dialog completion remains
untested.

## October 5, 2026 · Temurin JDK 21.0.12.1

- JVM, JS, and Wasm Kotlin compilation completed successfully.
- `composeApp:jvmTest` passed.
- Full `jvmTest` passed after updating `schema-parser`'s `JsonTest` fixture with
  the required `backgroundParticle` argument. The serialization round-trip also
  verifies that the selected particle is preserved.
- `androidApp:assembleDebug` passed and generated
  `androidApp/build/outputs/apk/debug/androidApp-debug.apk`. Its APK signature was
  verified using Build Tools' `apksigner`.
- Wasm browser development build and UI smoke checks passed at 1280×720 and
  390×844. They covered Chinese fonts and avatars, background selection, message editing and
  saving, adding a message, scrolling the character picker, desktop two-pane
  playback, and mobile single-pane playback. Edited content appeared in playback
  and cherry-blossom particles animated. No browser console warnings or errors
  were captured during these checks. Import/export, persistence across restarts,
  and Android device UI were not covered by this browser check.
