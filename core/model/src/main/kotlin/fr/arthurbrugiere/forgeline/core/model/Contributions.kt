package fr.arthurbrugiere.forgeline.core.model

import java.time.LocalDate

data class Contributions(val days: Map<LocalDate, Int>) {
    val total: Int get() = days.values.sum()

    val busiest: Map.Entry<LocalDate, Int>? get() = days.entries.filter { it.value > 0 }.maxWithOrNull(compareBy({ it.value }, { it.key }))
}
