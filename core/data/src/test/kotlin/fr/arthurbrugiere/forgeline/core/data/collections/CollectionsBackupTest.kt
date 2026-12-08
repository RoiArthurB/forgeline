package fr.arthurbrugiere.forgeline.core.data.collections

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.database.UserStateDatabase
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.repoSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock

@RunWith(RobolectricTestRunner::class)
class CollectionsBackupTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val databases = mutableListOf<UserStateDatabase>()

    private fun phone(): Pair<DefaultCollectionsRepository, CollectionDao> {
        val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), UserStateDatabase::class.java).allowMainThreadQueries().build()
        databases += database
        val dao = database.collectionDao()
        return DefaultCollectionsRepository(dao, FakeForgeClients(), FakeAccountRepository(), Clock.systemUTC()) to dao
    }

    @After
    fun close() = databases.forEach { it.close() }

    @Test
    fun the_backed_up_file_follows_the_collections_and_fills_a_new_phone() = runTest {
        val file = folder.root.resolve("backup/collections.json")
        val (old, oldDao) = phone()
        val id = old.create("Matrix tools")
        old.add(id, repoSummary("matrix-org/synapse", forge = ForgeInstance.Codeberg))
        val backup = CollectionsBackup(oldDao, old, file, Dispatchers.Unconfined)

        backup.write()

        assertThat(file.isFile).isTrue()
        assertThat(CollectionsFiles.read(file.readText())!!.collections.single().repositories.single().host).isEqualTo("codeberg.org")
        assertThat(folder.root.resolve("backup").list()!!.toList()).containsExactly("collections.json")

        val (fresh, freshDao) = phone()
        val restored = CollectionsBackup(freshDao, fresh, file, Dispatchers.Unconfined).restoreIfEmpty()

        assertThat(restored).isEqualTo(ImportReport(lists = 1, added = 1))
        assertThat(fresh.observeAll().first().map { it.name to it.repoCount }).containsExactly("Matrix tools" to 1)
    }

    @Test
    fun a_phone_that_already_has_collections_or_no_file_is_left_alone() = runTest {
        val file = folder.root.resolve("backup/collections.json")
        val (repository, dao) = phone()
        val backup = CollectionsBackup(dao, repository, file, Dispatchers.Unconfined)

        assertThat(backup.restoreIfEmpty()).isNull()

        repository.create("Mine")
        file.parentFile!!.mkdirs()
        file.writeText(CollectionsFiles.write(listOf(SavedCollection("Old"))))

        assertThat(backup.restoreIfEmpty()).isNull()
        assertThat(repository.observeAll().first().map { it.name }).containsExactly("Mine")
    }

    @Test
    fun deleting_every_collection_leaves_an_empty_file_that_brings_nothing_back() = runTest {
        val file = folder.root.resolve("backup/collections.json")
        val (repository, dao) = phone()
        val backup = CollectionsBackup(dao, repository, file, Dispatchers.Unconfined)
        val id = repository.create("Gone soon")
        backup.write()
        repository.delete(id)
        backup.write()

        assertThat(backup.restoreIfEmpty()).isEqualTo(ImportReport(lists = 0, added = 0))
        assertThat(repository.observeAll().first()).isEmpty()
    }
}
