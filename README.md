# AirScroll v2.1 (versionCode 4)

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
| Hold a fist with the thumb tucked for 1.10 s | Back |
| Extend index, middle and ring with pinky curled for 1.15 s | Home |
| Hold a steady open hand for 1.55 s in either mode | Sleep or wake. Release before repeating |

The hold times include a 250 ms stationary period before the progress ring appears. Moving the palm or index fingertip resets the timer. Return to pointing between holds. Pinch starts below 0.30 palm lengths and releases above 0.44. A pre-pinch slows the pointer without locking it.

Sleep blocks actions while keeping the front camera active for wake detection. Change pose to cancel a charging action. Haptics indicate Android accepted the command. The receiving app determines the actual effect.

Higher **Hassasiyet** reduces the required flick distance. Increase **İmleç Yumuşatma** for steadier pointing or decrease it for quicker tracking. **Yatay Yönü Ters Çevir** changes cursor mirroring. Back, Home, two-finger scrolling, sleep and the diagnostic badge each have a separate switch.

## Performance and device checks

**CPU** is the default. Select **GPU** or **AUTO** to try GPU inference with CPU fallback on initialization failure. Changing the backend restarts the analyzer while leaving the camera bound. Check the actual backend in **GPU/CPU Durumu**.

CameraX requests 320 × 240 RGBA and the highest advertised front-camera AE range, preferring a fixed rate for equal maxima. The analyzer reuses the bitmap and strips row padding when needed. There is no software FPS limit. It accepts one inference at a time, skips incoming frames while busy and recovers after a missing callback at 1000 ms. The negotiated camera rate, lighting, driver behavior, thermal limits and processor speed still affect throughput.

Compare **Kamera FPS** (analyzer arrivals), **İşlenen FPS** (completed results) and **Ortalama çıkarım süresi** (submission to callback) over several seconds with the same lighting and pose. The corner badge shows the active mode, detected pose and processed FPS. A gap between the rates indicates that some camera frames did not produce results. Try both backends and choose the one with higher processed FPS and lower latency.

On a physical phone, test portrait and landscape. Two consecutive valid frames should acquire the hand. Brief loss up to 300 ms preserves pointer tracking but cancels a pending click or hold. Test quick pointing across the screen, a moving fist, a stationary fist, an interrupted pinch and sleep/wake. Verify the cursor disappears after 1.5 s without a hand and the camera indicator clears on pause.
