<p align="center">
  <img src="app/src/main/ic_launcher-playstore.png" width="128" height="128" alt="NeuroShield Core App Icon" style="border-radius: 28px;" />
</p>

<h1 align="center">NeuroShield Core</h1>

<p align="center">
  <strong>Android SDK modules for on-device face detection, tamper checks with a hardware-backed key vault, and frame telemetry.</strong>
</p>

<p align="center">
  <a href="https://github.com/huyvubui1609/neuroshield_core/actions/workflows/ci.yml"><img src="https://github.com/huyvubui1609/neuroshield_core/actions/workflows/ci.yml/badge.svg" alt="CI" /></a>
  <a href="https://android.com"><img src="https://img.shields.io/badge/Platform-Android%20API%2026%2B-brightgreen.svg?style=flat-square" alt="Android API" /></a>
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-2.3.21-7F52FF.svg?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" /></a>
  <a href="https://ai.google.dev/edge/litert"><img src="https://img.shields.io/badge/LiteRT-2.5.0-4285F4.svg?style=flat-square" alt="LiteRT" /></a>
  <a href="https://developer.android.com/ndk"><img src="https://img.shields.io/badge/Native-C%2B%2B20%20%7C%20NDK%20r28-00599C.svg?style=flat-square&logo=cplusplus&logoColor=white" alt="NDK" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-blue.svg?style=flat-square" alt="License" /></a>
</p>

---

## What this is

