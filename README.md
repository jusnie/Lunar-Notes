# <img src="docs/readme/icon.png" width="48" align="absmiddle" alt=""> Lunar Notes

**Handwritten notes for iPad. Free, for good.**

A free, open-source alternative to Goodnotes and Notability for iPad, with no subscriptions, no ads, no accounts and no tracking. Your notes stay on your device, with a copy in your own private iCloud storage if you turn sync on. Lunar Notes runs on iPhone and Mac too.

Lunar Notes is a free, open-source notebook app for iPad, iPhone and Mac, and it is owned and maintained by Yasuda. The name, the text, the artwork's place and the copyright in [LICENSE](LICENSE) are his, and so are the TestFlight invite and the website address, once the app is first built from here.

[Source on GitHub](https://github.com/yasuda-dev/Lunar-Notes) · [Discussions](https://github.com/yasuda-dev/Lunar-Notes/discussions)

<p>
  <picture>
    <source media="(max-width: 640px)" srcset="docs/readme/write.png">
    <img src="docs/readme/write-library-pdfs.png" alt="Lunar Notes on an iPad: handwritten cell biology notes with a highlighted line and a labelled diagram, the library with its shelves, covers and journal, and a PDF with highlighted text and handwritten notes in the margin">
  </picture>
</p>

<table>
  <tr><th align="left">Price</th><td>Free. No subscription, no one-time fee, nothing to unlock.</td></tr>
  <tr><th align="left">Code</th><td>Open source, under the <a href="LICENSE">MIT License</a>.</td></tr>
  <tr><th align="left">Your&nbsp;notes</th><td>Private. No accounts, no analytics, no ads. Handwriting and speech are read on your device.</td></tr>
  <tr><th align="left">Made&nbsp;with</th><td>Apple frameworks only: SwiftUI, PencilKit, PDFKit, Vision and SwiftData. No third-party code.</td></tr>
  <tr><th align="left">Owner</th><td>Yasuda (<a href="https://github.com/yasuda-dev">@yasuda-dev</a>), who maintains it and holds the copyright.</td></tr>
</table>

## Try the beta

Lunar Notes is in a free TestFlight beta. No Mac is needed.

1. On an iPad with iPadOS 18 or later, install TestFlight from the App Store.
2. Open <https://testflight.apple.com/join/68jmH6R7> on that iPad. TestFlight offers to install Lunar Notes.

That invite is the beta's, and points at the app's TestFlight build, until Lunar Notes has a beta of its own. The App Store version comes later. To build it yourself, see [Build from source](#build-from-source).

## On Android

There's an Android app too, in [`Android/`](Android/), written in Kotlin with Jetpack Compose. It reads the same
notebooks — the same folders, the same manifests, the same paper — and writes by hand with a stylus. Ink written there
is kept in its own file, so a notebook can go back and forth between an iPad and an Android tablet without either
losing the other's writing. See [its README](Android/README.md) for what it does and what's still to come.

## What it does

<p>
  <picture>
    <source media="(max-width: 640px)" srcset="docs/readme/flashcards.png">
    <img src="docs/readme/flashcards-maths-shapes.png" alt="A flashcard with its answer hidden under study tape, a calculus page with typed formulas beside a hand-drawn graph, and organic chemistry notes with straightened shapes on dotted paper">
  </picture>
</p>

- Write with Apple Pencil, with palm rejection, pressure and tilt, or with a finger. The tool tray holds up to eight pens, an eraser and a lasso.
- Rest the pen at the end of a line, circle or rectangle and it straightens. Handwriting turns into typed text, read on the device.
- Import PDFs and write on them, select their text to copy or highlight it, and scan paper with the camera.
- Hide an answer under study tape, make flashcards from it, and review them with spaced repetition.
- Record alongside a notebook, then replay it with your ink appearing as it was written.
- Ask the assistant about a page: summarise it, have it explained, turn it into flashcards, or draw a diagram. It reads
  what was written, on Apple's on-device model by default, and puts the answer on the page as a text box, as ink, or as
  cards. A cloud model can be chosen instead in Settings › Assistant, with your own key, and the models offered are the
  ones that key can actually use; a server of your own can be pointed at by its address, and tested.
- Whiteboards with no edges, fourteen paper templates in nine colours, and typed text boxes with LaTeX formulas.
- iCloud sync between your devices, a backup of the whole library to one file, and export as PDF, images, SVG, text or Markdown.

<p>
  <picture>
    <source media="(max-width: 640px)" srcset="docs/readme/chalkboard.png">
    <img src="docs/readme/whiteboards-search-chalkboard.png" alt="A whiteboard with an exam plan laid out in coloured notes, a search for ATP finding the word in handwriting and in a PDF, and physics notes written in chalk colours on chalkboard paper">
  </picture>
</p>

The whole list, area by area:

<details>
<summary><b>Writing</b>: pens, shapes, the lasso, Pencil gestures, handwriting to text, whiteboards</summary>

- Apple Pencil writing with palm rejection, pressure and tilt.
- A tool tray of up to eight pens (pen, fineliner, fountain, calligraphy, pencil, highlighter, crayon, watercolour), an eraser for whole or partial strokes that can be kept to the highlighter, a lasso, and the shortcuts you pick: Picture, Text Box, Sticker, Link, Study Tape, Ruler, Zoom Window, Handwriting to Text and Shapes.
- Draw and hold: rest the pen at the end of a line, circle, rectangle or other straight-sided shape and it straightens. A hooked or barbed line becomes an arrow.
- Line Smoothness: a setting that squares or rounds the corners of what the pen and fineliner write, with a slip of paper in Settings to try it on.
- Shapes: drag out a line, arrow, circle, rectangle or triangle in the current pen's ink.
- Pencil gestures: scribble over ink to erase it, loop round ink to select it, and choose what double-tap and squeeze do. A squeeze can bring an ink dish of your pens to the Pencil's tip.
- Finger taps: two fingers undo and three redo, or choose another action for each, and for a one-finger double-tap.
- Lasso ink, resize, stretch and turn it, change its colour and line width, carry it to another page, and cut, copy and paste it, also to and from Notes.
- Handwriting to text, read on the device: convert a selection, or have writing set as type as you go. Translate it with Apple's translator.
- A zoom window for writing small and neat.
- Whiteboards: a page with no edges, for diagrams and brainstorming.
- Zoom up to 5× with sharp ink, Fit Width (⌘0) and Fit Page (⌘9).
- Undo and redo for ink and page changes, and keyboard shortcuts for most actions.
- Draw with the Pencil only, or with a finger too.
- Pages scrolled continuously, or shown one at a time and turned with a swipe.
- Focus mode (⌃⌘F), notebook tabs, and two notebooks side by side in one window.

</details>

<details>
<summary><b>Presenting</b>: one page at a time, a laser pointer, a second screen</summary>

- Present one page at a time (⌥⌘↩), with a laser pointer.
- On a second screen the audience sees only the page. The iPad keeps the controls, presenter notes, the next page and a timer.

</details>

<details>
<summary><b>Notebooks and paper</b>: paper templates, page sizes, the page navigator, bookmarks and links</summary>

- Fourteen paper templates (ruled, grid, dotted, Cornell, planners, music staff, storyboard and more), nine paper colours, and Letter, A4, A5 and widescreen pages.
- Your own paper from a PDF page or a picture.
- New notebook starters and Quick Note (⇧⌘N).
- A page navigator for jumping, reordering, inserting, duplicating and deleting pages, one at a time or several selected together.
- Bookmarks, and links to another page, another notebook or a web address.

</details>

<details>
<summary><b>PDFs and pictures</b>: PDF markup, scans, pictures, stickers, text boxes, export</summary>

- Import PDFs and write on them. Select their text to copy or highlight it, and use a highlighter that snaps to a line of text. Scanned PDFs work too.
- A PDF's own table of contents in the page navigator, with chapters that fold and a tap to jump to one.
- Insert photos as pages, or scan paper with the camera. Printed words are read for search.
- Pictures you can move, resize, rotate, crop and layer.
- Paste a copied picture or screenshot where you hold a finger on the page, or as a page of its own.
- Forty vector stickers, plus stickers cut out of your own photos.
- Study tape that hides what is under it until you tap it.
- Typed text boxes with fonts, styles, lists, checklists and LaTeX formulas, and today's calendar events.
- Export as PDF (vector ink, searchable handwriting, working links), as images, as SVG with every stroke a shape of its own, as text or Markdown, or a page as a time-lapse video.
- A notebook, or several, saved whole as a Lunar Notes notebook file that opens in Lunar Notes on another device.

</details>

<details>
<summary><b>Studying</b>: flashcards and a study guide</summary>

- Flashcards made from study tape, from handwriting or by hand, with spaced repetition.
- A study guide of main points and practice questions, written on the device by Apple Intelligence.

</details>

<details>
<summary><b>Audio</b>: recordings, replay with your ink, transcripts</summary>

- Record alongside a notebook, then replay it with your ink appearing as it was written.
- Transcripts made on the device, never on a server. Tap a line to hear it.

</details>

<details>
<summary><b>Library</b>: covers, a journal, locks, folders and tags, search, sync and backup</summary>

- Cloth, Print and first-page covers.
- A daily journal with Today's page (⌘T) and On This Day.
- A This Week strip and a writing calendar. No streaks, badges or reminders.
- Locked notebooks, opened with Face ID, Touch ID or the passcode. A lock hides a notebook in the app; it does not encrypt its files.
- Folders inside folders, tags, smart shelves, favourites, sorting, and a list view.
- Recently Deleted, emptied after 7, 30 or 90 days.
- Search across handwriting, typed text, PDFs, scans and transcripts, Find in Notebook (⌘F), and Spotlight.
- iCloud sync between your devices, and a backup of the whole library to one file.
- Light, Dark or the system appearance, and a left-handed layout.

</details>

<details>
<summary><b>Everywhere else</b>: languages, widgets, Shortcuts and Siri</summary>

- English, Spanish, French and German. The translations are machine-made and not yet checked by native speakers; corrections are welcome.
- Home Screen and Lock Screen widgets, Control Center buttons, and Shortcuts and Siri.

</details>

## Why it's free

> First you buy the iPad. Then you buy the Pencil, which is sold separately. And then, once you own both, an app asks for a monthly fee before you may write on the glass you have already paid for. Paper has its faults, but it has never once sent me a renewal notice.
>
> So I built the app myself, from scratch.

From [a note from the developer](https://github.com/yasuda-dev/Lunar-Notes) on the website.

## Privacy

Lunar Notes has no accounts and no analytics. Handwriting, speech and printed text are read on the device. Transcription runs only when you ask, and only if the device can do it without a server. Translation, study guides and the assistant also run on the device. The calendar is read only for today's events, and the camera only while you scan.

The assistant uses Apple's on-device model by default, and nothing it is asked leaves the device. If you choose a cloud model in Settings › Assistant and save your own API key, the app asks that provider which models the key can use and offers them, so you pick from what you actually have access to. When you ask it something, the notes on show and your question are sent to the model you picked. A server of your own can be used instead, by its address: OpenRouter, Groq, a model running on your Mac or anything else that speaks either the OpenAI or the Anthropic shape, found out for itself or chosen. The key is kept in the device's keychain, and no other part of the app calls the network: the models list is the only thing fetched without a question.

On a device that has never synced, iCloud sync copies nothing until you allow it in Settings › iCloud. With it on, your library goes to the app's private container in your own iCloud. The writing history (`Library/activity.json`) is never synced, though your backups include it; Settings › Writing History turns it off or clears it.

The widgets read a small snapshot the app writes to its shared container on the device. A locked notebook's title and cover are never in it, nor in Spotlight, and its name isn't offered to Siri. A lock keeps a notebook closed in the app but doesn't encrypt it beyond what the system does for every app, so a backup or iCloud copy holds it like any other.

The full [Privacy Policy](website/app/privacy/page.tsx) is in the website's source.

## Requirements

- Xcode 27 or later (iOS 27 SDK, Swift 6). The app uses newer APIs where the device has them, so older Xcodes fail to compile.
- iPadOS 18 or later on iPad, and iOS 18 or later on iPhone.
- macOS 26 or later on the Mac, where it runs as a Mac Catalyst app.

## Build from source

[![CI](https://github.com/yasuda-dev/Lunar-Notes/actions/workflows/ci.yml/badge.svg)](https://github.com/yasuda-dev/Lunar-Notes/actions/workflows/ci.yml)

```bash
git clone https://github.com/yasuda-dev/Lunar-Notes.git
```

```bash
open LunarNotes.xcodeproj
```

To run on your iPad, copy the signing settings, which git ignores:

```bash
cp Config/Signing.local.xcconfig.example Config/Signing.local.xcconfig
```

Set your team ID, and a bundle ID prefix if `com.yasuda` isn't yours. The bundle IDs, App Group and iCloud container follow the prefix (`<prefix>.LunarNotes`, `group.<prefix>.LunarNotes`, `iCloud.<prefix>.LunarNotes`); set `APP_GROUP` or `ICLOUD_CONTAINER` if yours differ. Set the team there, not in Signing & Capabilities, which writes it into the project. A free developer account can't sign the iCloud capability: uncomment `APP_ENTITLEMENTS` and `MAC_APP_ENTITLEMENTS` in the same file and the app runs with sync shown as unavailable.

Pick your iPad and run. Only the Apple Pencil draws at first; **⋯ › Draw With › Pencil and Finger** lets a finger draw too.

Run the unit tests (`LunarNotesTests`) from Xcode's Test navigator. ⌘U also runs the UI tests, which are much slower.

## Architecture

```
LunarNotes/
├── App/          Entry point, launch, shortcuts, test-only seeds and probes
├── Launch/       The launch splash
├── Models/       Manifest types, pages, covers, paper, tools
├── Storage/      Notebook packages, manifest codec, SwiftData library index
├── Canvas/       Page stack (one PencilKit canvas per visible page), page items, rendering
├── Editor/       NotebookDocument (model, undo, autosave), editor chrome, navigator, recorder
├── Library/      Library views, covers, new-notebook sheet, library store
├── Study/        Flashcards, review and the study guide
├── Design/       Colour tokens, typography, shared controls, cover renderer
├── Services/     Export, backup, iCloud sync, recognition, scanning, locks, Spotlight
├── Settings/     Settings and acknowledgements
└── Resources/    Fonts and their licences, privacy manifest, string catalogs
LunarNotesWidgets/   Widgets and Control Center buttons
Shared/           Code shared by the app and the widgets: the app icon art, the widget snapshot, control actions
```

The main decisions, with measurements, are in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). The visual system is in [docs/DESIGN.md](docs/DESIGN.md). The steps for checking features by hand on an iPad or Mac are in [docs/DEVICE-CHECKS.md](docs/DEVICE-CHECKS.md).

- **One package per notebook.** Each notebook is `Library/<id>.lunarnotes/`: a `manifest.json`, one ink file per page, plus assets, thumbnails and recognised text. Saves write only changed pages, atomically, with the manifest last, off the main thread. Files that can't be read are set aside as `.corrupt`, never overwritten.
- **One canvas per visible page.** Pages sit in a UIKit scroll view and only the visible pages ±1 have a `PKCanvasView`, so cost follows what's on screen, not the notebook's size.
- **One undo history.** Strokes and page changes register against the document, not the views, so undo survives canvases being recycled.
- **One document per notebook.** Every window shares it. Closing waits for recordings, imports and the last save, and a failed save keeps the editor open.
- **The index is a cache.** SwiftData indexes the library for sorting and search, and can always be rebuilt from the manifests.

## Benchmarks

Lunar Notes is measured area by area: the time to start writing, handwriting search, memory, whiteboards, PDFs, saving, and backup and restore. The newest figures are on the website's Benchmarks page. How each is measured, and every run's results, are in [docs/benchmarks](docs/benchmarks/README.md).

## Website

The site, with its Privacy Policy and Support page, is in [`website/`](website/README.md). It is made to be published on GitHub Pages by the website workflow, at Yasuda's address once that is set.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md). Bugs and feature requests go in [GitHub Issues](https://github.com/yasuda-dev/Lunar-Notes/issues). Questions, ideas and anything else go in [GitHub Discussions](https://github.com/yasuda-dev/Lunar-Notes/discussions). Report security problems privately, as [SECURITY.md](SECURITY.md) describes.

## License

[MIT](LICENSE).
