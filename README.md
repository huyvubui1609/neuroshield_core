<p align="center">
  <img src="app/src/main/ic_launcher-playstore.png" width="128" height="128" alt="NeuroShield Core App Icon" style="border-radius: 28px;" />
</p>

<h1 align="center">NeuroShield Core</h1>

<p align="center">
  <strong>Native Android SDK for on-device AI inference, hardware-backed security, and runtime telemetry.</strong>
</p>

<p align="center">
  <a href="https://github.com/huyvubui1609/neuroshield_core/actions/workflows/ci.yml"><img src="https://github.com/huyvubui1609/neuroshield_core/actions/workflows/ci.yml/badge.svg" alt="CI" /></a>
  <a href="https://android.com"><img src="https://img.shields.io/badge/Platform-Android%20API%2026%2B-brightgreen.svg?style=flat-square" alt="Android API" /></a>
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-2.0.21%20(K2)-7F52FF.svg?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" /></a>
  <a href="https://developer.android.com/ndk"><img src="https://img.shields.io/badge/Native-C%2B%2B20%20%7C%20NDK%20r26%2B-00599C.svg?style=flat-square&logo=cplusplus&logoColor=white" alt="NDK" /></a>
  <a href="https://developer.android.com/develop/ui/compose"><img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20(M3)-4285F4.svg?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" /></a>
  <a href="https://developer.android.com/privacy-and-security/cryptography"><img src="https://img.shields.io/badge/Security-StrongBox%20%7C%20POSIX-2EA043.svg?style=flat-square" alt="Security" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-blue.svg?style=flat-square" alt="License" /></a>
</p>

---

## 1. Executive Overview & Problem Statement

Modern financial and enterprise mobile applications demand continuous on-device intelligence and banking-grade security guarantees without degrading UI fluidity. Historically, mobile software engineering has struggled with three fundamental friction points:

1. **Hardware Fragmentation & Inefficient Edge Runtimes:** Coordinating heterogeneous mobile silicon (NPU vs. GPU vs. CPU) often relies on bloated, vendor-locked libraries that introduce intermediate memory copies, excessive garbage collection pressure, and rapid thermal throttling.
2. **Fragile Client-Side Security:** Conventional anti-tamper libraries rely primarily on Java-level checks (such as `File.exists()` or basic package inspection), which are trivially bypassed by dynamic hooking frameworks (Frida, Xposed, Magisk) hooking the Android Runtime (ART).
3. **Telemetry Profiling Overhead:** Standard performance monitoring SDKs introduce heavy reflection, UI-thread lock contention, and unbounded memory allocations, ironically introducing the exact frame drops and UI jank they attempt to observe.

**NeuroShield Core** (`NEUROSHIELD-CORE-V1`) addresses these challenges directly. It provides a modular, zero-transitive-dependency native infrastructure SDK (`libneuroshield.aar`) and an interactive industrial Benchmark Studio (`:app`), unifying low-level C++20 systems programming with modern Kotlin multi-module architecture.

---

## 2. Architectural Pillars & Low-Level Mechanics

```
                 Camera / Sensor Stream (YUV_420_888)
                                │
                                ▼ [Zero-Copy SIMD Mapping]
                      DirectByteBuffer (JVM)
                                │
                                ▼ [GetDirectBufferAddress]
                      64-Byte Aligned Native Ptr (C++20)
                                │
        ┌───────────────────────┼────────────────────────┐
        ▼                       ▼                        ▼
 ┌──────────────┐        ┌──────────────┐        ┌──────────────┐
 │  NPU (NNAPI) │ ◄────► │  GPU Vulkan  │ ◄────► │   CPU NEON   │
 └──────────────┘  <50ms └──────────────┘  <50ms └──────────────┘
  (Dedicated AI)          (Compute Shaders)        (Safe Fallback)
                                │
                                ▼
                   explicit_bzero (Zeroization)
```

