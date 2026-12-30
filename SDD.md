# Solution Design Document (SDD) & Engineering Specification

## Project: NeuroShield Core
**Universal On-Device AI Pipeline, Hardened Mobile Security & Core Runtime Telemetry Harness**

---

### Document Control & Governance
- **Document Identifier:** `NEUROSHIELD-CORE-SDD-V1`
- **Revision:** 1.1.0 (v0.5 amendment, section 0)
- **Author:** Principal Mobile Platform Architect (Google / Meta Engineering Standard)
- **Status:** Architectural Baseline / Approved for Implementation
- **Classification:** Public System Architecture Blueprint & Engineering Specification
- **Workspace Target:** the repository root (all paths in this document are relative to it)
- **Governing Baseline:** Aligned strictly with [BRD.md](BRD.md) and [libs.versions.toml](gradle/libs.versions.toml)

---

## 0. Revision 1.1.0: v0.5 Amendment

This section records what changed for v0.5 (see [docs/plan/ROADMAP-v0.5-v0.8.md](docs/plan/ROADMAP-v0.5-v0.8.md)). Where it disagrees with a later section, this section wins. Sections 3, 4.1 and 4.2 and the rows of 2.1 and 5.1 it touches were updated in place. The Phase 3 tasks in section 6 and the NNAPI row in section 7.1 describe the superseded v0.4 design and are kept as history.

