package fr.arthurbrugiere.forgeline.core.forge

sealed interface ForgeResult<out T> {
    data class Success<T>(val value: T) : ForgeResult<T>

    data class Failure(val error: ForgeError) : ForgeResult<Nothing>
}

inline fun <T, R> ForgeResult<T>.map(transform: (T) -> R): ForgeResult<R> = when (this) {
    is ForgeResult.Failure -> this
    is ForgeResult.Success -> ForgeResult.Success(transform(value))
}

sealed interface ForgeError {
    data object Network : ForgeError

    data object Unauthorized : ForgeError

    data class RateLimited(val resetAtEpochSeconds: Long?) : ForgeError

    data class Http(val status: Int, val message: String?) : ForgeError

    data object Unreadable : ForgeError

    data object Conflict : ForgeError

    data object Unsupported : ForgeError
}
