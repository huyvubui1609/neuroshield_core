# Graph Report - neuroshield_core  (2026-12-12)

## Corpus Check
- 57 files · ~31,910 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 23 file(s) not represented in the graph (top: .pro 9, .xml 6, .bin 2)
- WARNING: 23 of 82 files seen (28%) have no supported extractor and are missing from this graph entirely. It may look complete while representing only part of the codebase.

## Summary
- 799 nodes · 1704 edges · 40 communities (21 shown, 19 thin omitted)
- Extraction: 95% EXTRACTED · 5% INFERRED · 0% AMBIGUOUS · INFERRED: 85 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `51e0f0b4`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- ShieldResult
- AcceleratorType
- neuroshield_security_jni.cpp
- SecurityShieldImpl
- AGENTS.md — NeuroShield Core Platform
- BenchmarkReportExporter.kt
- BenchmarkPlaygroundViewModel
- Solution Design Document (SDD) & Engineering Specification
- assertequals
- ShieldError
- DirectBufferWrapperImpl
- TelemetryWatchdogImpl
- DefaultDispatcherProvider
- Camera2PreviewManager.kt
- BenchmarkPlaygroundScreen
- AcceleratorRouter
- TelemetryWatchdog
- NeuroShieldTheme.kt
- neuroshield_ai_jni.cpp
- UI/UX Strategy for :app Benchmark Playground
- BenchmarkPlaygroundViewModelUnitTest.kt
- TelemetryEvent
- assertnotnull
- FaceDetectionResult
- NativeAiStatusCode
- SecurityThreatMask
- DocDetectionResult

## God Nodes (most connected - your core abstractions)
1. `ShieldResult` - 49 edges
2. `BenchmarkPlaygroundViewModel` - 33 edges
3. `AcceleratorType` - 31 edges
4. `Camera2PreviewManager` - 28 edges
5. `DefaultDispatcherProvider` - 27 edges
6. `TelemetryWatchdogImpl` - 23 edges
7. `DispatcherProvider` - 23 edges
8. `TelemetryWatchdog` - 22 edges
9. `SecurityShieldImpl` - 21 edges
10. `BenchmarkPlaygroundScreen()` - 20 edges

## Surprising Connections (you probably didn't know these)
- `Phase 4: Core Telemetry Watchdog, Compose Playground & Verification` --references--> `TelemetryWatchdogImpl`  [INFERRED]
  SDD.md → core/telemetry/src/main/kotlin/dev/antigravity/neuroshield/core/telemetry/internal/TelemetryWatchdogImpl.kt
- `7.1 Ma trận Rủi ro Kỹ thuật & Biện pháp Giảm thiểu` --references--> `CryptoVault`  [INFERRED]
  SDD.md → core/security/src/main/kotlin/dev/antigravity/neuroshield/core/security/domain/CryptoVault.kt
- `Phase 3: On-Device AI Engine & Zero-Copy Hardware Acceleration` --references--> `AiEngineImpl`  [INFERRED]
  SDD.md → core/ai/src/main/kotlin/dev/antigravity/neuroshield/core/ai/internal/AiEngineImpl.kt
- `Phase 1: Foundation, Build Architecture & Native Toolchain Setup` --references--> `ShieldResult`  [INFERRED]
  SDD.md → core/common/src/main/kotlin/dev/antigravity/neuroshield/core/common/domain/ShieldResult.kt
- `Phase 2: Hardened Mobile Security & Hardware Keystore Vault` --references--> `CryptoVault`  [INFERRED]
  SDD.md → core/security/src/main/kotlin/dev/antigravity/neuroshield/core/security/domain/CryptoVault.kt

## Import Cycles
- None detected.

## Communities (40 total, 19 thin omitted)

### Community 0 - "ShieldResult"
Cohesion: 0.07
Nodes (13): getOrElse(), map(), onFailure(), onSuccess(), ShieldResult, Success, CryptoVault, EncryptedPayload (+5 more)

