package dev.antigravity.neuroshield.core.common.domain

/**
 * Result Monad representing success or typed failure with explicit classification.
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

    companion object {
        inline fun <T> runCatching(block: () -> T): ShieldResult<T> = try {
            Success(block())
        } catch (c: kotlin.coroutines.cancellation.CancellationException) {
            throw c
        } catch (t: Throwable) {
            Failure(ShieldError.UnknownSystemError(t.message ?: "Unknown runtime error", t))
        }
    }
}

inline fun <T> ShieldResult<T>.onSuccess(action: (value: T) -> Unit): ShieldResult<T> {
    if (this is ShieldResult.Success) action(data)
    return this
}

inline fun <T> ShieldResult<T>.onFailure(action: (error: ShieldError) -> Unit): ShieldResult<T> {
    if (this is ShieldResult.Failure) action(error)
    return this
}

inline fun <T, R> ShieldResult<T>.map(transform: (value: T) -> R): ShieldResult<R> = when (this) {
    is ShieldResult.Success -> ShieldResult.Success(transform(data))
    is ShieldResult.Failure -> this
}

inline fun <T> ShieldResult<T>.getOrElse(onFailure: (error: ShieldError) -> T): T = when (this) {
    is ShieldResult.Success -> data
    is ShieldResult.Failure -> onFailure(error)
}

fun <T> ShieldResult<T>.getOrThrow(): T = when (this) {
    is ShieldResult.Success -> data
    is ShieldResult.Failure -> throw error.cause ?: IllegalStateException(error.message)
}

/**
 * Comprehensive system error hierarchy.
 */
sealed class ShieldError(
    open val message: String,
    open val cause: Throwable? = null
) {
    // --- AI Subsystem Errors ---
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

    // --- Security Subsystem Errors ---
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

    // --- Telemetry Subsystem Errors ---
    sealed class TelemetryError(message: String, cause: Throwable? = null) : ShieldError(message, cause) {
        data class ListenerAttachmentFailed(override val message: String) : TelemetryError(message)
    }

    // --- General System Errors ---
    data class UnknownSystemError(override val message: String, override val cause: Throwable? = null) :
        ShieldError(message, cause)
}
