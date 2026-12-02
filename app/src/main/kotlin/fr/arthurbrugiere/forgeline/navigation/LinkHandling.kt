package fr.arthurbrugiere.forgeline.navigation

import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId

fun openForgeLink(
    url: String,
    here: ForgeInstance,
    onOpenRepo: (RepoId) -> Unit,
    onOpenIssue: (IssueRef) -> Unit,
    onOpenUser: (String) -> Unit,
    openUrl: (String) -> Unit,
    onOpenRun: ((RepoId, Long) -> Unit)? = null,
    onOpenRelease: ((RepoId, String) -> Unit)? = null,
    onOpenDiscussion: ((RepoId, Int) -> Unit)? = null,
    onOpenWiki: ((RepoId, String?) -> Unit)? = null,
    onOpenCommit: ((RepoId, String) -> Unit)? = null,
    onOpenTopic: ((String) -> Unit)? = null,
    onOpenFile: ((RepoId, path: String, ref: String, lines: IntRange?) -> Unit)? = null,
    onOpenGist: ((ForgeInstance, String) -> Unit)? = null,
) {
    when (val target = ForgeLinks.routeFor(url)) {
        is RepoRoute -> onOpenRepo(target.repo)
        is FileRoute -> if (onOpenFile != null) onOpenFile(target.repo, target.path, target.ref, target.lines) else openUrl(url)
        is IssueRoute -> onOpenIssue(target.issue)
        is ReleaseRoute -> if (onOpenRelease != null) onOpenRelease(target.repo, target.tag) else onOpenRepo(target.repo)
        is DiscussionRoute -> if (onOpenDiscussion != null) onOpenDiscussion(target.repo, target.number) else openUrl(url)
        is ChangesRoute -> if (target.sha != null && onOpenCommit != null) onOpenCommit(target.repo, target.sha) else openUrl(url)
        is WikiRoute -> if (onOpenWiki != null) onOpenWiki(target.repo, target.page) else openUrl(url)
        is RunRoute -> if (onOpenRun != null) onOpenRun(target.repo, target.runId) else onOpenRepo(target.repo)
        is UserRoute -> if (target.forge == here) onOpenUser(target.login) else openUrl(url)
        is TopicRoute -> if (onOpenTopic != null) onOpenTopic(target.topic) else openUrl(url)
        is GistRoute -> if (onOpenGist != null) onOpenGist(target.forge, target.id) else openUrl(url)
        else -> if (!url.startsWith("#")) openUrl(url)
    }
}
