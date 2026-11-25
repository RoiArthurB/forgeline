package fr.arthurbrugiere.forgeline.notifications

import android.content.Context
import android.content.Intent
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** The proof a notification's or widget row's tap carries that Forgeline made it. */
const val EXTRA_PROOF = "fr.arthurbrugiere.forgeline.PROOF"

/**
 * A secret of this install, kept where only Forgeline reads it. The app opens links from any app (it is how a
 * github.com link lands in it), so what an opened link says beyond its address (whose thread it is, and that opening
 * it reads it) is only taken from an intent that carries this: another app could otherwise act on the person's account
 * (read their threads on the forge, change which account acts) by sending a link with the same extras.
 */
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

/** [this], proven to be Forgeline's own. */
fun Intent.withProof(context: Context): Intent = putExtra(EXTRA_PROOF, IntentProof.of(context))

/** Whether Forgeline made [this]: another app's intent, however like one of its own, isn't. */
fun Intent.isForgelines(context: Context): Boolean {
    val proof = getStringExtra(EXTRA_PROOF) ?: return false
    return MessageDigest.isEqual(proof.toByteArray(), IntentProof.of(context).toByteArray())
}

/** The account a notification's or widget row's thread came to, which then answers it; null for any other intent. */
fun Intent.threadAccount(context: Context): String? =
    getStringExtra(EXTRA_ACCOUNT_ID)?.takeIf { it.isNotEmpty() && isForgelines(context) }
