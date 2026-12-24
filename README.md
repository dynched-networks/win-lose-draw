# Win Lose Draw — drawing + TV mirror prototype

A family drawing game in the style of *Win, Lose or Draw*.

- **Phone / tablet app** (`app`): shows a word to draw, with Easy / Medium / Hard
  levels and a **New word** button. You draw with your finger, use **Erase**
  for the eraser, and **Undo** to remove the last stroke. Tap **Scan QR** to
  pair with the TV.
- **Android TV / Google TV app** (`tv`): shows a QR code while it waits, then
  shows the drawing live on the big screen so everyone else can guess. The TV
  never shows the word.

This is a **prototype** to test drawing and mirroring. It has no score keeping,
teams, timers or custom word packs yet.

## How the mirroring works

Both devices sit on the same Wi-Fi network.

- The TV is the host. It listens on TCP port `45678` and shows a QR code that
  holds its own address, for example `wldraw://192.168.1.20:45678`.
- On the phone, tap **Scan QR** and point the camera at the TV. The phone reads
  the address and connects to the TV. If the phone has no camera permission
  yet, Android asks for it the first time.
- The phone sends every pen stroke as a short JSON line. Points are stored as
  fractions of the canvas (0 to 1), so the TV can draw them at any screen size.
  The TV keeps the phone's canvas shape and adds bars at the sides, so the
  picture is never stretched.
- Every time the phone connects (first time, or after scanning again), it sends
  the canvas shape and all strokes drawn so far, so the TV catches up. **Clear**,
  **Undo** and the eraser on the phone also update the TV.
- If the connection drops, the TV shows its QR code again. Scan it on the phone
  and the drawing continues where it was.
- Only one phone at a time is supported. A new phone replaces the old one.

Messages go from the phone to the TV, one JSON object per line, UTF-8:

| Message | Meaning |
| --- | --- |
| `{"t":"hello","v":1,"aspect":0.75}` | Session start. `aspect` is the phone canvas width / height. |
| `{"t":"shape","aspect":1.3333}` | The phone canvas changed shape, for example after rotation. The TV keeps the drawing and only changes the picture area shape. |
| `{"t":"bg","c":"#FFFDF7"}` | Paper (background) color of the phone canvas. The TV fills the picture area with it and draws eraser strokes in it. |
| `{"t":"d","id":1,"x":0.1,"y":0.2,"c":"#1E88E5","w":0.012}` | Pen down. `c` is the color, `w` is the line width as a fraction of the canvas width. An eraser stroke adds `"e":true`. |
| `{"t":"m","id":1,"x":0.11,"y":0.21}` | Pen moved. |
| `{"t":"u","id":1}` | Pen up. |
| `{"t":"undo","id":1}` | Remove the most recent stroke (pen or eraser). |
| `{"t":"c"}` | Clear the drawing. |

An eraser stroke is a normal stroke with `"e":true` and a wider line (`w`
about `0.045`). The TV draws it in the current paper color, so eraser marks
still match the paper after the phone changes the background. `bg` is sent
before the strokes in the replay that a TV gets when the phone connects in the
middle of a drawing. **Undo** removes the last stroke of either kind.

## Build and install

### From GitHub Actions

The workflow `.github/workflows/android-build.yml` runs on every push to `main`,
every pull request, and on demand. It builds both debug APKs and uploads them as
the artifact **win-lose-draw-apks**:

- `app-debug.apk` — phone / tablet drawing app
- `tv-debug.apk` — TV viewer app

Open the workflow run, download the artifact, unzip it, then install the APKs.

Every green build on `main` publishes a GitHub Release by itself, with both
APKs attached. Its tag is the app version plus the workflow run number, for
example **v0.1.0-build.42**, and it is marked as a pre-release. This is how you
get a permanent download link without doing anything extra.

For a named version, push a version tag instead:

```bash
git tag v0.1.0
git push origin v0.1.0
```

That creates the full release **Win Lose Draw v0.1.0** (not a pre-release)
with the same two APKs attached. Pull requests and other branches build and
upload the workflow artifact only; they do not create releases.

Release APKs are debug builds signed with the Android debug key. That is fine
for family testing but not for store publishing.

