package dev.antigravity.neuroshield.core.ai.internal

import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AcceleratorRouterTest {

    /** A clock that advances 7 ms every time a model is opened. */
    private var now = 0L
    private fun router(backend: (onOpen: () -> Unit) -> FakeBackend): Pair<FakeBackend, AcceleratorRouter> {
        val fake = backend { now += 7_000_000 }
        return fake to AcceleratorRouter(fake) { now }
    }

    @Test
    fun requestedAcceleratorIsUsedWhenItLoads() {
        val (backend, router) = router { FakeBackend(onOpen = it) }

        val route = (router.open(Accelerator.GPU) as ShieldResult.Success).data

        assertEquals(Accelerator.GPU, route.session.accelerator)
        assertEquals(Accelerator.GPU, route.status.requested)
        assertEquals(Accelerator.GPU, route.status.active)
        assertEquals(7f, route.status.initMs)
        assertNull(route.status.failoverMs)
        assertEquals(listOf(Accelerator.GPU), backend.opened)
    }

    @Test
    fun cpuTakesOverAndTheFailoverTimeCoversBothAttempts() {
        val (backend, router) = router { FakeBackend(unavailable = setOf(Accelerator.GPU), onOpen = it) }

        val route = (router.open(Accelerator.GPU) as ShieldResult.Success).data

        assertEquals(Accelerator.CPU, route.session.accelerator)
        assertEquals(Accelerator.GPU, route.status.requested)
        assertEquals(Accelerator.CPU, route.status.active)
        assertEquals(7f, route.status.initMs)       // the CPU load alone
        assertEquals(14f, route.status.failoverMs)  // failed GPU attempt + CPU load
        assertEquals(listOf(Accelerator.GPU, Accelerator.CPU), backend.opened)
    }

    @Test
    fun cpuFailureIsNotRetried() {
        val (backend, router) = router { FakeBackend(unavailable = setOf(Accelerator.CPU), onOpen = it) }

        assertTrue(router.open(Accelerator.CPU).isFailure())
        assertEquals(listOf(Accelerator.CPU), backend.opened)
    }

    @Test
    fun failureIsReportedWhenNoAcceleratorLoads() {
        val (_, router) = router { FakeBackend(unavailable = setOf(Accelerator.GPU, Accelerator.CPU), onOpen = it) }

        assertTrue(router.open(Accelerator.GPU).isFailure())
    }
}
