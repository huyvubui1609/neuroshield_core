# Graph Report - neuroshield_core  (2026-12-30)

## Corpus Check
- 99 files · ~56,663 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 33 file(s) not represented in the graph (top: .pro 11, .xml 11, (none) 3)
- WARNING: 33 of 152 files seen (22%) have no supported extractor and are missing from this graph entirely. It may look complete while representing only part of the codebase.

## Summary
- 1288 nodes · 3074 edges · 68 communities (42 shown, 26 thin omitted)
- Extraction: 93% EXTRACTED · 7% INFERRED · 0% AMBIGUOUS · INFERRED: 214 edges (avg confidence: 0.88)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `05dd01b6`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- ShieldResult
- AiEngine
- neuroshield_security_jni.cpp
- SecurityShieldImpl
- AGENTS.md — NeuroShield Core Platform
- BenchmarkReportExporter.kt
- BenchmarkPlaygroundViewModel
- Solution Design Document (SDD) & Engineering Specification
- DirectBufferWrapperTest
- SecureAgent
- DirectBufferWrapperImpl
- TelemetryWatchdogImpl
- ColdStartTracer
- BenchmarkPlaygroundViewModelUnitTest.kt
- Camera2PreviewManager.kt
- BenchmarkPlaygroundScreen
- AiEngineImplTest
- TelemetryWatchdog
- NeuroShieldTheme.kt
- neuroshield_ai_jni.cpp
- UI/UX Strategy for :app Benchmark Playground
- AiEngineImpl.kt
- FaceDetectionDeviceTest.kt
- BenchmarkPlaygroundViewModel.kt
- entries
- Frame
- ChatModel
- with
- SecurityThreatMask
- AssistantScreen.kt
- NativeAiStatusCode
- Turn
- with
- FinanceAssistantTest
- Accelerator
- GeminiChatModel.kt
- LiteRtBackend.kt
- README.md
- Business Requirements Document (BRD) & Technical Specification
- DispatcherProvider
- OnDeviceChatModel.kt
- OnDeviceChatModelTest
- BlazeFaceDecoderTest
- security.yml
- AssistantViewModel.kt
- 4. Data Contracts & Public API Interface
- ShieldResult
- GeminiChatModelTest
- NeuroShield Core: roadmap v0.5 to v0.8
- FrameView
- InferenceBenchmarkDeviceTest.kt
- mobsf_gate.py
- collect-benchmark.ps1
- Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativePreprocess
- 4. Functional Requirements (FR)

## God Nodes (most connected - your core abstractions)
1. `ShieldResult` - 76 edges
2. `Accelerator` - 40 edges
3. `Frame` - 34 edges
4. `DefaultDispatcherProvider` - 31 edges
5. `BenchmarkPlaygroundViewModel` - 31 edges
6. `DispatcherProvider` - 29 edges
7. `Camera2PreviewManager` - 26 edges
8. `TelemetryWatchdogImpl` - 24 edges
9. `FaceDetectionDeviceTest` - 24 edges
10. `SecureAgent` - 24 edges

## Surprising Connections (you probably didn't know these)
- `Current state, audited 2026-12-28` --references--> `AcceleratorRouter`  [INFERRED]
  docs/plan/ROADMAP-v0.5-v0.8.md → core/ai/src/main/kotlin/dev/antigravity/neuroshield/core/ai/internal/AcceleratorRouter.kt
- `v0.5: real on-device inference (start here)` --references--> `AcceleratorRouter`  [INFERRED]
  docs/plan/ROADMAP-v0.5-v0.8.md → core/ai/src/main/kotlin/dev/antigravity/neuroshield/core/ai/internal/AcceleratorRouter.kt
- `What this is` --references--> `ShieldResult`  [INFERRED]
  README.md → core/common/src/main/kotlin/dev/antigravity/neuroshield/core/common/domain/ShieldResult.kt
- `What this is` --references--> `SecureAgent`  [INFERRED]
  README.md → core/genai/src/main/kotlin/dev/antigravity/neuroshield/core/genai/SecureAgent.kt
- `Face detection` --references--> `Camera2PreviewManager`  [INFERRED]
  README.md → app/src/main/kotlin/dev/antigravity/neuroshield/app/camera/Camera2PreviewManager.kt

## Import Cycles
- None detected.

## Communities (68 total, 26 thin omitted)

### Community 0 - "ShieldResult"
Cohesion: 0.08
Nodes (11): CryptoVault, EncryptedPayload, AndroidKeyStoreBackend, CryptoVaultImpl, DefaultSoftwareKeyStoreBackend, KeyStoreBackend, CryptoVaultTest, 7.1 Ma trận Rủi ro Kỹ thuật & Biện pháp Giảm thiểu (+3 more)

