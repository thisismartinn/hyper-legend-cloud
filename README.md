# HyperLegendCloud

LSPosed (**libxposed API 101/102**) module that activates the **Essential Moment** (`XM_LEGEND`, Xiaomi 18 Pro style) or **Leica Essential** (`LEICA`) cloud edit interface inside `com.miui.mediaeditor` on Xiaomi 17 Ultra (`nezha`) across both CN and Global/EEA ROMs.

See [docs/findings.md](docs/findings.md) for the complete static analysis of `17U-MediaEditor.apk` (`2.10.43.0.6`) and `18P-MediaEditor.apk` (`2.10.40.7`), including all system properties, provider capabilities, internal flags, and photo EXIF/MakerNote tags.

## Supported Builds

Verified against:
- Xiaomi 17 Ultra Media Editor `2.10.43.0.6` (`versionCode 210994306`)
- Xiaomi 18 Pro Media Editor `2.10.40.7` (`versionCode 210994070`)

## Installation

1. Install `HyperLegendCloud-v1.0.0.apk` from [Releases](../../releases).
2. Enable **Hyper Legend Cloud** in LSPosed with scope **`com.miui.mediaeditor`**.
3. Force-stop `com.miui.mediaeditor` and `com.miui.gallery`.

## Switching Mode

Default mode is **Essential Moment** (`xm`), which activates the Xiaomi 18 Pro cloud edit UI (`activity_legendary_mi.xml`) on any Xiaomi 17 Ultra (including Global/EEA ROMs and Leica Edition).

To switch to **Leica Essential** (`activity_legendary.xml`) without rebuilding:

```bash
adb shell setprop debug.hyperlegend.mode leica
adb shell am force-stop com.miui.mediaeditor
adb shell am force-stop com.miui.gallery
```

To switch back to **Essential Moment**:

```bash
adb shell setprop debug.hyperlegend.mode xm
adb shell am force-stop com.miui.mediaeditor
adb shell am force-stop com.miui.gallery
```

## Build

```bash
./gradlew --no-daemon assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Notes

- Photos still require the `MomentVersion >= 2` / `MomentSubMode` V2 MakerNote (or V1 `legendmode` byte for M9/M3) to enter cloud processing in `LegendaryActivity`.
- Cloud processing still requires a signed-in Xiaomi account, CTA acceptance, and Xiaomi's server-side endpoints/quota (this module does not modify billing or quota checks).
