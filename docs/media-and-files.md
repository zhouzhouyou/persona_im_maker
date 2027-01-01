# Media and session files

[Home](../README.md) · [Development](development.md) · [Testing](testing.md)

## Local drafts

The launch screen shows one single chat and one chat list. Edits to a linked
chat update its list draft immediately, even before returning to the list.
The selected portrait is the default speaker for new messages and unlabeled
lines in Quick edit. Phantom Thieves group chats keep the usual self default.

The app writes `chat.pim` and `feed.piml` independently. Desktop stores them
in `~/.persona-im-maker/`, Android uses the app's private no-backup directory,
and browsers use the `projects` store in the origin's `persona-im-maker`
IndexedDB database. The package limits below also apply to local drafts.
Wait for **Saved** before closing. A read error pauses autosave for the affected
draft until you confirm replacement. Export a separate copy before clearing
site data, removing the app or working on a different device.

## Quick edit and playback

Use **快速编辑 / Quick edit** above the message list to append text in bulk.
Each nonblank line becomes a message (up to 140 characters). Tap a portrait or search under **全部角色 / All roles**
to change the current line's speaker, or type a localized name followed by `:` or
`：`. Use `Me:` or `我：` for your own messages. Unknown speakers and invalid
lengths show the line number and prevent a partial append.

```text
龙司：今天去哪？
我：去咖啡店吧！
杏：四点见！
```

Tap a message card to edit it. Its play button previews the conversation starting
at that message. The toolbar plays the entire conversation. Auto play waits for
a reply selection, then continues to the last message. The speed slider runs from 0.5× to 2× in 0.1× increments.

## PNG and MOV exports

The overflow menu supports three local file exports. PIM retains the editable
session. PNG renders the entire conversation at 720 px wide (up to 32,000 px
high). MOV creates a silent QuickTime Photo-JPEG video. The default is 720 × 1280.
Choose a preset or enter custom dimensions (128 to 8192 pixels per side,
up to 16 million pixels per frame). The player lays out the scene for that
aspect ratio. Both exports omit controls and system insets. PNG lays out every settled message
including reply options. MOV records the real player in real time, including
scrolling, image reveals, typing and particles. Choose the reply for each prompt before
recording. The video highlights and sends the chosen replies without changing
the editable session. Video speed can be set independently of the preview.
Playback of MOV files requires Motion JPEG support. PNG shows every option
without selecting one. PNG prepares up to 16 million photo pixels at once.

## Streaming and browser storage

The web client loads its small file writer with the page and ships without FFmpeg.
A worker is fetched only if OPFS requires synchronous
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

## Image messages

Choose **图片 / Image** when editing a message, then select a PNG or JPEG. The
editor previews the image and lets you replace it or switch back to text. Any
existing sender, including the player, can send images. Re-selecting identical
image bytes reuses an existing resource ID. Messages reference a session resource
table. Image bytes are independent of the message objects.

Inputs are limited to 25 MiB and 32 million pixels before decoding. Oversized
images are scaled proportionally to a maximum edge of 2048 pixels. JPEG output
uses quality 85. PNG output preserves transparency. EXIF orientations, including
mirroring, are normalized. Small, correctly oriented files retain their original
bytes. Original full-size files are not retained separately. The shared image
cache uses 256-pixel editor thumbnails and bounded playback bitmaps. Session
resources are limited to 256 images and 100 MiB.

Playback shows the sender with a camera icon for 500 ms, then rotates and unfolds
the photo through a polygon mask over 420 ms. A black frame and lower-right
sender portrait remain for received photos. Player photos align right without
an avatar, matching sent text.
Connecting-line shadows extend continuously from the line. Layout and scrolling
follow the expansion. Playback waits for it to finish. Photos remain in the transcript. There
is no large-image viewer.

## Saving and importing sessions

Export first asks the user to confirm/edit the filename. Android/JVM then
open a native save dialog. JS/Wasm use showSaveFilePicker when available in a
secure context. Unsupported browsers display an explicit download-settings
notice and require confirmation before starting a download. Cancelling a picker
does not fall back to an automatic download. Package bytes are prepared before
confirmation, so the browser picker is invoked directly within the confirm
click's user-activation scope. See the
[save picker API requirements](https://developer.mozilla.org/en-US/docs/Web/API/Window/showSaveFilePicker). Android uses SAF `ACTION_CREATE_DOCUMENT` for saving and
`ACTION_OPEN_DOCUMENT` for importing through FileKit 0.12.0. Returned content
URIs use `ContentResolver` streams. No broad storage permission is required. The Compose picker initializes its
ActivityResultRegistry from the hosting ComponentActivity. Import opens a file
picker for `.pim` files. After all resources have been validated and processed, import replaces
the name, background, messages and image resources together. Cancellation or a
failed import preserves the current session. Processing blocks duplicate actions.
Sessions still use the existing in-memory repository. Export to retain a session
across restarts. Favorite senders keep their existing settings serialization.

## PIM format

A `.pim` file is a ZIP container with `session.json` (`formatVersion: 1`) and
binary `images/<resourceId>.jpg` or `.png` entries. Shared resources are written
once. The implementation is common Kotlin across Android/JVM/JS/Wasm. Version 1
uses only unencrypted **STORE** entries, including the manifest. ZIP64,
DEFLATE, streamed entries and multipart archives are rejected. No legacy JSON or
Base64 session compatibility is maintained. CRC checks, bounded entry counts,
1 MiB manifest/100 MiB package limits, safe paths, duplicate IDs/paths and exact
resource references are checked before applying imported data. ZIP paths are
never extracted onto the filesystem.

## Feed projects (.piml)

A version 1 feed is a STORE ZIP containing `feed.json` and one standalone
`sessions/<index>.pim` per row. The manifest stores the feed name, background
and ordered list of paths, portraits, summaries, dates, weekdays and initial
statuses. The same 100 MiB ZIP and 1 MiB manifest limits apply to the whole
project. Import validates all references and images before replacing the feed.

Opening a chat marks it read. Leaving a question unanswered shows HOLD and
reopening the chat resumes the question. Starting a new preview restores the
authored statuses. The PNG captures the first screen.
The visual editor stores ordered `steps` in `feed.json`. A move has a start and
destination chat, and can visit intermediate rows. A play step stores a chat,
an inclusive message range, a return preference and its own replies.
A missing end follows the last message. Old text scripts are read as steps.

Use the import and export icons in **Playback order** to transfer a JSON
sequence separately. The file contains settings and references to the original
chat IDs, plus the selected reply text. Open the matching list first. If a
reply has changed or a legacy JSON file lacks its text, choose it again. Share the PIML file to include the
conversations and images. Importing a sequence asks before replacing the order.

In preview, a preset reply is sent automatically. An unanswered question waits
for a manual choice. A manual preview choice does not overwrite the plan.
For MOV export, choose a reply in every played range, including repeat visits.
