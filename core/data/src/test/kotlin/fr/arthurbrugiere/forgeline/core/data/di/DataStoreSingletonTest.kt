package fr.arthurbrugiere.forgeline.core.data.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DataStoreSingletonTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun the_settings_store_is_one_instance_per_process() {
        assertThat(DataModule.provideSettingsDataStore(context)).isSameInstanceAs(DataModule.provideSettingsDataStore(context))
    }

    @Test
    fun the_accounts_store_is_one_instance_per_process() {
        assertThat(DataModule.provideAccountsDataStore(context)).isSameInstanceAs(DataModule.provideAccountsDataStore(context))
    }
}
