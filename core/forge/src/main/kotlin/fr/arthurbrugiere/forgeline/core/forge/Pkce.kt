package fr.arthurbrugiere.forgeline.core.forge

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class Pkce(val verifier: String, val challenge: String) {
    companion object {
        private val encoder = Base64.getUrlEncoder().withoutPadding()

        fun generate(random: SecureRandom = SecureRandom()): Pkce = of(encoder.encodeToString(ByteArray(48).also(random::nextBytes)))

        fun of(verifier: String): Pkce =
            Pkce(verifier, encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))))
    }
}
