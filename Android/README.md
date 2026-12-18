# Lunar Notes for Android

A native Android app for the same notebooks the iPad app writes. Kotlin and Jetpack Compose, no web view, no
cross-platform framework: it reads notebooks straight out of a folder and draws them itself.

This is the first Android build. It writes, it reads, and it keeps the iPad's notebooks intact. It does not yet have
the iPad's full page-aware assistant, its exports, or its recordings — see [What isn't here yet](#what-isnt-here-yet).

## What it does

**Starts a notebook.** Tap **New notebook** in the library, give it a title, and its first ruled page opens ready to write.

**Writes by hand.** A stylus writes with pressure, so a line thins as the tip lifts. A finger writes at one width. A
page is laid out in its own points — 612 × 792 for US Letter, not device pixels — and scaled to the screen, so a stroke
reads the same on a phone, on a tablet, and in split screen.

**Reads the iPad's library.** A notebook is a `<uuid>.lunarnotes` folder holding a `manifest.json` and an `ink/` folder,
exactly as the iPad writes it. Point the app at a library and it lists every notebook with the cloth cover, the riso ink
pair and the title the iPad gave it.

**Remembers where you were.** A notebook opens on the page you stopped reading, and turning pages records the new
place in the manifest's `library` object — beside the favourite and the other fields it keeps without touching them.
**Read** hides the pen, so a page turned to with a hand resting on it takes no stroke; **Write** brings it back.
**Add page** puts a new page after the one you're on, made on the notebook's own default paper — its ruling, colour and
size — so a notebook written on both devices doesn't grow a run of pages in the wrong ruling.

**Draws the paper.** All fourteen templates — blank, narrow and wide ruled, grid, dotted, Cornell, music staff,
engineering, isometric, checklist, penmanship, day planner, week planner, storyboard — on all eight paper colours, ruled
in the ink the iPad rules them with.

## Assistant

Settings offers OpenAI, Anthropic, or a custom server, with a model, an optional custom-server key, and a Test button.
Keys are encrypted with Android Keystore and stored outside backups. Ask sends only the text typed into its notes and
question fields; it does not read notebook pages or recognise handwriting. There is no on-device model yet. A custom
server can use OpenAI or Anthropic request shapes; automatic mode tries the other shape only after an HTTP 404.
Local HTTP servers are supported, but HTTP sends notes and keys without encryption: use HTTPS on untrusted networks.

## The rules it keeps

These are the promises the code is written around, and each one has a test:

1. **Nothing is lost on a save.** Every key this build doesn't understand — on the notebook, on a page, on a cover — is
   kept as JSON and written back exactly as it came. `defaults` and `recordings` are preserved, and other library fields are kept when the reading position changes:
   this build has no business touching a recording list it never read.
2. **A page it can't read keeps its place.** A page object that isn't one this build recognises still sits between the
   same two pages after a save — including after a page is added next to it. Settling the page order is the most
   delicate thing here, and it has its own tests: pairing pages up by position instead of by identity shuffled a page
   added at the front of a notebook, and rebuilding the order from the page list dropped the unreadable pages entirely.
3. **A notebook from a newer build is never written.** If `schemaVersion` is above this build's, the notebook opens and
   is refused for saving, as the iPad does.
4. **PencilKit's ink is never touched.** A page drawn on the iPad keeps its `.pkdrawing` file. This build can't decode
   PencilKit's format — it's an Apple archive of a private drawing model — so it says so on the page rather than
   showing a blank sheet and letting you believe the writing is gone.
5. **Ink is written before the manifest that names it.** A save that stops halfway leaves a page with no drawing rather
   than a manifest pointing at a file that isn't there. The manifest is replaced atomically, with the old one copied to
   `manifest.prev.json` first.

## Ink on Android

Android ink is written to `ink/<page uuid>.drawing`, and the page's JSON says `"inkBy": "android"`. That key is
additive: the iPad's reader keeps unknown page keys and ignores them, so the file stays openable there. The format is a
plain gzipped binary, documented at the top of `PageInk.kt`: a magic number, a version, the page's UUID, the strokes,
and a CRC32 over the lot. It is deliberately *not* PencilKit's format — writing a guess at a private Apple format would
risk producing a file the iPad then fails to open, which is worse than not drawing at all.

Ink is never converted between the two. A page written on the iPad stays iPad ink; a page written here stays here.

## Building

You need a JDK 17 or newer. Nothing else: the Android SDK is downloaded by the build.

```sh
cd Android
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew test                 # the notebook format and the ink file
```

`./gradlew` in this repository is a short, readable script rather than the usual wrapper jar: it downloads the Gradle
version named in `gradle/wrapper/gradle-wrapper.properties` and runs the build with it.

The part that touches a notebook — the format, the store, the ink file — is plain Kotlin against `org.json` and
`java.io`, so it builds and runs with nothing but a Kotlin compiler and a JRE:

```sh
cd Android
KOTLINC=/path/to/kotlinc JAVA=/path/to/java sh tools/verify/verify.sh
```

That compiles the core, the unit tests and a run that drives a whole notebook through the store, and reports what
holds. `tools/check_features.py` does the same in Python, independently, for the manifest round trip.

To install on a device over USB:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The release build is unsigned until a keystore is supplied, and no keystore is in the repository.
`.github/workflows/android.yml` builds and tests on every push that touches `Android/`, and uploads a debug APK that
installs on any device with no signing step.

## Getting notebooks onto the phone

A notebook is a folder, so it moves as one:

- **From the iPad**: the app's library is a folder of `.lunarnotes` packages. Export one (or take a copy of the library
  folder) and copy it into the Android app's `files/Library/`.
- The current build reads its private `files/Library/` directory; an in-app import flow is not available yet.

There's no import button yet; create a new notebook from the library to start writing.

## What isn't here yet

In the order it's coming:

1. **A page-aware assistant** — the text-based assistant cannot yet read the current notebook or recognise handwriting.
2. **Importing** a notebook from a file or a share sheet, rather than only finding it in the library folder.
3. **Recordings** — the iPad's audio notes with transcripts. The manifest's `recordings` array is preserved untouched
   meanwhile, so nothing is lost by not having it.
4. **Exports** — PDF and Markdown, as the iPad does.
5. **PencilKit ink** — reading the iPad's drawings on Android. That needs a decoder for Apple's archive format and for
   PencilKit's drawing model; until then the app is honest about a page it can't draw.

## The iPad's backup format

The iPad's backup is an Apple Archive (`.lunarnotesbackup`), which Android can't open. A notebook folder is the portable
unit in the meantime; a converter is a later, separate job.
