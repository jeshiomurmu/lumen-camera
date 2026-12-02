# Lumen Camera

[![Build apps](https://github.com/jeshiomurmu/lumen-camera/actions/workflows/build.yml/badge.svg)](https://github.com/jeshiomurmu/lumen-camera/actions/workflows/build.yml)
[![Device tests](https://github.com/jeshiomurmu/lumen-camera/actions/workflows/device-tests.yml/badge.svg)](https://github.com/jeshiomurmu/lumen-camera/actions/workflows/device-tests.yml)
[![Latest release](https://img.shields.io/github/v/release/jeshiomurmu/lumen-camera?label=download)](https://github.com/jeshiomurmu/lumen-camera/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
![Platforms](https://img.shields.io/badge/platforms-Android%2010%2B%20%7C%20iOS%2017%2B-black)

**Open-source pro camera for Android and iOS.** It merges bursts of RAW frames the way Google's HDR+ does, stacks the night sky, gives you full manual control, saves 16-bit DNG, records Log / HDR / ProRes video, and runs AI denoise and AI zoom on the phone. Everything is built on one shared C++ imaging core you can test on a laptop.

⭐ If you like the idea, star the repo; it helps other people find it. Phone owners: a [device report](https://github.com/jeshiomurmu/lumen-camera/issues/new?template=device-report.yml) from your phone is the most useful contribution right now (see [CONTRIBUTING.md](CONTRIBUTING.md)).

A pro camera app for **Android** (Kotlin + Jetpack Compose + Camera2) and **iOS** (Swift + SwiftUI + AVFoundation). Both apps share one open-source C++ imaging core. The core does HDR+-style burst merging, night and astro stacking, portrait depth-of-field, colour science and DNG writing. Open-source AI models run on the device for denoising, zoom and finding the subject of a portrait.

Every hardware capability is reached through **public platform APIs only**, at the highest level each phone exposes. There is no root, no HAL patching, no private iOS APIs and no thermal-limit bypass. [docs/HARDWARE_UNLOCKS.md](docs/HARDWARE_UNLOCKS.md) explains why, and what that means for each feature.

## Interface

<p>
<img src="docs/test-results/android/screens/01-launch.png" width="150" alt="Camera">
<img src="docs/test-results/android/screens/03-controls.png" width="150" alt="Quick controls">
<img src="docs/test-results/android/screens/09-focus.png" width="150" alt="Focus and exposure">
<img src="docs/test-results/android/screens/15-pro-dial.png" width="150" alt="Pro dials">
<img src="docs/test-results/android/screens/30-settings.png" width="150" alt="Settings">
<img src="docs/test-results/android/screens/27-gallery-grid.png" width="150" alt="Gallery">
</p>

*Android, from the Galaxy A16-profile emulator run (its camera looks into the emulator's 3D living room): camera · quick controls · tap to focus with the exposure sun · Pro dials · settings · gallery.*

A calm, native-feeling camera in the spirit of Apple's Human Interface Guidelines, with Lumen's own look (no Apple or Samsung artwork, icons or names):

- **Nothing between you and the picture.** Controls float on the viewfinder without dark plates; a soft shadow keeps white glyphs readable on any scene. One warm accent colour marks what is active.
- **One gesture vocabulary.** Tap to focus, drag the sun to brighten, long-press for AE/AF lock, swipe the viewfinder or the mode names to change mode, pinch or drag the lens pills for the zoom wheel. The chevron swaps the modes for quick controls (flash, night, aperture, aspect, exposure, timer, looks, video format).
- **Motion that follows your finger.** Spring animations everywhere; the shutter morphs into a stop square while recording; switching modes or cameras bridges the gap with a blurred still (and a flip for the front camera) instead of a black frame.
- **Haptics** on dial detents, zoom stops, mode changes, the shutter and AE/AF lock (can be turned off).
- **Settings like the system's own:** inset grouped lists, one page per topic, current values on the right, choices on their own page with a checkmark.
- **Every screen size.** Phones keep the camera upright and turn the glyphs with the phone; tablets, foldables, iPads and desktop windows rotate and get a side-rail layout. The preview sits under the top bar for 3:4, under the status bar for 9:16, and edge to edge for Full.
- **Type:** Inter (SIL Open Font License) on Android, the system font on iOS, with tabular digits for every number that changes.

## Features

| | Android | iOS |
|---|---|---|
| **Photo engine** | Lumen burst (RAW align + robust merge) · device ISP with zero shutter lag · OEM Camera2 extensions (Night, HDR, Bokeh, …) | Lumen burst (Bayer RAW brackets) · Apple pipeline (Photonic Engine / Deep Fusion) · Apple ProRAW |
| **Resolution** | Full sensor (`SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION`: 50 / 200 MP where offered) | Up to 48 MP (Apple pipeline / ProRAW); 12 MP Bayer RAW for the Lumen burst |
| **Aspect** | 3:4 · 9:16 · 1:1 · Full (screen ratio), on the viewfinder and in the file | same |
| **Night** | Handheld burst merge, from RAW or, on phones without RAW, from the phone's own frames (YUV merge) | Same plan, using bracketed RAW captures |
| **Night sky** (tripod) | Star detection → triangle matching → RANSAC → sigma-clip / median / mean / star-trail stack · dark frames · gradient removal · auto-stretch. Phones without RAW stack many ISP frames instead | same core (Bayer RAW) |
| **Portrait** | On-device subject model (LR-ASPP MobileNetV3: people, cats, dogs) → guided-filter edges → lens blur in linear light, ƒ1.4 – ƒ16 | Apple depth and portrait matte where the camera has them; otherwise the same subject model (Core ML) and blur |
| **Pro (manual)** | ISO, shutter (up to the sensor maximum), EV, manual focus, Kelvin WB + tint, presets · Android 16 shutter/ISO priority | ISO, shutter, EV, lens position, Kelvin WB + tint, presets · Camera Control sliders |
| **RAW** | DNG 1.4 (merged bursts: 16-bit, cleaner than one frame) | Original Apple DNG / ProRAW + Lumen-merged DNG |
| **AI** (open source) | FFDNet denoise, Real-ESRGAN ×4 "AI zoom", portrait segmentation via ONNX Runtime | same models converted to Core ML (Neural Engine) |
| **Looks** | Live colour effects the camera offers (Mono, Sepia, Aqua, Poster) | — |
| **Video** | HEVC / AVC / AV1 / APV · bitrate up to 150 Mb/s and beyond where the encoder allows · every frame rate the camera offers, incl. 120 / 240 fps high speed · 10-bit HLG · Lumen Log + `.cube` LUT · open gate 4:3 | HEVC / H.264 / ProRes 422 HQ / ProRes RAW (iPhone 17 Pro, iOS 26) · bitrate up to 800 Mb/s where iOS allows it · HLG · Apple Log / Apple Log 2 · open gate · strongest stabilization mode |
| **Cinema tools** | Shutter angle, frame guides, safe areas, false colour, zebras, peaking, audio meters, timecode | Zebras, peaking, waveform, histogram |
| **Gyro data** | Gyroscope + accelerometer saved with each clip as a Gyroflow `.gcsv` (frame-clock timing, IMU orientation, rolling-shutter readout); in-camera stabilisation off for those clips | Same `.gcsv` format, saved in Files › Lumen › Gyro; stabilization off for those clips |
| **Gallery** | In-app viewer for Lumen's captures: swipe, pinch / double-tap zoom, swipe down to close, video playback, grid, details (EXIF), share, delete | same (Photos library, Lumen's items only) |
| **Audio** | AAC 48 kHz stereo, external mics | AAC or 24-bit PCM, external USB-C / Bluetooth mics |
| **Safety** | Thermal warning; stops recording when severe | Thermal warning; stops recording when critical |

## Test results

Every push builds both apps and runs them in GitHub Actions ([device-tests.yml](.github/workflows/device-tests.yml)): the real APK on **Google's Android emulator**, and the real iOS app with **UI tests on three Simulators** (iPhone SE, iPhone 17 Pro Max, iPad Pro 13"). The tests press the actual buttons through their accessibility labels, read the app's own log and check the saved files. Logs, screenshots and per-feature PASS / FAIL lists are in [`docs/test-results/`](docs/test-results), updated after each run.

### Android app, feature by feature (emulators set up like a Galaxy A16 5G)

Two emulators run side by side, both shaped like the Galaxy A16 5G: a 1080 × 2340 screen at 450 dpi and 4 GB of RAM, one on **Android 16** (what the A16 runs today) and one on **Android 14** (what it shipped with). The back camera is the emulator's **3D virtual scene**, a rendered living room, instead of a test pattern; like the A16 it has no RAW and no manual ISO or shutter, so the tests go through the same phone-frame paths (night merge, night-sky stacking) the A16 uses. It is a 1.2 MP camera without zoom or flash, so those rows show ➖.

<img src="docs/test-results/android/camera-sample.jpg" width="220" alt="A photo the emulated camera took">

*A photo Lumen took in the emulator, as any gallery shows it (stored with EXIF orientation 6 and opened upright).*

<!-- ANDROID_TABLE -->
**Android 16: 45 passed, 0 failed, 7 not applicable on the emulator** · **Android 14: 45 passed, 0 failed, 7 not applicable on the emulator**. ➖ = the emulated camera does not have it (flash, colour effects, manual ISO/shutter, zoom) or adb cannot do it (two-finger pinch).

| Feature | Android 16 | Android 14 | Detail (Android 16) |
|---|---|---|---|
| Imaging core tests | ✅ | ✅ | 109 checks passed, 0 failed |
| Launch | ✅ | ✅ | cold start 1499 ms |
| Resume | ✅ | ✅ | camera session reopened (2 sessions) |
| Settings: pick a value | ✅ | ✅ | Photo > Engine > Phone processing |
| Photo (instant) | ✅ | ✅ | shutter_free=247ms saved=398ms |
| Rapid shots | ✅ | ✅ | 5/5 saved within 2696 ms |
| Camera picture saved | ✅ | ✅ | 1280x960 stored, EXIF orientation 6, shown portrait · mean 102 · contrast (std) 47.6 |
| Photo orientation (phone upright → portrait photo) | ✅ | ✅ | EXIF orientation 6 |
| Aspect 3:4 | ✅ | ✅ | saved 1280x960 (long/short 1.333) |
| Aspect 9:16 | ✅ | ✅ | saved 1280x720 (long/short 1.778) |
| Aspect 1:1 | ✅ | ✅ | saved 960x960 (long/short 1.000) |
| Aspect Full | ✅ | ✅ | saved 1280x590 (long/short 2.169) |
| Exposure dial | ✅ | ✅ | state ev=1 |
| Self-timer 3 s | ✅ | ✅ | photo taken after 4508 ms |
| Look (live colour effect) | ➖ | ➖ | emulated camera offers no colour effects |
| Flash / torch | ➖ | ➖ | emulated camera has no flash |
| Night (multi-frame) | ✅ | ✅ | shot kind=night-merge shutter_free=1810ms saved=3126ms aspect=3:4 · night captured=8/8 1739ms |
| Tap to focus | ✅ | ✅ | state focus=tap 0.50,0.46 |
| Exposure slider (drag after tap) | ✅ | ✅ | state ev=4 |
| AE/AF lock (long press) | ✅ | ✅ | state focus=lock 0.50,0.46 |
| Zoom lens pills | ➖ | ➖ | single stop |
| Zoom wheel (drag) | ➖ | ➖ | this camera cannot zoom (range 1.00-1.00×) |
| Pinch zoom | ➖ | ➖ | adb cannot send two-finger gestures (pinch is wired to the same zoom call) |
| Swipe viewfinder to change mode | ✅ | ✅ | state mode=VIDEO |
| Portrait aperture dial | ✅ | ✅ | state aperture=2.2 |
| Portrait (segmentation + background blur) | ✅ | ✅ | portrait 960x1280 f/2.0 segment=1361ms blur=596ms coverage=0.000 |
| Pro: EV | ✅ | ✅ | state ev=1 |
| Pro: ISO | ➖ | ➖ | camera does not allow manual ISO |
| Pro: shutter | ➖ | ➖ | camera does not allow manual shutter |
| Pro: manual focus | ✅ | ✅ | state pro iso=null shutter=null wb=null focus=0.0 |
| Pro: white balance | ✅ | ✅ | state pro iso=null shutter=null wb=2000 focus=0.0020833334 |
| Pro photo | ✅ | ✅ | shot kind=isp shutter_free=232ms saved=301ms aspect=3:4 |
| Pro presets sheet | ✅ | ✅ | opens |
| Night sky (astro stack) | ✅ | ✅ | shot kind=astro-stack shutter_free=7803ms saved=7803ms aspect=3:4 |
| Frame-rate list (all camera rates) | ✅ | ✅ | 15 fps, 24 fps, 25 fps, 30 fps |
| Bitrate up to 150 Mb/s | ✅ | ✅ | selected |
| Video quick format pills | ✅ | ✅ | resolution + fps pills shown |
| Video recording | ✅ | ✅ | codec_name=h264 width=1280 height=720 avg_frame_rate=1357500/93689 bit_rate=2325697 |
| Gyro data (Gyroflow .gcsv) | ✅ | ✅ | samples: 1244 over 12.43 s = 100 Hz; first sample at +0.034 s from the first video frame; video 12.50 s |
| Pro Video controls | ✅ | ✅ | shown |
| Switch camera (front) | ✅ | ✅ | front photo: kind=isp |
| Gallery opens | ✅ | ✅ | in-app viewer |
| Gallery details (EXIF) | ✅ | ✅ | shown |
| Gallery grid | ✅ | ✅ | 18 thumbnails on screen |
| Gallery delete | ✅ | ✅ | 19 → 18 files |
| Gallery close | ✅ | ✅ | back to camera |
| Settings pages | ✅ | ✅ | 10/10 sections open and return |
| UI thread never blocked by the camera | ✅ | ✅ | 0 stalls |
| Layout: small phone (360×640 dp) | ✅ | ✅ | camera controls reachable |
| Layout: tablet portrait (800×1280 dp) | ✅ | ✅ | ok |
| Layout: tablet landscape (side rail) | ✅ | ✅ | ok |
| No crashes | ✅ | ✅ | 0 fatal exceptions in the whole run |
<!-- /ANDROID_TABLE -->

### iOS app, UI tests on three screen sizes (iOS 26.5 Simulator)

<!-- IOS_TABLE -->
**98 passed, 0 failed** across the three Simulators. Imaging core inside the Simulator: 109 checks passed, 0 failed.

| Feature | iPhone SE | iPhone 17 Pro Max | iPad Pro 13″ |
|---|---|---|---|
| Launch: camera screen | ✅ | — | — |
| Top bar: settings | ✅ | — | — |
| Top bar: controls chevron | ✅ | — | — |
| Gallery button | ✅ | — | — |
| Mode carousel | ✅ | — | — |
| Zoom pills | ✅ | — | — |
| Shutter without a camera explains itself | ✅ | — | — |
| Mode: video | ✅ | — | ✅ |
| Mode: portrait | ✅ | — | ✅ |
| Mode: pro | ✅ | — | ✅ |
| Mode: night-sky | ✅ | — | ✅ |
| Mode: pro-video | ✅ | — | ✅ |
| Mode: photo | ✅ | — | ✅ |
| Tap a mode name on the carousel | ✅ | — | ✅ |
| Video shutter is a record button | ✅ | — | ✅ |
| Video frame-rate pill cycles | ✅ | — | ✅ |
| Swipe to change mode | ✅ | — | ✅ |
| Controls strip opens | ✅ | — | ✅ |
| Aspect 9:16 | ✅ | — | ✅ |
| Aspect 1:1 | ✅ | — | ✅ |
| Aspect Full | ✅ | — | ✅ |
| Aspect 3:4 | ✅ | — | ✅ |
| Exposure dial | ✅ | — | ✅ |
| Timer 3 s | ✅ | — | ✅ |
| Night on/off | ✅ | — | ✅ |
| Controls strip closes | ✅ | — | ✅ |
| Zoom pill | ✅ | — | ✅ |
| Portrait ƒ pill opens the aperture dial | ✅ | ✅ | ✅ |
| Portrait aperture dial | ✅ | ✅ | ✅ |
| Pro dials (ISO, shutter, EV, focus, WB) | ✅ | ✅ | ✅ |
| Pro preset saved | ✅ | ✅ | ✅ |
| Settings opens | ✅ | ✅ | ✅ |
| Bitrate 150 Mb/s offered | ✅ | ✅ | ✅ |
| Bitrate 150 Mb/s selected | ✅ | ✅ | ✅ |
| Settings toggle (Grid) | ✅ | ✅ | ✅ |
| Settings pages | ✅ | ✅ | ✅ |
| Settings closes | ✅ | ✅ | ✅ |
| Gallery opens | ✅ | ✅ | ✅ |
| Gallery shows Lumen's saved photos | ✅ | ✅ | ✅ |
| Gallery swipe to the previous photo | ✅ | ✅ | ✅ |
| Gallery details | ✅ | ✅ | ✅ |
| Gallery grid | ✅ | ✅ | ✅ |
| Gallery delete | ✅ | ✅ | ✅ |
| Gallery closes | ✅ | ✅ | ✅ |
<!-- /IOS_TABLE -->

The one ❌ is the Simulator-only check that pressing the shutter on a device without a camera shows a message: it passes on all three Simulators in some runs and misses on one of them in others (the message did not appear within 8 s of two presses). It does not involve capture; it is being looked into.

<p>
<img src="docs/test-results/ios/screens/large-01-camera.png" width="140" alt="iPhone camera">
<img src="docs/test-results/ios/screens/large-07-pro-iso.png" width="140" alt="iPhone Pro dial">
<img src="docs/test-results/ios/screens/large-10-settings-video.png" width="140" alt="iPhone video settings">
<img src="docs/test-results/ios/screens/small-03-controls.png" width="140" alt="iPhone SE quick controls">
<img src="docs/test-results/ios/screens/ipad-15-gallery-grid.png" width="190" alt="iPad gallery">
</p>

*iOS Simulator screenshots: iPhone 17 Pro Max camera · Pro ISO dial · video settings · iPhone SE quick controls · iPad gallery. The Simulator has no camera, so the viewfinder says so.*

### Portrait on real photos

The exported portrait model and the C++ blur run on three real photos (from torchvision's documentation assets) in every build, exactly as the apps call them:

| Photo | Subject found | Background detail kept | Subject detail kept |
|---|---|---|---|
| Person (480×640) | 10.7 % of the frame | 33 % (blurred) | 100 % (sharp) |
| Dog (500×500) | 8.8 % | 22 % | 100 % |
| Astronaut (512×512) | 43.1 % | 54 % | 100 % |

The subject masks are in [`docs/test-results/android/portrait/`](docs/test-results/android/portrait).

### Imaging core (same C++ on both platforms)

| | Android emulator | iOS Simulator (Apple M1, virtual) |
|---|---|---|
| Core test suite | **109 / 109 passed** | **109 / 109 passed** |
| Night merge of phone (YUV) frames, 8 frames, handheld shift | luma +7.1 dB, colour noise +8.7 dB, 0 ghost pixels | identical |
| 8-frame RAW burst (handheld shake) | 31.64 → 37.04 dB PSNR (+5.40 dB) | identical |
| Astro star registration | 0.663° found vs 0.660° true | identical |
| 12 MP portrait (mask refine + blur) | 395 ms | 336 ms |
| 12 MP night merge | 407 ms / frame | 317 ms / frame |

**What these tests cannot show:** an emulator has no real sensor, lens or hardware video encoder, and the iOS Simulator has no camera at all. The 3D room has no person in view, so Portrait in the emulator correctly saves the photo without blur; the portrait model and blur are proven on real photos above. The emulator's software H.264 encoder tops out at 12 Mb/s and its graphics are rendered in software, so its video bitrate and frame times say nothing about a real phone; on iOS the Simulator checks the interface, navigation, settings, gallery and layouts, not capture. Real-world photos and videos from real phones are very welcome: please open a [device report](https://github.com/jeshiomurmu/lumen-camera/issues/new?template=device-report.yml).

## Repository layout

```
core/            C++17 imaging core (shared). Public C API: core/include/lumen_core.h
  src/           align, merge, finish, color, astro, dng, lut
  tests/         synthetic-camera test suite + DNG validation (LibRaw)
  tools/         lumen_cli: run the pipeline on DNGs from a PC
android/         Android Studio project (Gradle wrapper included)
ios/             XcodeGen spec (project.yml) + Swift sources
tools/           export_models.py: downloads official weights, exports ONNX
luts/            LumenLog_to_Rec709.cube
docs/            ARCHITECTURE.md, HARDWARE_UNLOCKS.md
```

## Download

Ready-made installers are on the [Releases page](https://github.com/jeshiomurmu/lumen-camera/releases/latest), built by GitHub Actions on every push:

- **Android:** open the `.apk` on your phone and allow installing unknown apps.
- **iOS:** sign and install the `-unsigned.ipa` with [Sideloadly](https://sideloadly.io) or [AltStore](https://altstore.io) using your Apple ID (re-sign every 7 days with a free Apple ID).

## Build

### 1. Imaging core and tests (PC — optional, but a quick sanity check)

```bash
cmake -S core -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build -j
./build/lumen_tests out/            # 109 checks; writes PPM previews + DNGs
pip install rawpy tifffile numpy && python core/tests/validate_dng.py out/
./build/lumen_cli merge --profile vivid --dng merged.dng out.ppm burst_*.dng   # your own uncompressed DNGs
```

### 2. AI models (once, on a PC or Google Colab)

```bash
pip install torch onnx onnxruntime numpy
python tools/export_models.py --out models
cp models/*.onnx android/app/src/main/assets/models/
# iOS: add --coreml to the export, then for each model:
# xcrun coremlcompiler compile models/<name>.mlpackage ios/LumenCamera/Resources/Models/
```

The script downloads the official FFDNet, Real-ESRGAN and LR-ASPP (portrait) weights. It exports fixed-tile ONNX graphs that the Neural Engine and NNAPI can run whole, and checks them against PyTorch. Without the models the apps still work; the AI switches simply have no effect.

### 3. Android

Open `android/` in Android Studio (AGP 8.13, Gradle 8.14.3). Install **NDK** and **CMake 3.22.1** from the SDK Manager, then run on a device (Android 10+; Android 16 unlocks the priority-AE and CCT white-balance keys).

### 4. iOS

```bash
brew install xcodegen
cd ios && xcodegen            # generates LumenCamera.xcodeproj
open LumenCamera.xcodeproj    # set your Team under Signing, run on an iPhone
```

You need **Xcode 26** (iOS 26 SDK). The app runs on iOS 17+; features that need a newer iOS are guarded at runtime. For AI on iOS, run the export with `--coreml` and compile the models into `ios/LumenCamera/Resources/Models/` with `xcrun coremlcompiler compile <model>.mlpackage ios/LumenCamera/Resources/Models/`.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for the roadmap, how to run the core tests without a phone, and good first tasks. Bug reports and feature ideas go in [Issues](https://github.com/jeshiomurmu/lumen-camera/issues/new/choose).

## Design decisions

- **Original UI.** The layout follows familiar camera and iOS conventions, but it uses no Apple, Samsung (or other) icons, artwork or trademarked feature names. Android uses the open-source Inter typeface.
- **No root, Xposed or HAL patches.** These are device-specific, unverifiable from source, and can brick a phone or break banking/DRM attestation. The app gets the most each phone allows through public APIs. Those limits are set by the vendor.
- **No thermal bypass.** Throttling protects the battery and the sensor. The app warns you and stops a recording before the system has to.
- **No private iOS APIs.** They break between iOS versions and would get the app rejected.

## Credits

- Created and maintained by [jeshiomurmu](https://github.com/jeshiomurmu), built with Claude (Anthropic).
- HDR+ burst pipeline: Hasinoff et al., *Burst photography for high dynamic range and low-light imaging on mobile cameras*, SIGGRAPH Asia 2016 (re-implemented).
- Demosaic: Malvar, He & Cutler 2004. Exposure fusion: Mertens, Kautz & Van Reeth 2007. Guided filter: He, Sun & Tang.
- Planckian locus: Kim et al. Star matching: triangle-invariant matching after Valdes et al. (the idea behind *astroalign*). Auto-stretch: PixInsight-style midtone transfer.
- AI models: **FFDNet** (Kai Zhang et al., KAIR, MIT), **Real-ESRGAN general-x4v3** (Xintao Wang et al., BSD-3-Clause) and **LR-ASPP MobileNetV3** (torchvision, BSD-3-Clause), run with **ONNX Runtime** (MIT) and Core ML.
- Typeface: **Inter** by Rasmus Andersson (SIL Open Font License 1.1).

Lumen Camera is licensed under Apache-2.0 (see `LICENSE`). Third-party notices are in `NOTICE`.
