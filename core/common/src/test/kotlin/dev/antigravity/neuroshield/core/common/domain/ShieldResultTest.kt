package dev.antigravity.neuroshield.core.common.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ShieldResultTest {

    @Test
    fun successReturnsDataAndCorrectFlags() {
        val result = ShieldResult.Success("neuroshield_tensor")

        assertTrue(result.isSuccess())
        assertFalse(result.isFailure())
        assertEquals("neuroshield_tensor", result.getOrNull())
        assertEquals("neuroshield_tensor", result.data)
    }

    @Test
    fun failureReturnsErrorAndNullData() {
        val error = ShieldError.AiError.ModelLoadFailed("/models/face_liveness.tflite")
        val result = ShieldResult.Failure(error)

        assertFalse(result.isSuccess())
        assertTrue(result.isFailure())
        assertNull(result.getOrNull())
        assertSame(error, result.error)
    }

    @Test
    fun mapTransformsSuccessValue() {
        val original = ShieldResult.Success(21)
        val transformed = original.map { it * 2 }

        assertTrue(transformed is ShieldResult.Success)
        assertEquals(42, transformed.data)
    }

    @Test
    fun mapPreservesFailureWithoutExecutingTransform() {
        val error = ShieldError.SecurityError.StrongBoxUnavailable()
        val original: ShieldResult<Int> = ShieldResult.Failure(error)
        var transformedCalled = false

        val transformed = original.map {
            transformedCalled = true
            it * 2
        }

        assertFalse(transformedCalled)
        assertTrue(transformed is ShieldResult.Failure)
        assertSame(error, transformed.error)
    }

    @Test
    fun onSuccessExecutedOnlyForSuccess() {
        var observedSuccess: String? = null
        ShieldResult.Success("verified").onSuccess { observedSuccess = it }
        assertEquals("verified", observedSuccess)

        var failureObserved = false
        ShieldResult.Failure(ShieldError.AiError.AcceleratorUnavailable("NNAPI"))
            .onSuccess { failureObserved = true }
        assertFalse(failureObserved)
    }

    @Test
    fun onFailureExecutedOnlyForFailure() {
        var observedError: ShieldError? = null
        val expectedError = ShieldError.SecurityError.DeviceIntegrityCompromised(listOf("frida", "magisk"))

        ShieldResult.Failure(expectedError).onFailure { observedError = it }
        assertSame(expectedError, observedError)

        var failureCalledForSuccess = false
        ShieldResult.Success(100).onFailure { failureCalledForSuccess = true }
        assertFalse(failureCalledForSuccess)
    }

    @Test
    fun runCatchingWrapsSuccessAndExceptions() {
        val successResult = ShieldResult.runCatching { "computed_value" }
        assertTrue(successResult is ShieldResult.Success)
        assertEquals("computed_value", successResult.data)

        val exception = IllegalStateException("Native pipeline crashed")
        val failureResult = ShieldResult.runCatching { throw exception }
        assertTrue(failureResult is ShieldResult.Failure)
        assertTrue(failureResult.error is ShieldError.UnknownSystemError)
        assertEquals("Native pipeline crashed", failureResult.error.message)
        assertSame(exception, failureResult.error.cause)
    }

    @Test
    fun runCatchingRethrowsCancellationExceptionToPreserveStructuredConcurrency() {
        val cancellation = kotlinx.coroutines.CancellationException("Coroutine job cancelled")
        val thrown = kotlin.test.assertFailsWith<kotlinx.coroutines.CancellationException> {
            ShieldResult.runCatching { throw cancellation }
        }
        assertSame(cancellation, thrown)
    }

    @Test
    fun getOrElseReturnsDataOnSuccessAndEvaluatesFallbackOnFailure() {
        val success: ShieldResult<String> = ShieldResult.Success("payload")
        assertEquals("payload", success.getOrElse { "fallback" })

        val failure: ShieldResult<String> = ShieldResult.Failure(
            ShieldError.SecurityError.StrongBoxUnavailable("No StrongBox")
        )
        var fallbackCalled = false
        val fallbackResult = failure.getOrElse {
            fallbackCalled = true
            "fallback"
        }
        assertTrue(fallbackCalled)
        assertEquals("fallback", fallbackResult)
    }

    @Test
    fun getOrThrowReturnsDataOnSuccessAndThrowsOnFailure() {
        val success: ShieldResult<Int> = ShieldResult.Success(99)
        assertEquals(99, success.getOrThrow())

        val cause = IllegalArgumentException("Bad argument")
        val failure: ShieldResult<Int> = ShieldResult.Failure(
            ShieldError.UnknownSystemError("System error", cause)
        )
        val thrown = kotlin.test.assertFailsWith<IllegalArgumentException> {
            failure.getOrThrow()
        }
        assertSame(cause, thrown)
    }

    @Test
    fun shieldErrorHierarchyExposesCorrectMessages() {
        val aiErr = ShieldError.AiError.InferenceExecutionFailed(-4, "Out of memory")
        assertTrue(aiErr.message.contains("Out of memory"))
        assertEquals(-4, aiErr.statusCode)

        val secErr = ShieldError.SecurityError.BiometricAuthFailed(101, "Fingerprint rejected")
        assertEquals("Fingerprint rejected", secErr.message)
        assertEquals(101, secErr.errorCode)

        val telErr = ShieldError.TelemetryError.ListenerAttachmentFailed("Window token null")
        assertEquals("Window token null", telErr.message)
    }
}