### Community 1 - "AiEngine"
Cohesion: 0.26
Nodes (4): AiEngine, FaceDetectionResult, AiEngineImpl, Loaded

### Community 2 - "neuroshield_security_jni.cpp"
Cohesion: 0.14
Nodes (7): detect_inline_hook(), Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeDetectInlineHooks(), Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeScanMemoryMaps(), Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeZeroizeDirectBuffer(), scan_proc_maps_for_threats(), scan_proc_status_for_threats(), secure_zero_memory()

### Community 3 - "SecurityShieldImpl"
Cohesion: 0.06
Nodes (17): TamperStatus, Clean, Compromised, TamperThreat, ApkSignatureTampered, EmulatorDetected, FridaInjected, HookDetected (+9 more)

### Community 4 - "AGENTS.md — NeuroShield Core Platform"
Cohesion: 0.10
Nodes (20): 1. Project Vision & Core Commandments, 2. Coding Philosophy (Ponytail — Lazy Senior Dev Mode), 3. UI/UX Standards for `:app` Benchmark Playground, 5. Architectural Directory Layout, 6. Codebase Intelligence & Navigation (CodeGraph & Graphify — MANDATORY), 7. Verification & Quality Assurance Workflow, 8. Installed Plugins, MCP Tools & Specialized Skills Arsenal, A. Android & NDK Tools (`android-cli-plugin`, `flutter_dart-mcp-server`) (+12 more)

### Community 5 - "BenchmarkReportExporter.kt"
Cohesion: 0.18
Nodes (6): BenchmarkReportExporter, BenchmarkSummary, BenchmarkReportExporterUnitTest, AcceleratorStatus, BenchmarkIteration, BenchmarkSuiteResult

### Community 7 - "Solution Design Document (SDD) & Engineering Specification"
Cohesion: 0.15
Nodes (13): 0. Revision 1.1.0: v0.5 Amendment, 1.1 Architectural Vision & Paradigm, 1. Executive Architecture Overview & System Boundary, 2.1 Technology Matrix & Trade-Off Rationale, 2.2 Native Compiler & Linker Flags Hardening, 2. Tech Stack & Standards Matrix (Locked Baseline), 5.1 Thread & Dispatcher Allocation Matrix, 5.2 Concurrency & Data Flow Sequence (+5 more)

### Community 9 - "SecureAgent"
Cohesion: 0.07
Nodes (32): FinanceTools, SyntheticLedger, Transaction, AgentEval, Case, Result, Run, AgentReply (+24 more)

### Community 12 - "DirectBufferWrapperImpl"
Cohesion: 0.09
Nodes (6): BufferAddressExtractor, DirectBufferWrapper, DirectBufferWrapperImpl, UnknownSystemError, Failure, ShieldResultTest

### Community 13 - "TelemetryWatchdogImpl"
Cohesion: 0.12
Nodes (3): MemoryAllocationSnapshot, TelemetryWatchdogImpl, Phase 4: Core Telemetry Watchdog, Compose Playground & Verification

### Community 14 - "ColdStartTracer"
Cohesion: 0.12
Nodes (4): ColdStartTracer, OnDrawListener, ColdStartReport, Telemetry (`:core:telemetry`)

### Community 15 - "BenchmarkPlaygroundViewModelUnitTest.kt"
Cohesion: 0.05
Nodes (21): DefaultDispatcherProvider, ShieldError, AiError, AcceleratorUnavailable, InferenceExecutionFailed, InvalidBufferFormat, ModelLoadFailed, GenAiError (+13 more)

### Community 16 - "Camera2PreviewManager.kt"
Cohesion: 0.09
Nodes (4): Camera2PreviewManager, SurfaceTextureListener, StateCallback, StateCallback

### Community 17 - "BenchmarkPlaygroundScreen"
Cohesion: 0.33
Nodes (9): BenchmarkPlaygroundScreen(), CameraViewportSurface(), HudActionBar(), HudHeader(), MetricCell(), SiliconSelectorRow(), StrongBoxFallbackBanner(), TamperAlertBanner() (+1 more)

### Community 21 - "neuroshield_ai_jni.cpp"
Cohesion: 0.29
Nodes (8): build_axis(), normalize(), normalize_q(), preprocess(), rgb_row_to_tensor(), secure_zero_memory(), widen(), yuv_row_to_tensor()

### Community 22 - "UI/UX Strategy for :app Benchmark Playground"
Cohesion: 0.40
Nodes (4): 1. Knowledge & Design System Tokens (`/ui-ux-pro-max`), 2. Anti-Slop Layout Craftsmanship 0 → 1 (`/hallmark`), 3. Direction, Hardening & Quality Gates 1 → N (`/impeccable`), UI/UX Strategy for :app Benchmark Playground

