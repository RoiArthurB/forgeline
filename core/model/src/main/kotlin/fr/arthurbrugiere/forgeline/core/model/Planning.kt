package fr.arthurbrugiere.forgeline.core.model

import java.time.LocalDate

data class RepoLabel(val id: String, val name: String, val color: String?, val description: String? = null) {
    val label: Label get() = Label(name, color)
}

data class LabelDraft(val name: String, val color: String, val description: String = "") {
    val hex: String? get() = LabelColors.parse(color)

    val isValid: Boolean get() = name.isNotBlank() && hex != null

    val trimmedDescription: String get() = description.trim()

    companion object {
        fun of(label: RepoLabel) = LabelDraft(label.name, label.color.orEmpty(), label.description.orEmpty())
    }
}

object LabelColors {
    val palette = listOf("d73a4a", "0075ca", "a2eeef", "7057ff", "008672", "e4e669", "d876e3", "0e8a16", "fbca04", "b60205", "5319e7", "c5def5")

    private val short = Regex("^[0-9a-fA-F]{3}$")
    private val long = Regex("^[0-9a-fA-F]{6}$")

    fun parse(text: String): String? {
        val bare = text.trim().removePrefix("#")
        return when {
            long.matches(bare) -> bare.lowercase()
            short.matches(bare) -> bare.lowercase().flatMap { listOf(it, it) }.joinToString("")
            else -> null
        }
    }
}

enum class MilestoneState { OPEN, CLOSED }

data class MilestoneDetails(
    val id: Long,
    val title: String,
    val description: String? = null,
    val dueOn: LocalDate? = null,
    val state: MilestoneState = MilestoneState.OPEN,
    val openIssues: Int? = null,
    val closedIssues: Int? = null,
) {
    val milestone: Milestone get() = Milestone(id, title)

    val total: Int? get() = if (openIssues == null || closedIssues == null) null else openIssues + closedIssues

    val progress: Float? get() = total?.takeIf { it > 0 }?.let { (closedIssues ?: 0).toFloat() / it }

    fun isOverdue(today: LocalDate): Boolean = state == MilestoneState.OPEN && dueOn != null && dueOn.isBefore(today)
}

data class MilestoneDraft(val title: String, val description: String = "", val dueOn: LocalDate? = null) {
    val isValid: Boolean get() = title.isNotBlank()

    companion object {
        fun of(milestone: MilestoneDetails) = MilestoneDraft(milestone.title, milestone.description.orEmpty(), milestone.dueOn)

        fun parseDate(text: String): LocalDate? = text.trim().takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
    }
}
