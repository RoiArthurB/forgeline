package fr.arthurbrugiere.forgeline.ui

import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.KnownForges
import java.net.URI

/**
 * Whether the picture at [url] is kept by a forge: one of the public forges or the hosts they serve files and
 * pictures from, or a self-hosted server the app knows. Any other site learns who reads the text that shows it.
 */
fun isForgePicture(url: String): Boolean {
    val host = runCatching { URI(url) }.getOrNull()?.takeIf { it.scheme == "https" || it.scheme == "http" }?.host?.lowercase() ?: return false
    return FORGE_PICTURE_HOSTS.any { host == it || host.endsWith(".$it") } || KnownForges.typeOf(host) != null
}

/** The public forges, and the hosts GitHub (its raw files, avatars, uploads) and GitLab (its assets) serve pictures from. */
private val FORGE_PICTURE_HOSTS = listOf(
    ForgeInstance.GitHub, ForgeInstance.GitLab, ForgeInstance.Codeberg, ForgeInstance.Gitea, ForgeInstance.Tangled,
).map { it.host } + listOf("sr.ht", "githubusercontent.com", "gitlab-static.net")
