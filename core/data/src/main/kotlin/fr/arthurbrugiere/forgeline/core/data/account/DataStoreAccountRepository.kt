package fr.arthurbrugiere.forgeline.core.data.account

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.Lazy
import fr.arthurbrugiere.forgeline.core.data.di.AccountsDataStore
import fr.arthurbrugiere.forgeline.core.data.di.BackgroundScope
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.OAuthTokens
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

fun interface TokenRefresher {
    suspend fun refresh(forge: ForgeInstance, refreshToken: String): ForgeResult<OAuthTokens>
}

class ForgeTokenRefresher @Inject constructor(private val clients: Lazy<ForgeClients>) : TokenRefresher {
    override suspend fun refresh(forge: ForgeInstance, refreshToken: String) = clients.get().auth(forge).refresh(refreshToken)
}

@Singleton
class DataStoreAccountRepository @Inject constructor(
    @param:AccountsDataStore private val dataStore: DataStore<Preferences>,
    private val cipher: TokenCipher,
    private val refresher: TokenRefresher,
    private val clock: Clock,
    @param:BackgroundScope private val scope: CoroutineScope,
) : AccountRepository {
    private val refreshing = Mutex()

    private val ended = MutableStateFlow<Set<String>>(emptySet())

    override val signInEnded: Flow<Set<String>> = ended.asStateFlow()

    private val state: Flow<StoredState> = dataStore.data.map { it.toState() }

    override val accounts: Flow<List<Account>> = state
        .map { stored -> stored.accounts.map { it.toAccount() } }
        .distinctUntilChanged()

    override val activeAccount: Flow<Account?> = state
        .map { stored -> stored.accounts.firstOrNull { it.id == stored.activeId }?.toAccount() }
        .distinctUntilChanged()

    override val acting: Flow<Set<String>> = state.map { it.acting }.distinctUntilChanged()

    override suspend fun actAs(accountId: String) {
        dataStore.edit { prefs ->
            val current = prefs.toState()
            val account = current.accounts.firstOrNull { it.id == accountId } ?: return@edit
            prefs.write(current.copy(acting = current.actingAlone(account)))
        }
    }

    private fun StoredState.actingAlone(account: StoredAccount): Set<String> {
        val sameForge = accounts.filter { it.host == account.host && it.forgeType == account.forgeType }.map { it.id }.toSet()
        return acting - sameForge + account.id
    }

    override suspend fun signIn(forge: ForgeInstance, user: ForgeUser, token: String, refreshToken: String?, expiresAtMillis: Long?): Account {
        val stored = StoredAccount(
            id = Account.idFor(forge, user.login),
            forgeType = forge.type.name,
            host = forge.host,
            login = user.login,
            name = user.name,
            avatarUrl = user.avatarUrl,
            encryptedToken = cipher.encrypt(token),
            encryptedRefreshToken = refreshToken?.let(cipher::encrypt),
            expiresAtMillis = expiresAtMillis,
        )
        dataStore.edit { prefs ->
            val current = prefs.toState()
            val accounts = current.accounts.filterNot { it.id == stored.id } + stored
            prefs.write(StoredState(accounts, stored.id, current.copy(accounts = accounts).actingAlone(stored)))
        }
        ended.update { it - stored.id }
        return stored.toAccount()
    }

    override suspend fun token(accountId: String): String? {
        val stored = state.first().accounts.firstOrNull { it.id == accountId } ?: return null
        if (!stored.expiresSoon()) return readable(accountId, decrypt(stored.encryptedToken))
        return scope.async { refreshing.withLock { renew(accountId) } }.await()
    }

    override fun markSignInEnded(accountId: String) = ended.update { it + accountId }

    private fun readable(accountId: String, token: String?): String? {
        if (token == null) ended.update { it + accountId }
        return token
    }

    private suspend fun renew(accountId: String): String? {
        val current = state.first().accounts.firstOrNull { it.id == accountId } ?: return null
        if (!current.expiresSoon()) return readable(accountId, decrypt(current.encryptedToken))
        val refreshToken = current.encryptedRefreshToken?.let(::decrypt)
        if (refreshToken == null) {
            if (clock.millis() >= (current.expiresAtMillis ?: Long.MAX_VALUE)) ended.update { it + accountId }
            return decrypt(current.encryptedToken)
        }
        return when (val result = refresher.refresh(current.toAccount().forge, refreshToken)) {
            is ForgeResult.Failure -> {
                val error = result.error
                if (error == ForgeError.Unauthorized || (error is ForgeError.Http && error.status in 400..401)) ended.update { it + accountId }
                decrypt(current.encryptedToken)
            }
            is ForgeResult.Success -> {
                val tokens = result.value
                val kept = encryptOrNull(tokens.accessToken) ?: return tokens.accessToken
                val renewed = current.copy(
                    encryptedToken = kept,
                    encryptedRefreshToken = tokens.refreshToken?.let(::encryptOrNull) ?: current.encryptedRefreshToken,
                    expiresAtMillis = tokens.expiresInSeconds?.let { clock.millis() + it * 1_000 },
                )
                dataStore.edit { prefs ->
                    val latest = prefs.toState()
                    prefs.write(latest.copy(accounts = latest.accounts.map { if (it.id == accountId) renewed else it }))
                }
                decrypted.remove(current.encryptedToken)
                ended.update { it - accountId }
                tokens.accessToken
            }
        }
    }

    private fun StoredAccount.expiresSoon(): Boolean = expiresAtMillis != null && clock.millis() >= expiresAtMillis - REFRESH_EARLY_MILLIS

    private val decrypted = ConcurrentHashMap<String, String>()

    internal val rememberedTokens: Int get() = decrypted.size

    private fun decrypt(value: String): String? = decrypted[value] ?: readEncrypted(value)?.also { decrypted[value] = it }

    private fun encryptOrNull(value: String): String? = try {
        cipher.encrypt(value)
    } catch (e: GeneralSecurityException) {
        null
    } catch (e: ProviderException) {
        null
    }

    private fun readEncrypted(value: String): String? = try {
        cipher.decrypt(value)
    } catch (e: GeneralSecurityException) {
        null
    } catch (e: ProviderException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: IndexOutOfBoundsException) {
        null
    }

    override suspend fun signOut(accountId: String) {
        dataStore.edit { prefs ->
            val current = prefs.toState()
            val remaining = current.accounts.filterNot { it.id == accountId }
            val activeId = if (current.activeId == accountId) remaining.lastOrNull()?.id else current.activeId
            prefs.write(StoredState(remaining, activeId, current.acting - accountId))
        }
        ended.update { it - accountId }
        decrypted.clear()
    }

    private fun Preferences.toState(): StoredState = StoredState(
        accounts = this[ACCOUNTS]?.let { json.decodeFromString<List<StoredAccount>>(it) }.orEmpty(),
        activeId = this[ACTIVE_ID],
        acting = this[ACTING_IDS].orEmpty(),
    )

    private fun androidx.datastore.preferences.core.MutablePreferences.write(state: StoredState) {
        this[ACCOUNTS] = json.encodeToString(state.accounts)
        if (state.activeId == null) remove(ACTIVE_ID) else this[ACTIVE_ID] = state.activeId
        if (state.acting.isEmpty()) remove(ACTING_IDS) else this[ACTING_IDS] = state.acting
    }

    private data class StoredState(val accounts: List<StoredAccount>, val activeId: String?, val acting: Set<String> = emptySet())

    @Serializable
    private data class StoredAccount(
        val id: String,
        val forgeType: String,
        val host: String,
        val login: String,
        val name: String?,
        val avatarUrl: String?,
        val encryptedToken: String,
        val encryptedRefreshToken: String? = null,
        val expiresAtMillis: Long? = null,
    ) {
        fun toAccount() = Account(
            id = id,
            forge = ForgeInstance(ForgeType.valueOf(forgeType), host),
            user = ForgeUser(login = login, name = name, avatarUrl = avatarUrl),
        )
    }

    private companion object {
        val ACCOUNTS = stringPreferencesKey("accounts")
        val ACTIVE_ID = stringPreferencesKey("active_account_id")
        val ACTING_IDS = stringSetPreferencesKey("acting_account_ids")
        val json = Json { ignoreUnknownKeys = true }

        const val REFRESH_EARLY_MILLIS = 60_000L
    }
}
