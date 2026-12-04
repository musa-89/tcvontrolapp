# TV Remote (Hisense Google TV / Android TV)

An Android phone remote for Hisense TVs that run **Google TV or Android TV**.
It talks to the TV over Wi-Fi with the same protocol as Google's own TV remote
(Android TV Remote v2), so nothing has to be installed or enabled on the TV.

## Features

- Finds TVs on the Wi-Fi automatically, or connect by IP address
- One-time pairing with the 6-character code the TV shows
- Power: tap for standby, **hold** for the TV's power-off menu (like holding the real remote's button)
- Home: tap for home, **hold** for the Google TV dashboard
- Input, Settings and Menu go through the phone's **IR blaster** (Hisense NEC codes), because the
  Wi-Fi protocol doesn't carry these keys. Point the top of the phone at the TV.
  Power also falls back to IR when the TV is in deep standby and doesn't answer on Wi-Fi.
- D-pad + OK, Back
- Volume and Channel rockers (hold to repeat), Mute
- Play/Pause, Rewind, Fast-forward, Previous, Next
- Number pad (pops up from the bottom), Guide, Info, Subtitles, TV Search
- The remote scales to fit the whole screen, no scrolling
- **Keyboard**: type on the phone and the letters appear live in the TV's search box
  (backspace, clear, Search/Enter and arrow keys included). It opens by itself when a text box is selected on the TV.
- App shortcuts: YouTube, Netflix, Prime Video, Disney+ (edit `APP_SHORTCUTS` in `RemoteScreen.kt`)
- Shows connection state, power state and volume; reconnects when you return to the app
- Remembers paired TVs; the TV's certificate is pinned after the first connection

## Build the APK

**Android Studio** (Ladybug or newer): *File › Open* this folder, wait for Gradle sync, then
*Build › Build App Bundle(s) / APK(s) › Build APK(s)*. Or plug in the phone with USB debugging on and press Run.

**Command line** (JDK 17 + Android SDK): `./gradlew assembleDebug`
→ `app/build/outputs/apk/debug/app-debug.apk`

**Without Android Studio**: push the folder to a GitHub repository. The included workflow
(`.github/workflows/build-apk.yml`) builds the APK; download it from the run's *Artifacts*.

Installing on a Redmi/Xiaomi phone: allow *Install unknown apps* for the app you open the APK with
(Files, Chrome or Telegram).

## First use

1. Phone and TV on the same Wi-Fi, TV turned on.
2. Open the app, tap your TV in the list (or type its IP:
   TV *Settings › Network & Internet › your network*).
3. The TV shows a code. Type it in the app and tap **Pair**.

To type a search: open YouTube/Google TV search on the TV, select the search box, tap the blue keyboard button.

## Troubleshooting

- **TV not found**: type the IP manually. Some routers block device discovery ("AP/client isolation").
- **"The TV didn't accept this phone"**: tap *Pair again* (happens after a TV reset, or if you removed the phone on the TV).
- **Power on doesn't work**: on the TV enable network standby / *Wake on Wi-Fi* (wording varies by model:
  *Settings › System › Power & energy*). Otherwise a fully-off TV can't hear the phone.
- **Hisense VIDAA or Roku models** use different protocols and won't work with this app.

## IR codes

`ir/IrBlaster.kt` holds the Hisense Google TV codes (NEC, address `0x04`): Power `0x08`, Input `0x0B`,
Settings `0xE4`, Menu `0x43`. If a key does nothing on your model, change the code there.

## Project layout

```
app/src/main/java/com/bluedesign/tvremote/
  atv/            protocol (pure Kotlin, no Android dependencies)
    Proto.kt            small protobuf codec + length-prefixed framing
    ClientIdentity.kt   RSA key + self-signed certificate for the phone
    Tls.kt              TLS with client certificate, TV certificate pinning
    PairingSession.kt   pairing on port 6467 (code → SHA-256 secret)
    RemoteSession.kt    remote on port 6466: keys, text, app links, ping, volume/power events
  ir/             IR blaster: NEC patterns and Hisense codes
  data/           saved TVs (SharedPreferences) and mDNS discovery (_androidtvremote2._tcp)
  ui/             Jetpack Compose screens: devices, pairing, remote, keyboard
  RemoteViewModel.kt  state and connection handling
```

The protocol code was tested against a simulated TV built from the reference
`polo.proto` / `remotemessage.proto` definitions (pairing, wrong code, keys, text, app links, pinning).
