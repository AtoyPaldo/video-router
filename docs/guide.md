# Video Router user guide

[Back to the project](../README.md)

## On your phone

Tap **?** to see connection instructions. **Stream quality** opens all six presets. **Max FPS** and **Max Detail** select settings automatically. **Compatibility** turns off audio for that mode. PC touch starts off and needs separate approval.

On supported phones, tilting the phone shifts the highlight on the glass logo and broadcast button. Motion pauses while broadcasting or while the app is in the background. Disable animations in Android settings to keep the surface still. Button feedback follows the phone’s haptic settings.

## Connect a viewer

1. Enable a private, password-protected hotspot. Connect only your PC. Turn on Android auto-rotate. Start with **Max FPS**. Set the phone to its highest available refresh rate before testing. Enable **Device audio** if you want sound. On Android 10+ the microphone permission prompt covers playback capture. Video Router never selects the microphone as an audio source. If denied, you can still stream video.
2. Tap **Start broadcast**, choose **Entire screen** and approve. The phone will display a six-digit pairing code. Android asks for screen-sharing consent at each new broadcast.
3. On Windows double-click **Open-VideoRouter.cmd**. It uses built-in PowerShell to find the IPv4 gateway of the active Wi-Fi adapter and opens your default browser. If there are multiple adapters or detection fails, run `ipconfig` and use the Wi-Fi **Default Gateway**. For example, if that gateway is 192.168.43.1 enter `http://192.168.43.1:8080/` in Chrome or Edge. Keep the http prefix. The actual address may be different. The PC's own IPv4 address will not work.
4. Enter the code on the PC and select **Connect**. When a viewer connects, the phone hides the code and shows the viewer address. Click **Sound off** to enable audio. Click **Fullscreen** once or double-click the picture. The controls hide after inactivity. Move the mouse to bring them back. **Fit** shows every pixel with possible borders. **Fill screen** crops edges to match your monitor.
5. Rotate a landscape-capable app. Expect a brief pause while the encoder changes dimensions. Rotation follows the displayed content, so portrait-only apps stay portrait. The browser cannot enter fullscreen on its own without an initial user action.
6. Bookmark the root URL. The viewer retries automatically after interruptions at the same address. If the phone changes its IP, rerun the same launcher. Stopping and starting the broadcast invalidates the cookie and creates a fresh code. Use one H.264 viewer tab at a time. Tap **Stop broadcast** when done.

## PC touch setup

PC touch is optional and starts off. Video Router works as a viewer without Accessibility. This feature sends one finger's gestures to the unlocked phone, including other apps, so only use it with your own PC on a private hotspot. Do not use it for passwords, payments or permission prompts.

1. In Video Router, turn on **PC touch** before starting your broadcast. On the first use choose **Open settings**, find **Video Router PC Touch** under Android Accessibility (sometimes under downloaded or installed apps), review the permission and enable it if you agree. Return to Video Router and check that **PC touch** is on. If your device blocks this service, keep using view-only mode. The service only requests gesture capability, with window-content access disabled.
2. Select **Start broadcast** and approve the **entire screen**. PC touch targets the default display. Single-app capture is unsupported. On Android 14+ the app requests whole-display capture when PC touch is enabled.
3. Connect the PC to the hotspot, run **Open-VideoRouter.cmd**, and enter the usual six-digit pairing PIN. Refresh the browser if it still shows an older viewer.
4. In the PC viewer click **Request touch**. Keep Video Router open on the phone. Compare the new four-digit number on both screens and check the requesting PC's IP address. Tap **Allow PC touch** on the phone if both match. This second code is for comparison only. Requests expire after 45 seconds.
5. Try Calculator first. Click a digit, hold a button and try dragging a slider in a non-sensitive app. Check both portrait and landscape. For games, test outside a competitive match first.

| PC input | Phone action |
| --- | --- |
| Left click or touchscreen tap | One finger tap |
| Hold the left mouse button | Long press, including stationary holds |
| Hold and move | Drag or swipe in real time |
| Mouse wheel | Vertical swipe |
| T or click Touch on | End the control connection |
| F or Fullscreen | Toggle fullscreen |

