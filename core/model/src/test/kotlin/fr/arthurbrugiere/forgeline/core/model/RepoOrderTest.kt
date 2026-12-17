package fr.arthurbrugiere.forgeline.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class RepoOrderTest {
    private fun repo(name: String, stars: Int, pushed: String?) =
        RepoSummary(RepoId("ana", name), null, null, stars, 0, false, updatedAt = null, pushedAt = pushed?.let(Instant::parse))

    private val repos = listOf(
        repo("beta", 5, "2026-12-01T00:00:00Z"),
        repo("Alpha", 50, "2026-10-01T00:00:00Z"),
        repo("gamma", 1, null),
    )

    @Test
    fun a_list_the_forge_couldn_t_order_is_ordered_on_the_phone() {
        assertThat(repos.ordered(RepoOrder.RECENT).map { it.id.name }).containsExactly("beta", "Alpha", "gamma").inOrder()
        assertThat(repos.ordered(RepoOrder.LEAST_RECENT).map { it.id.name }).containsExactly("gamma", "Alpha", "beta").inOrder()
        assertThat(repos.ordered(RepoOrder.NAME).map { it.id.name }).containsExactly("Alpha", "beta", "gamma").inOrder()
        assertThat(repos.ordered(RepoOrder.NAME_DESC).map { it.id.name }).containsExactly("gamma", "beta", "Alpha").inOrder()
        assertThat(repos.ordered(RepoOrder.MOST_STARS).map { it.id.name }).containsExactly("Alpha", "beta", "gamma").inOrder()
        assertThat(repos.ordered(RepoOrder.FEWEST_STARS).map { it.id.name }).containsExactly("gamma", "beta", "Alpha").inOrder()
    }
}
