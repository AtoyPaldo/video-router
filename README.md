# Video Router

Mirror your Android screen to a PC browser over your phone’s Wi-Fi hotspot. The phone serves the viewer, so you can stream without internet access, an account or a desktop app.

**[Download the Android APK](https://github.com/AtoyPaldo/video-router/releases/download/v1.0/Video-Router-1.0-Glass.apk)** · [Download the 24-second demo](https://github.com/AtoyPaldo/video-router/releases/download/v1.0/Video-Router-Demo.mp4) · [User guide](docs/guide.md) · [Checksums](downloads/v1.0/SHA256SUMS.txt)

[Version 1.0](https://github.com/AtoyPaldo/video-router/releases/tag/v1.0) · Android 8+ · Created by [@AtoyPaldo](https://github.com/AtoyPaldo) · [MIT](LICENSE)

![The Android broadcast button and desktop pairing page](docs/preview.png)

## Mirror your screen

1. Install the APK on your phone. Turn on a password-protected hotspot and connect only your PC.
2. Open **Video Router**. Pick **Stream quality** and turn on **Device audio** if you want sound. Leave **PC touch** off for your first session.
3. Tap **Start broadcast** and approve **Entire screen** in Android.
4. In Chrome or Edge on the PC, open the address shown on your phone. On Windows, the optional [Open-VideoRouter.cmd](https://github.com/AtoyPaldo/video-router/releases/download/v1.0/Open-VideoRouter.cmd) finds the hotspot address for you. [View the launcher code](Open-VideoRouter.cmd).
5. Enter the six-digit code and select **Connect**. Select **Sound off** to unmute or **Fullscreen** to expand the picture. Tap **Stop broadcast** on the phone to end the session.

> **Use a private hotspot.** The pairing code limits access, but the stream and controls travel over unencrypted HTTP and WebSocket connections. Keep other devices off the network, hide sensitive notifications and never forward port 8080.

## See the PC viewer

![The viewer changes from portrait to landscape and then fullscreen](docs/receiver.gif)

[Pairing](docs/pairing.png) · [Portrait](docs/portrait.png) · [Landscape](docs/landscape.png) · [Fullscreen](docs/expanded.png)

Playwright recorded Chromium receiving a synthetic H.264 motion test from Video Router’s local server. The phone setup screen was rendered with Robolectric. The source frame rate in the clip is a test setting. Actual playback depends on your phone, network and PC.

## Choose a stream mode

| Mode | When to use it |
| --- | --- |
| Max FPS | Prioritize motion and choose the largest supported size at that rate. |
| Max Detail | Prioritize resolution and then frame rate. |
| Balanced | Target 30 fps with a 1280 px long edge. |
| Detail | Target 30 fps with a 1920 px long edge. |
| Saver | Reduce bandwidth with a 960 px long edge. |
| Compatibility | Send JPEG frames at up to 10 fps without audio. |

H.264 streaming adapts to network congestion. Device audio uses AAC and requires Android 10 or later and an app that allows playback capture. Protected screens may appear black. If the connection drops, the viewer retries automatically. A new broadcast requires a new code.

## Optional PC touch

You can tap, hold and drag with one pointer. Enable **PC touch** on the phone before sharing the entire screen. The optional Android Accessibility service can perform gestures across other apps. It does not request access to window contents.

After pairing, select **Request touch** on the PC. Check the PC address and compare the four-digit approval code on both screens before tapping **Allow PC touch**. Use **Revoke PC touch** on the phone to stop control while keeping the video running. If Android blocks the service, you can still mirror in view-only mode.

[Setup, limitations and troubleshooting](docs/guide.md#pc-touch-setup)

## Build from source

Open the folder containing `settings.gradle` in Android Studio with JDK 17 and Android SDK Platform 35. The included wrapper uses Gradle 8.9. The first sync needs internet access.

On Windows, run the following command from the project root.

```powershell
.\gradlew.bat :app:assembleDebug
```

On macOS or Linux, run `./gradlew :app:assembleDebug`. The APK appears at `app/build/outputs/apk/debug/app-debug.apk`.

The default build uses `com.videorouter.local`. The signed download uses `com.videorouter.local.titanium`, so it can coexist with the original debug build. Append `-PsideBySide=true` to use the download’s package name. Android requires matching signing certificates for an in-place update. Signing keys are excluded from this repository.

## Development and testing

The [Android sender](app/src/main/java/com/videorouter/local) uses MediaProjection and MediaCodec. Its local HTTP server delivers fragmented MP4 to the [browser viewer](app/src/main/assets/receiver.html). All graphics and fonts load locally.

Use Python 3, JDK 17, FFmpeg, FFprobe and Node.js 20 or later to run the tests.

```sh
python tests/check.py
node tests/viewer.cjs
```

The tests cover stream decoding, bitrate selection, pairing, reconnection, touch approval and simulated gestures. See the [validation notes](docs/guide.md#validation-included) for details.

[Report an issue](https://github.com/AtoyPaldo/video-router/issues/new). Include your phone model, Android version, browser and stream mode. Remove pairing codes, cookies, network addresses and personal content before sharing logs or screenshots.

## License

Video Router is available under the [MIT License](LICENSE). DM Sans is distributed under the [SIL Open Font License](DM-Sans-OFL.txt). The Gradle wrapper retains its Apache 2.0 license.
