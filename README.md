# AirScroll v2.0

Android 8.0+ • Kotlin • com.airscroll.app

AirScroll uses hand gestures to control a pointer, click, scroll and navigate. The camera runs in a foreground service started from the visible dashboard. Processing stays on the device. The app requests no Internet permission, saves no camera images, and uses accessibility window access to read only the root package name. It does not inspect child nodes or screen text.

## Build on GitHub

Use this directory as the repository root, including the hidden .github folder. Push, open a pull request, or manually run **Build AirScroll** under Actions. Download **AirScroll-debug-apk** from the successful run and extract **app-debug.apk**. The workflow downloads and verifies the pinned model before building. There is no Gradle wrapper.

## Local build

Use JDK 17, Gradle 8.7 on PATH, and an Android SDK with platform 35 and build tools 34.0.0. Set ANDROID_HOME or configure sdk.dir in a local.properties file. From this directory in Bash or Git Bash run

```sh
mkdir -p app/src/main/assets
curl -fL --retry 3 -o app/src/main/assets/hand_landmarker.task https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task
echo "fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1  app/src/main/assets/hand_landmarker.task" | sha256sum -c -
gradle assembleDebug
gradle testDebugUnitTest lintDebug
```

The APK is written to app/build/outputs/apk/debug/app-debug.apk. Keep downloaded assets and build products out of source control. Use a physical Android phone with a front camera. The pinned MediaPipe AAR supplies arm64-v8a, armeabi-v7a and x86 libraries. An x86_64-only emulator is unsuitable.

## Device walkthrough

1. Open AirScroll and grant **Kamera İzni**. Enable **Erişilebilirlik Servisi** for AirScroll in Android settings. This lets AirScroll issue touch gestures. Enable it only if you trust the build.
2. Allow **Bildirim İzni** to see pause, resume and stop controls. Battery optimization exemption is optional. **Pil Optimizasyonu Kapat** opens Android’s optimization list.
3. Choose **Otomatik**, **İmleç** or **Kaydırma** and tap **Servisi Başlat**. Verify the live delegate, FPS, active package and hand indicator. Try the cursor on a harmless screen before switching apps. The accessibility overlay passes touches through.
4. Use **Duraklat** in the notification to release the camera. **Devam Et** starts it again. **Durdur** ends the session. Disable accessibility access in Android settings when no longer needed.

## Modes and gestures

Automatic mode selects scrolling throughout the supported Instagram, TikTok and YouTube packages, including Lite variants. All other apps use the cursor. Cursor mode works everywhere. Scroll mode obeys the package filter switch. Package checks use the active application window, active root and last observed app in that order. The cached result can be stale during overlays or split screen.

| Gesture | Result |
| --- | --- |
| Vertical palm flick in scroll mode | Next or previous video |
| Point with the index finger | Move the mirrored cursor. The central 68% maps to the whole screen |
| Pinch thumb and index, then release | Tap the anchored position |
| Hold the pinch for 550 ms | Long press once |
| Extend index and middle, curl ring and pinky, then flick | Scroll in cursor mode |
| Hold a fist for 700 ms | Back |
| Extend index, middle and ring for 800 ms | Home |
| Hold a steady open hand for 1100 ms in either mode | Sleep or wake. Release before repeating |

Sleep blocks actions while keeping the front camera active for wake detection. Change pose to cancel a charging action. Haptics indicate Android accepted the command. The receiving app determines the actual effect.

Higher **Hassasiyet** reduces the required flick distance. Increase **İmleç Yumuşatma** for steadier pointing or decrease it for quicker tracking. **Yatay Yönü Ters Çevir** changes cursor mirroring. The badge and sleep gesture can be disabled independently.

## Performance and device checks

CameraX requests 320 × 240 RGBA, keeps the latest frame and negotiates the actual resolution. MediaPipe tries GPU first and falls back to CPU on initialization failure. The analyzer reuses its bitmap, image wrapper, rotation options, landmark coordinates and motion samples. It accepts one inference at a time and spaces submissions at least 30 ms apart. CameraX and MediaPipe can still allocate internal buffers and result objects. Hardware, lighting and thermal limits determine actual throughput.

Test on a physical phone in portrait and landscape. Check for no input with an empty frame, partial hand, abrupt jump or cancelled hold. Verify that a hand returning after loss needs three valid frames, the cursor disappears after 1.5 seconds, sleep blocks clicks and navigation, and the camera indicator clears on pause. Compare the live frame rate and Android Studio allocation profile on both delegate paths.
