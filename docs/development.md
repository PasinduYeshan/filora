# Development notes

Short rules for working on this app, for people and coding agents. The
README's [Build from source](../README.md#build-from-source) has the setup;
[provider-protocols.md](provider-protocols.md) has what each service sends and
accepts.

## Where things are

| Path | What |
| --- | --- |
| `android/shared` | What the TV and phone apps share: everything below except screens. Unit tested. |
| `android/app/.../ui` | The TV app: Compose for TV screens. `Theme.kt` holds `Palette` and `Spacing`. |
| `android/phone/.../ui` | The phone app: Material 3 touch screens, with its own `Palette` and `Spacing` in `Theme.kt`. |
| `android/shared/.../providers` | One class per service (catalogs, stream addons, debrid, IntroDB). |
| `android/shared/.../data` | Catalog, playback resolver, library, settings, encrypted tokens, `Http`. |
| `android/shared/.../model` | Plain rules in Kotlin, such as `SkipRule`. Unit tested. |
| `android/shared/.../core` | Rules adapted from Kinema: file choice, ranking, episode order, track labels. No network. |
| `android/ffmpeg` | The DTS and TrueHD decoder: Media3's FFmpeg renderer and the built library. See its [README](../android/ffmpeg/README.md). |
| `ios/KinemaKit` | The iPad, iPhone and Mac apps' rules and services, in Swift. No UI. Unit tested. |
| `ios/Kinema` | The iPad and iPhone app. The Mac app builds these screens and the player too. |
| `ios/KinemaMac` | Only what the Mac does its own way: window, sidebar, menus, mouse and keys. |
| `site/` | The website (GitHub Pages): home, features, guide, roadmap. |
| `scripts/` | `build-ffmpeg.sh`, `upstream-check.sh`, `tv-install.sh`, `ios-install.sh`, `mac-install.sh`, `release.sh`, `make-gif.swift`. |

`core/` started as a port of Kinema's rules and is changed here directly;
[upstream.md](upstream.md) shows how to pick up a later Kinema change worth
having. A rule that talks to a service goes in `data/`, other new plain rules in
`model/` or `core/`.

## Build, run, test

```sh
scripts/tv-install.sh <tv-ip>                     # release build, keeps the app's data
scripts/ios-install.sh                            # signed with your Apple ID, on a connected iPad or iPhone
scripts/mac-install.sh                            # release build of the Mac app, into Applications
scripts/upstream-check.sh                         # Kinema changes to the adapted rules
(cd android && ./gradlew testDebugUnitTest lintDebug)  # every module
```

Judge speed on a TV with the release build only: a debug build is many times
slower. Check a screen's frame times with
`adb shell dumpsys gfxinfo com.yeshandev.kinematv`.

Both apps take their version from `filoraVersionName` and `filoraVersionCode` in
`android/gradle.properties`, and a release tag publishes both APKs.

## UI conventions

The rules below are the TV app's. The phone app follows the same spacing and
words, with touch targets of at least 44 dp and one main button per screen; it
has no focus handling to keep.

- **Spacing.** Buttons, chips and tabs in a row are `Spacing.buttons` (16 dp)
  apart. Never a number of its own.
- **Buttons.** Use `Button` and `OutlinedButton` from `ui/Buttons.kt`, not
  the ones in `androidx.tv.material3`, and give every `FilterChip`
  `scale = chipScale()`. They grow by `FOCUS_GROWTH` (1.04) when focused; the
  library's own 1.1 makes a wide button touch its neighbour. Check a row with
  its widest item focused.
- **One label per button.** Progress, time left and counts go beside or above
  a button, never inside it.
- **Focus.** Every screen says where focus starts. Up and Down go to an
  obvious target, using `focusRequester` and key handling where Compose's own
  search would land somewhere surprising (a tab that selects on focus, say).
- **Netflix-like playback UI.** Small, quiet overlays in a corner; the video
  stays visible.
- **Cost.** A full-screen image under scrolling content is drawn to an
  offscreen layer (`CompositingStrategy.Offscreen`). Work that touches the
  network never waits on the player or blocks a frame.
- **Words.** Plain, short, and the same name for a thing everywhere (*Watch
  credits*, *Next episode*).

### The Mac app

- **Share first.** A screen in `ios/Kinema` serves all three. `#if os(macOS)` is for
  what the Mac can't do or does differently; something larger goes in `ios/KinemaMac`.
  Build both schemes after changing a shared file.
- **iOS-only names.** `IOSNames.swift` gives the Mac its own version of SwiftUI names
  that exist only on iOS, so the shared screens need no `#if` for them.
- **Player keys** go through `PlayerCommand`. The menu lists them, but SwiftUI refreshes a
  menu's items only when it opens, so `MacPlayerInput` reads the keys itself.
- **Sheets** take `.macSheet(width:height:)`; a Mac sheet has no size of its own.
- **Rows** use `RowScroll`, which adds arrows for a mouse that can't scroll sideways.
- **Buttons.** The white main button is `.mainButton()`; the system's prominent style loses
  its contrast when the window is in the background.

## Privacy

- The debrid stream link stays in memory: never logged, put in a route or
  written to disk.
- Tokens are encrypted with an Android Keystore key and sent only to their
  own service.
- A new service gets only what it needs (IntroDB: IMDb ID, season, episode),
  and Settings says what is sent and can turn it off.
- Continue watching is shared with a home screen on the same TV (Foyer)
  through `ContinueProvider`, read-only, and only to apps signed with
  Filora's own key (a `signature` permission). It holds what the row shows
  and a `kinema://play/<id>?kind=…&s=…&e=…` link; `ResumeLink` parses that
  link and accepts nothing else.

## Backups

- One JSON file, the same for every app: `Backup.kt` in `android/shared` and
  `Backup.swift` in `ios/KinemaKit` write and read it, and both are tested
  with `android/shared/src/test/resources/backup.json`. Change them together.
- It holds `LibraryData` and the settings. Keys, sign-ins and stream links are
  never in it.
- Restoring adds to what is there: the watchlists are joined, and the newer
  progress of each film or episode counts. The settings are replaced.
- Give a new field a default, so older files still read. Raise `FORMAT` only
  when an older app would misread the file; it then asks for an update.

## Pull requests and releases

- Features go through a pull request; the builders run once the
  `trigger-pr-builder` label is on. Each builds only its own app: the Android
  builder runs when `android/` changes, the iPad, iPhone and Mac builder when `ios/` changes, so
  a pull request runs one, the other or both. Small fixes can go straight to
  `main`.
- Show UI changes with a short GIF, not a set of screenshots: record on the TV
  with `adb shell screenrecord --size 1280x720 /sdcard/k.mp4`, then
  `swift scripts/make-gif.swift k.mp4 docs/media/<name>.gif 720 8 <start> <end>`.
  Keep each under about 3 MB.
- `scripts/release.sh` builds the signed TV and phone APKs into `dist/`. Release notes list
  what changed for viewers and use the same GIFs.
- Releases come from annotated tags on `main`: `vX.Y.Z` (matching `filoraVersionName` in `android/gradle.properties`)
  publishes the TV and phone APKs, `ipad-vX.Y.Z` (matching `MARKETING_VERSION`) an unsigned
  iPad and iPhone `.ipa` that is never marked latest. Each tag's message is its notes.
- The site describes the app, not how it was tested: no device names or test
  notes.
