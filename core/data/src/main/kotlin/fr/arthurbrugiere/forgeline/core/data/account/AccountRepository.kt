package fr.arthurbrugiere.forgeline.core.data.account

import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import kotlinx.coroutines.flow.Flow

interface AccountRepository {
    val accounts: Flow<List<Account>>

    val activeAccount: Flow<Account?>

    val acting: Flow<Set<String>>

    suspend fun actAs(accountId: String)

    suspend fun signIn(
        forge: ForgeInstance,
        user: ForgeUser,
        token: String,
        refreshToken: String? = null,
        expiresAtMillis: Long? = null,
    ): Account

    suspend fun token(accountId: String): String?

    suspend fun signOut(accountId: String)

    val signInEnded: Flow<Set<String>>

    fun markSignInEnded(accountId: String)
}
