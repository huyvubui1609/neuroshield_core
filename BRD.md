# Business Requirements Document (BRD) & Technical Specification

## Project: NeuroShield Core
**Universal On-Device AI Pipeline, Hardened Mobile Security & Core Runtime Telemetry Harness**

---

### Document Control & Metadata
- **Project Identifier:** `NEUROSHIELD-CORE-V1`
- **Document Version:** 1.0.0
- **Classification:** Public Source-Available Architectural Blueprint & System Specification
- **Target Audience:** Mobile Platform Engineers, Systems Researchers, FinTech Security Practitioners, Edge AI Developers
- **Scope:** Native Android Engine (`libneuroshield.aar`), Hardware Abstraction Layer (HAL), Multi-Accelerator Benchmark Harness, System Telemetry Engine

---

> **Status as of v0.8.** This document is the original product vision and is not kept in step with the code. What the code does today is in [README.md](README.md); the gaps and the plan to close them are in [docs/plan/ROADMAP-v0.5-v0.8.md](docs/plan/ROADMAP-v0.5-v0.8.md). In particular: FR-AI-01 is implemented as face detection only (no liveness, no document boundary), FR-AI-02 covers CPU and GPU (no NNAPI or NPU), and ONNX Runtime is not used. The tool-calling assistant of v0.7 and v0.8 (`:core:genai`) and the CI security pipeline of v0.6 are not described here at all.

---

## 1. Executive Summary & Problem Statement

### 1.1 The Industry & Community Problem
Modern mobile applications increasingly demand real-time artificial intelligence capabilities and banking-grade security guarantees at the edge. However, the current mobile software engineering ecosystem faces three critical barriers:

1. **Edge AI Hardware Fragmentation & Inefficient Runtimes:** Developers and researchers struggle to benchmark on-device models across diverse silicon accelerators (CPU NEON vs. GPU Vulkan/OpenCL vs. NPU/NNAPI/QNN). Existing tooling is either locked behind proprietary vendor SDKs or too opaque to optimize for thermal throttling, battery drain, and latency budgets.
2. **Fragile Client-Side Security in Financial & High-Integrity Apps:** Banking and enterprise applications face relentless reverse engineering, dynamic instrumentation (Frida, Xposed), and privilege escalation (Magisk, KernelSU). Most available protection mechanisms are either costly black-box SaaS solutions or naive string checks that fail against kernel-level tampering.
3. **Telemetry Overhead & Profiling Bloat:** Traditional monitoring libraries introduce heavy reflection, high memory allocation footprints, and lock contention on the Android UI Thread, inadvertently creating the very frame jank they seek to monitor.

### 1.2 The NeuroShield Vision
**NeuroShield Core** is a source-available, zero-dependency Native Mobile Infrastructure SDK and Interactive Benchmark Playground. It provides:
- A standardized, high-throughput pipeline for on-device machine learning inference supporting dynamic hardware accelerator switching.
- A hardened, kernel-aware mobile anti-tamper security engine backed by the Android Hardware Security Module (StrongBox / TEE).
- A non-intrusive runtime telemetry watchdog tracking sub-16ms frame drops, memory allocation velocity, and cold-start latency with minimal CPU overhead.

```mermaid
flowchart TD
    subgraph ClientLayer["Application / Benchmark Studio Layer"]
        App["Jetpack Compose Material 3 Dashboard"]
        CLI["Desktop / Headless Profiler Harness"]
    end

    subgraph SDKLayer["NeuroShield Core SDK (:core:engine)"]
        Router["NeuroShield Runtime Controller"]
        
        subgraph SubsystemAI["1. On-Device AI Engine"]
            ModelLoader["Model Buffer Manager"]
            AccelRouter["Execution Provider Router"]
            CPUBackend["CPU (NEON / XNNPACK)"]
            GPUBackend["GPU (Vulkan / OpenCL)"]
            NPUBackend["NPU (NNAPI / Android LiteRT)"]
        end

        subgraph SubsystemSec["2. App Shield & Anti-Tamper"]
            ProcScanner["Kernel /proc Memory Map Inspector"]
            HookDetector["Inline Hook & Frida Socket Sentinel"]
            KeyStoreBridge["Android Keystore (StrongBox/TEE)"]
            BioAuth["BiometricPrompt Cryptographic Auth"]
        end

        subgraph SubsystemPerf["3. Core Telemetry Watchdog"]
            JankTracker["AndroidX JankStats & FrameMetrics"]
            MemWatcher["Allocation Velocity & Leak Tracker"]
            StartupTracer["App Startup & Baseline Profiles Tracer"]
        end
    end

    App --> Router
    CLI --> Router
    Router --> SubsystemAI
    Router --> SubsystemSec
    Router --> SubsystemPerf
    AccelRouter --> CPUBackend
    AccelRouter --> GPUBackend
    AccelRouter --> NPUBackend
```

