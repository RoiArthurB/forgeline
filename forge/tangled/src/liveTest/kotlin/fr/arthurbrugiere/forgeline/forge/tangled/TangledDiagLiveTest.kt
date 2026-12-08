package fr.arthurbrugiere.forgeline.forge.tangled

import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.RepoId
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Test

class TangledDiagLiveTest {
    private val http = tangledHttpClient(OkHttp.create())
    private val xrpc = TangledXrpc(http)
    private val identity = TangledIdentity(http, xrpc)
    private val apis = TangledApis(http)
    private val core = RepoId("tangled.org", "core", ForgeInstance.Tangled)

    @Test
    fun diagnose() = runBlocking<Unit> {
        val report = StringBuilder()
        val merged = (apis.repos.pullRequests(null, core, IssueQuery(open = false)) as ForgeResult.Success).value.filter { it.state == IssueState.MERGED }.take(5)
        val conversations = apis.repos.conversations
        val repo = (conversations.repo(core) as ForgeResult.Success).value
        for (pull in merged) {
            val ref = IssueRef(core, pull.number, isPullRequest = true)
            val patches = conversations.patches(ticketUri(repo.did, pull.number))
            report.append("\n#${pull.number} ${pull.title}\n  patches=$patches\n")
            val last = (patches as? ForgeResult.Success)?.value?.lastOrNull()?.value
            if (last != null) {
                val diff = TangledChanges.diff(xrpc, repo.did, last.base?.oid.orEmpty(), last.source?.repo ?: repo.did, last.head?.oid.orEmpty())
                report.append("  diff=${(diff as? ForgeResult.Success)?.value?.let { d -> "${d.diffs.size} ${d.toString().take(400)}" } ?: diff}\n")
                val commits = TangledChanges.commits(xrpc, listOfNotNull(repo.did, last.source?.repo), last.base?.oid, last.head?.oid.orEmpty())
                report.append("  rawcommits=${(commits as? ForgeResult.Success)?.value?.size ?: commits}\n")
            }
            report.append("  files=${apis.pulls.files(null, ref, 1).let { (it as? ForgeResult.Success)?.value?.files?.size ?: it }}\n")
            report.append("  commits=${apis.pulls.commits(null, ref).let { (it as? ForgeResult.Success)?.value?.size ?: it }}\n")
        }
        error(report.toString())
    }
}
