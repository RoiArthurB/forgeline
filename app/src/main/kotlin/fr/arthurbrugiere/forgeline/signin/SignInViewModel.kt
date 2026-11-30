package fr.arthurbrugiere.forgeline.signin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.forge.DeviceCode
import fr.arthurbrugiere.forgeline.core.forge.DeviceTokenPoll
import fr.arthurbrugiere.forgeline.core.forge.ForgeAuthApi
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.Pkce
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.security.SecureRandom
import java.time.Clock
import java.util.Base64
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

enum class SignInError { NETWORK, INVALID_TOKEN, RATE_LIMITED, DENIED, EXPIRED, NOT_A_FORGE, UNKNOWN }

enum class SignInForge {
    GITHUB,
    GITLAB,
    CODEBERG,
    GITEA,
    SOURCEHUT,
    TANGLED,
    OTHER;

    val icon: ForgeInstance
        get() = when (this) {
            GITHUB -> ForgeInstance.GitHub
            GITLAB -> ForgeInstance.GitLab
            CODEBERG -> ForgeInstance.Codeberg
            GITEA -> ForgeInstance.Gitea
            SOURCEHUT -> ForgeInstance.SourceHut
            TANGLED -> ForgeInstance.Tangled
            OTHER -> ForgeInstance(ForgeType.FORGEJO, "")
        }
}

sealed interface SignInStep {
    data object ChooseMethod : SignInStep

    data object Verifying : SignInStep

    data class AwaitingAuthorization(val userCode: String, val verificationUri: String) : SignInStep

    data class AwaitingBrowser(val authorizationUrl: String) : SignInStep

    data class Failed(val error: SignInError) : SignInStep

    data object SignedIn : SignInStep
}

data class SignInUiState(
    val deviceFlowAvailable: Boolean,
    val personalAccessTokenUrl: String?,
    val step: SignInStep = SignInStep.ChooseMethod,
    val forge: SignInForge = SignInForge.GITHUB,
    val gitlabOwnServer: Boolean = false,
    val host: String = "",
    val otherType: ForgeType? = null,
    val address: String? = null,
    val oauthClientId: String = "",
    val browserSignInAvailable: Boolean = false,
    val passwordSignInAvailable: Boolean = false,
    val forgeName: String = ForgeInstance.GitHub.displayName,
    val choosingForge: Boolean = false,
    val signedInOn: ForgeInstance? = null,
) {
    val usesHost: Boolean get() = forge == SignInForge.OTHER || (forge == SignInForge.GITLAB && gitlabOwnServer)
}