### ⚡ Pillar 1: Zero-Copy Memory & Heterogeneous Silicon Dynamic Routing (`:core:ai`)
- **Direct Memory Mapping:** Frame buffers bypass JVM-heap byte copying entirely. Android Camera frames map directly to native memory using `GetDirectBufferAddress` over 64-byte SIMD-aligned `DirectByteBuffer` primitives.
- **Dynamic Silicon Orchestration:** Hardware routing dynamically prioritizes silicon accelerators based on runtime availability:
  - **`NPU_NNAPI`**: Low-latency, power-efficient inference execution via Android LiteRT / NNAPI C API.
  - **`GPU_VULKAN`**: High-throughput parallel vision processing via Vulkan compute shaders.
  - **`CPU_NEON`**: Deterministic fallback path powered by ARM Cortex NEON SIMD intrinsics and XNNPACK.
- **Failover SLA:** If NPU driver initialization fails or encounters a context crash, the engine transitions down to `GPU_VULKAN` or `CPU_NEON` within $\le 50\text{ms}$ without dropping a frame or crashing the host process.

### 🛡️ Pillar 2: Hardware Root of Trust & Kernel POSIX Anti-Tamper (`:core:security`)
- **Kernel-Level Memory Map Inspection:** Rather than relying on vulnerable Java APIs, the security engine executes raw POSIX system calls (`openat`, `read`, `close`) from C++20 to inspect `/proc/self/maps` and `/proc/self/status` using stack-allocated buffers. This bypasses ART runtime hooks and detects Frida dynamic instrumentation, injected `.so` libraries, and ptrace debugger attachment.
- **Hardware-Backed Keymaster Vault:** Master cryptographic keys are generated and isolated inside the Android Hardware Security Module (**StrongBox Keymaster**, EAL5+ certified Secure Element) with automated, graceful fallback to standard **TEE** on devices lacking StrongBox. Software fallback cryptography in user RAM is prohibited.
- **Memory Hygiene:** Sensitive cryptographic buffers and biometric authentication intermediate payloads are scrubbed from memory immediately post-use via `explicit_bzero` to prevent heap dump exploitation.

### ⏱️ Pillar 3: Zero-Overhead Sub-16ms Runtime Telemetry (`:core:telemetry`)
- **VSYNC Janky Frame Watchdog:** Operates through `AndroidX JankStats` and `Window.OnFrameMetricsAvailableListener`, measuring per-frame duration against dynamic 60Hz/90Hz/120Hz display refresh budgets.
- **Deterministic Thread Isolation:** Telemetry data aggregation and heap allocation tracking run on an isolated background `HandlerThread`, imposing $< 0.2\text{ms}$ execution overhead and zero UI-thread lock contention.

---

## 3. System Architecture & Module Boundaries

The repository strictly adheres to **Google Modern Android Architecture** and **Unidirectional Data Flow (UDF)**. Submodules maintain strict isolation: core modules (`:core:ai`, `:core:security`, `:core:telemetry`) share contracts strictly through `:core:common` and never depend on each other.

