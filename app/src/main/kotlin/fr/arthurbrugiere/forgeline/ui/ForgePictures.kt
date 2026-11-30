package fr.arthurbrugiere.forgeline.ui

import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.KnownForges
import java.net.URI

fun isForgePicture(url: String): Boolean {
    val host = runCatching { URI(url) }.getOrNull()?.takeIf { it.scheme == "https" || it.scheme == "http" }?.host?.lowercase() ?: return false
    return FORGE_PICTURE_HOSTS.any { host == it || host.endsWith(".$it") } || KnownForges.typeOf(host) != null
}

private val FORGE_PICTURE_HOSTS = listOf(
    ForgeInstance.GitHub, ForgeInstance.GitLab, ForgeInstance.Codeberg, ForgeInstance.Gitea, ForgeInstance.Tangled,
).map { it.host } + listOf("sr.ht", "githubusercontent.com", "gitlab-static.net")