1. **Adapter modules resolve NFR-03.** The 1.8 MB, no-third-party-runtime budget applies to the four core modules (`:core:common`, `:core:ai`, `:core:security`, `:core:telemetry`). A model runtime lives in an adapter module that an app opts into: `:core:ai-litert` and `:core:genai`. An adapter depends on `:core:common` and its runtime only, and no core module depends on an adapter. `./gradlew verifyAarSizes` enforces the budget and prints the adapter sizes.
2. **The inference contract is in `:core:common`** (`InferenceBackend`, `InferenceSession`, `Accelerator`). `:core:ai` owns the pipeline around it; `:core:ai-litert` implements it with the CompiledModel API of LiteRT 2.5.0.
3. **`:core:ai` has no inference fallback of its own.** v0.4 shipped a hand-written 8x8 gradient filter with heuristics and presented it as two models. That code and its `.bin` files were deleted. `AiEngine` cannot be created without a backend.
4. **One model:** MediaPipe BlazeFace short-range ([docs/models.md](docs/models.md)). The feature is face detection. Liveness and document-boundary detection went away with the fake kernels.
5. **Accelerators are CPU (XNNPACK) and GPU (LiteRT's OpenCL/OpenGL accelerator).** LiteRT 2.5.0 has no NNAPI delegate, and the vendor NPU runtimes are not integrated. The reported accelerator is the one the session runs on. A failover to the CPU is timed (`AcceleratorStatus.failoverMs`); the 50 ms figure of v0.4 was never measured and is gone.
6. **Zero-copy boundary.** Camera planes are read in place through `GetDirectBufferAddress` and sampled straight into a 64-byte aligned 128x128x3 float32 tensor. LiteRT's Kotlin API then copies that tensor (196,608 bytes) into its own buffer with `TensorBuffer.write(ByteBuffer)`, because it cannot wrap caller memory. Outputs are read back into preallocated direct buffers.
7. **Threading.** LiteRT expects one thread to create, run and close a model, so each LiteRT session owns a single thread. Callers still reach it through `DispatcherProvider.inference`.
8. **Kotlin 2.3.21.** LiteRT 2.5.0 ships Kotlin metadata 2.4.0, which Kotlin 2.0.21 cannot read. 2.3.21 reads it and is the newest release that builds without warnings on AGP 8.7.2 and Gradle 8.14.
9. **`:core:genai` (v0.7 and v0.8).** `ChatModel` is the model interface, with two backends: the Gemini API over `HttpURLConnection` and `org.json`, and Gemini Nano through ML Kit's Prompt API on AICore, tried first, with the cloud model as the fallback only when the device has no usable model. `SecureAgent` treats the model as untrusted: an integrity gate before every turn, a tool allow-list with argument checks, money-moving arguments that must be quoted from the user's own message plus a user confirmation, and an output field allow-list per tool. The gate is a function the app supplies from `:core:security`, so the adapter still depends on `:core:common` only.
10. **Security pipeline (v0.6).** gitleaks, osv-scanner on `app/gradle.lockfile` and a MobSF scan of the release APK run in CI; see [docs/security/pipeline.md](docs/security/pipeline.md) and [docs/security/masvs.md](docs/security/masvs.md).

---

## 1. Executive Architecture Overview & System Boundary

### 1.1 Architectural Vision & Paradigm
**NeuroShield Core** là một hạ tầng SDK Native Android hiệu năng cao (`libneuroshield.aar`) và ứng dụng Benchmark Studio (`:app`) được thiết kế nhằm giải quyết bài toán giao thoa giữa **On-Device Artificial Intelligence**, **Hardened Financial-Grade Mobile Security** và **Zero-Overhead Runtime Telemetry**.

Dự án áp dụng triệt để 5 nguyên lý kiến trúc cốt lõi từ Google Modern Android Architecture và Meta Performance Engineering:
1. **Zero-Copy Memory Semantics:** Triệt tiêu hoàn toàn chi phí sao chép bộ nhớ (memory cloning/allocation) giữa Linux Kernel, Native C++ Runtime và Android ART Virtual Machine thông qua Direct Shared Buffers (`DirectByteBuffer`).
2. **Hardware Root of Trust:** Mọi khóa mật mã và xác thực sinh trắc học đều bị cô lập trong phần cứng chuyên dụng (Android StrongBox Keymaster / Trusted Execution Environment - TEE), loại bỏ rủi ro rò rỉ khóa ngay cả khi thiết bị bị Root ở cấp độ Kernel.
3. **Kernel-Level Native Anti-Tamper:** Kiểm tra tính toàn vẹn hệ thống bằng các system call POSIX cấp thấp trên C++20, đọc trực tiếp cấu trúc `/proc/self/maps` và `/proc/self/status` nhằm vô hiệu hóa các công cụ hooking động (Frida, Xposed, Substrate) vốn chỉ hook vào tầng Java runtime.
4. **Deterministic Concurrency & Thread Isolation:** Phân tách hoàn toàn các luồng xử lý: UI Thread chỉ đảm nhiệm việc Render Declarative Composables; Inference, Security Scans và Telemetry chạy trên các Thread Pools / Coroutine Dispatchers độc lập với độ ưu tiên cố định (Fixed Priority).
5. **Zero-Transitive Dependency Footprint:** SDK Core hoàn toàn tự chủ, không kéo theo bất kỳ thư viện bên thứ ba (Third-party SDK) nào ngoài các thư viện nền tảng cốt lõi đã được khóa cứng trong Gradle Version Catalog (`libs.versions.toml`).
6. **Cyber-Industrial UI/UX Standard:** Giao diện Playground `:app` bắt buộc tuân thủ chiến lược 3 lớp thiết kế (`/ui-ux-pro-max`, `/hallmark`, `/impeccable`) theo quy định tại `AGENTS.md`: triệt tiêu hoàn toàn AI-slop, tối ưu hóa mật độ hiển thị (single-screen density), không recomposition lag, đảm bảo touch target >= 48dp và WCAG 2.1 AA (>= 4.5:1).

```mermaid
flowchart TB
    subgraph ClientSpace["Application & Presentation Space (:app)"]
        DashboardUI["Jetpack Compose Material 3 Dashboard"]
        StateVM["Benchmark & Security ViewModel (StateFlow)"]
    end

    subgraph CoreBoundary["NeuroShield Native SDK Boundary (libneuroshield.aar)"]
        Controller["NeuroShieldCore Facade & Lifecycle Manager"]
        
        subgraph ModuleCommon[":core:common (Contracts & Foundation)"]
            ResultMonad["ShieldResult<T> & ShieldError Hierarchy"]
            DispatchersContract["DispatcherProvider (IO, Default, Inference, Security)"]
            BufferContract["DirectBufferWrapper (SIMD-Aligned Memory)"]
        end

        subgraph ModuleAI[":core:ai (Inference & Accelerators)"]
            AiEngine["AiEngine (Pipeline Coordinator)"]
            AccelRouter["Hardware Accelerator Router (Dynamic Fallback)"]
            NativeAiJNI["NativeAiBridge (JNI C++20)"]
            SiliconBackends["InferenceBackend (:core:ai-litert: CPU XNNPACK / GPU)"]
        end

        subgraph ModuleSec[":core:security (Anti-Tamper & Cryptography)"]
            SecurityShield["SecurityShield (Integrity Sentinel)"]
            CryptoVault["CryptoVault (StrongBox / TEE Keymaster)"]
            NativeSecJNI["NativeSecurityBridge (JNI C++20)"]
            KernelInspector["POSIX /proc/self/maps & Status Scanner"]
            Zeroizer["Memory Zeroizer (explicit_bzero)"]
        end

        subgraph ModuleTel[":core:telemetry (Performance Watchdog)"]
            TelemetryWatchdog["TelemetryWatchdog Controller"]
            JankMetrics["AndroidX JankStats & Window FrameMetrics"]
            MemTracker["Native & Heap Velocity Sampler"]
            StartupTracer["AndroidX Startup & Trace Tracer"]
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
    AiEngine --> SiliconBackends

    SecurityShield --> NativeSecJNI
    NativeSecJNI --> KernelInspector
    NativeSecJNI --> Zeroizer
    SecurityShield --> CryptoVault

    TelemetryWatchdog --> JankMetrics
    TelemetryWatchdog --> MemTracker
    TelemetryWatchdog --> StartupTracer
```

---

## 2. Tech Stack & Standards Matrix (Locked Baseline)

Mọi thành phần kỹ thuật được chọn lọc khắt khe, tuân thủ đúng danh mục thư viện đã chốt tại `gradle/libs.versions.toml` và không phát sinh bất kỳ dependency ngoài nào.

### 2.1 Technology Matrix & Trade-Off Rationale

| Domain | Technology / Component | Version / Standard | Lựa chọn thay thế bị loại bỏ | Technical Rationale & Trade-off Analysis |
| :--- | :--- | :--- | :--- | :--- |
| **Primary Language** | Kotlin | `2.3.21` (K2 Compiler) | Java 17 / Scala | K2 compiler tối ưu hóa thời gian biên dịch, hỗ trợ hoàn hảo Kotlin Coroutines, Sealed Hierarchies, Value Classes không tốn allocation. |
| **Native Language** | C++20 | NDK r26+ (LLVM Clang 17+) | C++14 / Rust JNI | C++20 mang lại `std::span`, `<concepts>`, `std::bit_cast` và SIMD intrinsics mà không cần runtime overhead. Rust JNI bị loại bỏ vì làm phình binary size vượt ngân sách 1.8MB và tăng độ phức tạp toolchain. |
| **Build System** | Gradle Kotlin DSL & AGP | AGP `8.7.2`, Gradle `8.7+` | Groovy Gradle | Type-safe Kotlin DSL, tận dụng Version Catalog `libs.versions.toml`, tối ưu hóa configuration caching và build graph resolution. |
| **UI Framework** | Jetpack Compose (Material 3) | BOM `2024.11.00`, M3 `1.3.1` | Android XML Views | Declarative UI loại bỏ chi phí XML inflation và view hierarchy traversal; hỗ trợ recomposition skipping và direct `StateFlow` collection. |
| **Lifecycle & App Control** | AndroidX Lifecycle & Activity | Core KTX `1.15.0`, Lifecycle `2.8.7`, Activity `1.9.3` | Custom Lifecycle Watchers | Chuẩn Google Modern Android, quản lý vòng đời an toàn theo UI lifecycle với `repeatOnLifecycle`. |
| **Concurrency & Async** | Kotlin Coroutines & Flows | `1.9.0` (Core + Android) | RxJava 3 / Java Threads | Structured concurrency, triệt tiêu memory leak, kiểm soát cooperative cancellation, chi phí bộ nhớ per-coroutine chỉ vài byte so với 1MB per-OS-thread. |
| **Hardware AI Acceleration** | LiteRT CompiledModel API, in the `:core:ai-litert` adapter | `com.google.ai.edge.litert:litert` and `litert-gpu` `2.5.0` | Hand-written kernels in `:core:ai`; the deprecated `Interpreter` API; NNAPI (absent from LiteRT 2.x) | The runtime stays out of the core AARs, so the 1.8 MB budget holds. CPU runs through XNNPACK, GPU through LiteRT's OpenCL/OpenGL accelerator. |
| **Mobile Cryptography** | Android Keystore & StrongBox | `androidx.security:security-crypto:1.1.0-alpha06` + Platform APIs | BouncyCastle / Software OpenSSL | Khóa sinh ra trực tiếp trong phần cứng chống can thiệp (EAL5+ Secure Element). BouncyCastle bị loại bỏ vì lưu khóa trên RAM phần mềm, dễ bị dump bởi Root. |
| **Integrity & Anti-Tamper** | Native POSIX Kernel C++ Scanner | POSIX Linux Syscalls (`openat`, `read`, `close`) | RootBeer / Java File API | Các thư viện Java kiểm tra Root/Hook rất dễ bị bypass qua Frida hook `File.exists()`. Đọc trực tiếp `/proc/self/maps` bằng C++ POSIX bypass hoàn toàn tầng hooking của ART. |
| **UI Jank Telemetry** | AndroidX Metrics Performance | `androidx.metrics:metrics-performance:1.0.0-alpha03` (JankStats) | Firebase Performance / Dynatrace | JankStats hoạt động trực tiếp qua `Window.OnFrameMetricsAvailableListener`, đo chính xác từng frame VSYNC với chi phí dưới 0.2ms, không reflection, không mạng. |

### 2.2 Native Compiler & Linker Flags Hardening
Nhằm đảm bảo an ninh cấp ngân hàng và tối ưu kích thước binary, file `CMakeLists.txt` của `:core:ai` và `:core:security` bắt buộc áp dụng các cờ biên dịch:
- **Security Hardening:** `-fstack-protector-strong`, `-D_FORTIFY_SOURCE=2`, `-Wformat -Wformat-security`, `-fPIE -pie`, `-Wl,-z,relro,-z,now` (Full RELRO loại bỏ GOT overwrite attack).
- **Symbol Obfuscation:** `-fvisibility=hidden` (Ẩn toàn bộ native symbols, chỉ export duy nhất các hàm JNI thông qua macro `JNIEXPORT`).
- **Binary Size & Performance:** `-O3`, `-flto` (Link-Time Optimization), `-fno-exceptions`, `-fno-rtti` (loại bỏ metadata RTTI giảm kích thước `libneuroshield.so`).

---

## 3. Module Architecture & Dependency Graph

### 3.1 Cấu trúc Module và Trách nhiệm

Dự án được phân rã thành 7 module độc lập tuyệt đối, loại bỏ triệt để phụ thuộc vòng (Circular Dependencies) và kiểm soát rò rỉ transitive dependencies:

1. **`:core:common` (Pure Kotlin / Android Library Core):**
   - Không phụ thuộc vào bất kỳ module nào trong dự án.
   - Chứa các Data Contracts cốt lõi: `ShieldResult<T>`, `ShieldError`, `DispatcherProvider`, `DirectBufferWrapper`.
2. **`:core:ai` (Edge AI Engine & Hardware Accelerators):**
   - Phụ thuộc: `implementation(project(":core:common"))`.
   - Contains: the NEON frame preprocessor (C++20 JNI), the BlazeFace decoder, `AcceleratorRouter` (the requested accelerator, with a measured CPU failover) and the benchmark. It runs a model only through an `InferenceBackend`.
3. **`:core:security` (Hardened Mobile Shield & Keystore):**
   - Phụ thuộc: `implementation(project(":core:common"))`, `implementation(libs.androidx.security.crypto)`.
   - Chứa: NDK C++20 kernel `/proc` scanner, anti-Frida sentinels, StrongBox KeyStore derivation, Biometric crypto binding, memory zeroization.
4. **`:core:telemetry` (Runtime Performance Watchdog):**
   - Phụ thuộc: `implementation(project(":core:common"))`, `implementation(libs.androidx.metrics.performance)`.
   - Chứa: AndroidX JankStats lifecycle observer, FrameMetrics listener, heap/native allocation velocity tracker, cold-start profiler.
5. **`:app` (Playground & Interactive Benchmark Harness):**
   - Phụ thuộc: `implementation(project(":core:common"))`, `implementation(project(":core:ai"))`, `implementation(project(":core:security"))`, `implementation(project(":core:telemetry"))` cùng toàn bộ Compose dependencies.

6. **`:core:ai-litert` (LiteRT adapter, opt-in):**
   - Depends on: `implementation(project(":core:common"))`, `implementation(libs.litert)`, `implementation(libs.litert.gpu)`.
   - Contains: `LiteRtBackend`, the `InferenceBackend` implementation over LiteRT's CompiledModel API, and the bundled BlazeFace short-range model. `:app` depends on it; no core module does.

7. **`:core:genai` (GenAI adapter, opt-in):**
   - Depends on: `implementation(project(":core:common"))`, `implementation(libs.mlkit.genai.prompt)`.
   - Contains: the `ChatModel` interface, `SecureAgent` (integrity gate, tool policy, data minimization), the Gemini API backend over `HttpURLConnection`, and the Gemini Nano backend over ML Kit's Prompt API with a cloud fallback. `:app` depends on it; no core module does. The integrity gate is a function the app passes in from `:core:security`.

```mermaid
graph TD
    classDef app fill:#e1f5fe,stroke:#0288d1,stroke-width:2px;
    classDef core fill:#e8f5e9,stroke:#388e3c,stroke-width:2px;
    classDef common fill:#fff3e0,stroke:#f57c00,stroke-width:2px;

    App[":app (Benchmark Studio)"]:::app
    CoreAI[":core:ai (Inference Engine)"]:::core
    CoreSec[":core:security (Anti-Tamper & Keystore)"]:::core
    CoreTel[":core:telemetry (Jank & Mem Watchdog)"]:::core
    CoreCommon[":core:common (Contracts & Dispatchers)"]:::common
    CoreAiLiteRt[":core:ai-litert (LiteRT adapter, opt-in)"]:::core
    CoreGenAi[":core:genai (GenAI adapter, opt-in)"]:::core

    App --> CoreAI
    App --> CoreSec
    App --> CoreTel
    App --> CoreCommon
    App --> CoreAiLiteRt
    App --> CoreGenAi

    CoreAI --> CoreCommon
    CoreSec --> CoreCommon
    CoreTel --> CoreCommon
    CoreAiLiteRt --> CoreCommon
    CoreGenAi --> CoreCommon

    %% Enforce Boundary Rules
    CoreAI -.->|PROHIBITED| CoreSec
    CoreAI -.->|PROHIBITED| CoreAiLiteRt
    CoreSec -.->|PROHIBITED| CoreTel
    CoreTel -.->|PROHIBITED| CoreAI
    CoreCommon -.->|PROHIBITED| App
```

### 3.2 Quy chuẩn Encapsulation (API vs Implementation)
- **Quy tắc `internal` modifier:** Toàn bộ các class triển khai (Implementation classes), C++ JNI bridge bindings, helper utilities trong `:core:*` đều được đánh dấu `internal`.
- **Public API Surface:** Mỗi module chỉ công khai duy nhất Interface hợp đồng và một Factory hoặc Entry Point:
  - `:core:ai` công khai `AiEngine.Factory.create(...)`
  - `:core:ai-litert` exposes `LiteRtBackend.create(...)`, which returns the `InferenceBackend` that `AiEngine.Factory.create(backend)` takes
  - `:core:genai` exposes `SecureAgent`, `ChatModel` with its `Tool` and `Turn` types, `GeminiChatModel.create(...)` and `OnDeviceChatModel.create(...)`
  - `:core:security` công khai `SecurityShield.Factory.create(...)` và `CryptoVault.Factory.create(...)`
  - `:core:telemetry` công khai `TelemetryWatchdog.Factory.create(...)`
- **Gradle Scoping:** Sử dụng `implementation` thay vì `api` cho mọi module con để ngăn chặn ô nhiễm classpath (Classpath pollution) sang `:app`.

---

## 4. Data Contracts & Public API Interface

Đây là đặc tả hợp đồng kỹ thuật chi tiết nhất (Source of Truth), bao gồm toàn bộ Kotlin Interfaces, Sealed Classes, Result Monad và C++ JNI function signatures.

### 4.1 Module `:core:common` Contracts

```kotlin
package dev.antigravity.neuroshield.core.common.domain

import kotlinx.coroutines.CoroutineDispatcher

/**
 * Result Monad đại diện cho trạng thái thành công hoặc thất bại có phân loại lỗi rõ ràng.
 */
sealed interface ShieldResult<out T> {
    data class Success<out T>(val data: T) : ShieldResult<T>
    data class Failure(val error: ShieldError) : ShieldResult<Nothing>

    fun isSuccess(): Boolean = this is Success
    fun isFailure(): Boolean = this is Failure

    fun getOrNull(): T? = when (this) {
        is Success -> data
        is Failure -> null
    }

    inline fun onSuccess(action: (value: T) -> Unit): ShieldResult<T> {
        if (this is Success) action(data)
        return this
    }

    inline fun onFailure(action: (error: ShieldError) -> Unit): ShieldResult<T> {
        if (this is Failure) action(error)
        return this
    }

    inline fun <R> map(transform: (value: T) -> R): ShieldResult<R> = when (this) {
        is Success -> Success(transform(data))
        is Failure -> this
    }
}

/**
 * Phân cấp lỗi hệ thống toàn diện.
 */
sealed class ShieldError(
    open val message: String,
    open val cause: Throwable? = null
) {
    // --- Lỗi phân hệ AI ---
    sealed class AiError(message: String, cause: Throwable? = null) : ShieldError(message, cause) {
        data class ModelLoadFailed(val modelPath: String, override val cause: Throwable? = null) :
            AiError("Không thể tải model tensor từ: $modelPath", cause)
        data class AcceleratorUnavailable(val requestedType: String) :
            AiError("Bộ tăng tốc phần cứng $requestedType không khả dụng trên thiết bị này")
        data class InferenceExecutionFailed(val statusCode: Int, override val message: String) :
            AiError("Lỗi thực thi inference C++ (Mã: $statusCode): $message")
        data class InvalidBufferFormat(val expectedSize: Int, val actualSize: Int) :
            AiError("Kích thước DirectByteBuffer không hợp lệ. Mong đợi: $expectedSize, Nhận: $actualSize")
    }

    // --- Lỗi phân hệ An ninh ---
    sealed class SecurityError(message: String, cause: Throwable? = null) : ShieldError(message, cause) {
        data class DeviceIntegrityCompromised(val detectedThreats: List<String>) :
            SecurityError("Phát hiện xâm phạm tính toàn vẹn: ${detectedThreats.joinToString()}")
        data class StrongBoxUnavailable(override val message: String = "Thiết bị không hỗ trợ StrongBox Keymaster HSM") :
            SecurityError(message)
        data class BiometricAuthFailed(val errorCode: Int, override val message: String) :
            SecurityError("Xác thực sinh trắc học thất bại (Code: $errorCode): $message")
        data class CryptographicOperationFailed(override val message: String, override val cause: Throwable? = null) :
            SecurityError(message, cause)
    }

    // --- Lỗi phân hệ Telemetry ---
    sealed class TelemetryError(message: String, cause: Throwable? = null) : ShieldError(message, cause) {
        data class ListenerAttachmentFailed(override val message: String) : TelemetryError(message)
    }

    // --- Lỗi hệ thống chung ---
    data class UnknownSystemError(override val message: String, override val cause: Throwable? = null) :
        ShieldError(message, cause)
}

/**
 * Hợp đồng cung cấp Dispatchers độc lập, phục vụ việc kiểm thử (Testability) và cách ly luồng.
 */
interface DispatcherProvider {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
    val inference: CoroutineDispatcher
    val security: CoroutineDispatcher
}
```

```kotlin
package dev.antigravity.neuroshield.core.common.buffer

import java.nio.ByteBuffer

/**
 * Wrapper quản lý bộ nhớ DirectByteBuffer đã căn chỉnh lề (64-byte alignment) cho SIMD.
 */
interface DirectBufferWrapper : AutoCloseable {
    val byteBuffer: ByteBuffer
    val capacity: Int
    val nativePointerAddress: Long
    val isDirect: Boolean

    fun clear()
    fun rewind()
}
```

#### Inference contract (v0.5)

```kotlin
package dev.antigravity.neuroshield.core.common.domain

/** Hardware a model can run on. */
enum class Accelerator { CPU, GPU }

/** A model runtime supplied by an adapter module such as `:core:ai-litert`. */
interface InferenceBackend {
    /** Loads the model on exactly [accelerator]; fails rather than substituting another one. */
    fun open(accelerator: Accelerator): ShieldResult<InferenceSession>
}

/** A loaded model. The implementation serializes calls; close() releases the native memory. */
interface InferenceSession : AutoCloseable {
    val accelerator: Accelerator
    /** Output tensors in model order, valid until the next run(). */
    val outputs: List<FloatBuffer>
    /** Returns the nanoseconds spent writing the input, running the model and reading the outputs back. */
    fun run(input: ByteBuffer): Long
}
```

---

### 4.2 Module `:core:ai` Public API & JNI Interface

```kotlin
package dev.antigravity.neuroshield.core.ai.domain

/** A camera frame over direct buffers that are read in place. */
class Frame {
    companion object {
        fun yuv420(y: ByteBuffer, u: ByteBuffer, v: ByteBuffer, width: Int, height: Int,
                   yRowStride: Int, uvRowStride: Int, uvPixelStride: Int, rotationDegrees: Int = 0): Frame
        fun rgba(pixels: ByteBuffer, width: Int, height: Int,
                 rowStride: Int = width * 4, rotationDegrees: Int = 0): Frame
    }
}

/** Box edges as fractions of the upright frame. */
data class BoundingBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

data class DetectedFace(val bounds: BoundingBox, val score: Float)

data class FaceDetectionResult(
    val faces: List<DetectedFace>,   // highest score first
    val preprocessMs: Float,
    val inferenceMs: Float,          // input write + run + output readback
    val accelerator: Accelerator     // the accelerator that ran this frame
)

data class AcceleratorStatus(
    val requested: Accelerator,
    val active: Accelerator,         // differs from requested after a failover
    val initMs: Float,
    val failoverMs: Float?           // request -> CPU session ready, when requested could not load
)

data class BenchmarkIteration(val iteration: Int, val latencyMs: Float)

data class BenchmarkSuiteResult(
    val status: AcceleratorStatus,
    val firstRunMs: Float,
    val warmUpCount: Int,
    val iterationsCount: Int,
    val p50LatencyMs: Float,
    val p95LatencyMs: Float,
    val p99LatencyMs: Float,
    val stdDevMs: Float,
    val iterations: List<BenchmarkIteration>
)

interface AiEngine {
    /** The accelerator the loaded model runs on, or null while no model is loaded. */
    val activeAccelerator: StateFlow<Accelerator?>

    /** Loads the model on [requested]; the CPU takes over if [requested] cannot run it. */
    suspend fun initialize(requested: Accelerator = Accelerator.CPU): ShieldResult<AcceleratorStatus>
    suspend fun detectFaces(frame: Frame): ShieldResult<FaceDetectionResult>
    suspend fun runSiliconBenchmark(accelerator: Accelerator, iterations: Int = 100, warmUp: Int = 10): ShieldResult<BenchmarkSuiteResult>
    fun release()

    companion object Factory {
        fun create(backend: InferenceBackend, dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()): AiEngine
    }
}
```

`:core:ai-litert` adds one entry point:

```kotlin
package dev.antigravity.neuroshield.core.ai.litert

object LiteRtBackend {
    const val FACE_DETECTOR_MODEL: String = "blaze_face_short_range.tflite"
    fun create(context: Context, modelAsset: String = FACE_DETECTOR_MODEL, cpuThreads: Int = 2): InferenceBackend
}
```

#### Native C++ JNI Header: `neuroshield_ai_jni.h`
```cpp
enum NativeAiStatusCode : int32_t {
    AI_SUCCESS = 0,
    AI_ERR_NULL_BUFFER = -1,
    AI_ERR_INVALID_CAPACITY = -2,
    AI_ERR_INVALID_ARGUMENT = -3
};

// Samples a camera frame into the 128x128x3 float32 input tensor of the face detector: upright,
// letterboxed, RGB in [-1, 1]. plane1 and plane2 are the U and V planes, or both null for RGBA_8888.
JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativePreprocess(
    JNIEnv* env, jobject thiz,
    jobject plane0, jobject plane1, jobject plane2,
    jint width, jint height,
    jint row_stride, jint chroma_row_stride, jint chroma_pixel_stride,
    jint rotation_degrees,
    jobject dst_tensor
);
```

---

### 4.3 Module `:core:security` Public API & JNI Interface

```kotlin
package dev.antigravity.neuroshield.core.security.domain

import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import javax.crypto.Cipher

sealed interface TamperThreat {
    data class FridaInjected(val artifactPath: String) : TamperThreat
    data class HookDetected(val functionSymbol: String, val memoryAddress: Long) : TamperThreat
    data class ApkSignatureTampered(val expectedDigest: String, val actualDigest: String) : TamperThreat
    data class RootPrivilegeEscalated(val binaryFound: String) : TamperThreat
    data class EmulatorDetected(val indicator: String) : TamperThreat
}

sealed interface TamperStatus {
    data object Clean : TamperStatus
    data class Compromised(val threats: List<TamperThreat>) : TamperStatus
}

data class EncryptedPayload(
    val cipherText: ByteArray,
    val initializationVector: ByteArray,
    val authenticationTagLenBits: Int = 128
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as EncryptedPayload
        return cipherText.contentEquals(other.cipherText) &&
               initializationVector.contentEquals(other.initializationVector)
    }

    override fun hashCode(): Int {
        var result = cipherText.contentHashCode()
        result = 31 * result + initializationVector.contentHashCode()
        return result
    }
}

interface SecurityShield {
    suspend fun performIntegrityAudit(): ShieldResult<TamperStatus>
    fun isDeviceTampered(): Boolean
    fun zeroizeBuffer(buffer: ByteArray)
}

interface CryptoVault {
    val isStrongBoxBacked: Boolean

    suspend fun initializeKey(alias: String, requireBiometrics: Boolean): ShieldResult<Unit>
    
    suspend fun encryptData(
        alias: String,
        plainBytes: ByteArray,
        authenticatedCipher: Cipher? = null
    ): ShieldResult<EncryptedPayload>

    suspend fun decryptData(
        alias: String,
        payload: EncryptedPayload,
        authenticatedCipher: Cipher? = null
    ): ShieldResult<ByteArray>

    fun getBiometricCipher(alias: String, mode: Int): ShieldResult<Cipher>
}
```

#### Native C++ JNI Header: `neuroshield_security_jni.h`
```cpp
#pragma once

#include <jni.h>
#include <cstdint>

#ifdef __cplusplus
extern "C" {
#endif

// Bitwise flags phát hiện tấn công
enum SecurityThreatMask : uint32_t {
    THREAT_NONE             = 0,
    THREAT_FRIDA_MAPS       = 1 << 0,
    THREAT_FRIDA_PORT       = 1 << 1,
    THREAT_XPOSED_INJECTED  = 1 << 2,
    THREAT_MAGISK_MOUNT     = 1 << 3,
    THREAT_MEMORY_HOOKED    = 1 << 4
};

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeScanMemoryMaps(
    JNIEnv* env,
    jobject thiz
);

JNIEXPORT jboolean JNICALL
Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeDetectInlineHooks(
    JNIEnv* env,
    jobject thiz,
    jstring library_name,
    jstring symbol_name
);

JNIEXPORT void JNICALL
Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeZeroizeDirectBuffer(
    JNIEnv* env,
    jobject thiz,
    jobject direct_buffer,
    jlong size_bytes
);

#ifdef __cplusplus
}
#endif
```

---

### 4.4 Module `:core:telemetry` Public API

```kotlin
package dev.antigravity.neuroshield.core.telemetry.domain

import android.app.Activity
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface FrameState {
    val durationNs: Long
    
    data class Normal(override val durationNs: Long) : FrameState
    data class Janky(override val durationNs: Long, val budgetNs: Long) : FrameState
    data class Frozen(override val durationNs: Long) : FrameState
}

data class FrameMetricsReport(
    val frameState: FrameState,
    val uiDurationMs: Float,
    val gpuDurationMs: Float,
    val totalDurationMs: Float,
    val isJank: Boolean
)

data class MemoryAllocationSnapshot(
    val timestampMs: Long,
    val jvmHeapUsedBytes: Long,
    val jvmHeapMaxBytes: Long,
    val nativeAllocatedBytes: Long,
    val allocationVelocityBytesPerSec: Double
)

data class ColdStartReport(
    val processForkToApplicationCreateMs: Long,
    val applicationCreateToFirstDrawMs: Long,
    val totalColdStartDurationMs: Long
)

sealed interface TelemetryEvent {
    data class FrameDrop(val report: FrameMetricsReport) : TelemetryEvent
    data class AllocationSpike(val snapshot: MemoryAllocationSnapshot) : TelemetryEvent
    data class StartupComplete(val report: ColdStartReport) : TelemetryEvent
}

interface TelemetryWatchdog {
    val telemetryEvents: SharedFlow<TelemetryEvent>
    val latestMemorySnapshot: StateFlow<MemoryAllocationSnapshot?>

    fun startWindowFrameTracking(activity: Activity): ShieldResult<Unit>
    fun stopWindowFrameTracking(activity: Activity): ShieldResult<Unit>
    
    suspend fun sampleCurrentMemory(): MemoryAllocationSnapshot
    fun recordColdStartMetrics(report: ColdStartReport)
}
```

---

### 4.5 C++ Low-Level Algorithms & Zero-Copy Implementation Detail

#### 1. Zero-Copy `DirectByteBuffer` Ingestion Logic (SIMD Alignment)
```cpp
// Trích xuất raw pointer trực tiếp từ Java DirectByteBuffer mà không tốn 1 byte sao chép
void* raw_buffer = env->GetDirectBufferAddress(direct_buffer);
jlong capacity = env->GetDirectBufferCapacity(direct_buffer);

if (raw_buffer == nullptr || capacity <= 0) {
    return AI_ERR_NULL_BUFFER;
}

// Căn chỉnh 64-byte alignment cho ARM NEON vector instructions
uintptr_t addr = reinterpret_cast<uintptr_t>(raw_buffer);
bool is_simd_aligned = (addr % 64) == 0;
```

#### 2. Native Memory Zeroization (Anti-Optimization Barrier)
Sử dụng `explicit_bzero` hoặc compiler barrier để tránh việc GCC/Clang tối ưu hóa (dead code elimination) lệnh xóa bộ nhớ:
```cpp
void secure_zero_memory(volatile void* target, size_t size_bytes) {
#if defined(__GLIBC__) || defined(__BIONIC__)
    explicit_bzero(const_cast<void*>(target), size_bytes);
#else
    volatile uint8_t* p = static_cast<volatile uint8_t*>(target);
    while (size_bytes--) {
        *p++ = 0;
    }
    // Memory compiler barrier ngăn optimizer loại bỏ việc ghi 0
    __asm__ __volatile__("" : : "r"(target) : "memory");
#endif
}
```

#### 3. Zero-Allocation POSIX `/proc/self/maps` Scanner
Quét bộ nhớ Linux Kernel ở tầng native bằng stack buffer cố định, không cấp phát heap (`malloc`/`new`), chống việc Frida hook `libc.so` `fopen`:
```cpp
#include <fcntl.h>
#include <unistd.h>
#include <cstring>

int scan_proc_maps_for_threats() {
    int fd = open("/proc/self/maps", O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        return THREAT_NONE; // Không thể đọc proc, ghi nhận nghi vấn
    }

    char buffer[2048];
    ssize_t bytes_read = 0;
    int detected_flags = THREAT_NONE;

    // Các chuỗi nhận dạng dynamic injection
    const char* signatures[] = {
        "frida-gadget",
        "frida-agent",
        "libxposed",
        "substrate",
        "magisk",
        "libmemtrack_real.so"
    };
    constexpr int sig_count = 6;

    while ((bytes_read = read(fd, buffer, sizeof(buffer) - 1)) > 0) {
        buffer[bytes_read] = '\0';
        for (int i = 0; i < sig_count; ++i) {
            if (strstr(buffer, signatures[i]) != nullptr) {
                if (i <= 1) detected_flags |= THREAT_FRIDA_MAPS;
                else if (i <= 3) detected_flags |= THREAT_XPOSED_INJECTED;
                else if (i == 4) detected_flags |= THREAT_MAGISK_MOUNT;
            }
        }
    }
    close(fd);
    return detected_flags;
}
```

---

## 5. Threading & Concurrency Isolation

Để đạt mục tiêu $0\text{ms}$ jank trên UI Thread và duy trì tốc độ rendering $60\text{ FPS} / 120\text{ FPS}$ ($16.6\text{ms} / 8.3\text{ms}$ ngân sách VSYNC), toàn bộ kiến trúc đa luồng được quy định rạch ròi theo bảng ma trận sau:

### 5.1 Thread & Dispatcher Allocation Matrix

| Tên Luồng / Dispatcher | Vai trò & Trách nhiệm | Dispatcher Cụ thể | Độ ưu tiên (OS Priority) | Giới hạn Concurrency | Các thao tác BỊ CẤM |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Main / UI Thread** | Render Jetpack Compose, collect `StateFlow` qua `collectAsStateWithLifecycle` | `Dispatchers.Main.immediate` | `THREAD_PRIORITY_URGENT_DISPLAY` | 1 | Cấm IO, cấm JNI native call, cấm Crypto, cấm Tensor allocation |
| **Inference Dispatcher** | Frame preprocessing, decoding and the calls into the inference backend | `Dispatchers.Default.limitedParallelism(2)` | `THREAD_PRIORITY_DEFAULT` | 2 Threads (tránh nghẽn CPU cores) | Cấm Disk IO, cấm gọi trực tiếp UI, cấm giữ khóa lock lâu |
| **LiteRT Session Thread** | Creates, runs and closes one `CompiledModel` (`:core:ai-litert`) | Single-thread executor `litert-<accelerator>`, owned by the session | `THREAD_PRIORITY_DEFAULT` | 1 thread per loaded model | No other work. A caller blocks on it for the length of one run |
| **Camera Ingestion** | Nhận frame YUV từ `ImageReader`, chuyển vào `DirectByteBuffer` | `HandlerThread("camera-buffer-handler")` | `THREAD_PRIORITY_DISPLAY` | 1 Thread tuần tự | Cấm tính toán AI trực tiếp trên luồng này |
| **Security Dispatcher** | Quét `/proc/self/maps`, hash APK digest, Android Keystore StrongBox crypto | `Dispatchers.IO.limitedParallelism(1)` | `THREAD_PRIORITY_BACKGROUND` | 1 Thread tuần tự | Cấm can thiệp UI, cấm blocking inference |
| **Telemetry Handler** | Nhận callback `OnFrameMetricsAvailableListener`, tính Frame Drop | `HandlerThread("telemetry-metrics-handler")` | `THREAD_PRIORITY_BACKGROUND` | 1 Thread nền | Cấm cấp phát bộ nhớ lớn (tránh gây GC spike) |

### 5.2 Concurrency & Data Flow Sequence

```mermaid
sequenceDiagram
    autonumber
    participant UI as UI Thread (Jetpack Compose)
    participant Cam as Camera HandlerThread
    participant Inf as Inference Dispatcher (Native C++)
    participant Sec as Security Dispatcher (IO)
    participant Tel as Telemetry HandlerThread

    Note over UI,Tel: Khởi động phiên giám sát & Inference
    UI->>Sec: performIntegrityAudit() [Non-blocking launch]
    activate Sec
    Sec->>Sec: scan_proc_maps_for_threats() (POSIX syscalls)
    Sec-->>UI: Emit TamperStatus.Clean
    deactivate Sec

    UI->>Tel: startWindowFrameTracking(activity)
    activate Tel
    Tel->>Tel: Register Window.OnFrameMetricsAvailableListener
    deactivate Tel

    Note over Cam,Inf: Dòng chảy xử lý Frame hình ảnh Zero-Copy
    Cam->>Cam: OnImageAvailable (YUV_420_888)
    Cam->>Inf: wrapIntoDirectByteBuffer() & dispatch
    activate Inf
    Inf->>Inf: Native JNI C++ Inference (NNAPI / Vulkan / NEON)
    Inf-->>UI: Update StateFlow(LivenessResult) (Emission)
    deactivate Inf

    Note over UI,Tel: Đo lường VSYNC Frame Rendering
    UI->>UI: Recompose Dashboard UI (Render Frame)
    Tel->>Tel: FrameMetrics callback (<0.2ms)
    Tel-->>UI: Emit TelemetryEvent.FrameDrop (Conflated Flow)
```

### 5.3 Cơ chế chống nghẽn Backpressure
- **Conflated Channels & SharedFlow:** Dòng sự kiện Frame Drops và Memory Spikes được phát ra thông qua `MutableSharedFlow(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)`.
- Khi UI Thread bận recompose, các frame telemetry cũ bị hủy bỏ (drop) một cách an toàn, tuyệt đối không gây treo luồng sinh frame hoặc dồn ứ bộ nhớ (buffer bloat).

---

## 6. Work Breakdown Structure (WBS - Lộ trình thực thi)

Dự án được phân rã thành **4 Phase** tuần tự với các nhiệm vụ checkbox cụ thể để người phát triển và kiến trúc sư cùng nghiệm thu trước khi chuyển giao:

### Phase 1: Foundation, Build Architecture & Native Toolchain Setup
- [ ] **Task 1.1:** Cấu hình và đồng bộ `build.gradle.kts` gốc, `settings.gradle.kts` và kiểm tra độ tương thích của `gradle/libs.versions.toml` (AGP 8.7.2, Kotlin 2.0.21).
- [ ] **Task 1.2:** Thiết lập module `:core:common`, triển khai `ShieldResult<T>` monad, `ShieldError` hierarchy và `DispatcherProvider`.
- [ ] **Task 1.3:** Triển khai `DirectBufferWrapper` trong `:core:common` hỗ trợ cấp phát `DirectByteBuffer` với cơ chế giải phóng bộ nhớ tường minh.
- [ ] **Task 1.4:** Thiết lập cấu hình `CMakeLists.txt` cho module `:core:ai` hỗ trợ C++20, NDK r26+, liên kết thư viện hệ thống Android (`jnigraphics`, `log`, `android`).
- [ ] **Task 1.5:** Thiết lập cấu hình `CMakeLists.txt` cho module `:core:security` với cờ bảo mật hardened (`-fstack-protector-strong`, Full RELRO).
- [ ] **Task 1.6:** Viết bộ kiểm thử đơn vị (Unit Tests) cho `ShieldResult` và `DispatcherProvider` trong `:core:common`.

### Phase 2: Hardened Mobile Security & Hardware Keystore Vault
- [x] **Task 2.1:** Viết mã C++ POSIX scanner đọc `/proc/self/maps` và `/proc/self/status` bằng stack buffer không cấp phát heap trong `:core:security`.
- [x] **Task 2.2:** Viết hàm C++ `nativeZeroizeDirectBuffer` sử dụng `explicit_bzero` và memory compiler barrier để xóa sạch bộ nhớ nhạy cảm.
- [x] **Task 2.3:** Triển khai `NativeSecurityBridge` và lớp kết nối JNI trong `:core:security`.
- [x] **Task 2.4:** Triển khai `CryptoVaultImpl` sử dụng Android Keystore, cấu hình `KeyGenParameterSpec` hỗ trợ StrongBox với fallback về TEE tiêu chuẩn.
- [x] **Task 2.5:** Triển khai cơ chế xác thực sinh trắc học tích hợp `BiometricPrompt.CryptoObject` với Cipher AES-256-GCM.
- [x] **Task 2.6:** Triển khai `SecurityShieldImpl` tích hợp kiểm tra chữ ký APK digest SHA-256 chống binary repackaging.
- [x] **Task 2.7:** Viết Unit & Mock Tests cho `SecurityShield` và `CryptoVault`.

### Phase 3: On-Device AI Engine & Zero-Copy Hardware Acceleration
> Superseded in v0.5 (section 0): tasks 3.3, 3.4 and 3.7 describe kernels and accelerators that were never real.
- [x] **Task 3.1:** Xây dựng `neuroshield_ai_jni.cpp` với các hàm trích xuất địa chỉ bộ nhớ trực tiếp (`GetDirectBufferAddress`) và kiểm tra căn chỉnh 64-byte lề SIMD.
- [x] **Task 3.2:** Triển khai lõi toán tử SIMD ARM NEON xử lý chuyển đổi định dạng và chuẩn hóa ma trận tensor trong C++.
- [x] **Task 3.3:** Xây dựng bộ định tuyến phần cứng `AcceleratorRouter` hỗ trợ chuyển đổi động giữa `CPU_NEON`, `GPU_VULKAN` và `NPU_NNAPI`.
- [x] **Task 3.4:** Đóng gói quantized tensor weights cho Face Anti-Spoofing (Liveness) và Document Boundary Localization vào assets.
- [x] **Task 3.5:** Triển khai `NativeAiBridge` JNI wrapper và `AiEngineImpl` trong `:core:ai`.
- [x] **Task 3.6:** Triển khai chức năng `runSiliconBenchmark` thực thi 100 vòng lặp đo P50, P95, P99 và độ lệch chuẩn (StdDev).
- [x] **Task 3.7:** Triển khai cơ chế fallback tự động: Nếu NPU/GPU khởi tạo lỗi, tự động hạ cấp xuống CPU XNNPACK/NEON mà không crash ứng dụng.
- [x] **Task 3.8:** Viết Unit Tests kiểm tra tính toàn vẹn của kết quả suy luận AI và benchmark harness.

### Phase 4: Core Telemetry Watchdog, Compose Playground & Verification
- [ ] **Task 4.1:** Triển khai `TelemetryWatchdogImpl` trong `:core:telemetry` tích hợp `AndroidX JankStats` và `Window.OnFrameMetricsAvailableListener`.
- [ ] **Task 4.2:** Triển khai bộ đo tốc độ cấp phát bộ nhớ (Allocation Velocity Tracker) lấy mẫu heap và native allocations định kỳ.
- [ ] **Task 4.3:** Triển khai bộ ghi nhận Cold-Start trace sử dụng AndroidX Startup và `android.os.Trace`.
- [ ] **Task 4.4:** Xây dựng giao diện `:app` bằng Jetpack Compose Material 3 tuân thủ chiến lược UI/UX (`ui-ux-pro-max` tokens, `hallmark` 0→1 anti-slop HUD layout): Màn hình trực quan hóa Face Liveness với Canvas bounding box overlay siêu nhẹ (zero recomposition lag), cấm card-in-card, cấm gradient tím-xanh, sử dụng typography JetBrains Mono cho telemetry.
- [ ] **Task 4.5:** Xây dựng biểu đồ thời gian thực (Real-time Latency & FPS Graph) và bảng trạng thái vi phạm an ninh (Security Tamper Card) trên Compose; áp dụng `impeccable` để harden các trạng thái lỗi/camera/permission và hoàn tất kiểm định UX qua `impeccable critique` + `audit`.
- [ ] **Task 4.6:** Triển khai tính năng xuất báo cáo Benchmark Report (định dạng JSON/CSV) trong `:app`.
- [ ] **Task 4.7:** Kiểm tra kích thước file AAR uncompressed của `:core:*` đảm bảo tuân thủ ngân sách $\le 1.8\text{ MB}$.
- [ ] **Task 4.8:** Chạy kiểm thử tự động, lint kiểm tra quy chuẩn mã nguồn và hoàn tất Architectural Sign-off.

---

## 7. Risk Register, Operational Constraints & Verification Gates

### 7.1 Ma trận Rủi ro Kỹ thuật & Biện pháp Giảm thiểu

| Rủi ro Kỹ thuật | Mức độ | Hậu quả tiềm ẩn | Biện pháp Giảm thiểu theo Chuẩn Kiến trúc |
| :--- | :--- | :--- | :--- |
| **NPU/NNAPI Driver Crash trên thiết bị cũ** | Cao | Ứng dụng bị buộc dừng (SIGSEGV/SIGABRT) | C++ JNI bọc toàn bộ lời gọi NNAPI trong safe handler; nếu mã khởi tạo khác `ANEURALNETWORKS_NO_ERROR`, lập tức fallback sang `CPU_NEON`. |
| **StrongBoxUnavailableException trên máy không có HSM** | Trung bình | Khởi tạo khóa mã hóa thất bại | Trong `CryptoVault`, bắt ngoại lệ `StrongBoxUnavailableException` và tự động fallback về Android TEE Keymaster chuẩn. |
| **Android 14+ Restrictions trên `/proc`** | Trung bình | `open("/proc/self/maps")` bị từ chối quyền (EACCES) | `/proc/self/maps` thuộc về chính tiến trình hiện tại (`self`) nên Linux Kernel luôn cho phép truy cập POSIX; fallback sang kiểm tra `dl_iterate_phdr` nếu có hạn chế SELinux. |
| **Jank do Telemetry Logging** | Thấp | Chính bộ đo hiệu năng gây tụt khung hình | Luồng lắng nghe FrameMetrics chạy trên `HandlerThread` riêng biệt; đối tượng truyền tải sự kiện được tái sử dụng để triệt tiêu GC allocation. |

### 7.2 Verification Gates trước khi Release
1. **Gate 1 - Compilation & Static Analysis:** Toàn bộ project phải build thành công với `./gradlew assembleDebug` và không có bất kỳ warning nào liên quan đến JNI memory safety.
2. **Gate 2 - Zero Leakage:** Không có native memory leak trong các vòng lặp 1000 lần inference (được xác thực qua AddressSanitizer - ASan).
3. **Gate 3 - Binary Size Constraint:** Kích thước binary AAR tổng thể của các module core không được vượt quá $1.8\text{ MB}$.
4. **Gate 4 - UI Smoothness:** Tỷ lệ khung hình đạt chuẩn tối thiểu 58 FPS trên màn hình 60Hz khi chạy đồng thời cả AI inference và telemetry watchdog.

---

### Architectural Sign-Off
Tài liệu `SDD.md` này là cơ sở pháp lý và kỹ thuật cao nhất của dự án **NeuroShield Core**. Mọi pull request và dòng mã nguồn triển khai tiếp theo bắt buộc phải tuân thủ nghiêm ngặt các hợp đồng, cấu trúc module và quy tắc luồng đã được định nghĩa tại đây.
