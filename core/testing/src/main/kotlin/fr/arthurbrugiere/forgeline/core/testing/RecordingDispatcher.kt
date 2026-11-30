package fr.arthurbrugiere.forgeline.core.testing

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

class RecordingDispatcher : CoroutineDispatcher() {
    val uses = AtomicInteger()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        uses.incrementAndGet()
        Dispatchers.Default.dispatch(context, block)
    }
}
