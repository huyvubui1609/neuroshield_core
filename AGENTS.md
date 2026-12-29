# AGENTS.md — NeuroShield Core Platform

> **Operating guidelines, architectural boundaries, and development rules for AI Agents working on `neuroshield_core`.**  
> Every interaction, architectural proposal, and code modification must strictly adhere to the standards outlined below, [BRD.md](BRD.md), [SDD.md](SDD.md), and [libs.versions.toml](gradle/libs.versions.toml).

---

## 1. Project Vision & Core Commandments

**NeuroShield Core** (`NEUROSHIELD-CORE-V1`) is a source-available Native Mobile Infrastructure SDK with zero-dependency core modules and opt-in runtime adapters, plus an interactive Benchmark Studio application (`:app`). It unifies **Edge AI Inference**, **Mobile Security**, and **Runtime Telemetry**.

### ⚠️ Strict Architectural Commandments:

1. **Zero-Copy Memory Semantics (NFR-01):**
   - **Never** perform intermediate memory copies or conversions (e.g., Bitmap/ByteArray re-allocation) between Android Camera YUV frames, the JVM, and C++ native tensors.
   - Always map frames through `DirectByteBuffer` (`GetDirectBufferAddress`) utilizing 64-byte SIMD-aligned boundaries.
   - One copy is accepted, at the LiteRT boundary: `TensorBuffer.write(ByteBuffer)` copies the 128x128x3 float32 model input (196,608 bytes), because LiteRT's Kotlin API cannot wrap caller memory. Camera planes are still read in place.
2. **Hardware Root of Trust (NFR-02):**
   - Cryptographic keys and biometric auth tokens must reside strictly in the Android Hardware Security Module (**StrongBox Keymaster**) with automated, graceful fallback to standard **TEE** on non-HSM devices.
   - Software-fallback cryptography in user RAM is prohibited for master secrets.
3. **Kernel-Level Native Anti-Tamper (FR-SEC-01):**
   - Inspect `/proc/self/maps` and `/proc/self/status` directly via low-level C++20 POSIX system calls (`openat`, `read`, `close`) using stack-allocated buffers.
   - **Never** rely solely on Java APIs (e.g., `File.exists()`), which are trivially bypassed by dynamic hooking (Frida, Xposed, Magisk).
4. **Deterministic Thread Isolation (NFR-04):**
   - **Never** execute AI inference, native memory scans, file I/O, or telemetry aggregation on the Android Main UI Thread (`Dispatchers.Main`).
   - Strictly route tasks: UI on Main, Inference on `Dispatchers.Default` / C++ thread pools, Security/IO on `Dispatchers.IO`, Telemetry on dedicated background `HandlerThread`.
   - A LiteRT session owns one dedicated thread, because LiteRT expects a model to be created, run and closed on the same thread.
5. **Zero-Dependency Core, Opt-In Adapters (NFR-03):**
   - The four core modules (`:core:common`, `:core:ai`, `:core:security`, `:core:telemetry`) together must remain $\le 1.8\text{ MB}$ uncompressed and bring in no third-party runtime. `./gradlew verifyAarSizes` enforces this.
   - A model runtime lives in an adapter module that an app opts into: `:core:ai-litert` for LiteRT, `:core:genai` for the Gemini API and Gemini Nano (ML Kit GenAI). Adapters are exempt from the size budget; the same task measures them and the README publishes the numbers.
   - Every dependency, core or adapter, is pinned in [gradle/libs.versions.toml](gradle/libs.versions.toml). Libraries outside the catalog are prohibited.
6. **Strict Multi-Module Boundary & Encapsulation:**
   - Core submodules (`:core:ai`, `:core:security`, `:core:telemetry`) must **never** depend on each other. All shared contracts flow through `:core:common`.
   - A model is untrusted. Anything a language model asks for goes through `SecureAgent`: the integrity gate, the tool allow-list with argument checks, the quoted-from-the-user rule and confirmation for money-moving tools, and the output field allow-list. Never call a tool straight from model output.
   - Adapter modules depend on `:core:common` and their runtime only. Core modules never depend on an adapter; the inference contract (`InferenceBackend`) lives in `:core:common`.
   - All internal implementation classes and native JNI bindings must use `internal` visibility. Public API surface is restricted strictly to module interfaces and companion factories (`Factory.create(...)`).

---

## 2. Coding Philosophy (Ponytail — Lazy Senior Dev Mode)

Adopt the **Ponytail** engineering ethos: *The best code is the code never written. Solve the entire problem with the minimum amount of new code.*

