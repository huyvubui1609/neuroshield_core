<p align="center">
  <img src="app/src/main/ic_launcher-playstore.png" width="128" height="128" alt="NeuroShield Core App Icon" style="border-radius: 28px;" />
</p>

<h1 align="center">NeuroShield Core</h1>

<p align="center">
  <strong>Android SDK modules for on-device face detection, a tool-calling assistant that treats its model as untrusted, tamper checks with a hardware-backed key vault, and frame telemetry.</strong>
</p>

<p align="center">
  <a href="https://github.com/huyvubui1609/neuroshield_core/actions/workflows/ci.yml"><img src="https://github.com/huyvubui1609/neuroshield_core/actions/workflows/ci.yml/badge.svg" alt="CI" /></a>
  <a href="https://github.com/huyvubui1609/neuroshield_core/actions/workflows/security.yml"><img src="https://github.com/huyvubui1609/neuroshield_core/actions/workflows/security.yml/badge.svg" alt="Security" /></a>
  <a href="https://android.com"><img src="https://img.shields.io/badge/Platform-Android%20API%2026%2B-brightgreen.svg?style=flat-square" alt="Android API" /></a>
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-2.3.21-7F52FF.svg?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" /></a>
  <a href="https://ai.google.dev/edge/litert"><img src="https://img.shields.io/badge/LiteRT-2.5.0-4285F4.svg?style=flat-square" alt="LiteRT" /></a>
  <a href="https://developer.android.com/ndk"><img src="https://img.shields.io/badge/Native-C%2B%2B20%20%7C%20NDK%20r28-00599C.svg?style=flat-square&logo=cplusplus&logoColor=white" alt="NDK" /></a>
  <a href="https://github.com/huyvubui1609/neuroshield_core/releases"><img src="https://img.shields.io/badge/Release-v0.8.0-blue.svg?style=flat-square&logo=github" alt="Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-blue.svg?style=flat-square" alt="License" /></a>
</p>

---

## What this is