```mermaid
flowchart TB
    subgraph ClientSpace["Client & Presentation Layer (:app)"]
        DashboardUI["Jetpack Compose Material 3 Dashboard"]
        StateVM["Benchmark & Security ViewModel (StateFlow)"]
    end

    subgraph CoreBoundary["NeuroShield Native Infrastructure Boundary (libneuroshield.aar)"]
        Controller["NeuroShieldCore Facade & Lifecycle Coordinator"]

        subgraph ModuleCommon[":core:common (Contracts & Primitives)"]
            ResultMonad["ShieldResult<T> & ShieldError"]
            DispatchersContract["DispatcherProvider (IO / Default / Specialized)"]
            BufferContract["DirectBufferWrapper (64-byte Aligned Memory)"]
        end

        subgraph ModuleAI[":core:ai (Inference & Accelerators)"]
            AiEngine["AiEngine (Pipeline Coordinator)"]
            AccelRouter["Hardware Accelerator Router"]
            NativeAiJNI["NativeAiBridge (JNI C++20)"]
            SiliconBackends["Silicon HAL (NPU / GPU Vulkan / CPU NEON)"]
        end

        subgraph ModuleSec[":core:security (Anti-Tamper & Cryptography)"]
            SecurityShield["SecurityShield (Integrity Sentinel)"]
            CryptoVault["CryptoVault (StrongBox / TEE Keymaster)"]
            NativeSecJNI["NativeSecurityBridge (JNI C++20)"]
            KernelInspector["POSIX /proc/self/maps Scanner"]
            Zeroizer["Memory Zeroizer (explicit_bzero)"]
        end

        subgraph ModuleTel[":core:telemetry (Performance Watchdog)"]
            TelemetryWatchdog["TelemetryWatchdog Controller"]
            JankMetrics["AndroidX JankStats & Window FrameMetrics"]
            MemTracker["Native & Heap Velocity Sampler"]
            StartupTracer["AndroidX Startup Profiler"]
        end
    end

    DashboardUI --> StateVM
    StateVM --> Controller
    Controller --> AiEngine
    Controller --> SecurityShield
    Controller --> TelemetryWatchdog

    AiEngine --> ModuleCommon
    SecurityShield --> ModuleCommon
    TelemetryWatchdog --> ModuleCommon

    AiEngine --> NativeAiJNI
    NativeAiJNI --> SiliconBackends

    SecurityShield --> NativeSecJNI
    NativeSecJNI --> KernelInspector
    NativeSecJNI --> Zeroizer
    SecurityShield --> CryptoVault

    TelemetryWatchdog --> JankMetrics
    TelemetryWatchdog --> MemTracker
    TelemetryWatchdog --> StartupTracer
```

### Module Encapsulation Rules:
- **`internal` Visibility:** All internal classes, C++ JNI bridge bindings, and helper routines within `:core:*` are sealed with `internal` visibility.
- **Factory Entry Points:** Public API surface is strictly constrained to module interfaces exposed via factory singletons (`AiEngine.Factory.create(...)`, `SecurityShield.Factory.create(...)`, `TelemetryWatchdog.Factory.create(...)`).
- **Zero Classpath Leaks:** All module dependencies use Gradle `implementation` scoping rather than `api` to prevent transitive classpath pollution.

---

## 4. Engineering Constraints & Performance SLAs

| Constraint / Metric | Production SLA Target | Architectural Implementation |
| :--- | :--- | :--- |
| **SDK Binary Footprint** | $\le 1.8\text{ MB}$ (Uncompressed AAR) | `-O3`, `-flto`, `-fvisibility=hidden`, `-fno-exceptions`, `-fno-rtti`, zero fat third-party dependencies |
| **Hot-Path Allocations** | $0\text{ bytes}$ per frame | `DirectByteBuffer` memory reuse, stack-allocated POSIX buffers, Kotlin Value Classes |
| **Accelerator Failover** | $\le 50\text{ ms}$ | Dynamic driver probing with automatic cascade (`NPU` $\rightarrow$ `Vulkan` $\rightarrow$ `NEON`) |
| **Telemetry CPU Budget** | $< 0.5\%$ Total CPU | Dedicated background `HandlerThread`, zero Java reflection, asynchronous non-blocking dispatch |
| **Kernel Anti-Tamper Latency**| $\le 3\text{ ms}$ per scan | Low-level C++20 direct descriptor reads on `/proc/self/maps` |
| **Test Suite Coverage** | $100\%$ Pass Rate | Unit tests covering all error hierarchies, result monads, fallback transitions, and cipher derivation |

---

## 5. Technology Stack & Hardening Profile

