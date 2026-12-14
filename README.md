# AirMouse AI

AirMouse AI is an Android hands-free control project. The initial milestone provides a front-camera preview using CameraX.

## Current status

- [x] Native Android project foundation
- [x] Camera permission handling
- [x] Front-camera preview
- [x] GitHub Actions debug APK workflow
- [ ] Hand landmark detection with MediaPipe
- [ ] Gesture recognition (point, pinch, swipe, drag)
- [ ] Android Accessibility Service for system-wide actions
- [ ] Floating control and start/stop interface

## Build

Push to the `main` branch or run the **Build Android APK** workflow manually from the GitHub Actions tab. Download the `AirMouseAI-debug-apk` artifact from a successful workflow run.

## Important

This is an early starter build, not the finished gesture-control application. Camera preview works first; hand tracking and cross-app control are planned milestones. System-wide touch actions will require the user to explicitly enable the app's Accessibility Service in Android settings.

## Project stack

- Kotlin
- AndroidX CameraX
- Android Accessibility Service (planned)
- MediaPipe hand tracking (planned)