Double-click toggles fullscreen only when control is off. During control, two clicks can reach the phone as two taps. Move to the top edge of fullscreen to reveal the toolbar. Fit ignores black bars. Fill maps the visible crop. Release the button before changing orientation or view mode.

**Stop control.** Tap **Revoke PC touch** in the phone app, use **Revoke touch** on the broadcast notification if visible, or stop the broadcast. Locking or turning off the phone screen revokes control. Losing the control connection requires a fresh approval. Hiding the browser tab closes the control channel. A short video-only restart during rotation can preserve approval while dropping old pointer positions. Turn off Video Router PC Touch in Android Accessibility if you no longer want the service enabled. Stopping a broadcast ends the session but leaves Android's service setting unchanged.

**Limits.** One remote finger at a time. No simultaneous joystick and fire, keyboard mapping, text input or pinch gestures. Android can cancel a physical gesture when the PC sends one, so avoid touching the phone and using the PC at the same time. Some games or system screens may ignore accessibility gestures. Game rules can vary. Network and screen capture delay still apply. The local HTTP and WebSocket links are unencrypted. Never forward the port or allow untrusted clients on your hotspot.

**Troubleshooting.** If the PC button says **View only**, stop the broadcast, check that the Android service is connected and turn on the PC touch switch before starting again. If the code expires or a connection drops, click **Request touch** again. If taps are offset, use Entire screen on the primary display, Fit and normal Android magnification. Wait for the new video after rotation. If input stops during gaming, check the phone's service status, then revoke and request again.

## Maximum performance

**Max FPS** is the default on first use. It targets the fastest frame rate supported by the phone display at its current physical resolution and the AVC encoder, then picks the largest supported capture size at that rate. **Max Detail** reverses those priorities. Both use the full captured size when both maxima can be reached together. Neither upscales or interpolates video. Changing quality requires stopping and restarting the broadcast.

For example, with a 1080 × 2400 source and a hypothetical encoder that accepts 120 fps only up to a 1920-pixel long edge, Max FPS could choose 864 × 1920 at 120 fps. Max Detail could choose 1080 × 2400 at 60 fps. These are examples, not benchmarks for your device.

Auto modes probe Android's regular surface-input H.264 encoders, prefer hardware, and honor reported alignment, frame size/rate and bitrate ranges. Video bitrate initially targets about 0.115 bits per pixel per frame within the encoder's limits, with a nominal 1.5 Mbps minimum. The sender lowers the target if the network queue grows, then raises it after the queue clears. Persistent congestion at the minimum can trigger a lower-bandwidth profile. A failed encoder configuration or startup with no frames triggers retries. If capability discovery fails, the 30 fps presets and JPEG mode remain available.

The phone shows target fps, encoder output fps and requested bitrate. The browser estimates playback fps by subtracting dropped frames from the total, with drops shown per reporting interval. Monitor refresh, the Android screen capture path, source app frame rate, Wi-Fi capacity, thermal limits and PC decoding can all reduce the visible rate. Static screens are poor benchmarks. A high refresh panel does not guarantee equally fast screen capture. Prefer a nearby 5 GHz hotspot if your devices support it. If sustained performance falls, compare with Balanced. Stop if the phone gets unusually hot.

## Quality

| Mode | Longest edge | Video bitrate target | Motion target |
| --- | ---: | ---: | ---: |
| Max FPS | Largest at the fastest rate | Adaptive | Display and codec limit |
| Max Detail | Largest supported capture | Adaptive | Fastest at that size |
| Saver | 960 px | 2.2 Mbps | 30 fps |
| Balanced | 1280 px | 4 Mbps | 30 fps |
| Detail | 1920 px | 7 Mbps | 30 fps |
| Compatibility | 960 px | JPEG quality 70 | Up to 10 fps, video only |

The app preserves the phone's aspect ratio approximately. Auto modes follow codec alignment. Fixed H.264 presets use 16-pixel alignment. On a 20:9 phone, 1920 long-edge is about 1920 × 864, not 1920 × 1080. The app requests a surface encoder using Android MediaCodec. Hardware acceleration depends on the device. The screen may produce fewer frames when static. Android 8 and 9 have no playback capture and may exceed the frame-rate target. Detail can fall back to Balanced and then to compatibility mode on encoder failure.