### Community 1 - "AcceleratorType"
Cohesion: 0.07
Nodes (15): AiEngine, AcceleratorType, AUTO, CPU_NEON, GPU_VULKAN, NPU_NNAPI, BoundingBox, DocumentBoundaryResult (+7 more)

### Community 2 - "neuroshield_security_jni.cpp"
Cohesion: 0.14
Nodes (7): detect_inline_hook(), Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeDetectInlineHooks(), Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeScanMemoryMaps(), Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeZeroizeDirectBuffer(), scan_proc_maps_for_threats(), scan_proc_status_for_threats(), secure_zero_memory()

### Community 3 - "SecurityShieldImpl"
Cohesion: 0.06
Nodes (21): TamperStatus, Clean, Compromised, TamperThreat, ApkSignatureTampered, EmulatorDetected, FridaInjected, HookDetected (+13 more)

### Community 4 - "AGENTS.md — NeuroShield Core Platform"
Cohesion: 0.04
Nodes (44): 1. Project Vision & Core Commandments, 2. Coding Philosophy (Ponytail — Lazy Senior Dev Mode), 3. UI/UX Standards for `:app` Benchmark Playground, 4. Hardware Silicon Routing & Capability Matrix, 5. Architectural Directory Layout, 6. Codebase Intelligence & Navigation (CodeGraph & Graphify — MANDATORY), 7. Verification & Quality Assurance Workflow, 8. Installed Plugins, MCP Tools & Specialized Skills Arsenal (+36 more)

### Community 5 - "BenchmarkReportExporter.kt"
Cohesion: 0.16
Nodes (5): BenchmarkReportExporter, BenchmarkSummary, BenchmarkReportExporterUnitTest, BenchmarkIteration, BenchmarkSuiteResult

### Community 6 - "BenchmarkPlaygroundViewModel"
Cohesion: 0.19
Nodes (4): BenchmarkPlaygroundViewModel, PlaygroundUiState, AllocationMetrics, FrameMetricsReport

### Community 7 - "Solution Design Document (SDD) & Engineering Specification"
Cohesion: 0.07
Nodes (30): 1.1 Architectural Vision & Paradigm, 1. Executive Architecture Overview & System Boundary, 1. Zero-Copy `DirectByteBuffer` Ingestion Logic (SIMD Alignment), 2.1 Technology Matrix & Trade-Off Rationale, 2.2 Native Compiler & Linker Flags Hardening, 2. Native Memory Zeroization (Anti-Optimization Barrier), 2. Tech Stack & Standards Matrix (Locked Baseline), 3.1 Cấu trúc Module và Trách nhiệm (+22 more)

### Community 8 - "assertequals"
Cohesion: 0.10
Nodes (3): BenchmarkSuiteTest, DirectBufferWrapperBufferPackageTest, DirectBufferWrapperTest

### Community 9 - "ShieldError"
Cohesion: 0.10
Nodes (16): ShieldError, AiError, AcceleratorUnavailable, InferenceExecutionFailed, InvalidBufferFormat, ModelLoadFailed, SecurityError, BiometricAuthFailed (+8 more)

### Community 12 - "DirectBufferWrapperImpl"
Cohesion: 0.18
Nodes (3): BufferAddressExtractor, DirectBufferWrapper, DirectBufferWrapperImpl

### Community 15 - "DefaultDispatcherProvider"
Cohesion: 0.07
Nodes (7): DefaultDispatcherProvider, DispatcherProvider, DispatcherProviderTest, ColdStartTracer, OnDrawListener, ColdStartReport, TelemetryWatchdogUnitTest

### Community 16 - "Camera2PreviewManager.kt"
Cohesion: 0.07
Nodes (5): Camera2PreviewManager, SurfaceTextureListener, StateCallback, CaptureCallback, StateCallback

### Community 17 - "BenchmarkPlaygroundScreen"
Cohesion: 0.30
Nodes (9): BenchmarkPlaygroundScreen(), CameraViewportSurface(), HudActionBar(), HudHeader(), MetricCell(), SiliconSelectorRow(), StrongBoxFallbackBanner(), TamperAlertBanner() (+1 more)

