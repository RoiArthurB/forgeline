package fr.arthurbrugiere.forgeline.core.model

fun IssueRef.webUrl(isPullRequest: Boolean): String = when (repo.forge.type) {
    ForgeType.GITLAB -> "${repo.webUrl}/-/${if (isPullRequest) "merge_requests" else "issues"}/$number"
    ForgeType.GITHUB -> "${repo.webUrl}/${if (isPullRequest) "pull" else "issues"}/$number"
    ForgeType.FORGEJO, ForgeType.GITEA, ForgeType.TANGLED -> "${repo.webUrl}/${if (isPullRequest) "pulls" else "issues"}/$number"
    ForgeType.SOURCEHUT -> if (isPullRequest) repo.webUrl else "https://todo.sr.ht/${repo.owner}/${repo.name}/$number"
}

fun RepoId.runUrl(runId: Long): String = when (forge.type) {
    ForgeType.GITHUB -> "$webUrl/actions/runs/$runId"
    ForgeType.GITLAB -> "$webUrl/-/pipelines/$runId"
    ForgeType.FORGEJO, ForgeType.GITEA -> "$webUrl/actions"
    ForgeType.TANGLED -> "$webUrl/pipelines"
    ForgeType.SOURCEHUT -> "https://builds.sr.ht/$owner/job/$runId"
}

fun RepoId.jobUrl(runId: Long, jobId: Long): String = when (forge.type) {
    ForgeType.GITHUB -> "${runUrl(runId)}/job/$jobId"
    ForgeType.GITLAB -> "$webUrl/-/jobs/$jobId"
    ForgeType.FORGEJO, ForgeType.GITEA, ForgeType.TANGLED, ForgeType.SOURCEHUT -> runUrl(runId)
}

fun RepoId.artifactUrl(runId: Long, artifactId: Long): String = "${runUrl(runId)}/artifacts/$artifactId"

fun RepoId.releaseUrl(tag: String): String = when (forge.type) {
    ForgeType.GITLAB -> "$webUrl/-/releases/$tag"
    ForgeType.GITHUB, ForgeType.FORGEJO, ForgeType.GITEA -> "$webUrl/releases/tag/$tag"
    ForgeType.TANGLED -> "$webUrl/tags/$tag"
    ForgeType.SOURCEHUT -> "$webUrl/refs/$tag"
}

fun RepoId.rawBaseUrl(ref: String): String = when (forge.type) {
    ForgeType.GITHUB -> "https://raw.githubusercontent.com/$fullName/$ref/"
    ForgeType.GITLAB -> "$webUrl/-/raw/$ref/"
    ForgeType.FORGEJO, ForgeType.GITEA -> "$webUrl/raw/branch/$ref/"
    ForgeType.TANGLED -> "$webUrl/raw/$ref/"
    ForgeType.SOURCEHUT -> "$webUrl/blob/$ref/"
}

fun RepoId.blobBaseUrl(ref: String): String = when (forge.type) {
    ForgeType.GITHUB -> "$webUrl/blob/$ref/"
    ForgeType.GITLAB -> "$webUrl/-/blob/$ref/"
    ForgeType.FORGEJO, ForgeType.GITEA -> "$webUrl/src/branch/$ref/"
    ForgeType.TANGLED -> "$webUrl/blob/$ref/"
    ForgeType.SOURCEHUT -> "$webUrl/tree/$ref/item/"
}

val RepoId.settingsUrl: String
    get() = when (forge.type) {
        ForgeType.GITLAB -> "$webUrl/edit"
        ForgeType.SOURCEHUT -> "$webUrl/settings/info"
        else -> "$webUrl/settings"
    }