The app sends H.264 and optional 48 kHz stereo AAC-LC in fragmented MP4 over local HTTP to a Media Source Extensions player. The player keeps a short buffer and seeks forward if it falls behind. This version prioritizes browser compatibility and has no measured end-to-end delay on your device. This is not WebRTC. Audio and video start at the first delivered keyframe and use separate media clocks. Check long sessions for drift.

## Checks and troubleshooting

- **First benchmark** — scroll quickly for 15 seconds and check both FPS readouts. Test a local, unprotected clip with clear speech. Compare with the phone, rotate twice, then temporarily disconnect and reconnect the PC Wi-Fi without stopping the broadcast.
- **No picture** — confirm one viewer tab, try Chrome or Edge, then stop and restart with Compatibility mode. If that works, try Balanced without audio. If the server shows an error, record the exact text. Android Studio Logcat tag is VideoRouter.
- **No sound** — check the phone switch, recording permission, browser sound button and Windows output. Test another app. Source apps can opt out of Android playback capture. Calls and protected content are outside the supported use case. Secure surfaces can appear black.
- **Connection refused** — check that the broadcast is active, the PC uses the phone hotspot, and the correct Wi-Fi gateway is in the URL. Rerun the launcher after hotspot restarts. Keep the hotspot on, close other viewer tabs and avoid VPN routes that interfere with local traffic.
- **Rotation / stalls** — use Entire screen, enable auto-rotate and try an app that rotates locally. A stopped Android projection requires fresh approval. If the phone heats up or playback falls behind, try Saver.
- **Privacy** — the server listens on IPv4 port 8080 on all phone interfaces and accepts private IPv4 or loopback clients. The pairing code is rate-limited, and the viewer cookie expires when the broadcast stops. HTTP is unencrypted. Use a private hotspot, disconnect other networks and clients, keep the code private, hide notifications and never forward the port. PC input requires a separate phone approval.
- **Rollback** — preserve your old source and APK before upgrading. Android may reject installing an older version over a newer version. Removing the upgraded app to reinstall an old one clears its saved preferences.

## Validation included

Local tests compile the portable Java planner, adaptive bitrate logic, server, MP4 writer and session code. Test clips cover 720 × 1280 and 1280 × 720 at 30 fps with and without audio, plus 1080 × 2400 at 120 fps, 1920 × 1080 at 144 fps and 3840 × 2160 at 60 fps with stereo AAC. Tests compare decoded hashes and verify stream timing through a loopback HTTP connection. Synthetic media checks do not measure real-time Android encoding or browser throughput. Run `python tests/check.py` with a JDK 17+, FFmpeg, FFprobe and Python 3. Run `node tests/viewer.cjs` with Node 20+ for simulated browser control tests. The loopback control test uses real sockets with a simulated gesture target. It checks pairing, origin, approval, motion ordering, lock, stale layout and revocation. The simulated browser test covers cropped and letterboxed coordinate mapping, clicks, holds, wheel, drag cancellation and rotation. Neither test requires an Android device.

## References

- [Android Accessibility gesture dispatch](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#dispatchGesture(android.accessibilityservice.GestureDescription,%20android.accessibilityservice.AccessibilityService.GestureResultCallback,%20android.os.Handler))
- [Android continued gesture strokes](https://developer.android.com/reference/android/accessibilityservice/GestureDescription.StrokeDescription)
- [WebSocket protocol](https://www.rfc-editor.org/rfc/rfc6455)
- [Android media projection and resizing](https://developer.android.com/media/grow/media-projection)
- [Android playback capture policies](https://developer.android.com/media/platform/av-capture)
- [Android MediaCodec](https://developer.android.com/reference/android/media/MediaCodec)
- [Media Source Extensions MP4 byte stream format](https://www.w3.org/TR/mse-byte-stream-format-isobmff/)
- [Browser fullscreen activation](https://developer.mozilla.org/en-US/docs/Web/API/Element/requestFullscreen)
- [Android codec capability limits](https://developer.android.com/reference/android/media/MediaCodecInfo.VideoCapabilities)
- [Android display modes](https://developer.android.com/reference/android/view/Display)
