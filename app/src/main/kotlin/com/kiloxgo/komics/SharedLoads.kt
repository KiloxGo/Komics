package com.kiloxgo.komics

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/** Keep one task per key, cancelling it when its last consumer leaves. */
internal class SharedLoads<T>(private val scope: CoroutineScope) {
    private class Entry<T>(val task: Deferred<T>, var users: Int = 0)
    private val entries = mutableMapOf<String, Entry<T>>()

    suspend fun load(key: String, block: suspend () -> T): T {
        val entry = synchronized(entries) {
            entries.getOrPut(key) { Entry(scope.async(start = CoroutineStart.LAZY) { block() }) }.also { it.users++ }
        }
        try {
            return entry.task.await()
        } finally {
            synchronized(entries) {
                if (--entry.users == 0) {
                    entries.remove(key)
                    entry.task.cancel()
                }
            }
        }
    }
}
