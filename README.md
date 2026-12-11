# blockerflow-nudenet

The image check of **Blockerflow for Android**: the code that looks at what is on screen and asks
the [NudeNet](https://github.com/notAI-tech/NudeNet) 320n detector whether it shows nudity, so
Blockerflow can close an explicit picture. Published under the **GNU AGPL 3.0**, the licence of
NudeNet, so anyone can read, change and reuse it.

Everything runs on the phone. No picture, screenshot or score ever leaves the device.

## What is here

`src/main/kotlin/eu/khaleel/blockerflow/vision/`, as it ships in the app. Each commit here is the code of one released version (its message names it):

| File | Does |
|---|---|
| `VisionService.kt` | runs the detector in its own process (`:vision`), so a crash never stops blocking |
| `VisionClient.kt`, `VisionProtocol.kt` | how the app talks to that process |
| `ScreenWatcher.kt`, `WatcherCore.kt`, `LookPolicy.kt`, `ProtectedScreen.kt`, `DeviceApps.kt` | when to look, and which apps and screens are never looked at |
| `FrameRegions.kt`, `RegionLooker.kt`, `RegionFingerprint.kt`, `PhotoLikeness.kt` | which parts of the screen are worth checking, and skipping parts already seen |
| `NudeNetScorer.kt`, `OutputDecoder.kt`, `NudeNetLabels.kt` | runs the model with ONNX Runtime and reads its answer |
| `AdultEvidence.kt` | turns the scores into one decision (block or not) |
| `TrustedApps.kt` | useful apps (e-readers, banking, Quran and Bible apps) that are never looked at; the list itself is a separate data file |
| `ModelSource.kt`, `ModelLoadGuard.kt` | where the model file comes from (a Google Play asset pack) and stopping a model that keeps crashing |

`src/test/` holds the unit tests. The files use two small things from the rest of the app
(`BuildConfig` and `DiagnosticLog`, a local debug log); the rest of the app is not part of this
repository.

## Versions

Each released version of Blockerflow for Android has a tag with the exact image check it shipped:

| Tag | Version | On Google Play |
|---|---|---|
| `android-1.0.34-51` | 1.0.34 (51) | production |
| `android-1.0.35-52` | 1.0.35 (52) | internal testing |
| `android-1.0.36-53` | 1.0.36 (53) | internal testing; image check same as 1.0.35 |
| `android-1.0.37-54` | 1.0.37 (54) | production (from 11 December 2026) |

## The model

`nudenet_320n.onnx` from NudeNet release
[v3.4-weights](https://github.com/notAI-tech/NudeNet/releases/tag/v3.4-weights), used unchanged:

```
sha256 c15d8273adad2d0a92f014cc69ab2d6c311a06777a55545f2c4eb46f51911f0f
```

It is AGPL 3.0 (trained with Ultralytics YOLOv8, also AGPL 3.0). It runs with
[ONNX Runtime](https://github.com/microsoft/onnxruntime) 1.23.2 (MIT).

## Related

- The Mac version of the same check: [blockerflow-vision](https://github.com/khaleel-git/blockerflow-vision)
- Blockerflow: [blockerflow.net](https://blockerflow.net)

## Licence

Copyright (C) 2024-2026 Khaleel Ahmad. GNU Affero General Public License v3.0 or later, see
[LICENSE](LICENSE). No warranty.
