package fr.arthurbrugiere.forgeline.core.model

object FirstIssueLabels {
    val searched = listOf("good first issue", "good-first-issue", "first-timers-only", "beginner", "beginner-friendly", "easy fix", "easy-fix")

    private val words = listOf("good first", "first timer", "first time", "first contribution", "beginner", "newcomer", "starter", "easy fix", "easy pick", "low hanging")

    fun matches(name: String): Boolean {
        val plain = name.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
        return plain == "easy" || words.any { it in plain }
    }
}

enum class FirstIssueSource { STARRED, TRENDING }

data class FirstIssue(val repo: RepoId, val issue: IssueSummary, val source: FirstIssueSource)
