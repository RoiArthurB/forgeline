package fr.arthurbrugiere.forgeline.di

import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import fr.arthurbrugiere.forgeline.core.data.account.TokenCipher
import fr.arthurbrugiere.forgeline.core.data.di.TokenCipherModule

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [TokenCipherModule::class])
object PlainTokenCipherModule {
    @Provides
    fun provideTokenCipher(): TokenCipher = object : TokenCipher {
        override fun encrypt(plaintext: String) = plaintext

        override fun decrypt(ciphertext: String) = ciphertext
    }
}
