package fr.arthurbrugiere.forgeline.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import fr.arthurbrugiere.forgeline.core.data.account.KeystoreTokenCipher
import fr.arthurbrugiere.forgeline.core.data.account.TokenCipher

@Module
@InstallIn(SingletonComponent::class)
abstract class TokenCipherModule {
    @Binds
    abstract fun bindTokenCipher(impl: KeystoreTokenCipher): TokenCipher
}
