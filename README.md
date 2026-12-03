# Mobile Tuner

```
dsp-core/   Rust core
android/    Android app
ios/        iOS app
scripts/    build scripts
docs/       spec and math
```

## Requirements

- rustup
- cargo-ndk (`cargo install cargo-ndk`)
- Android Studio with NDK
- Xcode

## Start

```sh
scripts/prepare.sh
```

Android: open `android/` in Android Studio, run `app`.

iOS: open `ios/MobileTuner.xcodeproj` in Xcode, run `MobileTuner`. After changing `dsp-core/`, run `scripts/prepare.sh ios` again.

## Testing with a simulator or emulator

Simulators hear the Mac microphone, so a note played through the speakers reaches the tuner:

```sh
scripts/play-tone.py E4                           # in tune, marks the string tuned after 1.5 s
scripts/play-tone.py E4 --cents -20 --seconds 8   # 20 cents flat, never marked
```

Android emulator: cold boot it (snapshot boots get no mic input), then `adb emu avd hostmicon`.

## Core

```sh
cd dsp-core
cargo test
cargo clippy --all-targets -- -D warnings
```