---

## 2. Target Beneficiaries & Value Proposition

- **For Developers & Students:** A zero-cost, transparent laboratory to understand low-level mobile internals, C++/NDK JNI bridges, neural network accelerator dispatching, and hardware-level cryptography without relying on closed-source cloud services.
- **For Edge AI Researchers:** An empirical benchmarking harness to measure inference throughput (FPS), P95/P99 latency (ms), thermal throttling curves, and battery draw across heterogeneous mobile hardware.
- **For Enterprise Platform Teams:** A clean, modular, battle-tested architectural reference for building enterprise-grade SDKs with strict binary size constraints, zero third-party transitive dependencies, and deterministic lifecycle control.

---

## 3. Technology Stack & Architectural Standards

The architectural design strictly adheres to official engineering best practices established by **Google (Android Modern Architecture, LiteRT, AndroidX)**, **Microsoft (ONNX Runtime Edge Standards)**, and **Meta (Mobile Performance Profiling Principles)**:

| Layer / Domain | Technology Choice | Architectural Standard & Rationale |
| :--- | :--- | :--- |
| **Core Language** | Kotlin 2.0+ & C++20 | Modern concise type safety with zero runtime overhead; C++ for high-performance memory buffers and SIMD math. |
| **Native Interop** | Android NDK (r26+) & JNI | Direct memory buffer sharing (`DirectByteBuffer`) between JVM and native runtimes to eliminate object copy overhead. |
| **On-Device AI Engine** | Google LiteRT (TFLite) & ONNX Runtime Mobile | Official Google & Microsoft standards for edge ML inference, supporting float32, float16, and int8 quantized weights. |
| **Hardware Acceleration** | NNAPI, Vulkan API, CPU XNNPACK | Direct hardware dispatching to Neural Processing Units (NPU) and mobile GPUs without proprietary lock-in. |
| **UI Presentation** | Jetpack Compose (Material 3) | Google's modern declarative UI framework; reactive state management using `StateFlow` and Unidirectional Data Flow (UDF). |
| **Concurrency Model** | Kotlin Coroutines & Flow | Structured concurrency with strict thread isolation (Dispatchers.Default for inference, Dispatchers.IO for storage). |
| **Mobile Cryptography** | Android Keystore System & StrongBox Keymaster | FIPS 140-2 Level 3 hardware security; keys never leave the secure enclave/TEE; AES-256-GCM and RSA-2048. |
| **Build & Modularity** | Multi-Module Gradle with Version Catalogs | Independent build units (`:core:ai`, `:core:security`, `:core:telemetry`, `:playground:app`), strict internal encapsulation. |

---

## 4. Functional Requirements (FR)

### 4.1 Subsystem 1: On-Device AI Engine & Accelerator Router
- **FR-AI-01: Quantized Computer Vision Pipeline:** Must execute offline real-time facial anti-spoofing/liveness verification and document boundary localization at $\ge$ 30 FPS on mid-range Android hardware.
- **FR-AI-02: Dynamic Hardware Backend Switching:** The runtime must allow deterministic switching between `CPU_XNNPACK`, `GPU_VULKAN`, and `NPU_NNAPI` at runtime without restarting the application or dropping frame buffers.
- **FR-AI-03: Zero-Copy Frame Ingestion:** The camera ingestion bridge must wrap native YUV_420_888 frame buffers into `AImage` / `DirectByteBuffer` pointers, feeding the model tensor directly without intermediate Bitmap allocations.
- **FR-AI-04: Comparative Silicon Benchmark Suite:** The engine must automatically execute a 100-iteration inference suite across all available execution providers and record P50, P95, and P99 latency alongside standard deviation.

### 4.2 Subsystem 2: Hardened Mobile Anti-Tamper & Cryptography Shield
- **FR-SEC-01: Native Kernel Memory Inspection:** Must inspect `/proc/self/maps` and `/proc/self/status` via C++ POSIX system calls to detect injected dynamic libraries (e.g., `frida-gadget.so`, `xposed.so`, `substrate.so`) without calling easily hooked Java APIs.
- **FR-SEC-02: Runtime Integrity & Signature Attestation:** Must compute the SHA-256 digest of the running APK classes and compare against the embedded manifest signature at runtime to detect binary repackaging.
- **FR-SEC-03: Hardware-Backed Key Derivation:** Must provision asymmetric and symmetric encryption keys within the Android Keystore with `KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT`, enforced by mandatory user biometric authentication (`BiometricPrompt`).
- **FR-SEC-04: Memory Zeroization:** Sensitive buffers (passphrases, decrypted biometric templates, raw token bytes) must be explicitly overwritten with zeros immediately after cryptographic consumption using native `memset_s` to prevent memory dump extraction.

