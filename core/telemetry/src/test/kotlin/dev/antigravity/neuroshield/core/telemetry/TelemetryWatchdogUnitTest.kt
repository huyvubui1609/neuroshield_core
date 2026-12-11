package dev.antigravity.neuroshield.core.telemetry

import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.telemetry.domain.ColdStartReport
import dev.antigravity.neuroshield.core.telemetry.domain.ColdStartTracer
import dev.antigravity.neuroshield.core.telemetry.domain.FrameMetricsReport
import dev.antigravity.neuroshield.core.telemetry.domain.FrameState
import dev.antigravity.neuroshield.core.telemetry.domain.TelemetryEvent
import dev.antigravity.neuroshield.core.telemetry.domain.TelemetryWatchdog
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TelemetryWatchdogUnitTest {

    private lateinit var watchdog: TelemetryWatchdog

    @BeforeTest
    fun setUp() {
        watchdog = TelemetryWatchdog.create(DefaultDispatcherProvider())
    }

    @AfterTest
    fun tearDown() {
        watchdog.release()
    }

    @Test
    fun `sampleCurrentMemory produces valid JVM and native memory statistics`() = runTest {
        val testDispatcher = coroutineContext[kotlinx.coroutines.CoroutineDispatcher] ?: kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        val provider = DefaultDispatcherProvider(
            main = testDispatcher,
            io = testDispatcher,
            default = testDispatcher,
            inference = testDispatcher,
            security = testDispatcher
        )
        val testWatchdog = TelemetryWatchdog.create(provider)
        try {
            val snapshot = testWatchdog.sampleCurrentMemory()
            assertNotNull(snapshot)
            assertTrue(snapshot.timestampMs > 0L)
            assertTrue(snapshot.jvmHeapUsedBytes >= 0L)
            assertTrue(snapshot.jvmHeapMaxBytes > 0L)
            assertTrue(snapshot.nativeAllocatedBytes >= 0L)
            assertTrue(snapshot.allocationVelocityBytesPerSec >= 0.0)

            val latest = testWatchdog.latestMemorySnapshot.value
            assertNotNull(latest)
            assertEquals(snapshot.timestampMs, latest.timestampMs)
        } finally {
            testWatchdog.release()
        }
    }

    @Test
    fun `recordColdStartMetrics emits StartupComplete event into telemetryEvents flow`() = runTest {
        val testDispatcher = coroutineContext[kotlinx.coroutines.CoroutineDispatcher] ?: kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        val provider = DefaultDispatcherProvider(
            main = testDispatcher,
            io = testDispatcher,
            default = testDispatcher,
            inference = testDispatcher,
            security = testDispatcher
        )
        val testWatchdog = TelemetryWatchdog.create(provider)
        try {
            val testReport = ColdStartReport(
                processForkToApplicationCreateMs = 120L,
                applicationCreateToFirstDrawMs = 280L,
                totalColdStartDurationMs = 400L,
                fullyDrawnDurationMs = 600L
            )

            val deferredEvent = async {
                testWatchdog.telemetryEvents.first()
            }

            testWatchdog.recordColdStartMetrics(testReport)
            val receivedEvent = deferredEvent.await()

            assertNotNull(receivedEvent)
            assertTrue(receivedEvent is TelemetryEvent.StartupComplete)
            val eventReport = (receivedEvent as TelemetryEvent.StartupComplete).report
            assertEquals(120L, eventReport.processForkToApplicationCreateMs)
            assertEquals(280L, eventReport.applicationCreateToFirstDrawMs)
            assertEquals(400L, eventReport.totalColdStartDurationMs)
            assertEquals(600L, eventReport.fullyDrawnDurationMs)
        } finally {
            testWatchdog.release()
        }
    }

    @Test
    fun `ColdStartTracer computes correct phase durations`() {
        ColdStartTracer.resetForTesting(
            customProcessStart = 1000L,
            customAppCreate = 1150L,
            customFirstDraw = 1450L
        )

        val report = ColdStartTracer.getReport()
        assertNotNull(report)
        assertEquals(150L, report.processForkToApplicationCreateMs)
        assertEquals(300L, report.applicationCreateToFirstDrawMs)
        assertEquals(450L, report.totalColdStartDurationMs)

        val fullyDrawnReport = ColdStartTracer.recordFullyDrawn()
        assertNotNull(fullyDrawnReport)
    }

    @Test
    fun `FrameMetricsReport correctly categorizes frame states based on budget`() {
        val budget60Hz = 16_666_667L

        val normalState = FrameState.Normal(12_000_000L)
        val normalReport = FrameMetricsReport(
            frameState = normalState,
            uiDurationMs = 8.0f,
            gpuDurationMs = 4.0f,
            totalDurationMs = 12.0f,
            isJank = false
        )
        assertFalse(normalReport.isJank)
        assertEquals(12_000_000L, normalReport.frameState.durationNs)

        val jankState = FrameState.Janky(22_000_000L, budget60Hz)
        val jankReport = FrameMetricsReport(
            frameState = jankState,
            uiDurationMs = 16.0f,
            gpuDurationMs = 6.0f,
            totalDurationMs = 22.0f,
            isJank = true
        )
        assertTrue(jankReport.isJank)
        assertEquals(budget60Hz, (jankReport.frameState as FrameState.Janky).budgetNs)

        val frozenState = FrameState.Frozen(750_000_000L)
        val frozenReport = FrameMetricsReport(
            frameState = frozenState,
            uiDurationMs = 700.0f,
            gpuDurationMs = 50.0f,
            totalDurationMs = 750.0f,
            isJank = true
        )
        assertTrue(frozenReport.isJank)
        assertTrue(frozenReport.frameState is FrameState.Frozen)
    }
}
