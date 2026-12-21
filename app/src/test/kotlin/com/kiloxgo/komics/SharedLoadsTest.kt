package com.kiloxgo.komics

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SharedLoadsTest {
    @Test fun concurrentConsumersShareOneTask() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val loads = SharedLoads<Int>(this)
        val a = async { loads.load("page") { calls++; gate.await(); 42 } }
        val b = async { loads.load("page") { calls++; gate.await(); 42 } }
        yield()
        gate.complete(Unit)
        assertEquals(42, a.await())
        assertEquals(42, b.await())
        assertEquals(1, calls)
    }

    @Test fun finalConsumerCancelsUnderlyingTask() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val loads = SharedLoads<Int>(this)
        val a = launch {
            loads.load("page") {
                try {
                    started.complete(Unit)
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }
        }
        started.await()
        a.cancelAndJoin()
        withTimeout(1_000) { cancelled.await() }
    }
}
