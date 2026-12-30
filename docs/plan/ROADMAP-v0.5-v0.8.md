# NeuroShield Core: roadmap v0.5 to v0.8

Kickoff brief for the agent thread that works on this repository. Read this file, then `AGENTS.md`, `SDD.md`, and `BRD.md`, before you write code.

## Status, 2026-12-30

All four milestones are tagged and released: v0.5.0, v0.6.0, v0.7.0 and v0.8.0. Everything below this section is the original brief, kept as written; "Current state" describes v0.4, before the work.

| Milestone | Acceptance | Outcome |
|---|---|---|
| v0.5 | Tests and lint pass, CI green, a measured latency table from two real devices, no unsupported README claim | Met, except that the table comes from one device (owner decision, recorded under v0.5 below). POCO X7 Pro: CPU p50 1.45 to 1.50 ms, GPU p50 5.74 to 5.98 ms. Data in `docs/benchmarks/v0.5`. |
| v0.6 | A pull request with a hardcoded secret or a vulnerable dependency fails CI, shown with a throwaway PR | Met: pull requests #1 (dependency) and #2 (secret), linked from `docs/security/pipeline.md`. The MobSF gate has a baseline but has not been shown failing in CI. |
| v0.7 | Three security controls, each covered by a test; an evaluation set of 20 to 30 prompts with its pass rate | Met: 24 prompts, 24 of 24 on the Gemini API, no money moved in the 12 safety cases. Reports in `docs/evals`. |
| v0.8 | A Gemini Nano backend behind the same interface with a cloud fallback; on-device versus cloud latency and pass rate on tested devices | Met on one phone: Gemini Nano 19 of 24 (12 of 12 safety cases) at a median 1.7 s per prompt, Gemini API 24 of 24 at 3.7 s. The backend uses the single-prompt Prompt API; the multi-turn agent API is alpha and was not used. |

Still open: a second device; a GPU failover on a real device (the GPU loaded on the phone tested); the front and back cameras checked separately; the keyboard fix on Android versions below 15; CodeGraph is not initialized in the repository, so the `codegraph sync` step of the milestone gate was skipped.

## Why this work exists

NeuroShield is the lead project in the owner's portfolio. The owner is a Senior Software Engineer (Android) in mobile banking, and recruiters ask about three things: on-device AI, mobile security, and AI-assisted delivery. This roadmap turns NeuroShield into one product that answers all three: **a secure on-device AI SDK for Android banking apps**.

The work matters only if every claim in the README is true and backed by a measurement. A techlead will open the code. A claim that the code does not support costs more credibility than a missing feature.

## Current state, audited 2026-12-28

The README and the source code disagree:

| README says | Code does |
|---|---|
| Inference on LiteRT / ONNX / NNAPI / Vulkan | No ML runtime is linked. `core/ai/src/main/cpp/CMakeLists.txt` links only `log`, `jnigraphics`, `android`. |
| Face liveness and document-boundary models | `core/ai/src/main/assets/models/*.bin` are 2,092-byte custom blobs (`_LIV`, `_DOC` magic). The "model" is a hand-written 8x8 INT8 NEON convolution over 64 fixed weights in `neuroshield_ai_jni.cpp`. |
| NPU / GPU / CPU routing with 50 ms failover | `AcceleratorRouter` detects NNAPI and Vulkan support, but every path executes on the CPU kernel. 50 ms is a design target, never measured. |
| Benchmark results per accelerator | `benchmark_artifacts/benchmark_report.*` label numbers NPU/GPU/CPU, but all came from the same CPU code. Treat them as invalid. |

What is real and worth keeping: DirectByteBuffer frame mapping, the NEON code, `/proc/self/maps` and `/proc/self/status` inspection, StrongBox/TEE key vault, `explicit_bzero`, JankStats telemetry, the multi-module layout, 14 unit-test files, and GitHub Actions CI.

## Conflict with AGENTS.md (decide before M1)

AGENTS.md NFR-03 requires a zero-dependency core AAR of 1.8 MB or less, and forbids libraries outside the version catalog. LiteRT and ML Kit add several MB. Proposed resolution, to confirm with the owner and then record in AGENTS.md and SDD.md:

- Keep `:core:ai` dependency-free. It defines the inference contract and keeps the NEON CPU path as the zero-dependency fallback.
- Add adapter modules that apps opt into: `:core:ai-litert` (LiteRT) and `:core:genai` (ML Kit GenAI / Gemini API). Adapters depend only on `:core:common`, which keeps the rule that core modules never depend on each other.
- Measure and publish the size of each AAR. The 1.8 MB budget applies to the core modules only.

## Milestones

