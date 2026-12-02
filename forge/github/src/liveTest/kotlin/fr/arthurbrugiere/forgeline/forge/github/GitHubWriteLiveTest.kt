package fr.arthurbrugiere.forgeline.forge.github

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.FileEdit
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.MergeMethod
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.PagesBuild
import fr.arthurbrugiere.forgeline.core.model.PagesChange
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.ReleaseDraft
import fr.arthurbrugiere.forgeline.core.model.RepoDeletion
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLicense
import fr.arthurbrugiere.forgeline.core.model.RepoSettingsChange
import fr.arthurbrugiere.forgeline.core.model.RepoSwitch
import fr.arthurbrugiere.forgeline.core.model.RepoVisibility
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue
import org.junit.Test

class GitHubWriteLiveTest {
    private val token = System.getenv("LIVE_TEST_PAT").orEmpty()
    private val http = gitHubHttpClient(OkHttp.create())

    private fun <T> ForgeResult<T>.value(what: String): T = (this as? ForgeResult.Success)?.value ?: error("$what: $this")

    @Test
    fun a_repository_s_settings_and_site_are_changed_and_it_is_renamed_and_deleted() = runBlocking<Unit> {
        assumeTrue("LIVE_TEST_PAT not set", token.isNotBlank())
        assumeTrue("GITHUB_LIVE_WRITES not set", System.getenv("GITHUB_LIVE_WRITES") == "1")
        val name = "forgeline-scratch-${System.currentTimeMillis()}"
        val created = http.post("https://api.github.com/user/repos") {
            header("Authorization", "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("name", name)
                    put("private", true)
                    put("auto_init", true)
                    put("description", "Scratch repository for Forgeline API tests. Safe to delete.")
                },
            )
        }
        check(created.status.isSuccess()) { "create: ${created.status} ${created.bodyAsText().take(300)}" }
        val (owner, _) = created.body<JsonObject>().getValue("full_name").jsonPrimitive.content.split('/', limit = 2)
        var repo = RepoId(owner, name)
        val settings = GitHubRepoSettingsApi(http)
        var left = true
        try {
            val read = settings.settings(token, repo).value("settings")
            System.err.println("GITHUB scratch settings: $read")
            check(read.visibility == RepoVisibility.PRIVATE && !read.archived) { "as created: $read" }
            check(RepoSwitch.MERGE_COMMIT in read.switches && RepoSwitch.DELETE_BRANCH_ON_MERGE in read.switches) { "merging: $read" }

            suspend fun change(change: RepoSettingsChange) = settings.change(token, repo, change).value("$change")
            check(change(RepoSettingsChange.Description("Changed by a test")).description == "Changed by a test")
            check(change(RepoSettingsChange.Website("https://example.org")).website == "https://example.org")
            check(change(RepoSettingsChange.Topics(listOf("scratch", "forgeline"))).topics.toSet() == setOf("scratch", "forgeline"))
            check(change(RepoSettingsChange.Switch(RepoSwitch.WIKI, false)).switches[RepoSwitch.WIKI] == false)
            check(change(RepoSettingsChange.Switch(RepoSwitch.PROJECTS, false)).switches[RepoSwitch.PROJECTS] == false)
            check(change(RepoSettingsChange.Switch(RepoSwitch.REBASE_MERGE, false)).switches[RepoSwitch.REBASE_MERGE] == false)
            check(change(RepoSettingsChange.Switch(RepoSwitch.DELETE_BRANCH_ON_MERGE, true)).switches[RepoSwitch.DELETE_BRANCH_ON_MERGE] == true)
            check(change(RepoSettingsChange.Switch(RepoSwitch.TEMPLATE, true)).switches[RepoSwitch.TEMPLATE] == true)
            check(change(RepoSettingsChange.Switch(RepoSwitch.TEMPLATE, false)).switches[RepoSwitch.TEMPLATE] == false)
            check(change(RepoSettingsChange.DefaultBranch(read.defaultBranch)).defaultBranch == read.defaultBranch)

            check(change(RepoSettingsChange.Visibility(RepoVisibility.PUBLIC)).visibility == RepoVisibility.PUBLIC)
            val none = settings.pages(token, repo).value("pages")
            check(none != null && !none.published && none.canPublish) { "pages before: $none" }
            val branch = PagesBuild.Branch(read.defaultBranch, "/")
            val published = settings.changePages(token, repo, PagesChange.Publish(branch)).value("publish")
            System.err.println("GITHUB pages published: $published")
            check(published.published && published.build == branch && published.url != null) { "published: $published" }
            val rebuilt = settings.changePages(token, repo, PagesChange.Publish(PagesBuild.Workflow)).value("build with a workflow")
            check(rebuilt.build == PagesBuild.Workflow) { "source changed: $rebuilt" }
            System.err.println("GITHUB pages https: ${settings.changePages(token, repo, PagesChange.Https(true))}")
            val unpublished = settings.changePages(token, repo, PagesChange.Unpublish).value("unpublish")
            check(!unpublished.published) { "unpublished: $unpublished" }
            check(change(RepoSettingsChange.Visibility(RepoVisibility.PRIVATE)).visibility == RepoVisibility.PRIVATE)

            check(change(RepoSettingsChange.Archived(true)).archived)
            check(!change(RepoSettingsChange.Archived(false)).archived)

            val renamed = settings.rename(token, repo, "$name-renamed").value("rename")
            check(renamed == RepoId(owner, "$name-renamed")) { "renamed: $renamed" }
            repo = renamed
            delay(1_000)
            check(settings.settings(token, repo).value("settings once renamed").description == "Changed by a test")

            val deletion = settings.delete(token, repo)
            System.err.println("GITHUB deletion: $deletion")
            check(deletion == ForgeResult.Success(RepoDeletion.DELETED) || deletion == ForgeResult.Failure(ForgeError.Unauthorized)) { "deletion: $deletion" }
            left = deletion is ForgeResult.Failure
        } finally {
            if (left) System.err.println("GITHUB scratch repository LEFT, delete it by hand: ${repo.fullName}")
        }
    }

    @Test
    fun a_merged_pull_request_s_branch_is_restored_and_the_merge_reverted() = runBlocking<Unit> {
        assumeTrue("LIVE_TEST_PAT not set", token.isNotBlank())
        assumeTrue("GITHUB_LIVE_WRITES not set", System.getenv("GITHUB_LIVE_WRITES") == "1")
        val api = "https://api.github.com"
        val name = "forgeline-scratch-${System.currentTimeMillis()}"
        suspend fun send(method: HttpMethod, path: String, body: JsonObject? = null): JsonObject {
            val response = http.request("$api$path") {
                this.method = method
                header("Authorization", "Bearer $token")
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
            check(response.status.isSuccess()) { "$method $path: ${response.status} ${response.bodyAsText().take(300)}" }
            return response.body()
        }
        val created = send(
            HttpMethod.Post, "/user/repos",
            buildJsonObject {
                put("name", name)
                put("private", true)
                put("auto_init", true)
                put("description", "Scratch repository for Forgeline API tests. Safe to delete.")
            },
        )
        val repo = RepoId(created.getValue("owner").jsonObject.getValue("login").jsonPrimitive.content, name)
        val path = "/repos/${repo.fullName}"
        var left = true
        try {
            val base = created.getValue("default_branch").jsonPrimitive.content
            val start = send(HttpMethod.Get, "$path/git/ref/heads/$base").getValue("object").jsonObject.getValue("sha").jsonPrimitive.content
            send(HttpMethod.Post, "$path/git/refs", buildJsonObject { put("ref", "refs/heads/change"); put("sha", start) })
            send(
                HttpMethod.Put, "$path/contents/NOTES.md",
                buildJsonObject {
                    put("message", "Add notes")
                    put("content", java.util.Base64.getEncoder().encodeToString("A line the pull request adds.\n".toByteArray()))
                    put("branch", "change")
                },
            )
            val number = send(HttpMethod.Post, "$path/pulls", buildJsonObject { put("title", "Add notes"); put("head", "change"); put("base", base) })
                .getValue("number").jsonPrimitive.content.toInt()
            val ref = IssueRef(repo, number, isPullRequest = true)
            val pulls = GitHubPullRequestApi(http)

            var info = pulls.mergeInfo(token, ref).value("merge info")
            repeat(10) { if (info.mergeable != true) { delay(1_000); info = pulls.mergeInfo(token, ref).value("merge info") } }
            pulls.merge(token, ref, MergeMethod.MERGE, deleteBranch = true).value("merge")

            val merged = pulls.mergeInfo(token, ref).value("merged info")
            System.err.println("GITHUB merged info: $merged")
            check(merged.deletedBranch?.name == "change" && merged.canRevert) { "merged: $merged" }
            pulls.restoreBranch(token, ref, merged.deletedBranch!!).value("restore")
            val restored = send(HttpMethod.Get, "$path/branches/change").getValue("commit").jsonObject.getValue("sha").jsonPrimitive.content
            check(restored == merged.deletedBranch!!.sha) { "restored at $restored" }
            check(pulls.mergeInfo(token, ref).value("restored info").deletedBranch == null) { "still offered once restored" }

            val revert = pulls.revert(token, ref).value("revert")
            System.err.println("GITHUB revert: $revert")
            check(revert.number > number) { "revert: $revert" }

            val deletion = GitHubRepoSettingsApi(http).delete(token, repo)
            System.err.println("GITHUB deletion: $deletion")
            left = deletion is ForgeResult.Failure
        } finally {
            if (left) System.err.println("GITHUB scratch repository LEFT, delete it by hand: ${repo.fullName}")
        }
    }

    @Test
    fun a_discussion_and_its_comment_are_reacted_to_upvoted_rewritten_and_deleted() = runBlocking<Unit> {
        assumeTrue("LIVE_TEST_PAT not set", token.isNotBlank())
        assumeTrue("GITHUB_LIVE_WRITES not set", System.getenv("GITHUB_LIVE_WRITES") == "1")
        val api = "https://api.github.com"
        val name = "forgeline-scratch-${System.currentTimeMillis()}"
        suspend fun send(method: HttpMethod, path: String, body: JsonObject? = null): JsonObject {
            val response = http.request("$api$path") {
                this.method = method
                header("Authorization", "Bearer $token")
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
            check(response.status.isSuccess()) { "$method $path: ${response.status} ${response.bodyAsText().take(300)}" }
            return response.body()
        }
        val created = send(
            HttpMethod.Post, "/user/repos",
            buildJsonObject {
                put("name", name)
                put("private", true)
                put("auto_init", true)
                put("has_discussions", true)
                put("description", "Scratch repository for Forgeline API tests. Safe to delete.")
            },
        )
        val repo = RepoId(created.getValue("owner").jsonObject.getValue("login").jsonPrimitive.content, name)
        var left = true
        try {
            val repos = GitHubRepoApi(http)
            val category = repos.discussionCategories(token, repo).value("categories").first { !it.name.equals("Announcements", ignoreCase = true) }
            val number = repos.startDiscussion(token, repo, category.id, "Scratch", "Safe to delete.").value("start")
            var discussion = repos.discussion(token, repo, number).value("discussion")
            repos.commentOnDiscussion(token, discussion, "A comment to react to.").value("comment")
            discussion = repos.discussion(token, repo, number).value("discussion with its comment")
            check(discussion.reactions.canReact) { "can't react: $discussion" }
            val subject = discussion.id!!
            val comment = discussion.comments.single().id

            val given = repos.reactInDiscussion(token, subject, Reaction.HEART, give = true).value("give")
            System.err.println("GITHUB discussion reaction: $given")
            check(given.counts == mapOf(Reaction.HEART to 1) && given.given == setOf(Reaction.HEART)) { "given: $given" }
            repos.reactInDiscussion(token, comment, Reaction.ROCKET, give = true).value("give to the comment")
            val read = repos.discussion(token, repo, number).value("read back")
            check(read.reactions.given == setOf(Reaction.HEART) && read.comments.single().reactions.given == setOf(Reaction.ROCKET)) { "read: $read" }

            val taken = repos.reactInDiscussion(token, subject, Reaction.HEART, give = false).value("take back")
            check(taken.counts.isEmpty() && taken.given.isEmpty()) { "taken: $taken" }

            val upvoted = repos.upvoteInDiscussion(token, comment, give = true).value("upvote")
            check(upvoted.given && upvoted.count == 1) { "upvoted: $upvoted" }
            val unvoted = repos.upvoteInDiscussion(token, comment, give = false).value("take the upvote back")
            check(!unvoted.given && unvoted.count == 0) { "taken back: $unvoted" }

            check(discussion.subscribed == true) { "not followed: $discussion" }
            repos.setDiscussionSubscribed(token, subject, subscribed = false).value("leave")
            check(repos.discussion(token, repo, number).value("read left").subscribed == false) { "still followed" }
            repos.setDiscussionSubscribed(token, subject, subscribed = true).value("follow")

            check(discussion.canEdit && discussion.canDelete && discussion.comments.single().let { it.canEdit && it.canDelete }) { "rights: $discussion" }
            repos.editDiscussionComment(token, comment, "Rewritten.").value("rewrite the comment")
            repos.editDiscussion(token, subject, "Scratch, renamed", "Rewritten too.").value("rewrite the discussion")
            val rewritten = repos.discussion(token, repo, number).value("read rewritten")
            check(rewritten.summary.title == "Scratch, renamed" && rewritten.body == "Rewritten too." && rewritten.comments.single().body == "Rewritten.") { "rewritten: $rewritten" }
            repos.deleteDiscussionComment(token, comment).value("delete the comment")
            check(repos.discussion(token, repo, number).value("read without it").comments.isEmpty()) { "comment still there" }
            repos.deleteDiscussion(token, subject).value("delete the discussion")
            check((repos.discussion(token, repo, number) as? ForgeResult.Failure)?.error.let { it is ForgeError.Http && it.status == 404 }) { "discussion still there" }

            val deletion = GitHubRepoSettingsApi(http).delete(token, repo)
            System.err.println("GITHUB deletion: $deletion")
            left = deletion is ForgeResult.Failure
        } finally {
            if (left) System.err.println("GITHUB scratch repository LEFT, delete it by hand: ${repo.fullName}")
        }
    }

    @Test
    fun a_release_is_given_a_reaction_and_it_is_taken_back() = runBlocking<Unit> {
        assumeTrue("LIVE_TEST_PAT not set", token.isNotBlank())
        assumeTrue("GITHUB_LIVE_WRITES not set", System.getenv("GITHUB_LIVE_WRITES") == "1")
        val api = "https://api.github.com"
        val name = "forgeline-scratch-${System.currentTimeMillis()}"
        suspend fun send(method: HttpMethod, path: String, body: JsonObject? = null): JsonObject {
            val response = http.request("$api$path") {
                this.method = method
                header("Authorization", "Bearer $token")
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
            check(response.status.isSuccess()) { "$method $path: ${response.status} ${response.bodyAsText().take(300)}" }
            return response.body()
        }
        val created = send(
            HttpMethod.Post, "/user/repos",
            buildJsonObject {
                put("name", name)
                put("private", true)
                put("auto_init", true)
                put("description", "Scratch repository for Forgeline API tests. Safe to delete.")
            },
        )
        val repo = RepoId(created.getValue("owner").jsonObject.getValue("login").jsonPrimitive.content, name)
        var left = true
        try {
            val tag = "app/v0.0.1"
            send(HttpMethod.Post, "/repos/${repo.fullName}/releases", buildJsonObject { put("tag_name", tag); put("name", "Scratch") })
            val repos = GitHubRepoApi(http)

            val given = repos.toggleReleaseReaction(token, repo, tag, Reaction.HEART).value("give")
            System.err.println("GITHUB release reactions given: $given")
            check(given == mapOf(Reaction.HEART to 1)) { "given: $given" }
            check(repos.release(token, repo, tag).value("release").reactions == mapOf(Reaction.HEART to 1)) { "read back" }
            val taken = repos.toggleReleaseReaction(token, repo, tag, Reaction.HEART).value("take back")
            check(taken.isEmpty()) { "taken back: $taken" }
            check(repos.toggleReleaseReaction(token, repo, tag, Reaction.THUMBS_DOWN) == ForgeResult.Failure(ForgeError.Unsupported)) { "thumbs down" }

            val deletion = GitHubRepoSettingsApi(http).delete(token, repo)
            System.err.println("GITHUB deletion: $deletion")
            left = deletion is ForgeResult.Failure
        } finally {
            if (left) System.err.println("GITHUB scratch repository LEFT, delete it by hand: ${repo.fullName}")
        }
    }

    @Test
    fun a_repository_is_created_a_file_edited_a_release_published_changed_and_deleted_and_its_notifications_set() = runBlocking<Unit> {
        assumeTrue("LIVE_TEST_PAT not set", token.isNotBlank())
        assumeTrue("GITHUB_LIVE_WRITES not set", System.getenv("GITHUB_LIVE_WRITES") == "1")
        val name = "forgeline-scratch-${System.currentTimeMillis()}"
        val stars = GitHubStarApi(http)
        val repo = stars.createRepo(token, ForgeInstance.GitHub, NewRepo(name, "Scratch repository for Forgeline API tests. Safe to delete.", isPrivate = true, withReadme = true, license = RepoLicense.MIT)).value("create")
        val repos = GitHubRepoApi(http)
        try {
            check(repo.name == name) { "created: $repo" }
            val branch = repos.repo(token, repo).value("repo").defaultBranch
            repos.commitFile(token, repo, FileEdit("README.md", branch, "Edited by Forgeline's live test.\n", "Edit the README")).value("commit")
            check(repos.fileText(token, repo, "README.md", branch).value("edited").trim() == "Edited by Forgeline's live test.") { "the edit didn't land" }
            repos.commitFile(token, repo, FileEdit("README.md", "forgeline-edit", "Edited on a new branch.\n", "Edit on a new branch", fromBranch = branch)).value("commit to a new branch")
            check(repos.fileText(token, repo, "README.md", "forgeline-edit").value("new branch").trim() == "Edited on a new branch.") { "the new branch lacks the edit" }
            check(repos.fileText(token, repo, "README.md", branch).value("untouched").trim() == "Edited by Forgeline's live test.") { "the first branch changed" }

            repos.createRelease(token, repo, ReleaseDraft("v0.0.1", branch, "First", "Published by a test.", isPrerelease = true)).value("publish")
            val published = repos.release(token, repo, "v0.0.1").value("published")
            check(published.name == "First" && published.body?.trim() == "Published by a test.") { "published: $published" }
            repos.updateRelease(token, repo, ReleaseDraft("v0.0.1", branch, "Renamed", "Changed by a test.")).value("edit release")
            val edited = repos.release(token, repo, "v0.0.1").value("edited release")
            check(edited.name == "Renamed" && edited.body?.trim() == "Changed by a test." && !edited.isPrerelease) { "edited: $edited" }
            repos.deleteRelease(token, repo, "v0.0.1").value("delete release")
            check(repos.release(token, repo, "v0.0.1") is ForgeResult.Failure) { "the release is still there" }

            stars.setWatchLevel(token, repo, WatchLevel.IGNORING).value("ignore")
            check(stars.watchLevel(token, repo).value("ignoring") == WatchLevel.IGNORING) { "not ignoring" }

            val picture = GitHubIssueApi(http).attachToRepository(token, repo, "dot.png", "image/png", java.util.Base64.getDecoder().decode(PNG)).value("picture")
            check(picture.startsWith("![dot](https://")) { "picture: $picture" }
        } finally {
            val deleted = GitHubRepoSettingsApi(http).delete(token, repo)
            System.err.println("GITHUB scratch repository ${repo.fullName} deleted: $deleted")
        }
    }

    private companion object {
        const val PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="
    }
}
