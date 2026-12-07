# Jarvis Android

Native Android companion for the Jarvis personal assistant project.

## Current milestone

Phase 1: Android foundation.

- Kotlin Android application
- Shizuku Binder availability check
- Shizuku permission request
- GitHub Actions debug APK build

## Build

The GitHub Actions workflow builds a debug APK on every push to `main`, and can also be started manually from the Actions tab.

## Device setup

1. Install and start Shizuku on the Android device.
2. Install the Jarvis debug APK.
3. Open Jarvis and refresh the Shizuku status.
4. Tap Request Shizuku permission and approve it in Shizuku.

## Security

Jarvis does not bypass Android lock-screen authentication. Sensitive actions should be governed by the user's permission policy and Android's own permission system.