### Community 25 - "FaceDetectionDeviceTest.kt"
Cohesion: 0.07
Nodes (17): FaceDetectionDeviceTest, ModelAssetTest, BoundingBox, DetectedFace, BlazeFaceDecoder, AcceleratorRouterTest, blaze_face_short_range.tflite, Checked against MediaPipe (+9 more)

### Community 26 - "BenchmarkPlaygroundViewModel.kt"
Cohesion: 0.16
Nodes (11): PlaygroundUiState, AllocationMetrics, FrameMetricsReport, FrameState, Frozen, Janky, Normal, TelemetryEvent (+3 more)

### Community 30 - "Frame"
Cohesion: 0.08
Nodes (8): FramePreprocessorNativeTest, Frame, FramePreprocessor, NativeAiBridge, FramePreprocessorTest, Files, Same device, same day: correctness, v0.5 benchmark: BlazeFace short-range on LiteRT 2.5.0

### Community 35 - "ChatModel"
Cohesion: 0.12
Nodes (10): AgentEvalDeviceTest, AgentEvalTest, ChatModel, GeminiChatModel, NanoChatModel, OnDeviceChatModel, Assistant evaluation: Gemini API from a laptop, Assistant evaluation on a phone: Gemini Nano and the Gemini API (+2 more)

### Community 36 - "with"
Cohesion: 0.09
Nodes (26): runs-on, steps, timeout-minutes, jobs, instrumented, test-and-lint, name, on (+18 more)

### Community 37 - "SecurityThreatMask"
Cohesion: 0.29
Nodes (7): SecurityThreatMask, THREAT_FRIDA_MAPS, THREAT_FRIDA_PORT, THREAT_MAGISK_MOUNT, THREAT_MEMORY_HOOKED, THREAT_NONE, THREAT_XPOSED_INJECTED

### Community 38 - "AssistantScreen.kt"
Cohesion: 0.10
Nodes (4): AssistantScreen(), EmptyState(), MessageRow(), vnd()

### Community 39 - "NativeAiStatusCode"
Cohesion: 0.22
Nodes (5): NativeAiStatusCode, AI_ERR_INVALID_ARGUMENT, AI_ERR_INVALID_CAPACITY, AI_ERR_NULL_BUFFER, AI_SUCCESS

### Community 40 - "Turn"
Cohesion: 0.18
Nodes (13): ModelReply, ParameterType, INTEGER, STRING, Tool, ToolCall, ToolParameter, ToolResult (+5 more)

### Community 41 - "with"
Cohesion: 0.11
Nodes (24): runs-on, steps, MOBSF_API_KEY, jobs, dependencies, mobsf, secrets, runs-on (+16 more)

### Community 42 - "FinanceAssistantTest"
Cohesion: 0.21
Nodes (3): FinanceAssistantTest, ScriptedModel, Shield

### Community 43 - "Accelerator"
Cohesion: 0.18
Nodes (7): Route, FakeBackend, FakeSession, Accelerator, CPU, GPU, InferenceSession

### Community 44 - "GeminiChatModel.kt"
Cohesion: 0.17
Nodes (4): GeminiChatModelImpl, HttpResponse, HttpTransport, UrlConnectionTransport

### Community 46 - "LiteRtBackend.kt"
Cohesion: 0.18
Nodes (3): LiteRtBackend, LiteRtBackendImpl, LiteRtSession

### Community 47 - "README.md"
Cohesion: 0.18
Nodes (8): Build and verify, Documents, License, Not implemented, Security (`:core:security`), Security pipeline, Usage, Third-Party Notices

### Community 48 - "Business Requirements Document (BRD) & Technical Specification"
Cohesion: 0.14
Nodes (14): 1.1 The Industry & Community Problem, 1.2 The NeuroShield Vision, 1. Executive Summary & Problem Statement, 2. Target Beneficiaries & Value Proposition, 3. Technology Stack & Architectural Standards, 5. Non-Functional Requirements (NFR), 6.1 Multi-Module Project Structure, 6.2 Data Flow & Execution Sequence (+6 more)

### Community 49 - "DispatcherProvider"
Cohesion: 0.18
Nodes (12): 4. Accelerators & Memory Lifecycle, Memory Lifecycle:, AcceleratorRouter, DispatcherProvider, InferenceBackend, What this is, 3.1 Cấu trúc Module và Trách nhiệm, 3.2 Quy chuẩn Encapsulation (API vs Implementation) (+4 more)

### Community 51 - "OnDeviceChatModelTest"
Cohesion: 0.37
Nodes (4): FallbackChatModel, OnDeviceChatModelTest, FakeLlm, FixedModel

### Community 53 - "security.yml"
Cohesion: 0.15
Nodes (11): Security pipeline, The gates failing in CI, Using it in another Android repository, What has been run, name, on, pull_request, push (+3 more)

