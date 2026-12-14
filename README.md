# AirMouse AI

AirMouse AI is an Android hands-free control project. Version 0.2 adds real-time hand landmark detection with MediaPipe.

## Current status

- [x] Native Android project foundation
- [x] Camera permission handling
- [x] Front-camera preview
- [x] GitHub Actions debug APK workflow
- [x] MediaPipe hand landmark detection (21 landmarks)
- [x] Live landmark overlay and basic index-finger-up status
- [ ] Gesture recognition (pinch, swipe, drag)
- [ ] Android Accessibility Service for system-wide actions
- [ ] Floating control and start/stop interface

## Build

Push to the `main` branch or run the **Build Android APK** workflow manually from the GitHub Actions tab. The workflow downloads the MediaPipe model, builds the app, and uploads the `AirMouseAI-debug-apk` artifact.

## Important

This is still an early development build. It detects and draws hand landmarks; it does not yet move the Android cursor or control other apps. System-wide touch actions will require the user to explicitly enable the app's Accessibility Service in Android settings.

## Project stack

- Kotlin
- AndroidX CameraX
- MediaPipe Tasks Vision hand landmarker
- Android Accessibility Service (planned)
