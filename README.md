# AirScroll

Android 8.0+ • Kotlin • com.airscroll.app

AirScroll maps fast vertical hand movements to accessibility swipes. The camera runs in a foreground service started from the visible dashboard. Processing stays on the device. The app requests no Internet permission, saves no camera images, and does not retrieve accessibility window content.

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
3. Return to AirScroll and tap **Servisi Başlat**. Keep your hand in view and check **El algılandı mı** and **Anlık FPS**. A quick upward movement should show **Yukarı ↑** without scrolling the dashboard under the default filter.
4. Open Reels, TikTok or Shorts. Move your hand up about a quarter of the camera frame in under 300 ms. Lower it during the 1.3 second cooldown. After the cooldown, try a downward motion. **Yönü Ters Çevir** swaps the output directions.
5. Try **Duraklat** from the notification and confirm the camera indicator clears. Use **Devam Et** to resume or **Durdur** to stop. Disable the accessibility service in Android settings when no longer needed.

The filter matches the whole Instagram, TikTok or YouTube package, including other screens within those apps. It relies on the most recent window-state event and may miss transitions in split screen or overlays. Turning it off permits swipes in any app. Pause before using sensitive screens. No hands-free start after reboot is attempted.

## Implementation

The vision layer samples at intervals of at least 85 ms, rotates images for display orientation, and feeds the midpoint of landmarks 0 and 8 to MotionTracker. Hassasiyet is a displacement threshold in normalized image height. Smaller values need less movement. CameraX negotiates the closest supported size to 480 × 360. Actual analysis speed depends on hardware and lighting.

GestureEventBus carries transient commands without replay. ServiceState holds the latest dashboard values. Extend GestureCommand and the exhaustive dispatch and display branches for new commands. Test the tracker independently with testDebugUnitTest.