### Community 54 - "AssistantViewModel.kt"
Cohesion: 0.32
Nodes (4): AssistantUiState, AssistantViewModel, ChatMessage, PendingTransfer

### Community 55 - "4. Data Contracts & Public API Interface"
Cohesion: 0.17
Nodes (12): 1. Zero-Copy `DirectByteBuffer` Ingestion Logic (SIMD Alignment), 2. Native Memory Zeroization (Anti-Optimization Barrier), 3. Zero-Allocation POSIX `/proc/self/maps` Scanner, 4.1 Module `:core:common` Contracts, 4.2 Module `:core:ai` Public API & JNI Interface, 4.3 Module `:core:security` Public API & JNI Interface, 4.4 Module `:core:telemetry` Public API, 4.5 C++ Low-Level Algorithms & Zero-Copy Implementation Detail (+4 more)

### Community 56 - "ShieldResult"
Cohesion: 0.27
Nodes (6): getOrElse(), map(), onFailure(), onSuccess(), ShieldResult, Success

### Community 58 - "NeuroShield Core: roadmap v0.5 to v0.8"
Cohesion: 0.18
Nodes (11): Conflict with AGENTS.md (decide before M1), Current state, audited 2026-12-28, CV and portfolio hand-off, Milestones, NeuroShield Core: roadmap v0.5 to v0.8, Rules for this thread, v0.5: real on-device inference (start here), v0.6: Mobile DevSecOps pipeline (+3 more)

### Community 59 - "FrameView"
Cohesion: 0.20
Nodes (10): FrameView, chroma_pixel_stride, chroma_row_stride, height, plane0, plane1, plane2, rotation (+2 more)

### Community 62 - "collect-benchmark.ps1"
Cohesion: 0.47
Nodes (3): Invoke-Api(), Invoke-Curl(), Send-Apk()

### Community 67 - "4. Functional Requirements (FR)"
Cohesion: 0.50
Nodes (4): 4.1 Subsystem 1: On-Device AI Engine & Accelerator Router, 4.2 Subsystem 2: Hardened Mobile Anti-Tamper & Cryptography Shield, 4.3 Subsystem 3: Core Telemetry & Performance Watchdog, 4. Functional Requirements (FR)

## Knowledge Gaps
- **54 isolated node(s):** `AcceleratorUnavailable`, `InferenceExecutionFailed`, `InvalidBufferFormat`, `ModelLoadFailed`, `ModelRequestFailed` (+49 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 315 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **26 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ShieldResult` connect `ShieldResult` to `ShieldResult`, `AiEngine`, `SecurityShieldImpl`, `SecureAgent`, `DirectBufferWrapperImpl`, `TelemetryWatchdogImpl`, `BenchmarkPlaygroundViewModelUnitTest.kt`, `TelemetryWatchdog`, `AiEngineImpl.kt`, `FaceDetectionDeviceTest.kt`, `BenchmarkPlaygroundViewModel.kt`, `Turn`, `FinanceAssistantTest`, `Accelerator`, `GeminiChatModel.kt`, `LiteRtBackend.kt`, `DispatcherProvider`, `OnDeviceChatModel.kt`, `OnDeviceChatModelTest`, `AssistantViewModel.kt`, `InferenceBenchmarkDeviceTest.kt`?**
  _High betweenness centrality (0.176) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `ShieldResult` (e.g. with `What this is` and `Phase 1: Foundation, Build Architecture & Native Toolchain Setup`) actually correct?**
  _`ShieldResult` has 2 INFERRED edges - model-reasoned connections that need verification._
- **What connects `AcceleratorUnavailable`, `InferenceExecutionFailed`, `InvalidBufferFormat` to the rest of the system?**
  _54 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `ShieldResult` be split into smaller, more focused modules?**
  _Cohesion score 0.07740112994350283 - nodes in this community are weakly interconnected._
- **Why does `Frame` connect `Frame` to `AiEngine`, `BenchmarkReportExporter.kt`, `BenchmarkPlaygroundViewModel`, `SecureAgent`, `HudComponents.kt`, `BenchmarkPlaygroundViewModelUnitTest.kt`, `Camera2PreviewManager.kt`, `AiEngineImpl.kt`, `FaceDetectionDeviceTest.kt`, `BenchmarkPlaygroundViewModel.kt`?**
  _High betweenness centrality (0.074) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `DefaultDispatcherProvider` (e.g. with `.customDispatcherProviderAllowsTestIsolation()` and `.defaultDispatcherProviderInitializesAllDispatchers()`) actually correct?**
  _`DefaultDispatcherProvider` has 3 INFERRED edges - model-reasoned connections that need verification._
- **Should `neuroshield_security_jni.cpp` be split into smaller, more focused modules?**
  _Cohesion score 0.14210526315789473 - nodes in this community are weakly interconnected._