### 4.3 Subsystem 3: Core Telemetry & Performance Watchdog
- **FR-PERF-01: Real-Time Jank Telemetry:** Must register `Window.OnFrameMetricsAvailableListener` / `AndroidX JankStats` to detect and categorize frame render states (Normal $< 16\text{ms}$, Janky $> 16\text{ms}$, Frozen $> 700\text{ms}$).
- **FR-PERF-02: Allocation Velocity Tracking:** Must sample heap growth rates and detect sudden allocation spikes during intensive UI transitions without triggering garbage collection pauses.
- **FR-PERF-03: Cold-Start Duration Measurement:** Must trace application startup time through `androidx.startup` and emit standardized traces compatible with Android Studio Profiler and Perfetto.

---

## 5. Non-Functional Requirements (NFR)

```
┌────────────────────────────────────────────────────────────────────────┐
│                   NEUROSHIELD CORE - NFR PERFORMANCE BUDGETS           │
├───────────────────────────────────┬────────────────────────────────────┤
│ Metric                            │ Strict Budget Target               │
├───────────────────────────────────┼────────────────────────────────────┤
│ SDK Binary Size Contribution      │ <= 1.8 MB (AAR uncompressed)       │
│ Telemetry CPU Overhead            │ < 0.5% average CPU consumption     │
│ Memory Footprint (Idle / Active)  │ Idle: < 12 MB | Inference: < 45 MB │
│ Frame Logging Latency Budget      │ < 0.2 ms per frame event           │
│ Minimum Android API Level         │ API 26 (Android 8.0 Oreo)          │
│ Target Android API Level          │ API 35 (Android 15)                │
└───────────────────────────────────┴────────────────────────────────────┘
```

---

## 6. Detailed System Architecture & Component Design

### 6.1 Multi-Module Project Structure
```
neuroshield-core/
├── build-logic/                  # Custom Convention Plugins (Gradle Kotlin DSL)
├── core/
│   ├── common/                   # Shared result monads, dispatchers, logging contracts
│   ├── ai/                       # TFLite / LiteRT / C++ JNI inference engine
│   ├── security/                 # Keystore, /proc scanner, anti-hook, crypto utilities
│   └── telemetry/                # JankStats, FrameMetrics, memory watchdog
├── benchmark/
│   └── macrobenchmark/           # Macrobenchmark tests for startup & frame stability
└── app-playground/               # Jetpack Compose interactive benchmarking dashboard
```

### 6.2 Data Flow & Execution Sequence

```mermaid
sequenceDiagram
    autonumber
    participant UI as Benchmark Dashboard (Compose)
    participant Core as NeuroShield Controller
    participant AI as AI Accelerator Router
    participant NPU as Silicon NPU / GPU Runtime
    participant Sec as Security Sentinel
    participant Perf as Jank Watchdog

    UI->>Core: Initialize SDK (config: BalancedPerf)
    Core->>Sec: Execute Pre-Flight Integrity Check
    Sec-->>Core: Integrity Clean (No Frida/Root detected)
    Core->>Perf: Attach FrameMetrics Listener
    Core-->>UI: Ready for Inference

    UI->>Core: Run Liveness Pipeline (FrameBuffer)
    Core->>AI: Dispatch Tensor (InferenceTask)
    AI->>NPU: Execute via NNAPI / Vulkan Provider
    NPU-->>AI: Tensor Output (BoundingBox + Probability)
    AI-->>Core: Inference Result (Latency: 14.2ms)
    Perf->>Perf: Record Frame Time (15.8ms - Smooth)
    Core-->>UI: Emit UI State (Face Verified, 63 FPS)
```

---

## 7. Implementation Milestones & Roadmap

- **Milestone 1 (Sprint 1 - Foundation & Security Core):**
  - Multi-module Gradle configuration with Version Catalogs.
  - C++ native module with `/proc/self/maps` scanner and Magisk mount point verifier.
  - Android Keystore cryptographic helper with biometric binding.
- **Milestone 2 (Sprint 2 - AI Acceleration Pipeline):**
  - C++ JNI bridge for zero-copy buffer transmission.
  - TFLite / LiteRT execution engine integrating CPU, GPU (Vulkan), and NPU (NNAPI).
  - Pre-trained, quantized face liveness and boundary localization model integration.
- **Milestone 3 (Sprint 3 - Telemetry & Visual Benchmark Harness):**
  - AndroidX JankStats integration with real-time UI frame drop indicator.
  - Jetpack Compose interactive dashboard with live FPS/Latency graphs.
  - Exportable benchmarking report format (JSON / CSV).
- **Milestone 4 (Sprint 4 - Verification & Documentation):**
  - Unit and integration tests (100% test coverage for security and tensor conversion).
  - Automated CI workflow on GitHub Actions (detekt, ktlint, Android Lint, unit tests).
  - Comprehensive documentation and developer integration guide.

---

### Document Approval & Sign-Off
- **Architectural Review:** Approved for implementation following Google Modern Android Architecture and Microsoft Edge AI guidelines.
