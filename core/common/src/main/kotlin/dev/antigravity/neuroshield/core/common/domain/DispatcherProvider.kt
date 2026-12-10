package dev.antigravity.neuroshield.core.common.domain

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Contract providing isolated coroutine dispatchers for deterministic execution and testability.
 */
interface DispatcherProvider {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
    val inference: CoroutineDispatcher
    val security: CoroutineDispatcher
}

/**
 * Production implementation of [DispatcherProvider] adhering to the concurrency matrix in SDD Section 5.1.
 */
class DefaultDispatcherProvider(
    override val main: CoroutineDispatcher = Dispatchers.Main.immediate,
    override val io: CoroutineDispatcher = Dispatchers.IO,
    override val default: CoroutineDispatcher = Dispatchers.Default,
    override val inference: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(2),
    override val security: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
) : DispatcherProvider