### Community 21 - "neuroshield_ai_jni.cpp"
Cohesion: 0.20
Nodes (7): deinterleave_and_normalize_rgba(), Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeExecuteDocBoundary(), Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeExecuteLiveness(), Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeInit(), Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeRelease(), normalize_uint8_to_float_tensor(), secure_zero_memory()

### Community 22 - "UI/UX Strategy for :app Benchmark Playground"
Cohesion: 0.40
Nodes (4): 1. Knowledge & Design System Tokens (`/ui-ux-pro-max`), 2. Anti-Slop Layout Craftsmanship 0 → 1 (`/hallmark`), 3. Direction, Hardening & Quality Gates 1 → N (`/impeccable`), UI/UX Strategy for :app Benchmark Playground

### Community 26 - "TelemetryEvent"
Cohesion: 0.20
Nodes (9): FrameState, Frozen, Janky, Normal, MemoryAllocationSnapshot, TelemetryEvent, AllocationSpike, FrameDrop (+1 more)

### Community 35 - "FaceDetectionResult"
Cohesion: 0.25
Nodes (8): detect_face_and_liveness(), FaceDetectionResult, bbox_bottom, bbox_left, bbox_right, bbox_top, is_detected, liveness_score

### Community 36 - "NativeAiStatusCode"
Cohesion: 0.29
Nodes (7): NativeAiStatusCode, AI_ERR_ACCELERATOR_INIT_FAILED, AI_ERR_EXECUTION_FAILURE, AI_ERR_INVALID_CAPACITY, AI_ERR_MODEL_NOT_READY, AI_ERR_NULL_BUFFER, AI_SUCCESS

### Community 37 - "SecurityThreatMask"
Cohesion: 0.29
Nodes (7): SecurityThreatMask, THREAT_FRIDA_MAPS, THREAT_FRIDA_PORT, THREAT_MAGISK_MOUNT, THREAT_MEMORY_HOOKED, THREAT_NONE, THREAT_XPOSED_INJECTED

### Community 38 - "DocDetectionResult"
Cohesion: 0.40
Nodes (5): detect_document_boundary(), DocDetectionResult, confidence, corners, is_detected

## Knowledge Gaps
- **43 isolated node(s):** `is_detected`, `liveness_score`, `bbox_left`, `bbox_top`, `bbox_right` (+38 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 234 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **19 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Solution Design Document (SDD) & Engineering Specification` connect `Solution Design Document (SDD) & Engineering Specification` to `SecurityShieldImpl`, `AGENTS.md — NeuroShield Core Platform`?**
  _High betweenness centrality (0.161) - this node is a cross-community bridge._
- **Are the 4 inferred relationships involving `BenchmarkPlaygroundViewModel` (e.g. with `.`onFrameMetricsReceived computes jank rate and frame duration`()` and `.`runSiliconBenchmark executes benchmark and updates latency percentiles`()`) actually correct?**
  _`BenchmarkPlaygroundViewModel` has 4 INFERRED edges - model-reasoned connections that need verification._
- **What connects `is_detected`, `liveness_score`, `bbox_left` to the rest of the system?**
  _43 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `ShieldResult` be split into smaller, more focused modules?**
  _Cohesion score 0.07023705004389816 - nodes in this community are weakly interconnected._
- **Why does `BoundingBox` connect `AcceleratorType` to `BenchmarkPlaygroundViewModel`, `HudComponents.kt`, `Camera2PreviewManager.kt`, `BenchmarkPlaygroundScreen`, `BenchmarkPlaygroundViewModelUnitTest.kt`?**
  _High betweenness centrality (0.152) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `DefaultDispatcherProvider` (e.g. with `.customDispatcherProviderAllowsTestIsolation()` and `.defaultDispatcherProviderInitializesAllDispatchers()`) actually correct?**
  _`DefaultDispatcherProvider` has 3 INFERRED edges - model-reasoned connections that need verification._
- **Should `AcceleratorType` be split into smaller, more focused modules?**
  _Cohesion score 0.07462686567164178 - nodes in this community are weakly interconnected._