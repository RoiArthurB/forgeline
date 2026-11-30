package fr.arthurbrugiere.forgeline.core.testing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun answerLate(millis: Long) {
    if (millis > 0) withContext(Dispatchers.IO) { Thread.sleep(millis) }
}