@HiltViewModel
class SignInViewModel @Inject constructor(
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
    private val redirects: BrowserRedirects,
    private val clock: Clock,
    private val probe: ForgeProbe,
    private val hosts: ForgeHosts,
) : ViewModel() {
    private val _state = MutableStateFlow(stateFor(SignInForge.GITHUB, "").copy(choosingForge = true))
    val state: StateFlow<SignInUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var probing: Job? = null

    private var started = false

    fun startOn(forge: ForgeInstance) {
        if (started) return
        started = true
        val choice = when {
            forge == ForgeInstance.GitHub -> SignInForge.GITHUB
            forge == ForgeInstance.GitLab -> SignInForge.GITLAB
            forge == ForgeInstance.Codeberg -> SignInForge.CODEBERG
            forge == ForgeInstance.Gitea -> SignInForge.GITEA
            forge == ForgeInstance.SourceHut -> SignInForge.SOURCEHUT
            forge == ForgeInstance.Tangled -> SignInForge.TANGLED
            forge.type == ForgeType.GITLAB -> SignInForge.GITLAB
            else -> SignInForge.OTHER
        }
        selectForge(choice)
        if (choice == SignInForge.GITLAB && forge != ForgeInstance.GitLab) selectGitLabServer(own = true)
        if (_state.value.usesHost) setHost(forge.host)
    }

    fun startAt(choice: SignInForge) {
        if (started) return
        started = true
        selectForge(choice)
    }

    fun selectForge(forge: SignInForge) {
        job?.cancel()
        _state.value = stateFor(forge, host = "", own = false)
        probing?.cancel()
    }

    fun chooseAnotherForge() {
        job?.cancel()
        probing?.cancel()
        _state.update { it.copy(choosingForge = true, step = SignInStep.ChooseMethod) }
    }

    fun selectGitLabServer(own: Boolean) {
        job?.cancel()
        _state.value = stateFor(SignInForge.GITLAB, _state.value.host, own = own)
        if (own) setHost(_state.value.host)
    }

    fun setHost(host: String) {
        val current = _state.value
        _state.value = stateFor(current.forge, host, type = null, clientId = "", own = current.gitlabOwnServer)
        probing?.cancel()
        val address = normalizedHost(host) ?: return
        probing = viewModelScope.launch {
            delay(PROBE_AFTER_MILLIS)
            val (answered, type) = answeringServer(host) ?: return@launch
            _state.update { state ->
                if (state.usesHost && normalizedHost(state.host) == address) {
                    stateFor(state.forge, state.host, type, hosts.oauthClientId(answered), state.gitlabOwnServer, answered).copy(step = state.step)
                } else {
                    state
                }
            }
        }
    }

    fun setOauthClientId(id: String) {
        _state.update { stateFor(it.forge, it.host, it.otherType, id, it.gitlabOwnServer, it.address).copy(step = it.step) }
    }

    private suspend fun otherServerKnown(): Boolean {
        val state = _state.value
        if (!state.usesHost || state.otherType != null) return true
        probing?.cancel()
        val (address, type) = answeringServer(state.host) ?: return false
        _state.update { stateFor(it.forge, it.host, type, it.oauthClientId.ifEmpty { hosts.oauthClientId(address) }, it.gitlabOwnServer, address).copy(step = it.step) }
        return true
    }

    private suspend fun answeringServer(typed: String): Pair<String, ForgeType>? = coroutineScope {
        addressesIn(typed).map { address -> async { probe.typeOf(address)?.let { address to it } } }.awaitAll().lastOrNull { it != null }
    }

    fun signInWithToken(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty() || auth() == null) {
            show(SignInStep.Failed(if (auth() == null) SignInError.NOT_A_FORGE else SignInError.INVALID_TOKEN))
            return
        }
        launchExclusive {
            show(SignInStep.Verifying)
            if (!otherServerKnown()) return@launchExclusive show(SignInStep.Failed(SignInError.NOT_A_FORGE))
            completeSignIn(auth() ?: return@launchExclusive show(SignInStep.Failed(SignInError.NOT_A_FORGE)), trimmed)
        }
    }

    fun signInWithPassword(identifier: String, password: String) {
        val auth = auth()?.takeIf { it.supportsPasswordSignIn } ?: return
        val name = identifier.trim()
        if (name.isEmpty() || password.isBlank()) return show(SignInStep.Failed(SignInError.INVALID_TOKEN))
        launchExclusive {
            show(SignInStep.Verifying)
            when (val tokens = auth.signInWithPassword(name, password.trim())) {
                is ForgeResult.Failure -> fail(tokens.error)
                is ForgeResult.Success -> completeSignIn(
                    auth,
                    tokens.value.accessToken,
                    tokens.value.refreshToken,
                    tokens.value.expiresInSeconds?.let { clock.millis() + it * 1_000 },
                )
            }
        }
    }

    fun startDeviceFlow() {
        val auth = auth() ?: return
        launchExclusive {
            show(SignInStep.Verifying)
            when (val result = auth.requestDeviceCode()) {
                is ForgeResult.Failure -> fail(result.error)
                is ForgeResult.Success -> awaitAuthorization(auth, result.value)
            }
        }
    }

    fun startBrowserSignIn() {
        rememberOtherServer()
        val auth = auth()?.takeIf { it.supportsBrowserSignIn } ?: return
        launchExclusive {
            redirects.open(LoopbackRedirects.pathFor(auth.forge.type)).use { redirect ->
                val pkce = Pkce.generate()
                val expected = nonce()
                show(SignInStep.AwaitingBrowser(auth.authorizationUrl(redirect.redirectUri, expected, pkce.challenge)))
                val params = withTimeoutOrNull(BROWSER_TIMEOUT) { redirect.await(RETURN_PAGE) }
                    ?: return@launchExclusive show(SignInStep.Failed(SignInError.EXPIRED))
                val code = params["code"]
                when {
                    params["state"] != expected -> show(SignInStep.Failed(SignInError.UNKNOWN))
                    params["error"] == "access_denied" -> show(SignInStep.Failed(SignInError.DENIED))
                    code == null -> show(SignInStep.Failed(SignInError.UNKNOWN))
                    else -> {
                        show(SignInStep.Verifying)
                        when (val tokens = auth.exchangeCode(code, redirect.redirectUri, pkce.verifier)) {
                            is ForgeResult.Failure -> fail(tokens.error)
                            is ForgeResult.Success -> completeSignIn(
                                auth,
                                tokens.value.accessToken,
                                tokens.value.refreshToken,
                                tokens.value.expiresInSeconds?.let { clock.millis() + it * 1_000 },
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        show(SignInStep.ChooseMethod)
    }

    fun dismissError() = show(SignInStep.ChooseMethod)

    private fun forgeFor(choice: SignInForge, host: String, type: ForgeType? = null, own: Boolean = false, address: String? = null): ForgeInstance? = when (choice) {
        SignInForge.GITHUB -> ForgeInstance.GitHub
        SignInForge.GITLAB -> if (own) (address ?: normalizedHost(host))?.let { ForgeInstance(type ?: ForgeType.GITLAB, it) } else ForgeInstance.GitLab
        SignInForge.CODEBERG -> ForgeInstance.Codeberg
        SignInForge.GITEA -> ForgeInstance.Gitea
        SignInForge.SOURCEHUT -> ForgeInstance.SourceHut
        SignInForge.TANGLED -> ForgeInstance.Tangled
        SignInForge.OTHER -> (address ?: normalizedHost(host))?.let { ForgeInstance(type ?: ForgeType.FORGEJO, it) }
    }

    private fun auth(): ForgeAuthApi? = _state.value.let { forgeFor(it.forge, it.host, it.otherType, it.gitlabOwnServer, it.address) }?.let(clients::auth)

    private fun rememberOtherServer() {
        val state = _state.value
        if (!state.usesHost) return
        val forge = forgeFor(state.forge, state.host, state.otherType, state.gitlabOwnServer, state.address) ?: return
        hosts.remember(forge, state.oauthClientId)
    }

    private fun stateFor(choice: SignInForge, host: String, type: ForgeType? = null, clientId: String = "", own: Boolean = false, address: String? = null): SignInUiState {
        val ownGitLab = own && choice == SignInForge.GITLAB
        val usesHost = choice == SignInForge.OTHER || ownGitLab
        val other = type.takeIf { usesHost }
        val kind = other ?: if (ownGitLab) ForgeType.GITLAB else null
        val answered = address.takeIf { usesHost && other != null }
        val auth = forgeFor(choice, host, other, ownGitLab, answered)?.let(clients::auth)
        return SignInUiState(
            deviceFlowAvailable = auth?.supportsDeviceFlow == true,
            personalAccessTokenUrl = auth?.personalAccessTokenUrl,
            forge = choice,
            gitlabOwnServer = ownGitLab,
            host = if (usesHost) host else "",
            otherType = other,
            address = answered,
            oauthClientId = if (usesHost && kind == ForgeType.GITLAB) clientId else "",
            browserSignInAvailable = if (usesHost && kind == ForgeType.GITLAB) clientId.isNotBlank() else auth?.supportsBrowserSignIn == true,
            passwordSignInAvailable = auth?.supportsPasswordSignIn == true,
            forgeName = auth?.forge?.displayName ?: host,
        )
    }

    private suspend fun awaitAuthorization(auth: ForgeAuthApi, code: DeviceCode) {
        show(SignInStep.AwaitingAuthorization(code.userCode, code.verificationUri))
        var intervalSeconds = code.intervalSeconds
        var remainingSeconds = code.expiresInSeconds
        while (remainingSeconds > 0) {
            delay(intervalSeconds * 1_000L)
            remainingSeconds -= intervalSeconds
            when (val result = auth.pollDeviceToken(code.deviceCode)) {
                is ForgeResult.Failure -> if (result.error != ForgeError.Network) return fail(result.error)
                is ForgeResult.Success -> when (val poll = result.value) {
                    DeviceTokenPoll.Pending -> Unit
                    is DeviceTokenPoll.SlowDown -> intervalSeconds = poll.intervalSeconds
                    DeviceTokenPoll.Expired -> return show(SignInStep.Failed(SignInError.EXPIRED))
                    DeviceTokenPoll.Denied -> return show(SignInStep.Failed(SignInError.DENIED))
                    is DeviceTokenPoll.Authorized -> {
                        show(SignInStep.Verifying)
                        return completeSignIn(auth, poll.token)
                    }
                }
            }
        }
        show(SignInStep.Failed(SignInError.EXPIRED))
    }

    private suspend fun completeSignIn(auth: ForgeAuthApi, token: String, refreshToken: String? = null, expiresAtMillis: Long? = null) {
        when (val result = auth.fetchAuthenticatedUser(token)) {
            is ForgeResult.Failure -> fail(result.error)
            is ForgeResult.Success -> {
                rememberOtherServer()
                try {
                    accounts.signIn(auth.forge, result.value, token, refreshToken, expiresAtMillis)
                } catch (e: GeneralSecurityException) {
                    return show(SignInStep.Failed(SignInError.UNKNOWN))
                } catch (e: ProviderException) {
                    return show(SignInStep.Failed(SignInError.UNKNOWN))
                }
                _state.update { it.copy(step = SignInStep.SignedIn, signedInOn = auth.forge) }
            }
        }
    }

    private fun launchExclusive(block: suspend () -> Unit) {
        job?.cancel()
        job = viewModelScope.launch { block() }
    }

    private fun fail(error: ForgeError) = show(
        SignInStep.Failed(
            when (error) {
                ForgeError.Network -> SignInError.NETWORK
                ForgeError.Unauthorized -> SignInError.INVALID_TOKEN
                is ForgeError.RateLimited -> SignInError.RATE_LIMITED
                is ForgeError.Http -> if (error.status == 404 && _state.value.usesHost) SignInError.NOT_A_FORGE else SignInError.UNKNOWN
                ForgeError.Unreadable -> if (_state.value.usesHost) SignInError.NOT_A_FORGE else SignInError.UNKNOWN
                ForgeError.Unsupported, ForgeError.Conflict -> SignInError.UNKNOWN
            },
        ),
    )

    private fun show(step: SignInStep) = _state.update { it.copy(step = step) }

    private fun nonce(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(24).also(SecureRandom()::nextBytes))

    companion object {
        val BROWSER_TIMEOUT = 10.minutes

        const val PROBE_AFTER_MILLIS = 600L

        const val RETURN_PAGE = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">""" +
            """<title>Forgeline</title></head><body style="font-family:sans-serif;margin:3em 1.5em;text-align:center">""" +
            """<h1>Signed in</h1><p>You can go back to Forgeline.</p>""" +
            """<p><a href="intent:#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;package=fr.arthurbrugiere.forgeline;end">""" +
            """Back to Forgeline</a></p></body></html>"""

        fun normalizedHost(input: String): String? {
            val host = input.trim().removePrefix("https://").removePrefix("http://").substringBefore('/').lowercase()
            return host.takeIf { it.isNotEmpty() && '.' in it && ' ' !in it }
        }

        private const val DEEPEST_PATH = 2

        fun addressesIn(input: String): List<String> {
            val server = normalizedHost(input) ?: return emptyList()
            val path = input.trim().removePrefix("https://").removePrefix("http://").substringAfter('/', "")
                .substringBefore('?').substringBefore('#').lowercase()
                .split('/').filter { it.isNotEmpty() && ' ' !in it }.take(DEEPEST_PATH)
            return (0..path.size).map { depth -> (listOf(server) + path.take(depth)).joinToString("/") }
        }
    }
}
