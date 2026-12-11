# Graph Report - neuroshield_core  (2026-12-12)

## Corpus Check
- 56 files · ~27,849 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 23 file(s) not represented in the graph (top: .pro 9, .xml 6, .bin 2)
- WARNING: 23 of 81 files seen (28%) have no supported extractor and are missing from this graph entirely. It may look complete while representing only part of the codebase.

## Summary
- 723 nodes · 1545 edges · 35 communities (15 shown, 20 thin omitted)
- Extraction: 95% EXTRACTED · 5% INFERRED · 0% AMBIGUOUS · INFERRED: 84 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `bc204d5e`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- ShieldResult
- AcceleratorType
- neuroshield_ai_jni.cpp
- SecurityShieldImpl
- AGENTS.md — NeuroShield Core Platform
- BenchmarkPlaygroundViewModel.kt
- BenchmarkPlaygroundViewModelUnitTest.kt
- Solution Design Document (SDD) & Engineering Specification
- assertequals
- ShieldError
- DirectBufferWrapperImpl
- TelemetryWatchdogImpl
- ColdStartTracer
- TelemetryWatchdogUnitTest.kt
- BenchmarkPlaygroundScreen
- AcceleratorRouter
- MainActivity.kt
- NeuroShieldTheme.kt
- TelemetryWatchdog
- UI/UX Strategy for :app Benchmark Playground

## God Nodes (most connected - your core abstractions)
1. `ShieldResult` - 49 edges
2. `AcceleratorType` - 31 edges
3. `BenchmarkPlaygroundViewModel` - 27 edges
4. `DefaultDispatcherProvider` - 27 edges
5. `DispatcherProvider` - 23 edges
6. `TelemetryWatchdogImpl` - 22 edges
7. `SecurityShieldImpl` - 21 edges
8. `TelemetryWatchdog` - 21 edges
9. `AiEngine` - 19 edges
10. `AiEngineImpl` - 19 edges

## Surprising Connections (you probably didn't know these)
- `7.1 Ma trận Rủi ro Kỹ thuật & Biện pháp Giảm thiểu` --references--> `CryptoVault`  [INFERRED]
  SDD.md → core/security/src/main/kotlin/dev/antigravity/neuroshield/core/security/domain/CryptoVault.kt
- `Phase 4: Core Telemetry Watchdog, Compose Playground & Verification` --references--> `TelemetryWatchdogImpl`  [INFERRED]
  SDD.md → core/telemetry/src/main/kotlin/dev/antigravity/neuroshield/core/telemetry/internal/TelemetryWatchdogImpl.kt
- `Phase 3: On-Device AI Engine & Zero-Copy Hardware Acceleration` --references--> `AcceleratorRouter`  [INFERRED]
  SDD.md → core/ai/src/main/kotlin/dev/antigravity/neuroshield/core/ai/internal/AcceleratorRouter.kt
- `Phase 3: On-Device AI Engine & Zero-Copy Hardware Acceleration` --references--> `AiEngineImpl`  [INFERRED]
  SDD.md → core/ai/src/main/kotlin/dev/antigravity/neuroshield/core/ai/internal/AiEngineImpl.kt
- `Phase 3: On-Device AI Engine & Zero-Copy Hardware Acceleration` --references--> `NativeAiBridge`  [INFERRED]
  SDD.md → core/ai/src/main/kotlin/dev/antigravity/neuroshield/core/ai/internal/NativeAiBridge.kt

## Import Cycles
- None detected.

## Communities (35 total, 20 thin omitted)

### Community 0 - "ShieldResult"
Cohesion: 0.07
Nodes (13): getOrElse(), map(), onFailure(), onSuccess(), ShieldResult, Success, CryptoVault, EncryptedPayload (+5 more)

### Community 1 - "AcceleratorType"
Cohesion: 0.08
Nodes (15): AiEngine, AcceleratorType, AUTO, CPU_NEON, GPU_VULKAN, NPU_NNAPI, BoundingBox, DocumentBoundaryResult (+7 more)

### Community 2 - "neuroshield_ai_jni.cpp"
Cohesion: 0.05
Nodes (29): compute_texture_liveness_score(), deinterleave_and_normalize_rgba(), Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeExecuteDocBoundary(), Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeExecuteLiveness(), Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeInit(), Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeRelease(), NativeAiStatusCode, AI_ERR_ACCELERATOR_INIT_FAILED (+21 more)

### Community 3 - "SecurityShieldImpl"
Cohesion: 0.08
Nodes (12): Compromised, TamperThreat, ApkSignatureTampered, EmulatorDetected, FridaInjected, HookDetected, RootPrivilegeEscalated, DefaultThreatScanner (+4 more)

### Community 4 - "AGENTS.md — NeuroShield Core Platform"
Cohesion: 0.04
Nodes (44): 1. Project Vision & Core Commandments, 2. Coding Philosophy (Ponytail — Lazy Senior Dev Mode), 3. UI/UX Standards for `:app` Benchmark Playground, 4. Hardware Silicon Routing & Capability Matrix, 5. Architectural Directory Layout, 6. Codebase Intelligence & Navigation (CodeGraph & Graphify — MANDATORY), 7. Verification & Quality Assurance Workflow, 8. Installed Plugins, MCP Tools & Specialized Skills Arsenal (+36 more)