Five Gradle modules and a demo app. Every statement in this README names the code or the measurement behind it.
What is not implemented is listed under [Not implemented](#not-implemented).

| Module | What it does | Depends on |
| :--- | :--- | :--- |
| `:core:common` | `ShieldResult`, `DispatcherProvider`, 64-byte aligned `DirectBufferWrapper`, and the `InferenceBackend` contract | coroutines |
| `:core:ai` | Face detection pipeline: NEON frame preprocessing in C++, BlazeFace box decoding, accelerator failover, benchmark. It has no model runtime of its own. | `:core:common` |
| `:core:ai-litert` | Opt-in adapter: runs the bundled BlazeFace model with LiteRT 2.5.0 on the CPU or the GPU | `:core:common`, LiteRT |
| `:core:security` | `/proc` inspection in C++, root and emulator indicators, APK signature digest, AES-GCM key vault in StrongBox or the TEE | `:core:common` |
| `:core:telemetry` | Frame timing through JankStats and `OnFrameMetricsAvailableListener`, heap sampling, cold-start report | `:core:common`, JankStats |
| `:app` | Demo: live camera face box, accelerator switch, benchmark, integrity status | all of the above |

The v0.4.0 release APK predates the real model. Its "liveness" and "document" results came from a hand-written
filter, not from a model, and its per-accelerator numbers all came from the same CPU code. No build of the current
code has been released yet.

## Face detection

```
Camera2 Image planes (YUV_420_888, direct buffers)
        │  read in place through GetDirectBufferAddress, no copy
        ▼
NEON preprocessing (C++): rotate upright, letterbox to 128x128, YUV -> RGB, scale to [-1, 1]
        │  written straight into a 64-byte aligned direct buffer
        ▼
LiteRT CompiledModel: MediaPipe BlazeFace short-range, CPU (XNNPACK) or GPU (OpenCL/OpenGL)
        │  one copy in: TensorBuffer.write(ByteBuffer), 196,608 bytes. Outputs read into preallocated direct buffers
        ▼
BlazeFace decoding (Kotlin): 896 anchors, sigmoid, score >= 0.5, NMS at IoU 0.3
        ▼
Face boxes as fractions of the upright frame. The input buffer is zeroed after every frame.
```

| Claim | Where to check it |
| :--- | :--- |
| A real model runs, and the file is the one documented | [docs/models.md](docs/models.md); `ModelAssetTest` pins the size and SHA-256 |
| Camera planes are not copied before sampling | `nativePreprocess` in [neuroshield_ai_jni.cpp](core/ai/src/main/cpp/neuroshield_ai_jni.cpp); `Camera2PreviewManager` passes `Image` plane buffers |
| The one copy is at the LiteRT boundary | `LiteRtSession.run` in [LiteRtBackend.kt](core/ai-litert/src/main/kotlin/dev/antigravity/neuroshield/core/ai/litert/LiteRtBackend.kt). LiteRT's Kotlin API cannot wrap caller memory. |
| The native preprocessor matches a Kotlin reference to 1e-4 at every rotation, for YUV and RGBA | `FramePreprocessorNativeTest` (instrumented) and `FramePreprocessorTest` |
| The pipeline finds the face where MediaPipe does | `FaceDetectionDeviceTest`; results below |
| The reported accelerator is the one that ran | `LiteRtSession` loads with a single accelerator and rejects a GPU session that would run part of the graph on the CPU; `AcceleratorRouter` then loads the CPU and times the failover. `AcceleratorRouterTest`, `AiEngineImplTest`. |
| 1,000 frames do not grow the native heap | `FaceDetectionDeviceTest.aThousandFramesDoNotGrowTheNativeHeap` |

### Measured so far

All of the following ran on an Android 15 (API 35) x86_64 **emulator**. That is a functional check. It says nothing
about speed on a phone, and it runs the scalar C++ path, not the NEON one.

| Check | Result |
| :--- | :--- |
| IoU with MediaPipe's published box for its `portrait.jpg`, RGBA input | 0.900 (test requires 0.7) |
| Same image as a YUV 4:2:0 frame | 0.897 |
| Same image turned 270 degrees with `rotationDegrees = 90` | 0.900 |
| XNNPACK coverage of the graph, from LiteRT's log | 164 of 164 nodes |
| Native heap after 1,000 frames, measured twice | grew by 17,888 and 10,224 bytes (test allows 512 KB) |
| GPU requested on the emulator | LiteRT failed to compile the model, the CPU took over, the status reported `CPU` |

### Latency: not measured on a real device yet

There is no latency table, because no number has been measured on a phone. The benchmark is ready:
`InferenceBenchmarkDeviceTest` does 10 warm-up runs and 100 timed runs per accelerator on a fixed synthetic input,
and reports p50, p95, model init time, first-run time and the device. The timed section is input write, model run
and output readback. [collect-benchmark.ps1](tooling/benchmark/collect-benchmark.ps1) runs it over ADB or on
BrowserStack, writes one JSON file per device under `docs/benchmarks/`, and refuses results from an emulator.

Not verified on any device: the NEON path of the preprocessor, the GPU accelerator, and the live camera path
(sensor rotation, the mirrored front-camera overlay).

### Size

From `./gradlew verifyAarSizes`, which fails the build when the core modules exceed 1.8 MB:

| | Uncompressed bytes |
| :--- | ---: |
| `:core:common` + `:core:ai` + `:core:security` + `:core:telemetry` release AARs | 251,969 |
| `:core:ai-litert` release AAR (adapter code and the 229,746-byte model) | 241,755 |
| LiteRT in an arm64-v8a APK: `libLiteRt.so` | 6,181,944 |
| `libLiteRtClGlAccelerator.so` (GPU) | 4,218,336 |
| `liblitert_jni.so` | 237,240 |

LiteRT also brings Guava, `kotlinx-coroutines-guava` and `androidx.lifecycle:lifecycle-runtime` into the app.

## Security (`:core:security`)

- **`/proc` inspection in C++.** [neuroshield_security_jni.cpp](core/security/src/main/cpp/neuroshield_security_jni.cpp)
  reads `/proc/self/maps` with `openat`/`read` into a stack buffer and looks for Frida, Xposed, Substrate and Magisk
  library names. It reads `TracerPid` from `/proc/self/status`, and checks a function's first instructions for an
  ARM64 branch trampoline.
- **Root, emulator and repackaging indicators in Kotlin.** `SecurityShieldImpl` checks known `su` paths and build
  properties, and compares the SHA-256 of the APK signing certificate with an expected digest.
- **Key vault.** `CryptoVaultImpl` generates AES-GCM keys in the Android Keystore, asks for StrongBox, and falls back
  to the TEE when the device has none. Keys can require biometric authentication.
- **Zeroization.** Native buffers are cleared with `explicit_bzero` on API 28+, or a volatile loop below that.

These are client-side checks. An attacker who controls the device can patch them out; they raise the cost, they do
not make tampering impossible.

## Telemetry (`:core:telemetry`)

`TelemetryWatchdogImpl` registers a `Window.OnFrameMetricsAvailableListener` on its own `HandlerThread` and attaches
AndroidX JankStats. It classifies frames as normal, janky or frozen (700 ms), samples the JVM and native heap, and
reports cold-start timings recorded by `ColdStartTracer`.

## Not implemented

- NNAPI and vendor NPU runtimes. LiteRT 2.x has no NNAPI delegate; the NPU path needs per-vendor runtimes and was not built.
- Liveness or anti-spoofing, and document-boundary detection. The model detects faces. It does not tell a live face from a photo.
- Face keypoints. The model outputs six per face; only the box is decoded.
- Landscape screens. The demo uses the sensor orientation as the frame rotation, which is right in portrait only.
- A published AAR. The modules build from source.

## Build and verify

Requirements: JDK 17, Android SDK 35, NDK 28.2.13676358.

```bash
git clone https://github.com/huyvubui1609/neuroshield_core.git
cd neuroshield_core

# Unit tests, lint, debug build, and the AAR size gate
./gradlew test lint assembleDebug verifyAarSizes

# Instrumented tests, on a connected device or emulator
./gradlew :core:ai:connectedDebugAndroidTest :app:connectedDebugAndroidTest
```

The CI workflow runs the first command and, on an API 35 emulator, the second.

## Usage

```kotlin
// Face detection. The engine needs a backend; :core:ai-litert provides one.
val engine = AiEngine.create(LiteRtBackend.create(context))

when (val loaded = engine.initialize(Accelerator.GPU)) {
    is ShieldResult.Success -> {
        // loaded.data.active is the accelerator that runs the model.
        // It is CPU, with failoverMs set, when the GPU could not load it.
    }
    is ShieldResult.Failure -> { /* neither the GPU nor the CPU could load the model */ }
}

// One frame from an android.media.Image (YUV_420_888). The planes are read in place.
val frame = Frame.yuv420(
    y = image.planes[0].buffer, u = image.planes[1].buffer, v = image.planes[2].buffer,
    width = image.width, height = image.height,
    yRowStride = image.planes[0].rowStride,
    uvRowStride = image.planes[1].rowStride, uvPixelStride = image.planes[1].pixelStride,
    rotationDegrees = sensorOrientation
)
val result = engine.detectFaces(frame) // boxes, scores, timings, and the accelerator that ran

// Integrity audit and key vault
val shield = SecurityShield.create(context)
val audit = shield.performIntegrityAudit() // ShieldResult<TamperStatus>
val vault = CryptoVault.create()           // vault.isStrongBoxBacked tells which hardware holds the keys

// Frame telemetry
val telemetry = TelemetryWatchdog.create()
telemetry.startWindowFrameTracking(activity)
```

## Documents

- [docs/plan/ROADMAP-v0.5-v0.8.md](docs/plan/ROADMAP-v0.5-v0.8.md): what is planned and why
- [docs/models.md](docs/models.md): the model, its source, license and checksum
- [SDD.md](SDD.md): design, with the v0.5 amendment in section 0
- [BRD.md](BRD.md): the original product vision, not kept in step with the code
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md): licenses of the model, LiteRT and the test image

## License

NeuroShield Core is licensed under the [PolyForm Noncommercial License 1.0.0](LICENSE). Commercial use needs a
separate license. The bundled model and LiteRT are Apache License 2.0; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
