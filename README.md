# Auracast Auto Connect

Android app that automatically joins whitelisted LE Audio headphones to your preferred Auracast broadcast. No root, no hidden APIs, no Tasker. Kotlin + Jetpack Compose.

Typical use: a TV with an Auracast transmitter (e.g. JBL Smart Tx). You unlock your phone, switch on your headphones, and a moment later they are listening to the TV. You never touch the Android audio-sharing screens yourself.

## Features

- **Whitelist** of headphones that may be joined. Other devices are never touched.
- **Preferred broadcast.** Found with a short (15 s) BLE scan, or pasted as an Auracast URI (`BLUETOOTH:UUID:184F;...;;`). The app never joins any other broadcast.
- **One-tap join** for a connected headset.
- **Auto join** when a whitelisted headset connects over LE Audio. It waits for the phone to be unlocked (up to 5 minutes), skips duplicate events, never runs two joins at once and retries once.
- **Shielded join.** A full-screen overlay hides the Settings screens while joining (~2 s). Afterwards you are returned to the app or home screen you came from.
- **Event log** in the app, also written to logcat (tag `AuracastAuto`) and shareable.

## How it works

Android has no public API for this. `BluetoothLeBroadcastAssistant` (`addSource()` etc.) is `@SystemApi` and requires `BLUETOOTH_PRIVILEGED`, so a regular app cannot call it.

The Android Settings app can, though, and it exposes an exported, permissionless entry point. It is the same one the camera uses when you scan an Auracast QR code:

```
action:  android.settings.AUDIO_STREAM_DIALOG   (package com.android.settings)
extra:   key_broadcast_metadata = "BLUETOOTH:UUID:184F;BN:<base64 name>;AT:..;AD:..;BI:..;AS:..;PI:..;;"
```

1. The app builds that URI from the broadcast's extended advertising. It reads Broadcast ID (`0x1852`), Public Broadcast features (`0x1856`) and Broadcast Name (AD type `0x30`), plus the advertising SID and PA interval. All of this comes from the public BLE scan API.
2. It launches the dialog. Settings shows "Listen to audio stream – *name* – [Cancel] [Listen]".
3. An `AccessibilityService` checks that the dialog names the configured broadcast, then taps **Listen**.
4. Settings finds the source and calls `addSource()` on the headset itself, as the system app.
5. The service waits until the stream reaches its final state, then the app returns you to where you were.

The audio goes straight from the transmitter to the headphones. The phone only acts as Broadcast Assistant, and Bluetooth can even be switched off afterwards.

## Requirements

- Android 16 or later (API 36) with Auracast audio sharing available. Developed and tested on a Pixel 9 Pro running Android 17.
- LE Audio headphones that can receive broadcasts (BASS). Tested with a Sony WH-CH530.
- An Auracast transmitter. Tested with a JBL Smart Tx.
- Android Studio with Android Gradle Plugin 9.5 and SDK Platform 37.2. The project builds with Gradle 9.9.4 via the wrapper.

## Build and install

1. Enable *Developer options* (tap *Build number* 7×) and *USB debugging* or *Wireless debugging* on the phone.
2. Open this folder in Android Studio and let Gradle sync.
3. Run the `app` configuration on your device, or run `./gradlew installDebug`.

Unit tests: `./gradlew testDebugUnitTest`.

## Setup on the phone

1. Open the app and grant the Bluetooth permissions.
2. **Headphones** tab: turn on the whitelist switch for your headset. It should show *Connected via LE Audio*; if it shows *classic*, enable LE Audio for it in Android's Bluetooth device settings.
3. **Broadcast** tab: tap **Search**, then tap your transmitter and choose **Set**.
4. Enable the accessibility service: Settings > Accessibility > Downloaded apps > **Auracast Auto Connect**. If it is greyed out, open App info > ⋮ > *Allow restricted settings* first.
5. Optionally turn on **Auto connect**. *Shield joining* and *Return to previous screen* are on by default.

## Architecture

```
ui/              Compose screens + MainViewModel (MVVM)
bluetooth/       HeadsetRepository – bonded/connected devices, LE Audio state, connection events
broadcast/       AuracastBroadcast, BroadcastScanner (BLE), BroadcastQrCodec, AdvertisementParser
data/            SettingsRepository (DataStore) – whitelist, preferred broadcast, switches
auracast/        AuracastConnectionController (interface) + AccessibilityAuracastController
accessibility/   AuracastAccessibilityService (thin), SettingsUiDriver, SettingsUiStrings,
                 ShieldOverlay, ForegroundTracker
automation/      JoinCoordinator (rules, mutex, cooldown, per-device state), AutoJoinTrigger
log/             EventLog
```

How to join is isolated behind `AuracastConnectionController`. Adding a `NativeAuracastController` (if Android ever exposes a public API) or an `ExternalBleAuracastController` means one new class and one line in `AppContainer`.

## Known limitations

- **The phone must be unlocked.** Settings does not show over the lock screen, and an app cannot dismiss a secure keyguard. Auto join waits for the unlock instead.
- **Settings UI dependency.** The view IDs and texts of the Settings dialog and stream page are in `SettingsUiStrings` (English and Dutch). A future Android update may change them. On the Pixel, a playing stream shows the transmitter's program info rather than "Listening now"; the app handles both.
- **Multiple headsets.** Outside "audio sharing" mode, Settings picks the target sink itself (the first LE Audio device). Joining several headsets reliably is not yet verified.
- **Google Play.** Using an AccessibilityService for non-accessibility purposes is restricted by Play policy. This app is meant for personal use (sideloaded).

## Roadmap

- [x] Phase 1 – devices, whitelist, manual trigger
- [x] Phase 2 – accessibility automation via the Settings dialog
- [x] Phase 3 – auto join on headset connect
- [ ] Phase 4 – multiple headsets (up to four)
- [ ] Phase 5 – Quick Settings tile, status overview, "Silent Cinema" mode

## Debugging

```bash
adb logcat -s AuracastAuto AudioStreamConfirmDialog AudioStreamConfirmDialogActivity \
  AudioStreamsProgressCategoryController AudioStreamsHelper BtLeBroadcastMetadataExt
```

Manually test the Settings entry point without the app:

```bash
adb shell am start -a android.settings.AUDIO_STREAM_DIALOG -p com.android.settings \
  --es key_broadcast_metadata "'BLUETOOTH:UUID:184F;BN:...;;'"
```

Background research (Dutch): [docs/HAALBAARHEID.md](docs/HAALBAARHEID.md).
