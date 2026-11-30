package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int,
)

sealed interface DeviceTokenPoll {
    data class Authorized(val token: String) : DeviceTokenPoll

    data object Pending : DeviceTokenPoll

    data class SlowDown(val intervalSeconds: Int) : DeviceTokenPoll

    data object Expired : DeviceTokenPoll

    data object Denied : DeviceTokenPoll
}

interface ForgeAuthApi {
    val forge: ForgeInstance

    val personalAccessTokenUrl: String

    val supportsDeviceFlow: Boolean

    suspend fun requestDeviceCode(): ForgeResult<DeviceCode>

    suspend fun pollDeviceToken(deviceCode: String): ForgeResult<DeviceTokenPoll>

    suspend fun fetchAuthenticatedUser(token: String): ForgeResult<ForgeUser>

    suspend fun reachesPrivateRepositories(token: String): ForgeResult<Boolean?> = ForgeResult.Success(null)

    val supportsBrowserSignIn: Boolean get() = false

    fun authorizationUrl(redirectUri: String, state: String, codeChallenge: String): String =
        throw UnsupportedOperationException("${forge.host} has no browser sign-in")

    suspend fun exchangeCode(code: String, redirectUri: String, codeVerifier: String): ForgeResult<OAuthTokens> =
        ForgeResult.Failure(ForgeError.Unsupported)

    val supportsPasswordSignIn: Boolean get() = false

    suspend fun signInWithPassword(identifier: String, password: String): ForgeResult<OAuthTokens> =
        ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun refresh(refreshToken: String): ForgeResult<OAuthTokens> = ForgeResult.Failure(ForgeError.Unsupported)
}

data class OAuthTokens(val accessToken: String, val refreshToken: String?, val expiresInSeconds: Long?)
