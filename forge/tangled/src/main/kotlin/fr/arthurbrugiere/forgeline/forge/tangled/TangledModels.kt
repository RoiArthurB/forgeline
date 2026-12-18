package fr.arthurbrugiere.forgeline.forge.tangled

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import org.tangled.temp.repo.GetRepoByNameGitInfo

@Serializable
internal data class RepoRecordJson(
    val name: String? = null,
    val declaration: DeclarationJson? = null,
    val description: String? = null,
    val website: String? = null,
    val topics: List<String> = emptyList(),
    val source: JsonElement? = null,
    val repoDid: String? = null,
    val createdAt: String? = null,
    val spindle: String? = null,
) {
    fun name(uri: String): String = declaration?.name ?: name ?: uri.recordKey

    fun ownerDid(uri: String): String = declaration?.owner ?: uri.authority

    fun repoDid(uri: String): String? = repoDid ?: uri.authority.takeIf { uri.collection == MANIFEST }
}

private const val MANIFEST = "org.tangled.repo.manifest"

@Serializable
internal data class DeclarationJson(val owner: String? = null, val name: String? = null)

internal data class FoundRepo(
    val record: RepoRecordJson,
    val repoDid: String?,
    val git: GetRepoByNameGitInfo?,
    val ownerDid: String = "",
    val knot: String? = null,
)

@Serializable
internal data class StarRecordJson(val createdAt: String? = null)

@Serializable
internal data class ProfileRecordJson(
    val description: String? = null,
    val location: String? = null,
    val links: List<String> = emptyList(),
    val isOrganization: Boolean = false,
    val avatar: BlobJson? = null,
    val pinnedRepositories: List<String> = emptyList(),
    val pronouns: String? = null,
)

@Serializable
internal data class BlobJson(val ref: BlobRefJson? = null, val cid: String? = null) {
    val link: String? get() = ref?.link ?: cid
}

@Serializable
internal data class BlobRefJson(@kotlinx.serialization.SerialName("\$link") val link: String? = null)

@Serializable
internal data class BlueskyProfileJson(val avatar: String? = null)

internal val String.recordKey: String get() = substringAfterLast('/')

internal val String.authority: String get() = removePrefix("at://").substringBefore('/')

internal val String.collection: String get() = removePrefix("at://").substringAfter('/', "").substringBefore('/')