### Community 5 - "BenchmarkPlaygroundViewModel.kt"
Cohesion: 0.08
Nodes (13): BenchmarkReportExporter, BenchmarkSummary, BenchmarkPlaygroundViewModel, PlaygroundUiState, BenchmarkReportExporterUnitTest, BenchmarkIteration, BenchmarkSuiteResult, AllocationMetrics (+5 more)

### Community 6 - "BenchmarkPlaygroundViewModelUnitTest.kt"
Cohesion: 0.07
Nodes (7): BenchmarkPlaygroundViewModelUnitTest, NativeAiBridgeTest, DefaultDispatcherProvider, DispatcherProvider, DispatcherProviderTest, SecurityShield, NativeSecurityBridgeTest

### Community 7 - "Solution Design Document (SDD) & Engineering Specification"
Cohesion: 0.05
Nodes (36): NativeSecurityBridge, 1.1 Architectural Vision & Paradigm, 1. Executive Architecture Overview & System Boundary, 1. Zero-Copy `DirectByteBuffer` Ingestion Logic (SIMD Alignment), 2.1 Technology Matrix & Trade-Off Rationale, 2.2 Native Compiler & Linker Flags Hardening, 2. Native Memory Zeroization (Anti-Optimization Barrier), 2. Tech Stack & Standards Matrix (Locked Baseline) (+28 more)

### Community 8 - "assertequals"
Cohesion: 0.09
Nodes (3): BenchmarkSuiteTest, DirectBufferWrapperBufferPackageTest, DirectBufferWrapperTest

### Community 9 - "ShieldError"
Cohesion: 0.10
Nodes (16): ShieldError, AiError, AcceleratorUnavailable, InferenceExecutionFailed, InvalidBufferFormat, ModelLoadFailed, SecurityError, BiometricAuthFailed (+8 more)

### Community 12 - "DirectBufferWrapperImpl"
Cohesion: 0.18
Nodes (3): BufferAddressExtractor, DirectBufferWrapper, DirectBufferWrapperImpl

### Community 13 - "TelemetryWatchdogImpl"
Cohesion: 0.15
Nodes (6): MemoryAllocationSnapshot, TelemetryEvent, AllocationSpike, FrameDrop, StartupComplete, TelemetryWatchdogImpl

### Community 15 - "ColdStartTracer"
Cohesion: 0.20
Nodes (3): ColdStartTracer, OnDrawListener, ColdStartReport

### Community 17 - "BenchmarkPlaygroundScreen"
Cohesion: 0.25
Nodes (11): BenchmarkPlaygroundScreen(), CameraViewportSurface(), HudActionBar(), HudHeader(), MetricCell(), SiliconSelectorRow(), StrongBoxFallbackBanner(), TamperAlertBanner() (+3 more)

### Community 22 - "UI/UX Strategy for :app Benchmark Playground"
Cohesion: 0.40
Nodes (4): 1. Knowledge & Design System Tokens (`/ui-ux-pro-max`), 2. Anti-Slop Layout Craftsmanship 0 → 1 (`/hallmark`), 3. Direction, Hardening & Quality Gates 1 → N (`/impeccable`), UI/UX Strategy for :app Benchmark Playground

## Knowledge Gaps
- **34 isolated node(s):** `AI_SUCCESS`, `AI_ERR_NULL_BUFFER`, `AI_ERR_INVALID_CAPACITY`, `AI_ERR_ACCELERATOR_INIT_FAILED`, `AI_ERR_EXECUTION_FAILURE` (+29 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 212 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **20 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Solution Design Document (SDD) & Engineering Specification` connect `Solution Design Document (SDD) & Engineering Specification` to `AGENTS.md — NeuroShield Core Platform`?**
  _High betweenness centrality (0.160) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `BenchmarkPlaygroundViewModel` (e.g. with `.`onFrameMetricsReceived computes jank rate and frame duration`()` and `.`runSiliconBenchmark executes benchmark and updates latency percentiles`()`) actually correct?**
  _`BenchmarkPlaygroundViewModel` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `AI_SUCCESS`, `AI_ERR_NULL_BUFFER`, `AI_ERR_INVALID_CAPACITY` to the rest of the system?**
  _34 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `ShieldResult` be split into smaller, more focused modules?**
  _Cohesion score 0.07191316146540028 - nodes in this community are weakly interconnected._
- **Why does `ShieldResult` connect `ShieldResult` to `AcceleratorType`, `SecurityShieldImpl`, `BenchmarkPlaygroundViewModel.kt`, `BenchmarkPlaygroundViewModelUnitTest.kt`, `Solution Design Document (SDD) & Engineering Specification`, `assertequals`, `ShieldError`, `TelemetryWatchdogImpl`, `TelemetryWatchdogImpl.kt`, `TelemetryWatchdog`?**
  _High betweenness centrality (0.152) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `DefaultDispatcherProvider` (e.g. with `.customDispatcherProviderAllowsTestIsolation()` and `.defaultDispatcherProviderInitializesAllDispatchers()`) actually correct?**
  _`DefaultDispatcherProvider` has 3 INFERRED edges - model-reasoned connections that need verification._
- **Should `AcceleratorType` be split into smaller, more focused modules?**
  _Cohesion score 0.07692307692307693 - nodes in this community are weakly interconnected._