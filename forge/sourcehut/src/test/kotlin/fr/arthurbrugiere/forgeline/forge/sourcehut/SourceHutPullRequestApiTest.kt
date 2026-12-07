package fr.arthurbrugiere.forgeline.forge.sourcehut

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.FileChange
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

class SourceHutPullRequestApiTest {
    private val scdoc = RepoId("~sircmpwn", "scdoc", ForgeInstance.SourceHut)

    private fun <T> ForgeResult<T>.value(): T = if (this is ForgeResult.Success) value else error("$this")

    private fun commit(id: String, message: String) = """{"__typename":"Commit","id":"$id","message":"$message","author":{"name":"Drew DeVault","time":"2026-10-01T12:00:00Z"}}"""

    private fun log(cursor: String?, vararg commits: String) =
        inRepository("""{"log":{"results":[${commits.joinToString(",")}],"cursor":${cursor?.let { "\"$it\"" } ?: "null"}}}""")

    @Test
    fun a_repository_s_history_reads_page_by_page_from_its_cursor() = runTest {
        val fake = FakeSourceHut(
            listOf(
                "log(" to { request ->
                    if (request.string("cursor") == null) log("c2", commit("aaa", "Fix the man page\\n\\nLong story.\\n")) else log(null, commit("bbb", "Start"))
                },
            ),
        )
        val api = SourceHutPullRequestApi(fake.client)

        assertThat(api.supportsHistory).isTrue()
        assertThat(api.historiesPaths).isFalse()
        val first = api.history(TOKEN, scdoc, "master", null, page = 1).value()
        val second = api.history(TOKEN, scdoc, "master", null, page = 2).value()

        assertThat(first.commits.single().sha).isEqualTo("aaa")
        assertThat(first.commits.single().title).isEqualTo("Fix the man page")
        assertThat(first.commits.single().description).isEqualTo("Long story.")
        assertThat(first.commits.single().authorName).isEqualTo("Drew DeVault")
        assertThat(first.commits.single().date).isEqualTo(Instant.parse("2026-10-01T12:00:00Z"))
        assertThat(first.nextPage).isEqualTo(2)
        assertThat(second.commits.single().sha).isEqualTo("bbb")
        assertThat(second.nextPage).isNull()
        assertThat(fake.requests.map { it.string("from") }).containsExactly("master", "master")
        assertThat(fake.requests.map { it.string("cursor") }).containsExactly(null, "c2").inOrder()
        assertThat(fake.requests.first().string("owner")).isEqualTo("sircmpwn")
    }

    @Test
    fun without_a_ref_the_history_starts_at_head() = runTest {
        val fake = FakeSourceHut(listOf("log(" to { _ -> log(null) }))

        val page = SourceHutPullRequestApi(fake.client).history(TOKEN, scdoc, null, null, page = 1).value()

        assertThat(page.commits).isEmpty()
        assertThat(page.nextPage).isNull()
        assertThat(fake.requests.single().string("from")).isEqualTo("HEAD")
    }

    @Test
    fun a_folder_s_or_file_s_history_isn_t_asked_for() = runTest {
        val fake = FakeSourceHut(emptyList())

        assertThat(SourceHutPullRequestApi(fake.client).history(TOKEN, scdoc, "master", "src", page = 1)).isEqualTo(ForgeResult.Failure(ForgeError.Unsupported))
        assertThat(fake.requests).isEmpty()
    }

    @Test
    fun a_later_page_never_asked_for_is_empty() = runTest {
        val fake = FakeSourceHut(emptyList())

        assertThat(SourceHutPullRequestApi(fake.client).history(TOKEN, scdoc, "master", null, page = 3).value().commits).isEmpty()
        assertThat(fake.requests).isEmpty()
    }

    @Test
    fun a_commit_reads_with_the_files_its_diff_changes() = runTest {
        val diff = "diff --git a/README.md b/README.md\\nindex 1..2 100644\\n--- a/README.md\\n+++ b/README.md\\n@@ -1 +1 @@\\n-old\\n+new\\n" +
            "diff --git a/scdoc.1 b/scdoc.1\\nnew file mode 100644\\n--- /dev/null\\n+++ b/scdoc.1\\n@@ -0,0 +1 @@\\n+page\\n"
        val fake = FakeSourceHut(
            listOf("revparse_single" to { _ -> inRepository("""{"revparse_single":{"__typename":"Commit","id":"aaa","message":"Fix","author":{"name":"Drew DeVault","time":"2026-10-01T12:00:00Z"},"diff":"$diff"}}""") }),
        )

        val details = SourceHutPullRequestApi(fake.client).commit(TOKEN, scdoc, "aaa").value()

        assertThat(details.commit.sha).isEqualTo("aaa")
        assertThat(details.files.map { it.path to it.change }).containsExactly("README.md" to FileChange.MODIFIED, "scdoc.1" to FileChange.ADDED).inOrder()
        assertThat(details.files.first().additions).isEqualTo(1)
        assertThat(details.files.first().deletions).isEqualTo(1)
        assertThat(fake.requests.single().string("rev")).isEqualTo("aaa")
    }

    @Test
    fun a_missing_commit_is_a_404() = runTest {
        val fake = FakeSourceHut(listOf("revparse_single" to { _ -> inRepository("""{"revparse_single":null}""") }))

        val error = (SourceHutPullRequestApi(fake.client).commit(TOKEN, scdoc, "fff") as ForgeResult.Failure).error

        assertThat((error as ForgeError.Http).status).isEqualTo(404)
    }
}
