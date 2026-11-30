package fr.arthurbrugiere.forgeline.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.account.SignedOutData
import fr.arthurbrugiere.forgeline.core.data.account.actingOn
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SessionState {
    data object Loading : SessionState

    data object SignedOut : SessionState

    data class SignedIn(
        val account: Account,
        val accounts: List<Account> = listOf(account),
        val limited: Set<String> = emptySet(),
        val ended: Set<String> = emptySet(),
        val acting: Set<String> = emptySet(),
    ) : SessionState
}

fun SessionState.actingOn(forge: ForgeInstance): Account? {
    if (this !is SessionState.SignedIn || accounts.count { it.forge == forge } < 2) return null
    return actingOn(forge, accounts, account, acting)
}

fun SessionState.signedInOn(forge: ForgeInstance): Boolean = this is SessionState.SignedIn && accounts.any { it.forge == forge }

@HiltViewModel
class SessionViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val signedOutData: SignedOutData,
    private val clients: ForgeClients,
) : ViewModel() {
    private val limited = MutableStateFlow<Set<String>>(emptySet())

    val session: StateFlow<SessionState> = combine(accounts.activeAccount, accounts.accounts, limited, accounts.signInEnded, accounts.acting) { active, all, limited, ended, acting ->
        val ids = all.map { account -> account.id }.toSet()
        active?.let { SessionState.SignedIn(it, all, limited.intersect(ids), ended.intersect(ids), acting.intersect(ids)) } ?: SessionState.SignedOut
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SessionState.Loading)

    init {
        viewModelScope.launch {
            accounts.accounts.collectLatest { signedIn ->
                limited.value = signedIn.filter { account ->
                    val token = accounts.token(account.id) ?: return@filter false
                    (clients.auth(account.forge).reachesPrivateRepositories(token) as? ForgeResult.Success)?.value == false
                }.map { it.id }.toSet()
            }
        }
    }

    fun actAs(accountId: String, then: () -> Unit = {}) {
        viewModelScope.launch {
            accounts.actAs(accountId)
            then()
        }
    }

    fun signOut(account: Account) {
        viewModelScope.launch {
            accounts.signOut(account.id)
            signedOutData.forget(account)
        }
    }
}
