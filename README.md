# Win Lose Draw — drawing + TV mirror prototype

A family drawing game in the style of *Win, Lose or Draw*.

- **Phone / tablet app** (`app`): shows a word to draw, with Easy / Medium / Hard
  levels and a **Next idea** button. You draw with your finger, use **Erase**
  for the eraser, and **Undo** to remove the last stroke.
- **Android TV / Google TV app** (`tv`): shows the drawing live on the big
  screen so everyone else can guess. The TV never shows the word.

This is a **prototype** to test drawing and mirroring. It has no score keeping,
teams, timers or word packs yet.

## How the mirroring works

Both devices sit on the same Wi-Fi network.

- The phone runs a small TCP server on port `45678` and announces itself on the
  local network with network service discovery (mDNS, service `_wldraw._tcp.`).
- The TV app finds the phone automatically. If that does not work, type the
  phone's address (shown at the bottom of the drawing app) into the TV app.
- The phone sends every pen stroke as a short JSON line. Points are stored as
  fractions of the canvas (0 to 1), so the TV can draw them at any screen size.
  The TV keeps the phone's canvas shape and adds bars at the sides, so the
  picture is never stretched.
- A TV that connects in the middle of a drawing gets the strokes so far, so it
  catches up. **Clear** on the phone also clears the TV.

Messages, one per line:

| Message | Meaning |
| --- | --- |
| `{"t":"hello","v":1,"aspect":0.75}` | Session start. `aspect` is the phone canvas width / height. |
| `{"t":"shape","aspect":1.3333}` | The phone canvas changed shape, for example after rotation. The TV keeps the drawing and only changes the picture area shape. |
| `{"t":"d","id":1,"x":0.1,"y":0.2,"c":"#1E88E5","w":0.012}` | Pen down. `c` is the color, `w` is the line width as a fraction of the canvas width. |
| `{"t":"m","id":1,"x":0.11,"y":0.21}` | Pen moved. |
| `{"t":"u","id":1}` | Pen up. |
| `{"t":"undo","id":1}` | Remove the most recent stroke (pen or eraser). |
| `{"t":"c"}` | Clear the drawing. |

An eraser stroke is a normal stroke with color `#FFFDF7` (the paper color) and a
wider line (`w` about `0.045`). The TV draws it like any other stroke, so the
eraser and **Undo** work the same way as the pen, including in the replay that
a TV gets when it connects in the middle of a drawing. **Undo** removes the
last stroke of either kind.

Only one TV at a time is supported for now.

## Build and install

### From GitHub Actions

The workflow `.github/workflows/android-build.yml` runs on every push to `main`,
every pull request, and on demand. It builds both debug APKs and uploads them as
the artifact **win-lose-draw-apks**:

- `app-debug.apk` — phone / tablet drawing app
- `tv-debug.apk` — TV viewer app

Open the workflow run, download the artifact, unzip it, then install the APKs.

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
2. Open **Win Lose Draw TV** on the TV. It shows "Looking for a drawing phone…".
3. Open **Win Lose Draw** on the phone. Pick Easy, Medium or Hard and tap
   **Next idea** until you like the word. Use **Erase** to rub out and **Undo**
   to remove the last stroke. Only the drawer should see the phone.
4. The TV connects by itself and the drawing appears as you draw. The phone
   badge changes to **TV connected**.
5. If the TV does not connect on its own, read the address at the bottom of the
   phone screen (for example `IP 192.168.1.50:45678`), type `192.168.1.50` into
   the TV app and press **Connect**.

## Project layout

```
app/    Phone / tablet drawing app (Kotlin, Jetpack Compose)
  MainActivity.kt        screen: word, difficulty, colors, buttons, TV status
  PhoneDrawingView.kt    touch drawing canvas, keeps strokes for replay
  MirrorServer.kt        TCP server + mDNS announcement
  Protocol.kt            JSON line messages
  Words.kt               built-in word list for Easy / Medium / Hard
tv/     Android TV / Google TV viewer app (Kotlin, Android views)
  MainActivity.kt        connect screen, receives and applies messages
  TvDiscovery.kt         finds the phone with mDNS
  MirrorClient.kt        TCP client
  MirrorView.kt          draws the mirrored strokes
.github/workflows/android-build.yml   builds both APKs and uploads them
```

## Known limits of the prototype

- Needs a normal home Wi-Fi network where the phone and TV can reach each other.
- One TV at a time. No password or pairing, so anyone on the network could
  connect.
- No line-width picker, no timer, no teams or scores.
- Words come from a fixed built-in list.
- Android 17 will ask apps for a local network permission. This prototype
  targets Android 15 (SDK 35), which does not need it.
