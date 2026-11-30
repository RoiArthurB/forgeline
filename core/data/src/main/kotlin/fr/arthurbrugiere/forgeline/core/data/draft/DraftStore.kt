package fr.arthurbrugiere.forgeline.core.data.draft

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import fr.arthurbrugiere.forgeline.core.data.di.BackgroundScope
import fr.arthurbrugiere.forgeline.core.data.di.DraftsDataStore
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class Draft(val title: String = "", val body: String = "") {
    val isEmpty: Boolean get() = title.isEmpty() && body.isEmpty()
}

interface DraftStore {
    fun peek(key: String): Draft?

    suspend fun read(key: String): Draft?

    fun write(key: String, draft: Draft?)

    suspend fun forget(forge: ForgeInstance)
}

fun commentDraftKey(ref: IssueRef): String {
    val mark = if (ref.repo.forge.type.numbersMergeRequestsApart && ref.isPullRequest == true) "!" else "#"
    return "comment|${ref.repo.forge.host}|${ref.repo.fullName.lowercase()}$mark${ref.number}"
}

fun reviewDraftKey(ref: IssueRef): String = "review|${ref.repo.forge.host}|${ref.repo.fullName.lowercase()}!${ref.number}"

fun issueDraftKey(repo: RepoId): String = "issue|${repo.forge.host}|${repo.fullName.lowercase()}"

private fun String.isOf(forge: ForgeInstance): Boolean = substringAfter('|').substringBefore('|') == forge.host

class InMemoryDraftStore : DraftStore {
    private val drafts = ConcurrentHashMap<String, Draft>()

    override fun peek(key: String): Draft? = drafts[key]

    override suspend fun read(key: String): Draft? = drafts[key]

    override fun write(key: String, draft: Draft?) {
        if (draft == null || draft.isEmpty) drafts.remove(key) else drafts[key] = draft
    }

    override suspend fun forget(forge: ForgeInstance) {
        drafts.keys.removeAll { it.isOf(forge) }
    }
}

@Singleton
class DataStoreDraftStore @Inject constructor(
    @param:DraftsDataStore private val dataStore: DataStore<Preferences>,
    @param:BackgroundScope private val scope: CoroutineScope,
    private val clock: Clock,
) : DraftStore {
    private val known = ConcurrentHashMap<String, Draft>()

    private val unsaved = ConcurrentHashMap.newKeySet<String>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch { for (ignored in wake) save() }
    }

    override fun peek(key: String): Draft? = known[key]?.takeUnless { it === GONE }

    override suspend fun read(key: String): Draft? {
        known[key]?.let { return it.takeUnless { draft -> draft === GONE } }
        val stored = dataStore.data.first()[stringPreferencesKey(key)]?.let(::decode)
        return (known.putIfAbsent(key, stored ?: GONE) ?: stored)?.takeUnless { it === GONE }
    }

    override fun write(key: String, draft: Draft?) {
        known[key] = if (draft == null || draft.isEmpty) GONE else draft
        unsaved += key
        wake.trySend(Unit)
    }

    private suspend fun save() {
        val keys = unsaved.toList()
        if (keys.isEmpty()) return
        unsaved.removeAll(keys.toSet())
        dataStore.edit { preferences ->
            for (key in keys) {
                val draft = known[key]
                if (draft == null || draft === GONE) {
                    preferences.remove(stringPreferencesKey(key))
                } else {
                    preferences[stringPreferencesKey(key)] = json.encodeToString(StoredDraft(draft.title, draft.body, clock.millis()))
                }
            }
            val all = preferences.asMap().keys.mapNotNull { key -> (preferences[key] as? String)?.let(::storedAt)?.let { key to it } }
            all.sortedByDescending { it.second }.drop(MAX_DRAFTS).forEach { (key, _) ->
                preferences.remove(key)
                known.remove(key.name)
            }
        }
    }

    override suspend fun forget(forge: ForgeInstance) {
        known.keys.removeAll { it.isOf(forge) }
        unsaved.removeAll { it.isOf(forge) }
        dataStore.edit { preferences -> preferences.asMap().keys.filter { it.name.isOf(forge) }.forEach { preferences.remove(it) } }
    }

    @Serializable
    private data class StoredDraft(val title: String = "", val body: String = "", val at: Long = 0)

    private fun decode(text: String): Draft? =
        runCatching { json.decodeFromString<StoredDraft>(text) }.getOrNull()?.let { Draft(it.title, it.body) }?.takeUnless { it.isEmpty }

    private fun storedAt(text: String): Long? = runCatching { json.decodeFromString<StoredDraft>(text).at }.getOrNull()

    companion object {
        const val MAX_DRAFTS = 50

        private val GONE = Draft()
        private val json = Json { ignoreUnknownKeys = true }
    }
}
