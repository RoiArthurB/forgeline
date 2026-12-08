package fr.arthurbrugiere.forgeline.core.data.collections

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

const val COLLECTIONS_FILE_FORMAT = "forgeline-collections"

@Serializable
data class CollectionsFile(
    val format: String = COLLECTIONS_FILE_FORMAT,
    val version: Int = 1,
    val collections: List<SavedCollection> = emptyList(),
)

@Serializable
data class SavedCollection(
    val name: String,
    @SerialName("imported_from") val importedFrom: String? = null,
    @SerialName("created_at") val createdAtMillis: Long = 0,
    val repositories: List<SavedRepo> = emptyList(),
)

@Serializable
data class SavedRepo(
    val forge: String,
    val host: String,
    val owner: String,
    val name: String,
    val description: String? = null,
    val language: String? = null,
    val stars: Int = 0,
    @SerialName("owner_avatar_url") val ownerAvatarUrl: String? = null,
    @SerialName("added_at") val addedAtMillis: Long = 0,
)

object CollectionsFiles {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun write(collections: List<SavedCollection>): String = json.encodeToString(CollectionsFile.serializer(), CollectionsFile(collections = collections))

    fun read(text: String): CollectionsFile? = try {
        json.decodeFromString(CollectionsFile.serializer(), text).takeIf { it.format == COLLECTIONS_FILE_FORMAT }
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
