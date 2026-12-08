package fr.arthurbrugiere.forgeline.forge.sourcehut

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.CheckState
import fr.arthurbrugiere.forgeline.core.model.FileChange
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test

class SourceHutPatchsetsTest {
    private val scdoc = RepoId("~sircmpwn", "scdoc", ForgeInstance.SourceHut)
    private val ref = IssueRef(scdoc, 4242, isPullRequest = true)

    private fun <T> ForgeResult<T>.value(): T = if (this is ForgeResult.Success) value else error("$this")

    private fun text(value: String) = Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(value))

    private val owner = """{"__typename":"User","canonicalName":"~sircmpwn"}"""

    private fun person(name: String) = """{"__typename":"User","canonicalName":"$name"}"""

    private fun fields(id: Int, subject: String, status: String, version: Int = 1, replies: Int = 2) =
        """"__typename":"Patchset","id":$id,"created":"2026-11-20T10:00:00Z","updated":"2026-11-21T10:00:00Z","subject":${text(subject)},""" +
            """"version":$version,"prefix":"scdoc","status":"$status","submitter":${person("~alice")},"thread":{"__typename":"Thread","replies":$replies}"""

    private val firstPatch = """
        |It was missing.
        |---
        | scdoc.5.scd | 2 ++
        | 1 file changed, 2 insertions(+)
        |
        |diff --git a/scdoc.5.scd b/scdoc.5.scd
        |--- a/scdoc.5.scd
        |+++ b/scdoc.5.scd
        |@@ -1,1 +1,3 @@
        | scdoc(5)
        |+
        |+A new line
        |--${" "}
        |2.47.0
        |
    """.trimMargin()

    private val secondPatch = """
        |---
        |diff --git a/scdoc.5.scd b/scdoc.5.scd
        |--- a/scdoc.5.scd
        |+++ b/scdoc.5.scd
        |@@ -3,1 +3,1 @@
        |-A new line
        |+A new line.
        |diff --git a/README.md b/README.md
        |new file mode 100644
        |--- /dev/null
        |+++ b/README.md
        |@@ -0,0 +1 @@
        |+scdoc
        |--${" "}
        |2.47.0
        |
    """.trimMargin()

    private fun patchEmail(id: Int, subject: String, body: String, index: Int) =
        """{"__typename":"Email","id":$id,"subject":${text("[PATCH scdoc $index/2] $subject")},"received":"2026-11-20T10:0$index:00Z","date":"2026-11-20T09:0$index:00Z",""" +
            """"sender":${person("~alice")},"body":${text(body)},"patch":{"__typename":"Patch","index":$index,"count":2,"subject":${text(subject)}}}"""

    private fun patchset(status: String = "PROPOSED", list: String = "scdoc-devel", tools: String = "[]") =
        """{"data":{"patchset":{${fields(4242, "Document scdoc(5)", status, version = 2)},""" +
            """"list":{"__typename":"MailingList","name":"$list","owner":$owner},""" +
            """"coverLetter":{"__typename":"Email","id":100,"body":${text("This adds the missing page.\n\n-- \nAlice\n")}},""" +
            """"supersededBy":null,"tools":$tools,""" +
            """"patches":{"__typename":"EmailCursor","results":[${patchEmail(101, "Add a man page for scdoc(5)", firstPatch, 1)},${patchEmail(102, "Fix a typo", secondPatch, 2)}],"cursor":null}}}}"""

    private fun threadEmail(id: Int, sender: String, body: String, at: String) =
        """{"__typename":"Email","id":$id,"received":"$at","sender":${person(sender)},"body":${text(body)}}"""

    private val thread =
        """{"data":{"patchset":{"__typename":"Patchset","list":{"__typename":"MailingList","name":"scdoc-devel","owner":$owner},""" +
            """"coverLetter":{"__typename":"Email","id":100},"patches":{"__typename":"EmailCursor","results":[{"__typename":"Email","id":101},{"__typename":"Email","id":102}]},""" +
            """"thread":{"__typename":"Thread","root":${threadEmail(100, "~alice", "cover", "2026-11-20T10:00:00Z")},""" +
            """"descendants":{"__typename":"EmailCursor","results":[""" +
            listOf(
                threadEmail(101, "~alice", "patch one", "2026-11-20T10:01:00Z"),
                threadEmail(103, "~sircmpwn", "Thanks! One nit.\n\n-- \nDrew", "2026-11-20T12:00:00Z"),
                threadEmail(102, "~alice", "patch two", "2026-11-20T10:02:00Z"),
                threadEmail(104, "~alice", "Fixed in v3.", "2026-11-21T08:00:00Z"),
            ).joinToString(",") + """],"cursor":null}}}}}"""

    private fun lists(devel: Boolean = true, plain: Boolean = true, dev: Boolean = false) =
        """{"data":{"user":{"__typename":"User",""" +
            """"devel":${if (devel) """{"__typename":"MailingList","id":1,"name":"scdoc-devel"}""" else "null"},""" +
            """"dev":${if (dev) """{"__typename":"MailingList","id":3,"name":"scdoc-dev"}""" else "null"},""" +
            """"plain":${if (plain) """{"__typename":"MailingList","id":2,"name":"scdoc"}""" else "null"}}}}"""

    private fun page(vararg patchsets: String, cursor: String? = null) =
        """{"data":{"user":{"__typename":"User","list":{"__typename":"MailingList","patches":{"__typename":"PatchsetCursor","results":[${patchsets.joinToString(",")}],""" +
            """"cursor":${cursor?.let { "\"$it\"" } ?: "null"}}}}}}"""

    @Test
    fun a_repository_s_pull_requests_are_the_patchsets_of_its_devel_list() = runTest {
        val fake = FakeSourceHut(
            listOf(
                "query FindList(" to { _ -> lists() },
                "query ListPatchsets(" to { request ->
                    if (request.string("cursor") == null) {
                        page("{${fields(3, "Applied one", "APPLIED")}}", "{${fields(2, "Needs work", "NEEDS_REVISION", version = 2)}}", cursor = "next")
                    } else {
                        page("{${fields(1, "Rejected one", "REJECTED")}}", "{${fields(0, "Superseded one", "SUPERSEDED")}}")
                    }
                },
            ),
        )
        val repos = SourceHutRepoApi(fake.client)

        val open = repos.pullRequests(TOKEN, scdoc, IssueQuery()).value()
        val closed = repos.pullRequests(TOKEN, scdoc, IssueQuery(open = false)).value()

        assertThat(open.map { it.number }).containsExactly(2)
        assertThat(open.single().isPullRequest).isTrue()
        assertThat(open.single().labels).containsExactly(Label("Needs revision", "e5a50a"), Label("v2", null)).inOrder()
        assertThat(open.single().comments).isEqualTo(2)
        assertThat(open.single().author?.login).isEqualTo("~alice")
        assertThat(closed.map { it.number to it.state }).containsExactly(3 to IssueState.MERGED, 1 to IssueState.CLOSED, 0 to IssueState.CLOSED).inOrder()
        assertThat(fake.requests.count { "FindList" in it.query }).isEqualTo(1)
        val find = fake.requests.first { "FindList" in it.query }
        assertThat(find.host).isEqualTo("lists.sr.ht")
        assertThat(find.string("devel")).isEqualTo("scdoc-devel")
        assertThat(find.string("plain")).isEqualTo("scdoc")
        assertThat(fake.requests.filter { "ListPatchsets" in it.query }.map { it.string("name") }.distinct()).containsExactly("scdoc-devel")
    }

    @Test
    fun a_repository_without_a_devel_list_uses_the_list_of_its_name() = runTest {
        val fake = FakeSourceHut(listOf("query FindList(" to { _ -> lists(devel = false) }, "query ListPatchsets(" to { _ -> page() }))

        SourceHutRepoApi(fake.client).pullRequests(TOKEN, scdoc, IssueQuery()).value()

        assertThat(fake.requests.single { "ListPatchsets" in it.query }.string("name")).isEqualTo("scdoc")
    }

    @Test
    fun a_dev_list_comes_before_the_list_of_its_name() = runTest {
        val fake = FakeSourceHut(listOf("query FindList(" to { _ -> lists(devel = false, dev = true) }, "query ListPatchsets(" to { _ -> page() }))

        SourceHutRepoApi(fake.client).pullRequests(TOKEN, scdoc, IssueQuery()).value()

        assertThat(fake.requests.first().string("dev")).isEqualTo("scdoc-dev")
        assertThat(fake.requests.single { "ListPatchsets" in it.query }.string("name")).isEqualTo("scdoc-dev")
    }

    @Test
    fun the_pull_requests_tab_shows_when_the_repository_has_a_list() = runTest {
        val repository = """{"name":"scdoc","description":null,"visibility":"PUBLIC","updated":"2026-10-01T12:00:00Z","HEAD":{"name":"refs/heads/master"}}"""
        val withList = FakeSourceHut(listOf("HEAD" to { _ -> inRepository(repository) }, "query FindList(" to { _ -> lists() }))
        val without = FakeSourceHut(listOf("HEAD" to { _ -> inRepository(repository) }, "query FindList(" to { _ -> lists(devel = false, plain = false) }))

        val listed = SourceHutRepoApi(withList.client).repo(TOKEN, scdoc).value()
        val unlisted = SourceHutRepoApi(without.client).repo(TOKEN, scdoc).value()

        assertThat(listed.listsPullRequests).isTrue()
        assertThat(listed.listsConversations).isTrue()
        assertThat(listed.hasIssues).isFalse()
        assertThat(unlisted.listsPullRequests).isFalse()
        assertThat(unlisted.listsConversations).isFalse()
    }

    @Test
    fun a_patchset_reads_as_a_pull_request_from_its_cover_letter() = runTest {
        val fake = FakeSourceHut(listOf("query Patchset(" to { _ -> patchset(status = "APPROVED") }))
        val issues = SourceHutIssueApi(fake.client)

        val details = issues.issue(TOKEN, ref).value()

        assertThat(fake.requests.single().host).isEqualTo("lists.sr.ht")
        assertThat(fake.requests.single().variables["id"]?.toString()).isEqualTo("4242")
        assertThat(details.ref.isPullRequest).isTrue()
        assertThat(details.title).isEqualTo("Document scdoc(5)")
        assertThat(details.body).isEqualTo("This adds the missing page.")
        assertThat(details.state).isEqualTo(IssueState.OPEN)
        assertThat(details.stateReason).isEqualTo("Approved")
        assertThat(details.labels).containsExactly(Label("Approved", "2ec27e"), Label("v2", null)).inOrder()
        assertThat(details.author?.login).isEqualTo("~alice")
        val pull = details.pullRequest!!
        assertThat(pull.isMerged).isFalse()
        assertThat(pull.commits).isEqualTo(2)
        assertThat(pull.changedFiles).isEqualTo(2)
        assertThat(pull.additions to pull.deletions).isEqualTo(4 to 1)
        assertThat(issues.repliesByEmail(ref)).isTrue()
        assertThat(issues.repliesByEmail(ref.copy(isPullRequest = false))).isFalse()
    }

    @Test
    fun an_applied_patchset_is_merged() = runTest {
        val fake = FakeSourceHut(listOf("query Patchset(" to { _ -> patchset(status = "APPLIED") }))

        val details = SourceHutIssueApi(fake.client).issue(TOKEN, ref).value()

        assertThat(details.state).isEqualTo(IssueState.MERGED)
        assertThat(details.pullRequest?.isMerged).isTrue()
    }

    @Test
    fun a_patchset_sent_to_another_repository_s_list_is_not_found_here() = runTest {
        val fake = FakeSourceHut(listOf("query Patchset(" to { _ -> patchset(list = "hare-devel") }))

        val result = SourceHutIssueApi(fake.client).issue(TOKEN, ref)

        assertThat((result as ForgeResult.Failure).error).isEqualTo(ForgeError.Http(404, "patchset 4242"))
    }

    @Test
    fun a_patchset_s_conversation_is_its_replies_without_the_patches() = runTest {
        val fake = FakeSourceHut(listOf("query PatchsetThread(" to { _ -> thread }))

        val page = SourceHutIssueApi(fake.client).timeline(TOKEN, ref, 1).value()

        val comments = page.items.filterIsInstance<TimelineItem.Comment>()
        assertThat(comments.map { it.id }).containsExactly(103L, 104L).inOrder()
        assertThat(comments.first().body).isEqualTo("Thanks! One nit.")
        assertThat(comments.first().author?.login).isEqualTo("~sircmpwn")
        assertThat(page.nextPage).isNull()
    }

    @Test
    fun commenting_on_a_patchset_is_left_to_email() = runTest {
        val fake = FakeSourceHut(emptyList())

        val result = SourceHutIssueApi(fake.client).comment(TOKEN, ref, "LGTM")

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Unsupported))
        assertThat(fake.requests).isEmpty()
    }

    @Test
    fun closing_a_patchset_rejects_it_and_reopening_proposes_it_again() = runTest {
        val fake = FakeSourceHut(
            listOf(
                "query Patchset(" to { _ -> patchset() },
                "mutation UpdatePatchset(" to { request -> """{"data":{"updatePatchset":{"__typename":"Patchset","id":4242,"status":"${request.string("status")}"}}}""" },
            ),
        )
        val issues = SourceHutIssueApi(fake.client)

        issues.setOpen(TOKEN, ref, open = false).value()
        issues.setOpen(TOKEN, ref, open = true).value()

        val updates = fake.requests.filter { "UpdatePatchset" in it.query }
        assertThat(updates.map { it.host }.distinct()).containsExactly("lists.sr.ht")
        assertThat(updates.map { it.variables["id"].toString() to it.string("status") })
            .containsExactly("4242" to "REJECTED", "4242" to "PROPOSED").inOrder()
        assertThat(fake.tickets).isEmpty()
    }

    @Test
    fun a_patchset_of_another_repository_is_never_changed_here() = runTest {
        val fake = FakeSourceHut(listOf("query Patchset(" to { _ -> patchset(list = "hare-devel") }))

        val result = SourceHutIssueApi(fake.client).setOpen(TOKEN, ref, open = false)

        assertThat(result).isInstanceOf(ForgeResult.Failure::class.java)
        assertThat(fake.requests.none { "UpdatePatchset" in it.query }).isTrue()
    }

    @Test
    fun a_patchset_s_files_are_its_patches_put_together() = runTest {
        val fake = FakeSourceHut(listOf("query Patchset(" to { _ -> patchset() }))

        val files = SourceHutPullRequestApi(fake.client).files(TOKEN, ref, 1).value().files

        assertThat(files.map { it.path }).containsExactly("scdoc.5.scd", "README.md").inOrder()
        val page = files.first()
        assertThat(page.additions to page.deletions).isEqualTo(3 to 1)
        assertThat(page.patch).doesNotContain("2.47.0")
        assertThat(files.last().change).isEqualTo(FileChange.ADDED)
    }

    @Test
    fun a_patchset_s_commits_are_its_patches_and_each_opens_on_its_diff() = runTest {
        val fake = FakeSourceHut(
            listOf(
                "query Patchset(" to { _ -> patchset() },
                "query PatchEmailById(" to { _ ->
                    """{"data":{"email":${patchEmail(101, "Add a man page for scdoc(5)", firstPatch, 1).dropLast(1)},"patchset":{"__typename":"Patchset","id":4242}}}}"""
                },
            ),
        )
        val pulls = SourceHutPullRequestApi(fake.client)

        val commits = pulls.commits(TOKEN, ref).value()
        val opened = pulls.commit(TOKEN, scdoc, commits.first().sha).value()

        assertThat(commits.map { it.sha }).containsExactly("101", "102").inOrder()
        assertThat(commits.first().message).isEqualTo("Add a man page for scdoc(5)\n\nIt was missing.")
        assertThat(commits.last().message).isEqualTo("Fix a typo")
        assertThat(commits.first().author?.login).isEqualTo("~alice")
        assertThat(opened.commit.title).isEqualTo("Add a man page for scdoc(5)")
        assertThat(opened.files.map { it.path }).containsExactly("scdoc.5.scd")
        assertThat(fake.requests.none { it.host == "git.sr.ht" }).isTrue()
    }

    @Test
    fun a_patchset_s_tools_are_its_checks() = runTest {
        val tools = """[{"__typename":"PatchsetTool","id":7,"icon":"SUCCESS","details":"[#1234](https://builds.sr.ht/~sircmpwn/job/1234) alpine.yml"},""" +
            """{"__typename":"PatchsetTool","id":8,"icon":"PENDING","details":"lint"}]"""
        val fake = FakeSourceHut(listOf("query Patchset(" to { _ -> patchset(tools = tools) }))

        val checks = SourceHutPullRequestApi(fake.client).checks(TOKEN, ref).value()

        assertThat(checks.map { it.name to it.state }).containsExactly("#1234 alpine.yml" to CheckState.SUCCESS, "lint" to CheckState.PENDING).inOrder()
        assertThat(checks.first().url).isEqualTo("https://builds.sr.ht/~sircmpwn/job/1234")
        assertThat(checks.last().url).isNull()
    }

    @Test
    fun nothing_is_asked_without_a_token() = runTest {
        val fake = FakeSourceHut(emptyList())

        assertThat(SourceHutRepoApi(fake.client).pullRequests(null, scdoc, IssueQuery())).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(SourceHutIssueApi(fake.client).issue(null, ref)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(fake.requests).isEmpty()
    }
}
