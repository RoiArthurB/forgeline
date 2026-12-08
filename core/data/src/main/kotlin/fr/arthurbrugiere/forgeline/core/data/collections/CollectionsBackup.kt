package fr.arthurbrugiere.forgeline.core.data.collections

import fr.arthurbrugiere.forgeline.core.data.di.CollectionsBackupFile
import fr.arthurbrugiere.forgeline.core.data.di.DiskIo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CollectionsBackup @Inject constructor(
    private val dao: CollectionDao,
    private val repository: CollectionsRepository,
    @CollectionsBackupFile private val file: File,
    @DiskIo private val io: CoroutineDispatcher,
) {
    fun start(scope: CoroutineScope): Job = scope.launch(io) {
        restoreIfEmpty()
        dao.observeAll().collect { write() }
    }

    suspend fun restoreIfEmpty(): ImportReport? = withContext(io) {
        if (dao.count() > 0 || !file.isFile) return@withContext null
        repository.restore(file.readText())
    }

    suspend fun write() = withContext(io) {
        val text = repository.export()
        file.parentFile?.mkdirs()
        val written = File(file.parentFile, "${file.name}.tmp")
        written.writeText(text)
        if (!written.renameTo(file)) {
            file.writeText(text)
            written.delete()
        }
    }
}