The workflow runs on the self-hosted runner group `generic`. It sets up JDK 17
and, when the runner has no Android SDK, installs the SDK command-line tools
plus platform 35 and build-tools 35.0.0 into `$HOME/android-sdk`. To use an SDK
that is already on the runner, set `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) in the
runner environment.

### On your own computer

You need JDK 17 and the Android SDK (platform 35, build-tools 35.0.0). Point
`ANDROID_HOME` at the SDK, or create `local.properties` with `sdk.dir=...`.

```bash
./gradlew assembleDebug
```

The APKs are written to `app/build/outputs/apk/debug/app-debug.apk` and
`tv/build/outputs/apk/debug/tv-debug.apk`.

Install over USB with adb:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb connect <tv-ip-address>:5555    # if your TV allows adb over the network
adb install -r tv/build/outputs/apk/debug/tv-debug.apk
```

You can also copy the APKs to the devices and open them with a file manager
(you may need to allow "install unknown apps").

## How to play with the prototype

1. Connect the phone/tablet and the TV to the same Wi-Fi network. Avoid guest
   Wi-Fi or networks that block devices from talking to each other.
2. Open **Win Lose Draw TV** on the TV. It shows a QR code.
3. Open **Win Lose Draw** on the phone. Pick Easy, Medium or Hard. Each
   difficulty shows a random idea from a large pool (about 1,220 Easy, 790
   Medium and 1,050 Hard ideas). Tap **New word** until you like the word; no
   idea comes back until the whole pool was used. Choose a brush color and a
   pen size (Thin, Medium, Thick). Pick a paper color or tap **Invert** for a
   dark board. Use **Erase** to rub out and **Undo** to remove the last stroke.
   Only the drawer should see the phone.
4. Tap **Scan QR** on the phone and point it at the TV. The TV hides the QR
   code and the drawing appears as you draw. The phone badge changes to
   **TV connected**.
5. If the TV shows "not connected" or the connection drops, tap **Scan QR**
   again. The phone replays the whole drawing to the TV.

## Updates

Both apps have an update button: **Update app** on the phone and **Update** in
the bottom-right corner on the TV (move the remote focus to it). Tap it to
check GitHub Releases. If a newer build exists, the app asks you to confirm,
downloads the APK for that device (phone or TV) and opens the Android install
screen. Confirm the install to finish. On the first update, Android asks you
to allow installs from the app: allow it, then tap Update again.

The update check uses the public GitHub Releases of
`dynched-networks/win-lose-draw`, so the repository must be public and the
device needs internet access. Each release carries `update.json` with its
version code, and the app compares that with its own version code.

## Project layout

```
app/    Phone / tablet drawing app (Kotlin, Jetpack Compose)
  MainActivity.kt        screen: word, difficulty, colors, buttons, Scan QR
  PhoneDrawingView.kt    touch drawing canvas, keeps strokes for replay
  MirrorConnection.kt    TCP client: connects to the TV and sends strokes
  AppUpdater.kt          checks GitHub Releases, downloads the APK, opens install screen
  Pairing.kt             reads the TV address from a scanned QR code
  Protocol.kt            JSON line messages
  Words.kt               idea pools (Easy / Medium / Hard) and the random picker
  EasyWordsA.kt, EasyWordsB.kt, MediumWordsA.kt, MediumWordsB.kt,
  HardWordsA.kt, HardWordsB.kt   extra ideas for each pool
tv/     Android TV / Google TV viewer app (Kotlin, Android views)
  MainActivity.kt        QR pairing screen, receives and applies messages
  TvServer.kt            TCP server for the phone connection
  Pairing.kt             builds the QR content from the TV's Wi-Fi address
  QrCode.kt              makes the QR bitmap
  AppUpdater.kt          checks GitHub Releases, downloads the APK, opens install screen
  MirrorView.kt          draws the mirrored strokes
.github/workflows/android-build.yml   builds both APKs and uploads them
```

## Known limits of the prototype

- Needs a normal home Wi-Fi network where the phone and TV can reach each other.
- The phone needs a camera and camera permission to scan the QR code.
- The QR code only shares the TV's address. It is not a password, so someone
  else on the same Wi-Fi who knows the address could connect.
- One phone at a time. No line-width picker, no timer, no teams or scores.
- Words come from a fixed built-in list of about 3,000 ideas. There is no way
  to add your own ideas.
- In-app updates need the GitHub repository to be public and an internet
  connection. Android asks you to confirm each install.
- Android 17 will ask apps for a local network permission. This prototype
  targets Android 15 (SDK 35), which does not need it.
