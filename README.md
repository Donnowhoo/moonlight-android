# Moonlight Android

## Moonlight 터치 (unofficial personal fork)

This public fork modifies official `moonlight-stream/moonlight-android` commit
`10ce79fc844d15c387bc2e2fbd8750ec5d602c5f`. Updated on 2026-12-23 by Donnowhoo.
The `touch` branch adds an F3 touch shortcut bar and optional touch-only work gestures.
Korean realtime IME composition (F4) and F1/F2 drag-lock/acceleration are deferred.
See [TOUCH-ANDROID.md](TOUCH-ANDROID.md) for continuous drag, right click and two-finger scrolling.
It is not the official Moonlight application. Existing copyright notices and
`LICENSE.txt` are retained. No code from other unofficial forks has been copied.

The test APK is named **Moonlight 터치** and uses
`com.donnowhoo.moonlight.touch.debug`, so it installs beside the official app.
It requires separate pairing. See [TOUCH-ANDROID.md](TOUCH-ANDROID.md) for build,
signing responsibilities, verification, and source correspondence.
The upstream download links and build instructions below describe the official
project, not this fork's test APK. Do not install Android build tools on the live
Sunshine host for this project; our build runs only on GitHub-hosted runners.

[![CI](https://github.com/moonlight-stream/moonlight-android/actions/workflows/ci.yml/badge.svg)](https://github.com/moonlight-stream/moonlight-android/actions/workflows/ci.yml)
[![Translation Status](https://hosted.weblate.org/widgets/moonlight/-/moonlight-android/svg-badge.svg)](https://hosted.weblate.org/projects/moonlight/moonlight-android/)

[Moonlight for Android](https://moonlight-stream.org) is an open source client for NVIDIA GameStream and [Sunshine](https://github.com/LizardByte/Sunshine).

Moonlight for Android will allow you to stream your full collection of games from your Windows PC to your Android device,
whether in your own home or over the internet.

Moonlight also has a [PC client](https://github.com/moonlight-stream/moonlight-qt) and [iOS/tvOS client](https://github.com/moonlight-stream/moonlight-ios).

You can follow development on our [Discord server](https://moonlight-stream.org/discord) and help translate Moonlight into your language on [Weblate](https://hosted.weblate.org/projects/moonlight/moonlight-android/).

## Downloads
* [Google Play Store](https://play.google.com/store/apps/details?id=com.limelight)
* [Amazon App Store](https://www.amazon.com/gp/product/B00JK4MFN2)
* [F-Droid](https://f-droid.org/packages/com.limelight)
* [APK](https://github.com/moonlight-stream/moonlight-android/releases)

## Building
* Install Android Studio and the Android NDK
* Run ‘git submodule update --init --recursive’ from within moonlight-android/
* In moonlight-android/, create a file called ‘local.properties’. Add an ‘ndk.dir=’ property to the local.properties file and set it equal to your NDK directory.
* Build the APK using Android Studio or gradle (prebuilt native dependencies are downloaded automatically by Gradle during the build)

## Authors

* [Cameron Gutman](https://github.com/cgutman)  
* [Diego Waxemberg](https://github.com/dwaxemberg)  
* [Aaron Neyer](https://github.com/Aaronneyer)  
* [Andrew Hennessy](https://github.com/yetanothername)

Moonlight is the work of students at [Case Western](http://case.edu) and was
started as a project at [MHacks](http://mhacks.org).
