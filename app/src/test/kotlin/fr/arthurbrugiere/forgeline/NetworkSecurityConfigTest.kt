package fr.arthurbrugiere.forgeline

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Which certificate authorities each server is trusted with. A self-hosted forge may sit behind one the person
 * installed; the public forges never do, so there an installed authority could only read the tokens sent to them.
 */
class NetworkSecurityConfigTest {
    private val config = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/res/xml/network_security_config.xml")).documentElement

    @Test
    fun the_public_forges_trust_the_phones_authorities_alone() {
        val hosts = listOf(
            ForgeInstance.GitHub, ForgeInstance.Codeberg, ForgeInstance.GitLab,
            ForgeInstance.Gitea, ForgeInstance.Tangled, ForgeInstance.SourceHut,
        ).map { it.host } + listOf(
            "api.github.com", "raw.githubusercontent.com", "avatars.githubusercontent.com",
            "api.tangled.org", "bsky.social", "morel.us-east.host.bsky.network", "public.api.bsky.app", "plc.directory",
            "todo.sr.ht", "meta.sr.ht", "builds.sr.ht",
        )
        for (host in hosts) {
            assertWithMessage("authorities trusted for $host").that(anchorsFor(host)).containsExactly("system")
        }
    }

    @Test
    fun a_self_hosted_forge_may_sit_behind_an_installed_authority() {
        assertThat(anchorsFor("git.example.org")).containsExactly("system", "user")
    }

    @Test
    fun cleartext_stays_off_everywhere() {
        val configs = config.elements("base-config") + config.elements("domain-config")
        assertThat(configs.map { it.getAttribute("cleartextTrafficPermitted") }.toSet()).containsExactly("false")
    }

    /** The authorities [host] is trusted with: those of the domain-config naming it, else the base-config's. */
    private fun anchorsFor(host: String): List<String> {
        val domain = config.elements("domain-config").firstOrNull { domainConfig ->
            domainConfig.elements("domain").any { domain ->
                val name = domain.textContent.trim()
                host == name || (domain.getAttribute("includeSubdomains") == "true" && host.endsWith(".$name"))
            }
        }
        return (domain ?: config.elements("base-config").single()).elements("trust-anchors").single()
            .elements("certificates").map { it.getAttribute("src") }
    }

    private fun Element.elements(tag: String): List<Element> =
        (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == tag }
}
