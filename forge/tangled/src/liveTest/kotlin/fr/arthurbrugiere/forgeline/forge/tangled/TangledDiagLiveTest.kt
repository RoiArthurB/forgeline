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
    private val apis = TangledApis(tangledHttpClient(OkHttp.create()))
    private val core = RepoId("tangled.org", "core", ForgeInstance.Tangled)

    @Test
    fun diagnose() = runBlocking<Unit> {
        val report = StringBuilder()
        val merged = (apis.repos.pullRequests(null, core, IssueQuery(open = false)) as ForgeResult.Success).value.filter { it.state == IssueState.MERGED }.take(6)
        for (pull in merged) {
            val ref = IssueRef(core, pull.number, isPullRequest = true)
            val details = apis.issues.issue(null, ref)
            report.append("\n#${pull.number} ${pull.title}\n  pr=${(details as? ForgeResult.Success)?.value?.pullRequest ?: details}\n")
            report.append("  files=${apis.pulls.files(null, ref, 1).let { (it as? ForgeResult.Success)?.value?.files?.map { f -> f.path } ?: it }}\n")
            report.append("  commits=${apis.pulls.commits(null, ref).let { (it as? ForgeResult.Success)?.value?.map { c -> c.shortSha } ?: it }}\n")
        }
        error(report.toString())
    }
}