- **YAGNI (You Aren't Gonna Need It):** Reject over-engineering. Skip unrequested abstractions, generic wrappers, and speculative configurability.
- **Shortest Working Diff:** Aim for the minimal diff that completely satisfies the scope—including callers, tests, and configurations.
- **No Speculative Code:** Keep values in the form the platform natively provides. Deletion beats addition.
- **Explicit Shortcut Tracking:** If an intentional shortcut is taken, annotate it immediately with:
  `// shortcut: <known limit>, <when to upgrade>`
- **Concise Reporting:** Conclude responses with 1–2 plain sentences stating what was skipped or unverified and any technical risk the user must know.

---

## 3. UI/UX Standards for `:app` Benchmark Playground
*(The 3-Skill Strategy: `/ui-ux-pro-max`, `/hallmark`, and `/impeccable`)*

All agents designing, generating, or modifying UI components in `:app` (Jetpack Compose Material 3) must strictly adhere to the following 3-pillar synergy:

### Pillar 1: Knowledge & Design System Tokens (`/ui-ux-pro-max`)
- **Theme:** High-Integrity Cyber / FinTech Telemetry (Dark Mode First).
  - Background: Deep carbon/obsidian (`#0D1117`, `#161B22`).
  - Surfaces: `#21262D`, outline `#30363D`.
  - Integrity Status: Emerald green (`#2EA043`) for Clean Integrity, Crimson (`#DA3633`) for Frida/Root Tamper Alert.
  - Accelerator Accents: Amber Gold (`#D29922`) for GPU, Slate Gray (`#8B949E`) for CPU. Electric Cyan (`#388BFD`) is the primary action accent and stays reserved for an NPU path that is not implemented.
- **Typography & Ergonomics:**
  - Tabular Telemetry: `JetBrains Mono` for real-time frame times (ms), P95/P99 latency, FPS, and memory addresses.
  - Interface Labels: `Inter` / System Sans for HUD descriptions and benchmark labels.
  - Touch Targets: Strictly minimum `48dp x 48dp` for all interactive elements.
  - Contrast Ratio: Minimum `4.5:1` (WCAG 2.1 AA) across all text and HUD indicators.

### Pillar 2: Anti-Slop Layout Craftsmanship 0 → 1 (`/hallmark`)
- **Banned AI Tropes:**
  - **NO** generic purple-to-blue gradient cards.
  - **NO** nested cards-inside-cards or nested rounded containers.
  - **NO** decorative emoji icons, faux badges, or middle-dot meta strings.
- **Industrial HUD Aesthetics:**
  - Single-screen dashboard fitting all key telemetry above the fold without vertical scroll churn.
  - Real-time video preview surface with clean, single-pixel bounding-box Canvas overlays (zero recomposition overhead).
  - Pinned corner FPS/telemetry sparklines.

### Pillar 3: Direction, Hardening & Quality Gates 1 → N (`/impeccable`)
- **Tuning Verbs:**
  - `bolder`: Primary performance metrics (P99 latency, dropped frames count, integrity status).
  - `quieter`: Secondary static hardware specs (SoC model, Android Build ID).
- **State Hardening (`harden`):**
  - Explicit handling of camera permission denied/revoked, camera disconnect, and orientation changes.
  - Empty-state UI with clear instructions before the first 100-iteration benchmark is triggered.
  - Fallback banner if StrongBox is unavailable and standard TEE encryption is active.
- **Quality Gates:**
  - Mandatory review using Nielsen Heuristics (`critique`) and accessibility/recomposition audits (`audit`) before marking Phase 4 tasks complete.

---

## 4. Accelerators & Memory Lifecycle

`:core:ai` asks an `InferenceBackend` to load the model on one accelerator. The accelerator shown in the UI and in reports is the one the loaded session runs on, never the one that was requested.

| Accelerator | Runtime (`:core:ai-litert`, LiteRT 2.5.0) | Behavior |
| :--- | :--- | :--- |
| **`CPU`** | XNNPACK | Default. Works on every supported ABI. |
| **`GPU`** | LiteRT GPU accelerator (OpenCL, OpenGL fallback) | Loaded with GPU as the only accelerator, so LiteRT cannot silently run the model on the CPU. If loading fails or part of the graph would run on the CPU, `AcceleratorRouter` loads the CPU instead and records how long the failover took. |

Not implemented: NNAPI (LiteRT 2.x has no NNAPI delegate) and the vendor NPU runtimes. Do not describe either as supported. Failover time is a measured value in `AcceleratorStatus.failoverMs`; no latency target is asserted.

### Memory Lifecycle:
```
Camera planes (YUV_420_888, direct buffers) ──► GetDirectBufferAddress (JNI, read in place) ──► NEON sampling into the
64-byte aligned input tensor (128x128x3 float32) ──► TensorBuffer.write (the one copy) ──► LiteRT ──► outputs read into
preallocated direct buffers ──► BlazeFace decode + NMS ──► face boxes. The input tensor is zeroed after every frame.
```

---

## 5. Architectural Directory Layout

```
neuroshield_core/
├── app/                                       # Benchmark Studio & Compose Playground
│   └── src/main/kotlin/dev/antigravity/...    # Dashboard, Camera HUD, Benchmarks
├── core/
│   ├── common/                                # Zero-dependency contracts & dispatchers
│   │   └── src/main/kotlin/...                # ShieldResult<T>, ShieldError, DirectBufferWrapper
│   ├── ai/                                    # Face detection pipeline (no model runtime)
│   │   ├── src/main/cpp/                      # C++20 JNI, NEON frame preprocessing
│   │   └── src/main/kotlin/...                # AiEngine, AcceleratorRouter, BlazeFace decoder
│   ├── ai-litert/                             # Opt-in adapter: LiteRT runtime and the BlazeFace model
│   │   └── src/main/kotlin/...                # LiteRtBackend (InferenceBackend over CompiledModel)
│   ├── genai/                                 # Opt-in adapter: SecureAgent, Gemini API and Gemini Nano backends
│   │   └── src/main/kotlin/...                # ChatModel, Tool, SecureAgent, GeminiChatModel, OnDeviceChatModel
│   ├── security/                              # Anti-Tamper Shield & Keystore Vault
│   │   ├── src/main/cpp/                      # POSIX /proc scanner, explicit_bzero zeroization
│   │   └── src/main/kotlin/...                # SecurityShield, CryptoVault, Biometrics
│   └── telemetry/                             # Performance Watchdog & Jank Tracker
│       └── src/main/kotlin/...                # TelemetryWatchdog, JankStats, MemoryTracker
├── gradle/
│   └── libs.versions.toml                     # Locked Gradle Version Catalog
└── AGENTS.md                                  # This operating guideline
```

---

## 6. Codebase Intelligence & Navigation (CodeGraph & Graphify — MANDATORY)

> ⚠️ **MANDATORY TOKEN-SAVING & CONTEXT PRESERVATION CONSTRAINTS:**  
> This project leverages **CodeGraph** (AST symbol-level navigation) and **Graphify** (macro-architecture knowledge graph).  
> **NEVER** perform mass unstructured `read_file` calls or shell grepping without consulting the graph tools first!

### 🎯 Navigation Protocols:
1. **Symbol-Level Navigation $\rightarrow$ BẮT BUỘC CodeGraph:**
   - Locate class definitions, methods, call chains, and test coverage:
     - Use MCP tool: `codegraph_explore` (returns verbatim source + call paths in a single turn).
     - Or CLI: `codegraph explore "<symbol or question>"`, `codegraph callers "<symbol>"`.
2. **Macro-Architecture & Cross-Module Dependencies $\rightarrow$ BẮT BUỘC Graphify:**
   - Understand high-level relationships, multi-module dependency flows, and God-node detection:
     - Use CLI: `graphify query "<architectural question>"`, `graphify path "<Source>" "<Target>"`.
     - Or review `graphify-out/GRAPH_REPORT.md` when present.

### 🔄 Phase Lifecycle Sync Strategy:
| Phase Stage | Action Required | Goal & Resource Optimization |
| :--- | :--- | :--- |
| **Phase Kickoff** | **READ / QUERY ONLY**<br>• Use `graphify query` for architecture context.<br>• Use `codegraph explore` for target symbols. | **DO NOT REBUILD.** Preserves 100% token budget by reusing existing index. |
| **During Development** | Rely on existing index; only run `codegraph sync .` after major structural refactoring. | Keeps context focused strictly on the shortest working diff. |
| **Phase Milestone Gate** | **MANDATORY SYNC:**<br>`codegraph sync .`<br>`graphify update .` | Locks architectural snapshot matching release milestone tags and detects architectural drift. |

---

## 7. Verification & Quality Assurance Workflow

Before signing off on any code change or milestone, execute the verification suite:

```powershell
./gradlew test lint assembleDebug verifyAarSizes
```

- **Zero-Tolerance Quality Gate:** Gradle compilation and unit tests must pass with **0 errors and 0 warnings**.
- **Device Gate:** `./gradlew :core:ai:connectedDebugAndroidTest :app:connectedDebugAndroidTest` on a device or emulator. Latency numbers are published only from real devices; an emulator run is a functional check.
- **Memory Safety Gate:** Zero native memory leaks across 1,000 consecutive inference cycles.
- **Binary Footprint Gate:** Total uncompressed core AAR contribution must remain $\le 1.8\text{ MB}$.

### 🌿 Solo Git Workflow (Trunk-Based, Spikes & Milestone Tags)

1. **Trunk-Based Development on `main`:**
   - Commit directly to `main` **ONLY** after completing all 4 mandatory pre-commit steps below.
   - Conventional commit style:
     - `feat(phase-1): implement core:common contracts and direct buffer wrapper`
     - `feat(security): implement c++ posix /proc scanner and explicit zeroization`
     - `fix(ai): handle npu driver initialization failure with cpu fallback`
2. **Spike Branches for High-Risk Research:**
   - Isolate volatile native experiments (e.g., raw Vulkan compute shaders, exotic NDK JNI bindings) in `spike/<feature-name>`.
   - Squash merge into `main` if successful; discard immediately if dead end.
3. **Milestone Tagging:**
   - Create annotated Git tags upon completing each Phase:
     `git tag -a v0.1.0-phase1 -m "Milestone: Phase 1 Foundation & Native Toolchain completed"`

### 🔒 MANDATORY PRE-COMMIT & PRE-PUSH GATE
> ⚠️ **STRICT ENFORCEMENT:** Never execute `git commit` or `git push` without verifying all 4 gates in order:

1. **Step 1: Quality Gate (Static Analysis & Unit Tests 100%)**
   - Run `./gradlew test lint assembleDebug verifyAarSizes`. Must pass with 100% test success and zero errors.
2. **Step 2: Ponytail Review & Audit Gate (`/ponytail-review` & `/ponytail-audit`)**
   - Verify minimal diff (YAGNI, no speculative code).
   - Ensure all edge cases and error branches have corresponding unit tests.
   - Verify all temporary shortcuts are registered in `// shortcut: <known limit>, <when to upgrade>`.
3. **Step 3: Security & Hygiene Gate (`/security-audit`)**
   - Verify native buffer zeroization (`explicit_bzero`) is called on sensitive paths.
   - Inspect `.gitignore` and `git status`: **Never** stage secrets (`*.jks`, `*.keystore`, `*.key`, `*.pem`, `local.properties`), binary model weights $> 5\text{MB}$, or build caches.
4. **Step 4: Audit Transparency**
   - Provide a concise summary in the response confirming all 4 checks passed.

---

## 8. Installed Plugins, MCP Tools & Specialized Skills Arsenal

AI Agents working on NeuroShield Core must proactively leverage the installed toolset:

### A. Android & NDK Tools (`android-cli-plugin`, `flutter_dart-mcp-server`)
- **Device & Layout Inspection:** Use `android-cli` and `android-device-hub` to mirror running emulators/physical devices, inspect layouts (`android layout`), and verify orientation resilience.
- **Compose Preview:** Use `compose-preview` sidecar (`android preview render`) to preview UI composables before runtime testing.

### B. UI/UX Pro Max, Hallmark & Impeccable Triumvirate
- **`/ui-ux-pro-max` (Design Intelligence):** Query typography pairings, cyber/telemetry color tokens, and WCAG AA contrast ratios.
- **`/hallmark` (Anti-Slop Craftsman 0 → 1):** Generate clean HUD screens, verify viewport layouts, and prevent AI visual clichés.
- **`/impeccable` (Design Director & Finisher 1 → N):** Execute tuning verbs (`bolder`, `quieter`, `harden`), critique UX with Nielsen Heuristics (`/impeccable critique`), and audit recomposition/accessibility (`/impeccable audit`).

### C. Security & Telemetry Arsenal
- **`/security-audit` (Comprehensive Security Audit):** Audit native `/proc` memory scanning, StrongBox Keystore binding, memory zeroization, and JNI boundary validation.
- **`/ponytail` & `/ponytail-audit`:** Perform per-change reviews and milestone-level code cleanliness audits to eliminate dead code and prevent architecture bloat.

### D. Gemini API & Docs MCP (`gemini-api_gemini-api-docs`)
- Search upstream Google LiteRT, Android NDK, and AI documentation for latest C/C++ and Kotlin API patterns.
