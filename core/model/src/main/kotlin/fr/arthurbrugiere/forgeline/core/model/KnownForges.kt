package fr.arthurbrugiere.forgeline.core.model

import java.util.concurrent.ConcurrentHashMap

object KnownForges {
    private val types = ConcurrentHashMap<String, ForgeType>()

    @Volatile
    private var kept: Lazy<Unit> = lazyOf(Unit)

    fun readFrom(read: () -> List<ForgeInstance>) {
        kept = lazy { read().forEach(::remember) }
    }

    fun readKept() = kept.value

    fun remember(instance: ForgeInstance) {
        val host = instance.host.lowercase()
        if (host !in KnownByName) types[host] = instance.type
    }

    fun typeOf(host: String): ForgeType? {
        readKept()
        return types[host.lowercase()]
    }

    fun all(): List<ForgeInstance> {
        readKept()
        return types.map { (host, type) -> ForgeInstance(type, host) }
    }

    fun clear() {
        types.clear()
        kept = lazyOf(Unit)
    }

    private val KnownByName = setOf(ForgeInstance.GitHub.host, ForgeInstance.GitLab.host, ForgeInstance.Codeberg.host, ForgeInstance.Gitea.host, ForgeInstance.Tangled.host, ForgeInstance.SourceHut.host)
}