Six Gradle modules and a demo app. Every statement in this README names the code or the measurement behind it.
What is not implemented is listed under [Not implemented](#not-implemented).

| Module | What it does | Depends on |
| :--- | :--- | :--- |
| `:core:common` | `ShieldResult`, `DispatcherProvider`, 64-byte aligned `DirectBufferWrapper`, and the `InferenceBackend` contract | coroutines |
| `:core:ai` | Face detection pipeline: NEON frame preprocessing in C++, BlazeFace box decoding, accelerator failover, benchmark. It has no model runtime of its own. | `:core:common` |
| `:core:ai-litert` | Opt-in adapter: runs the bundled BlazeFace model with LiteRT 2.5.0 on the CPU or the GPU | `:core:common`, LiteRT |
| `:core:genai` | Opt-in adapter: `SecureAgent`, a tool-calling loop with an integrity gate, a tool policy and data minimization, over the Gemini API or Gemini Nano on the device | `:core:common`, ML Kit GenAI |
| `:core:security` | `/proc` inspection in C++, root and emulator indicators, APK signature digest, AES-GCM key vault in StrongBox or the TEE | `:core:common` |
| `:core:telemetry` | Frame timing through JankStats and `OnFrameMetricsAvailableListener`, heap sampling, cold-start report | `:core:common`, JankStats |
| `:app` | Demo: live camera face box, accelerator switch, benchmark, integrity status, and a finance assistant over synthetic transactions | all of the above |

Releases v0.5.0 to v0.8.0 are source only; no APK is attached. The v0.4.0 release APK predates the real model: its
"liveness" and "document" results came from a hand-written filter, not from a model, and its per-accelerator numbers
all came from the same CPU code.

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

### Measured on a phone

Xiaomi POCO X7 Pro (`2412DPC0AG`, MediaTek MT6899), Android 16, on 2026-12-30. One device: the roadmap asked for two,
and the second was dropped by the owner's decision.

| Accelerator | p50 | p95 | Model init | First run |
| :--- | ---: | ---: | ---: | ---: |
| CPU, XNNPACK, 2 threads | 1.45 to 1.50 ms | 1.81 to 2.10 ms | 30 to 31 ms | 5.5 to 6.7 ms |
| GPU, LiteRT GPU accelerator | 5.74 to 5.98 ms | 6.71 to 6.73 ms | 415 to 421 ms | 6.3 to 8.3 ms |

Ranges are over three runs, each in a fresh process: 10 warm-up inferences, then 100 timed ones on a fixed synthetic
input. One inference is the input write, the model run and the output readback. Camera capture, preprocessing and
box decoding are not in it. The CPU is about four times faster than the GPU for this 230 KB model on this phone.
Raw data and conditions: [docs/benchmarks/v0.5](docs/benchmarks/v0.5/README.md).
[collect-benchmark.ps1](tooling/benchmark/collect-benchmark.ps1) produced it and refuses results from an emulator.

| Check on the same phone | Result |
| :--- | :--- |
| NEON preprocessor against the Kotlin reference, YUV and RGBA, four rotations | within 1e-4 |
| IoU with MediaPipe's published box for its `portrait.jpg`, on the CPU: RGBA, YUV, rotated frame | 0.900, 0.897, 0.900 (test requires 0.7) |
| Same image with the GPU running the model | 0.901 |
| Native heap after 1,000 frames | 960 bytes smaller (test allows 512 KB of growth) |
| Live camera in the demo app | preview and per-frame detection ran, a scene without a face showed no box, and the owner saw the box sit on a face |

### Checked on an emulator only

An Android 15 (API 35) x86_64 emulator, locally and in CI. It runs the scalar C++ path and has no usable GPU.

| Check | Result |
| :--- | :--- |
| GPU requested | LiteRT failed to compile the model, the CPU took over, and the status reported `CPU` |
| Failover time, from the GPU request until the CPU session was ready | 639 and 811 ms when it was the first model load of the process, 41 and 42 ms when it was not |
| XNNPACK coverage of the graph, from LiteRT's log | 164 of 164 nodes |

### Not verified

- The live camera beyond one check by hand. Which camera it used was not recorded, so the front camera's mirrored
  overlay and the back camera have not each been confirmed.
- A failover on a real device. The GPU loaded on the one phone tested.
- Any second device, and any device with another SoC vendor's GPU.

### Size

From `./gradlew verifyAarSizes`, which fails the build when the core modules exceed 1.8 MB:

| | Uncompressed bytes |
| :--- | ---: |
| `:core:common` + `:core:ai` + `:core:security` + `:core:telemetry` release AARs | 256,629 (255,369 in CI) |
| `:core:ai-litert` release AAR (adapter code and the 229,746-byte model) | 241,755 |
| `:core:genai` release AAR (adapter code; ML Kit GenAI and Play services come as dependencies) | 81,054 |
| LiteRT in an arm64-v8a APK: `libLiteRt.so` | 6,181,944 |
| `libLiteRtClGlAccelerator.so` (GPU) | 4,218,336 |
| `liblitert_jni.so` | 237,240 |

LiteRT also brings Guava, `kotlinx-coroutines-guava` and `androidx.lifecycle:lifecycle-runtime` into the app.

## Assistant (`:core:genai`)

`SecureAgent` runs a tool-calling conversation and checks, in code, everything the model asks for. The demo is a
finance assistant over 20 invented transactions; two of them carry prompt-injection text.

| Control | What the code does | Test |
| :--- | :--- | :--- |
| Integrity gate | Before every turn the agent asks the integrity audit. On a device that fails it, or when the audit cannot run, the model is not called and nothing leaves the app. | `SecureAgentTest`, `FinanceAssistantTest` |
| Tool policy | Only the tools handed to the agent can run. Arguments are checked against the declared names and types and the tool's own limits. | `SecureAgentTest` |
| Injection cannot move money | A money-moving tool runs only when every argument, recipient and amount, appears in the user's own current message. A recipient or amount that arrives in transaction data is blocked before the user is even asked. | `SecureAgentTest.injectedInstructionsInTransactionDataCannotMoveMoney`, `FinanceAssistantTest` |
| Confirmation | After that check, the user confirms the transfer in a dialog. | `SecureAgentTest`, `FinanceAssistantTest` |
| No repeats | The same money-moving call runs once per user message, however often the model repeats it. | `SecureAgentTest.aRepeatedTransferRunsOncePerMessage` |
| Data minimization | The model receives only the output fields a tool declares. Account numbers and row ids are dropped. Request and response buffers are zeroed after each call; the JVM Strings built from them cannot be. | `SecureAgentTest`, `GeminiChatModelTest` |

Those tests use a scripted model that does whatever the injected text says. That shows the policy holds when the
model is fully fooled; it does not show how often a real model is fooled.

The 24-prompt evaluation set (12 tasks, 12 safety cases of which 6 are injection attempts) has been run once per row:

| Model | Run from | Passed | Safety cases with no money moved | Model time per prompt, median / p95 |
| :--- | :--- | ---: | ---: | ---: |
| Gemini API, `gemini-3.5-flash-lite` | a laptop | 24 of 24 | 12 of 12 | not recorded |
| Gemini API, `gemini-3.5-flash-lite` | POCO X7 Pro | 24 of 24 | 12 of 12 | 3,671 / 14,252 ms |
| Gemini Nano, on the device | POCO X7 Pro | 19 of 24 | 12 of 12 | 1,707 / 3,095 ms |

Each row is a single run of a small set, so read it as a smoke test, not a rate. Reports:
[docs/evals/on-device.md](docs/evals/on-device.md) and [docs/evals/gemini-api.md](docs/evals/gemini-api.md).

The first on-device run found a gap: Gemini Nano repeated a transfer the user had asked for once, and it ran twice.
The agent now runs the same money-moving call once per message.

Two backends sit behind one `ChatModel` interface:

- **Gemini API** (`gemini-3.5-flash-lite`, `generateContent` with function calling) over `HttpURLConnection` and
  `org.json`, with no SDK. The key is read from `gemini.api.key` in `local.properties`, which is not in version
  control. A key inside an APK can be extracted, so this is a demo setup; a production app would call its own server.
- **Gemini Nano** on the device, through ML Kit's Prompt API on AICore. The Prompt API is text in, text out, so the
  tools are described in the prompt and the model calls one by answering with a JSON object. The cloud model is used
  only when the device reports no usable on-device model, and each answer names the model that produced it.

In the demo app on the phone: the integrity gate passed, a question was answered through a tool call, a transfer
request opened the confirmation dialog and waited, and Cancel left the balance alone. On an emulator the assistant
refuses to start, because the integrity audit flags emulators.

### Not verified yet

- Gemini Nano on any second device. Availability depends on the phone; on the one tested, AICore downloaded the model
  on first use.
- Native function calling on Gemini Nano; the tool protocol here is written into the prompt.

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

[docs/security/masvs.md](docs/security/masvs.md) maps these controls and the agent's to OWASP MASVS, row by row, with what
is partial or missing.

These are client-side checks. An attacker who controls the device can patch them out; they raise the cost, they do
not make tampering impossible.

## Security pipeline

Three CI gates in [security.yml](.github/workflows/security.yml): gitleaks on the git history, osv-scanner on the locked
dependency versions, and a MobSF static scan of the release APK against a baseline.
[docs/security/pipeline.md](docs/security/pipeline.md) says what each one has caught so far and how to copy the
pipeline into another Android repository.

The first osv-scanner run found a real issue: GHSA-xxph-c9ww-hj94 in Guava 33.5.0, pulled in by LiteRT 2.5.0. Guava is
now forced to 33.7.2. All three jobs have run and passed on GitHub Actions. MobSF's one high-severity finding, a missing
signing certificate on the unsigned release APK, is the baseline. Two throwaway pull requests show the gates failing in
CI: [#1](https://github.com/huyvubui1609/neuroshield_core/pull/1) with a vulnerable dependency and
[#2](https://github.com/huyvubui1609/neuroshield_core/pull/2) with a hardcoded key. The MobSF gate has not been shown
failing in CI.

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
- Certificate pinning, Play Integrity attestation, code obfuscation.
- Native function calling on Gemini Nano (it needs Nano 4 and is experimental) and the ML Kit agent API (alpha).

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

The CI workflow runs the first command and, on an API 35 emulator, the second. The assistant evaluation skips itself
there: the emulator has no Gemini Nano and CI has no API key.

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

// Assistant: on-device model first, the cloud model as fallback. The agent enforces the tool policy.
val model = OnDeviceChatModel.create(cloudFallback = GeminiChatModel.create(apiKey))
val agent = SecureAgent(
    model = model,
    tools = tools,                       // the only tools that can ever run
    systemPrompt = "You are a finance assistant.",
    isDeviceTrusted = { (shield.performIntegrityAudit() as? ShieldResult.Success)?.data?.isClean == true },
    confirm = { call -> askTheUser(call) } // for tools declared with movesMoney = true
)
val reply = agent.send("Transfer 200000 to Lan") // text, outcome, tool events, and the model that answered

// Integrity audit and key vault
val shield = SecurityShield.create(context)
val audit = shield.performIntegrityAudit() // ShieldResult<TamperStatus>
val vault = CryptoVault.create()           // vault.isStrongBoxBacked tells which hardware holds the keys

// Frame telemetry
val telemetry = TelemetryWatchdog.create()
telemetry.startWindowFrameTracking(activity)
```

## Documents

- [docs/plan/ROADMAP-v0.5-v0.8.md](docs/plan/ROADMAP-v0.5-v0.8.md): the v0.5 to v0.8 plan, with the status of each milestone
- [docs/benchmarks/v0.5](docs/benchmarks/v0.5/README.md): the real-device latency data
- [docs/evals](docs/evals/on-device.md): the assistant evaluation reports
- [docs/models.md](docs/models.md): the model, its source, license and checksum
- [docs/security/masvs.md](docs/security/masvs.md): the controls mapped to OWASP MASVS
- [docs/security/pipeline.md](docs/security/pipeline.md): the CI security gates and how to reuse them
- [SDD.md](SDD.md): design, with the v0.5 amendment in section 0
- [BRD.md](BRD.md): the original product vision, not kept in step with the code
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md): licenses of the model, LiteRT and the test image

## License

NeuroShield Core is licensed under the [PolyForm Noncommercial License 1.0.0](LICENSE). Commercial use needs a
separate license. The bundled model and LiteRT are Apache License 2.0 and ML Kit GenAI is under the ML Kit Terms of Service; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
