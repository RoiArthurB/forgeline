package fr.arthurbrugiere.forgeline.core.testing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout

class Rendezvous(private val expected: Int) {
    private val arrived = mutableSetOf<String>()
    private val everyone = CompletableDeferred<Unit>()

    suspend fun arrive(name: String) {
        synchronized(arrived) {
            arrived += name
            if (arrived.size >= expected) everyone.complete(Unit)
        }
        withTimeout(5_000) { everyone.await() }
    }
}
