# Finger Randomizer

A multi-touch Android party and decision-maker app built with Jetpack Compose. Everyone places a finger on the screen, a 3-second countdown runs, and the app randomly selects a result with glowing visuals, haptics, and animations.

## Modes

* **Winner** — Randomly picks one winning finger after a roulette highlight sequence.
* **Groups** — Randomly divides players into 2–5 color-coded groups.
* **Rank** — Assigns a random rank (`1` to `N`) to every finger while keeping each finger's original color.
* **Pairs** — Randomly pairs players together (and marks an odd player out with `?`).

## Features

* **Multi-touch Canvas UI** with reactive background grid, radial glow, and reveal effects
* **Haptic feedback** during touch, countdown, and reveal
* **Animated Reveals** toggle in the mode menu
* **Undo** button to restore the previous round's result
* **Persistent preferences** for selected mode, group count, and animation toggle

## Download

Grab the latest `.apk` from the [Releases](https://github.com/juretaka/FingerRandomizer/releases) page and install it on an Android 13+ device (you may need to allow **Install unknown apps** for your browser or file manager).

## Tech Stack & Requirements

* **Min SDK:** 33 (Android 13)
* **Compile / Target SDK:** 36
* **Language / UI:** Kotlin, Jetpack Compose, Material 3
* **Build:** Gradle 9.6.0, Android Gradle Plugin 9.5.3, Java 11+

## Building from Source

```bash
# Build debug APK
./gradlew :app:assembleDebug

# Run unit tests
./gradlew :app:testDebugUnitTest
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
