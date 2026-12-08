package fr.arthurbrugiere.forgeline.core.data.collections

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.database.UserStateDatabase
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.StarList
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeUserApi
import fr.arthurbrugiere.forgeline.core.testing.repoSummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class DefaultCollectionsRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), UserStateDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val users = FakeUserApi()
    private val accounts = FakeAccountRepository()
    private var now = Instant.parse("2026-10-28T10:00:00Z")
    private val clock = object : Clock() {
        override fun instant(): Instant = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?) = this
    }
    private val repository = DefaultCollectionsRepository(database.collectionDao(), FakeForgeClients(users = users), accounts, clock)

    @After
    fun close() = database.close()

    @Test
    fun a_collection_holds_repositories_of_any_forge_the_latest_added_first() = runTest {
        val id = repository.create("  Matrix tools ")
        repository.add(id, repoSummary("matrix-org/synapse"))
        now = now.plusSeconds(60)
        repository.add(id, repoSummary("forgejo/forgejo", forge = ForgeInstance.Codeberg))

        assertThat(repository.observeAll().first().single().let { it.name to it.repoCount }).isEqualTo("Matrix tools" to 2)
        assertThat(repository.observeRepos(id).first().map { it.id.key }).containsExactly("codeberg.org/forgejo/forgejo", "github.com/matrix-org/synapse").inOrder()
        assertThat(repository.observeHolding(repoSummary("forgejo/forgejo", forge = ForgeInstance.Codeberg).id).first()).containsExactly(id)
        assertThat(repository.observeHolding(repoSummary("forgejo/forgejo").id).first()).isEmpty()
    }

    @Test
    fun removing_renaming_and_deleting() = runTest {
        val id = repository.create("Tools")
        val other = repository.create("Other")
        repository.add(id, repoSummary("a/one"))
        repository.add(other, repoSummary("a/one"))

        repository.remove(id, repoSummary("a/one").id)
        repository.rename(other, "Others")
        assertThat(repository.observeHolding(repoSummary("a/one").id).first()).containsExactly(other)
        assertThat(repository.observeName(other).first()).isEqualTo("Others")

        repository.delete(other)
        assertThat(repository.observeAll().first().map { it.id }).containsExactly(id)
        assertThat(repository.observeHolding(repoSummary("a/one").id).first()).isEmpty()
        assertThat(repository.observeName(other).first()).isNull()
    }

    @Test
    fun github_lists_come_over_and_importing_again_only_adds_what_they_gained() = runTest {
        val account = accounts.signIn(ForgeInstance.GitHub, ForgeUser("Me", null, null), "t")
        users.lists = listOf(
            StarList("UL_1", "⛓️ Matrix tools", null, listOf(repoSummary("matrix-org/synapse"), repoSummary("maunium/stickerpicker"))),
            StarList("UL_2", "🖥 Server stuff", null, listOf(repoSummary("caddyserver/caddy"))),
        )

        assertThat(repository.import(account)).isEqualTo(ForgeResult.Success(ImportReport(lists = 2, added = 3)))
        val matrix = repository.observeAll().first().first()
        assertThat(matrix.name).isEqualTo("⛓️ Matrix tools")
        assertThat(repository.observeRepos(matrix.id).first().map { it.id.fullName }).containsExactly("matrix-org/synapse", "maunium/stickerpicker").inOrder()

        repository.rename(matrix.id, "Matrix")
        repository.remove(matrix.id, repoSummary("maunium/stickerpicker").id)
        users.lists = listOf(users.lists.first().copy(repos = users.lists.first().repos + repoSummary("element-hq/element-web")), users.lists[1])

        assertThat(repository.import(account)).isEqualTo(ForgeResult.Success(ImportReport(lists = 2, added = 2)))
        val again = repository.observeAll().first()
        assertThat(again.map { it.name }).containsExactly("Matrix", "🖥 Server stuff").inOrder()
        assertThat(again.first().repoCount).isEqualTo(3)
        assertThat(again.first().importedFrom).isEqualTo("github.com:me:UL_1")
    }

    @Test
    fun only_github_has_lists_and_a_refusal_is_said() = runTest {
        val codeberg = accounts.signIn(ForgeInstance.Codeberg, ForgeUser("me", null, null), "t")
        val github = accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "t")
        users.failure = ForgeError.Unauthorized

        assertThat(repository.importableAccounts(listOf(codeberg, github))).containsExactly(github)
        assertThat(repository.import(codeberg)).isEqualTo(ForgeResult.Failure(ForgeError.Unsupported))
        assertThat(repository.import(github)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
    }

    @Test
    fun a_saved_file_brings_every_collection_back_on_another_phone() = runTest {
        val tools = repository.create("Matrix tools")
        repository.add(tools, repoSummary("matrix-org/synapse"))
        now = now.plusSeconds(60)
        repository.add(tools, repoSummary("forgejo/forgejo", forge = ForgeInstance.Codeberg))
        repository.create("Reading list")
        val saved = repository.export()

        assertThat(saved).contains("\"format\": \"forgeline-collections\"")
        val elsewhere = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), UserStateDatabase::class.java).allowMainThreadQueries().build()
        try {
            val other = DefaultCollectionsRepository(elsewhere.collectionDao(), FakeForgeClients(users = users), accounts, clock)

            assertThat(other.restore(saved)).isEqualTo(ImportReport(lists = 2, added = 2))

            val all = other.observeAll().first()
            assertThat(all.map { it.name to it.repoCount }).containsExactly("Matrix tools" to 2, "Reading list" to 0).inOrder()
            val repos = other.observeRepos(all.first().id).first()
            assertThat(repos.map { it.id.key }).containsExactly("codeberg.org/forgejo/forgejo", "github.com/matrix-org/synapse").inOrder()
            assertThat(repos.first().id.forge).isEqualTo(ForgeInstance.Codeberg)
            assertThat(repos.last().description).isEqualTo("A repo")
        } finally {
            elsewhere.close()
        }
    }

    @Test
    fun restoring_merges_into_collections_of_the_same_name_and_removes_nothing() = runTest {
        val tools = repository.create("matrix TOOLS")
        repository.add(tools, repoSummary("element-hq/element-web"))
        val file = """{"format":"forgeline-collections","version":1,"collections":[
            {"name":"Matrix tools","repositories":[
                {"forge":"GITHUB","host":"github.com","owner":"matrix-org","name":"synapse"},
                {"forge":"GITHUB","host":"github.com","owner":"element-hq","name":"element-web"},
                {"forge":"RADIO","host":"x","owner":"a","name":"b"},
                {"forge":"GITHUB","host":"github.com","owner":"","name":"b"}
            ]},
            {"name":"   "},
            {"name":"New one","future_field":true}
        ]}"""

        assertThat(repository.restore(file)).isEqualTo(ImportReport(lists = 2, added = 1))
        assertThat(repository.restore(file)).isEqualTo(ImportReport(lists = 2, added = 0))

        val all = repository.observeAll().first()
        assertThat(all.map { it.name to it.repoCount }).containsExactly("matrix TOOLS" to 2, "New one" to 0).inOrder()
    }

    @Test
    fun a_file_that_is_not_one_brings_nothing() = runTest {
        assertThat(repository.restore("not json")).isNull()
        assertThat(repository.restore("""{"format":"something-else","collections":[{"name":"x"}]}""")).isNull()
        assertThat(repository.restore("[]")).isNull()
        assertThat(repository.observeAll().first()).isEmpty()
    }

    @Test
    fun an_imported_list_keeps_its_origin_through_a_file() = runTest {
        val account = accounts.signIn(ForgeInstance.GitHub, ForgeUser("Me", null, null), "t")
        users.lists = listOf(StarList("UL_1", "Lists", null, listOf(repoSummary("a/one"))))
        repository.import(account)
        val saved = repository.export()
        repository.delete(repository.observeAll().first().single().id)

        repository.restore(saved)
        users.lists = listOf(StarList("UL_1", "Lists", null, listOf(repoSummary("a/one"), repoSummary("a/two"))))

        assertThat(repository.import(account)).isEqualTo(ForgeResult.Success(ImportReport(lists = 1, added = 1)))
        assertThat(repository.observeAll().first().map { it.name to it.repoCount }).containsExactly("Lists" to 2)
    }
}
