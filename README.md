# AirMouse AI

AirMouse AI is an Android hands-free control project built with Kotlin, CameraX, MediaPipe Tasks Vision and Android Accessibility Services.

## Current implementation

- [x] Native Android project foundation
- [x] Camera permission handling and front-camera analysis
- [x] MediaPipe hand landmark detection (21 landmarks)
- [x] System-wide accessibility overlay pointer
- [x] Pinch-to-tap gesture with multi-frame confirmation
- [x] Closed-fist hold for Android Back
- [x] Direction-dominant hand movement for swipe/scroll
- [x] Gesture state machine with IDLE, TRACKING, PINCH_CANDIDATE, FIST_DWELL and COOLDOWN states
- [x] Reset temporal gesture state when the hand leaves the camera view
- [x] GitHub Actions debug APK workflow

## Gesture processing

Raw hand observations are passed through `GestureStateMachine` before any Android action is dispatched. Pinches require confirmation across consecutive frames, a fist must be held before Back fires, and swipe actions enter a cooldown state to reduce repeated or accidental actions.

The state machine is Android-independent so its transition logic can be unit-tested separately. The current hand pose classifier is intentionally simple and remains a target for future calibration and improvement.

## Planned improvements

- [ ] Dwell-to-arm AirWave gesture
- [ ] Better hand-distance estimation and calibration
- [ ] Palm/back orientation and multi-hand selection
- [ ] Gesture feedback overlay and configurable controls
- [ ] Adaptive frame rate / battery optimisation
- [ ] Automated unit and device tests across Android phones

## Build

Push to the `main` branch or run the **Build Android APK** workflow manually from GitHub Actions. The workflow downloads the MediaPipe model, builds the app, and uploads the `AirMouseAI-debug-apk` artifact.

## Permissions and limitations

Users must explicitly grant camera permission and enable the AirMouse AI Accessibility Service in Android settings. Gesture behaviour depends on camera position, lighting, hand visibility and device performance. Distance estimation is not implemented yet.

## Project stack

- Kotlin / Android
- AndroidX CameraX
- MediaPipe Tasks Vision hand landmarker
- Android Accessibility Service
