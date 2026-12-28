# AirMouse AI

AirMouse AI is an Android hands-free control project built with Kotlin, CameraX, MediaPipe Tasks Vision and Android Accessibility Services.

## Current implementation

- [x] Native Android project foundation
- [x] Camera permission handling and front-camera analysis
- [x] MediaPipe hand landmark detection (21 landmarks)
- [x] System-wide accessibility overlay pointer
- [x] Pinch-to-tap gesture with multi-frame confirmation
- [x] Closed-fist hold for Android Back
- [x] Dwell-to-arm AirWave-style directional scrolling
- [x] Gesture state machine with IDLE, DWELL, ARMED, PINCH_CANDIDATE, FIST_DWELL and COOLDOWN states
- [x] Reset temporal gesture state when the hand leaves the camera view
- [x] Unit tests for dwell, wave, pinch, fist and hand-loss transitions
- [x] GitHub Actions debug APK workflow

## Gesture processing

Raw hand observations are mapped into the full-screen accessibility overlay using its measured bounds, then smoothed with an exponential moving average for a steadier cursor. Gesture paths are converted using the overlay's on-screen origin. Tracking loss resets the filter and hides the pointer. Raw hand observations are passed through `GestureStateMachine` before any Android action is dispatched. The hand must remain within a small stability radius for 500 ms before directional movement is armed. A deliberate horizontal or vertical wave then triggers one swipe, followed by a cooldown. Pinches require confirmation across consecutive frames, and a fist must be held before Back fires.

The state machine is Android-independent and has JVM unit tests. The current hand pose classifier is intentionally simple and remains a target for future calibration and improvement.

## Planned improvements

- [ ] Better hand-distance estimation and calibration
- [ ] Palm/back orientation and multi-hand selection
- [ ] Gesture feedback overlay and configurable controls
- [ ] Adaptive frame rate / battery optimisation
- [ ] Automated device tests across Android phones

## Build and tests

The **Build Android APK** workflow downloads the MediaPipe model, runs JVM unit tests, builds the debug APK, and uploads the `AirMouseAI-debug-apk` artifact.

## Permissions and limitations

Users must explicitly grant camera permission and enable the AirMouse AI Accessibility Service in Android settings. Gesture behaviour depends on camera position, lighting, hand visibility and device performance. Distance estimation is not implemented yet.

## Project stack

- Kotlin / Android
- AndroidX CameraX
- MediaPipe Tasks Vision hand landmarker
- Android Accessibility Service