- **Languages:** Kotlin `2.0.21` (K2 Compiler, Coroutines `1.9.0`), Modern C++20 (LLVM Clang 17+, Android NDK r26+).
- **Toolchain & Build:** Android Gradle Plugin `8.7.2`, Gradle `8.7+`, CMake `3.22.1+`, locked Gradle Version Catalog (`libs.versions.toml`).
- **UI Architecture:** Jetpack Compose (BOM `2024.11.00`), Material 3 (`1.3.1`), High-Integrity Cyber/Dark Telemetry theme.
- **Compiler & Linker Hardening Flags:**
  - `-fstack-protector-strong -D_FORTIFY_SOURCE=2`
  - `-Wformat -Wformat-security`
  - `-fPIE -pie -Wl,-z,relro,-z,now` (Full RELRO, eliminating GOT overwrite attacks)
  - `-fvisibility=hidden` (Hides all non-exported native symbols)
  - `-O3 -flto` (Link-Time Optimization across translation units)

---

## 6. Getting Started & Integration

### Repository Structure
```
neuroshield_core/
├── app/                                       # Benchmark Studio & Interactive HUD (:app)
│   └── src/main/kotlin/dev/antigravity/...    # Dashboard, Telemetry HUD, Adaptive Icons
├── core/
│   ├── common/                                # Zero-dependency contracts & dispatchers
│   │   └── src/main/kotlin/...                # ShieldResult<T>, ShieldError, DirectBufferWrapper
│   ├── ai/                                    # AI Inference Engine & Hardware Router
│   │   ├── src/main/cpp/                      # C++20 JNI, NEON SIMD, LiteRT / NNAPI HAL
│   │   └── src/main/kotlin/...                # AiEngine, AcceleratorRouter, Models
│   ├── security/                              # Anti-Tamper Shield & Keystore Vault
│   │   ├── src/main/cpp/                      # POSIX /proc scanner, explicit_bzero zeroization
│   │   └── src/main/kotlin/...                # SecurityShield, CryptoVault, Biometrics
│   └── telemetry/                             # Performance Watchdog & Jank Tracker
│       └── src/main/kotlin/...                # TelemetryWatchdog, JankStats, MemoryTracker
└── gradle/
    └── libs.versions.toml                     # Locked Gradle Version Catalog
```

### Build & Verification
Requirements: JDK 17+, Android SDK API 34+, Android NDK r26+.

```bash
# Clone repository
git clone https://github.com/huyvubui1609/neuroshield_core.git
cd neuroshield_core

# Execute complete quality verification gate (Unit Tests & Debug APK Assembly)
./gradlew testDebugUnitTest assembleDebug
```

### Basic SDK Usage Example
```kotlin
// 1. Initialize Dispatchers and Hardware-Backed Security Vault
val dispatchers = DefaultDispatcherProvider()
val cryptoVault = CryptoVault.Factory.create(context, dispatchers)
val securityShield = SecurityShield.Factory.create(context, dispatchers)

// 2. Perform Kernel Integrity Audit
when (val audit = securityShield.performIntegrityAudit()) {
    is ShieldResult.Success -> {
        if (audit.data is TamperStatus.Clean) {
            // Environment verified: Hardware Root of Trust intact
        }
    }
    is ShieldResult.Failure -> {
        // Handle integrity compromise
    }
}

// 3. Initialize AI Engine with Dynamic Silicon Routing
val aiEngine = AiEngine.Factory.create(context, dispatchers)
aiEngine.initialize(
    InferenceConfig(
        accelerator = AcceleratorType.AUTO, // NPU -> Vulkan -> NEON cascade
        threadCount = 2,
        enableFp16RelaxedComputation = true
    )
)

// 4. Attach Zero-Overhead Telemetry Watchdog
val telemetry = TelemetryWatchdog.Factory.create(context, dispatchers)
telemetry.attach(activity) { jankReport ->
    if (jankReport.isJank) {
        // Frame exceeded display refresh budget (e.g., >16.6ms on 60Hz)
    }
}
```

---

## 7. License & Governance

NeuroShield Core is licensed under the [PolyForm Noncommercial License 1.0.0](LICENSE).  
Commercial use requires explicit licensing. Noncommercial, educational, and individual research uses are freely permitted under its terms.  
Architectural specifications and system requirements are governed under [BRD.md](BRD.md) and [SDD.md](SDD.md).
