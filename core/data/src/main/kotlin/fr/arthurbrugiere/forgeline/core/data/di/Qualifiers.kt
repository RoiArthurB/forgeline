package fr.arthurbrugiere.forgeline.core.data.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SettingsDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AccountsDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DraftsDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Computation

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class JobLogCache

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DiskIo

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CollectionsBackupFile
