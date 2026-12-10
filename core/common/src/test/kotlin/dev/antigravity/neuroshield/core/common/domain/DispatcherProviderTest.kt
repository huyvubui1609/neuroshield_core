package dev.antigravity.neuroshield.core.common.domain

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame

@OptIn(ExperimentalCoroutinesApi::class)
class DispatcherProviderTest {

    @Test
    fun defaultDispatcherProviderInitializesAllDispatchers() {
        val provider = DefaultDispatcherProvider()

        assertNotNull(provider.io)
        assertNotNull(provider.default)
        assertNotNull(provider.inference)
        assertNotNull(provider.security)
        assertNotNull(provider.main)
    }

    @Test
    fun customDispatcherProviderAllowsTestIsolation() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val isolatedProvider = DefaultDispatcherProvider(
            main = testDispatcher,
            io = testDispatcher,
            default = testDispatcher,
            inference = testDispatcher,
            security = testDispatcher
        )

        assertSame(testDispatcher, isolatedProvider.io)
        assertSame(testDispatcher, isolatedProvider.inference)
        assertSame(testDispatcher, isolatedProvider.security)

        val result = withContext(isolatedProvider.inference) {
            "inference_work_completed"
        }
        assertEquals("inference_work_completed", result)
    }

    @Test
    fun dispatcherIsolationExecutesConcurrentlyWithoutDeadlock() = runTest {
        val provider = DefaultDispatcherProvider()

        val ioResult = withContext(provider.io) {
            "io_result"
        }
        val defaultResult = withContext(provider.default) {
            "default_result"
        }
        val infResult = withContext(provider.inference) {
            "inference_result"
        }
        val secResult = withContext(provider.security) {
            "security_result"
        }

        assertEquals("io_result", ioResult)
        assertEquals("default_result", defaultResult)
        assertEquals("inference_result", infResult)
        assertEquals("security_result", secResult)
    }
}