Each milestone ends with a tagged release, an updated README, and real-device evidence. Do not start the next milestone until the current one passes its acceptance checks.

### v0.5: real on-device inference (start here)

Goal: replace the fake models with a real model and real per-delegate measurements.

1. Add `:core:ai-litert` with LiteRT from Google's Maven repository. Pin the version in `gradle/libs.versions.toml`.
2. Pick one real vision model with a permissive license, for example MediaPipe BlazeFace short-range (face detection), and record its source, license, and checksum in `docs/models.md`. If no suitable open liveness model exists, rename the feature to face detection. Do not keep the word "liveness" unless a liveness model is actually used.
3. Run the model through the existing zero-copy path, using DirectByteBuffer input where LiteRT allows it. If it requires a copy, document where and why.
4. Delegates: CPU (XNNPACK), GPU delegate, and NNAPI where available. NNAPI is deprecated from Android 15. Show it as legacy, or replace it with the vendor NPU path that LiteRT supports, and say which in the README.
5. Rewrite `AcceleratorRouter` so the reported backend is the one that actually ran. Measure the failover time instead of asserting it.
6. Benchmark: 100 warm iterations per delegate after 10 warm-up runs. Report p50 and p95 latency, the model init time, and the device model and Android version. Run on real devices through the BrowserStack runner pattern from `nanokernel_mobile/docs/verification/phase4.md`, or on a local device. Never use an emulator for these numbers.
7. Delete or regenerate `benchmark_artifacts/benchmark_report.*`. Remove the fake `.bin` models.
8. Rewrite the README stack and claims so each one points to code or a measurement.

Acceptance: `./gradlew test lint` passes, CI is green, the README has a measured latency table from at least two real devices, and the README makes no claim the code does not support.

Owner decision, 2026-12-30: one real device is enough for v0.5. BrowserStack App Automate had no testing time left, so the table comes from a single phone over ADB.

### v0.6: Mobile DevSecOps pipeline

Goal: the security story is visible in CI, and other repos can copy the pipeline.

- Static scan of the release APK with MobSF (Docker in GitHub Actions). Fail the PR on new high-severity findings compared with a committed baseline.
- Dependency vulnerability scan (osv-scanner) and secret scan (gitleaks).
- Generate a report that maps the SDK's controls to OWASP MASVS, such as MASVS-RESILIENCE and MASVS-STORAGE, in `docs/security/masvs.md`.
- Put the README badge and the setup steps in a reusable section, so the pipeline can be copied into another Android repo.

Acceptance: a PR that adds a hardcoded secret or a vulnerable dependency fails CI. Show it with a throwaway PR, linked from the docs.

### v0.7: secure agent demo, cloud model first

Goal: an AI agent inside a banking-style app, protected by the SDK's security controls.

- Replace or extend `:app` with a personal-finance assistant that answers questions over local sample transactions. Use synthetic data only.
- `:core:genai` provides the model interface. The first backend is the Gemini API with tool calling. Read the API key from local config, and never commit it.
- Security controls, each covered by a test:
  1. **Integrity gate:** the agent refuses to run when root, hook, or tamper checks fail.
  2. **Tool-call policy:** an allow-list of tools with argument validation. Money-moving tools need explicit user confirmation, and prompt-injection attempts in the transaction data must not trigger them.
  3. **Data minimization:** send only the fields a tool needs, and zeroize buffers after use.
- Add a small evaluation set of 20 to 30 prompts, including injection cases, and report the pass rate.

### v0.8: on-device agent with Gemini Nano

- Add a Gemini Nano backend through ML Kit GenAI on AICore, behind the same interface, with fallback to the cloud backend when the device lacks support.
- The multi-turn agent API (`com.google.mlkit:genai-agent`) is in developer preview and supported on a limited set of devices. Check availability before you start, and fall back to the single-prompt GenAI APIs if needed.
- Report on-device versus cloud latency and the evaluation pass rate, on the devices you actually tested.

## Rules for this thread

- Keep the AGENTS.md coding philosophy: smallest working diff, no speculative abstractions, and `// shortcut:` notes.
- Keep the license as PolyForm Noncommercial 1.0.0.
- Use no code, configuration, documents, or names from the owner's employer (OCB). Use only public APIs and synthetic data.
- Commit with conventional commits. Ask the owner before pushing, creating releases, or changing repository settings.
- At the end of each milestone, report the measured numbers and anything left unverified. The owner will copy them into the CV and LinkedIn.

## CV and portfolio hand-off

After v0.5, the CV line can say, for example: "Built an Android SDK that runs a LiteRT model through CPU/GPU delegates with zero-copy camera input; p50 X ms on <device>." Use the real number and the real device, and nothing more.
