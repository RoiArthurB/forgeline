package fr.arthurbrugiere.forgeline.signin

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.KnownForges
import javax.inject.Inject
import javax.inject.Singleton

interface ForgeHosts {
    fun load()

    fun remember(instance: ForgeInstance, oauthClientId: String? = null)

    fun oauthClientId(host: String): String
}

@Singleton
class StoredForgeHosts @Inject constructor(@ApplicationContext context: Context) : ForgeHosts {
    private val preferences by lazy { context.getSharedPreferences("forge_hosts", Context.MODE_PRIVATE) }

    override fun load() = KnownForges.readFrom {
        preferences.all.mapNotNull { (host, value) ->
            val type = ForgeType.entries.firstOrNull { it.name == (value as? String)?.substringBefore('|') } ?: return@mapNotNull null
            ForgeInstance(type, host)
        }
    }

    override fun remember(instance: ForgeInstance, oauthClientId: String?) {
        KnownForges.remember(instance)
        val clientId = oauthClientId?.trim()?.ifEmpty { null } ?: oauthClientId(instance.host)
        preferences.edit { putString(instance.host, "${instance.type.name}|$clientId") }
    }

    override fun oauthClientId(host: String): String = preferences.getString(host.lowercase(), null)?.substringAfter('|', "").orEmpty()
}
