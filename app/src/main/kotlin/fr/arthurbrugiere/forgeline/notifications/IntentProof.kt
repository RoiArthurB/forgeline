package fr.arthurbrugiere.forgeline.notifications

import android.content.Context
import android.content.Intent
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

const val EXTRA_PROOF = "fr.arthurbrugiere.forgeline.PROOF"

private object IntentProof {
    @Volatile private var secret: String? = null

    fun of(context: Context): String = secret ?: synchronized(this) {
        secret ?: run {
            val preferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            preferences.getString(KEY, null) ?: Base64.getUrlEncoder().withoutPadding()
                .encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
                .also { preferences.edit().putString(KEY, it).commit() }
        }.also { secret = it }
    }

    private const val FILE = "intent_proof"
    private const val KEY = "secret"
}

fun Intent.withProof(context: Context): Intent = putExtra(EXTRA_PROOF, IntentProof.of(context))

fun Intent.isForgelines(context: Context): Boolean {
    val proof = getStringExtra(EXTRA_PROOF) ?: return false
    return MessageDigest.isEqual(proof.toByteArray(), IntentProof.of(context).toByteArray())
}

fun Intent.threadAccount(context: Context): String? =
    getStringExtra(EXTRA_ACCOUNT_ID)?.takeIf { it.isNotEmpty() && isForgelines(context) }
