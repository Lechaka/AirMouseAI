# AirMouse AI

AirMouse AI is an Android hands-free control project. Version 0.4 adds smoother pointer movement, more stable pinch detection, and a dedicated two-finger scrolling gesture.

## Current status

- [x] Native Android project foundation
- [x] Camera permission handling
- [x] Front-camera analysis using CameraX
- [x] GitHub Actions debug APK workflow
- [x] MediaPipe hand landmark detection (21 landmarks)
- [x] System-wide pointer overlay through Android Accessibility
- [x] Pinch-to-click with palm-relative distance and temporal confirmation
- [x] Adaptive pointer smoothing and jitter dead zone
- [x] Two-finger vertical scrolling (index + middle extended; ring + pinky folded)
- [x] Held-fist Android Back gesture

## Gestures

| Gesture | Action |
|---|---|
| Move index finger | Move pointer |
| Pinch thumb and index finger | Click |
| Hold index and middle fingers up; fold ring and pinky; move hand vertically | Scroll |
| Hold a closed fist | Android Back |

For natural scrolling, moving the hand upward scrolls the page down; moving the hand downward scrolls the page up.

## Build

Push to the `main` branch or run the **Build Android APK** workflow manually from the GitHub Actions tab. The workflow downloads the MediaPipe model, builds the app, and uploads the `AirMouseAI-debug-apk` artifact.

## Important

This is an early development build. Gesture thresholds and smoothing are initial tuning values and should be tested under different lighting, camera distances, hand orientations, and screen sizes. Accessibility control works across apps only while the user has explicitly enabled the AirMouse AI Accessibility Service.

## Project stack

- Kotlin
- AndroidX CameraX
- MediaPipe Tasks Vision hand landmarker
- Android Accessibility Service
