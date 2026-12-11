package dev.antigravity.neuroshield.core.telemetry.domain

import android.app.Activity
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import android.view.View
import android.view.ViewTreeObserver
import java.util.concurrent.atomic.AtomicBoolean

/**
 * High-precision cold-start latency tracer measuring TTID (Time to Initial Display)
 * and TTFD (Time to Full Display).
 * Adheres to SDD Section 4.4 and BRD FR-PERF-03.
 */
object ColdStartTracer {
    private const val TRACE_SECTION_COLD_START = "NeuroShield:ColdStart"
    private const val TRACE_SECTION_TTID = "NeuroShield:TTID"

    private val isInitialized = AtomicBoolean(false)
    private val firstDrawCompleted = AtomicBoolean(false)
    private val fullDisplayCompleted = AtomicBoolean(false)

    private var processStartUptimeMs: Long = 0L
    private var applicationCreateUptimeMs: Long = 0L
    private var firstDrawUptimeMs: Long = 0L
    private var fullDisplayUptimeMs: Long = 0L

    @Volatile
    private var cachedReport: ColdStartReport? = null

    init {
        initProcessStartTime()
    }

    private fun initProcessStartTime() {
        val uptime = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Process.getStartUptimeMillis()
            } else {
                SystemClock.uptimeMillis()
            }
        } catch (_: Throwable) {
            0L
        }
        processStartUptimeMs = if (uptime > 0L) uptime else System.currentTimeMillis()
    }

    private fun safeTraceBegin(sectionName: String) {
        try {
            Trace.beginSection(sectionName)
        } catch (_: Throwable) {}
    }

    private fun safeTraceEnd() {
        try {
            Trace.endSection()
        } catch (_: Throwable) {}
    }

    /**
     * Mark the start of the application onCreate lifecycle.
     */
    fun recordAppCreate(timestampMs: Long = try {
        val uptime = SystemClock.uptimeMillis()
        if (uptime > 0L) uptime else System.currentTimeMillis()
    } catch (_: Throwable) {
        System.currentTimeMillis()
    }) {
        if (isInitialized.compareAndSet(false, true)) {
            safeTraceBegin(TRACE_SECTION_COLD_START)
            safeTraceBegin(TRACE_SECTION_TTID)
            if (processStartUptimeMs == 0L) {
                initProcessStartTime()
            }
            applicationCreateUptimeMs = timestampMs
        }
    }

    /**
     * Attach to the initial launcher Activity to measure Time to Initial Display (TTID).
     */
    fun attachToActivity(
        activity: Activity,
        onReportGenerated: ((ColdStartReport) -> Unit)? = null
    ) {
        if (firstDrawCompleted.get()) {
            cachedReport?.let { onReportGenerated?.invoke(it) }
            return
        }

        val decorView: View = activity.window?.decorView ?: return
        val vto = decorView.viewTreeObserver

        val drawListener = object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                if (firstDrawCompleted.compareAndSet(false, true)) {
                    firstDrawUptimeMs = try { SystemClock.uptimeMillis() } catch (_: Throwable) { System.currentTimeMillis() }
                    safeTraceEnd() // End TTID section

                    decorView.post {
                        if (vto.isAlive) {
                            vto.removeOnDrawListener(this)
                        }
                    }

                    val report = buildReport()
                    cachedReport = report
                    onReportGenerated?.invoke(report)
                }
            }
        }

        vto.addOnDrawListener(drawListener)
    }

    /**
     * Record Time to Full Display (TTFD) after all content and models are populated.
     */
    fun recordFullyDrawn(): ColdStartReport? {
        if (fullDisplayCompleted.compareAndSet(false, true)) {
            fullDisplayUptimeMs = try { SystemClock.uptimeMillis() } catch (_: Throwable) { System.currentTimeMillis() }
            safeTraceEnd() // End overall ColdStart section
            cachedReport = buildReport()
        }
        return cachedReport
    }

    /**
     * Retrieve the latest ColdStartReport if available.
     */
    fun getReport(): ColdStartReport? = cachedReport

    /**
     * Force construct a report for testing or explicit instrumentation.
     */
    fun buildReport(
        processStart: Long = processStartUptimeMs,
        appCreate: Long = applicationCreateUptimeMs,
        firstDraw: Long = firstDrawUptimeMs,
        fullDisplay: Long = fullDisplayUptimeMs
    ): ColdStartReport {
        val safeProcessStart = if (processStart > 0L) processStart else try { SystemClock.uptimeMillis() } catch (_: Throwable) { System.currentTimeMillis() }
        val safeAppCreate = if (appCreate > 0L) appCreate else safeProcessStart
        val safeFirstDraw = if (firstDraw > 0L) firstDraw else safeAppCreate

        val forkToApp = (safeAppCreate - safeProcessStart).coerceAtLeast(0L)
        val appToDraw = (safeFirstDraw - safeAppCreate).coerceAtLeast(0L)
        val totalCold = (safeFirstDraw - safeProcessStart).coerceAtLeast(0L)
        val fullyDrawn = if (fullDisplay > 0L) (fullDisplay - safeProcessStart).coerceAtLeast(0L) else 0L

        return ColdStartReport(
            processForkToApplicationCreateMs = forkToApp,
            applicationCreateToFirstDrawMs = appToDraw,
            totalColdStartDurationMs = totalCold,
            fullyDrawnDurationMs = fullyDrawn
        )
    }

    /**
     * Reset internal state (useful for unit tests).
     */
    fun resetForTesting(
        customProcessStart: Long = 1000L,
        customAppCreate: Long = 1100L,
        customFirstDraw: Long = 1350L
    ) {
        isInitialized.set(true)
        firstDrawCompleted.set(true)
        fullDisplayCompleted.set(false)
        processStartUptimeMs = customProcessStart
        applicationCreateUptimeMs = customAppCreate
        firstDrawUptimeMs = customFirstDraw
        fullDisplayUptimeMs = 0L
        cachedReport = buildReport()
    }
}
