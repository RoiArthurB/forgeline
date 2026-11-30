package fr.arthurbrugiere.forgeline.core.data.work

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueSearchResult
import fr.arthurbrugiere.forgeline.core.model.WorkKind
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

data class Work(
    val sections: Map<WorkKind, List<IssueSearchResult>>,
    val forges: List<ForgeInstance>,
    val failed: List<ForgeInstance> = emptyList(),
    val pending: List<ForgeInstance> = emptyList(),
    val unsupported: List<ForgeInstance> = emptyList(),
) {
    val isEmpty: Boolean get() = sections.values.all { it.isEmpty() }
}

private typealias Answer = Triple<ForgeInstance, WorkKind, ForgeResult<List<IssueSearchResult>>>

class WorkRepository @Inject constructor(
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
) {
    fun stream(): Flow<ForgeResult<Work>> = channelFlow {
        val signedIn = accounts.accounts.first()
        if (signedIn.isEmpty()) return@channelFlow send(ForgeResult.Success(Work(emptyMap(), emptyList())))
        val answered = mutableMapOf<String, List<Answer>>()
        val lock = Mutex()
        signedIn.forEach { account ->
            launch {
                val answers = coroutineScope {
                    WorkKind.entries.map { kind ->
                        async {
                            val token = accounts.token(account.id)
                            val result = if (token == null) ForgeResult.Failure(ForgeError.Unauthorized) else clients.search(account.forge).work(token, account.user.login, kind)
                            Answer(account.forge, kind, result)
                        }
                    }.awaitAll()
                }
                lock.withLock {
                    answered[account.id] = answers
                    val known = signedIn.mapNotNull { answered[it.id] }.flatten()
                    val pending = signedIn.filter { it.id !in answered }.map { it.forge }.distinct()
                    val failures = known.filter { it.third.failed }
                    when {
                        failures.size < known.size -> send(ForgeResult.Success(work(signedIn.map { it.forge }.distinct(), known, pending)))
                        pending.isEmpty() -> send(failures.first().third as ForgeResult.Failure)
                    }
                }
            }
        }
    }

    suspend fun load(): ForgeResult<Work> = stream().last()

    private fun work(forges: List<ForgeInstance>, answers: List<Answer>, pending: List<ForgeInstance>): Work {
        val sections = WorkKind.entries.associateWith { kind ->
            interleave(answers.filter { it.second == kind }.mapNotNull { (it.third as? ForgeResult.Success)?.value }).distinct()
        }
        val unsupported = answers.groupBy { it.first }.filterValues { forge -> forge.all { (it.third as? ForgeResult.Failure)?.error == ForgeError.Unsupported } }.keys.toList()
        return Work(sections, forges, answers.filter { it.third.failed }.map { it.first }.distinct(), pending, unsupported)
    }

    private val ForgeResult<*>.failed: Boolean get() = this is ForgeResult.Failure && error != ForgeError.Unsupported

    private fun <T> interleave(lists: List<List<T>>): List<T> = buildList {
        for (rank in 0 until (lists.maxOfOrNull { it.size } ?: 0)) lists.forEach { list -> list.getOrNull(rank)?.let(::add) }
    }
}
