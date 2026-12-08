package fr.arthurbrugiere.forgeline.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class FeedSourceTest {
    private val dotfiles = RepoId("ada", "dotfiles", ForgeInstance.Codeberg)

    private fun event(actor: String, repo: RepoId = dotfiles) = FeedEvent("1", ForgeUser(actor, null, null), repo, FeedAction.Starred, Instant.EPOCH)

    @Test
    fun a_source_keeps_through_its_key() {
        val sources = listOf(
            FeedSource.Repo(dotfiles),
            FeedSource.Repo(RepoId("group/sub", "tool", ForgeInstance.GitLab)),
            FeedSource.Person(ForgeInstance.GitHub, "dependabot[bot]"),
            FeedSource.Person(ForgeInstance.SourceHut, "~sircmpwn"),
            FeedSource.Person(ForgeInstance.Tangled, "alice.bsky.social"),
        )

        assertThat(sources.map { FeedSource.fromKey(it.key) }).isEqualTo(sources)
        assertThat(FeedSource.Repo(dotfiles).key).isEqualTo("repo:codeberg.org/ada/dotfiles")
        assertThat(FeedSource.Person(ForgeInstance.GitHub, "Ada").key).isEqualTo("person:github.com/Ada")
    }

    @Test
    fun a_key_that_names_nothing_is_dropped() {
        assertThat(listOf("", "repo:", "repo:github.com/ada", "person:", "person:github.com", "person:/ada", "team:github.com/x").map(FeedSource::fromKey)).containsExactly(null, null, null, null, null, null, null)
    }

    @Test
    fun a_person_is_the_same_whatever_the_case_but_not_on_another_forge() {
        assertThat(FeedSource.Person(ForgeInstance.GitHub, "Ada")).isEqualTo(FeedSource.Person(ForgeInstance.GitHub, "ada"))
        assertThat(setOf(FeedSource.Person(ForgeInstance.GitHub, "Ada"))).contains(FeedSource.Person(ForgeInstance.GitHub, "ADA"))
        assertThat(FeedSource.Person(ForgeInstance.GitHub, "ada")).isNotEqualTo(FeedSource.Person(ForgeInstance.Codeberg, "ada"))
    }

    @Test
    fun an_event_is_hidden_by_its_repository_or_who_did_it() {
        assertThat(event("bob").isHiddenBy(emptySet())).isFalse()
        assertThat(event("bob").isHiddenBy(setOf(FeedSource.Repo(RepoId("ADA", "DotFiles", ForgeInstance.Codeberg))))).isTrue()
        assertThat(event("bob", RepoId("ada", "dotfiles")).isHiddenBy(setOf(FeedSource.Repo(dotfiles)))).isFalse()
        assertThat(event("Bob").isHiddenBy(setOf(FeedSource.Person(ForgeInstance.Codeberg, "bob")))).isTrue()
        assertThat(event("bob").isHiddenBy(setOf(FeedSource.Person(ForgeInstance.GitHub, "bob")))).isFalse()
        assertThat(event("ada").isHiddenBy(setOf(FeedSource.Person(ForgeInstance.Codeberg, "bob")))).isFalse()
    }
}
