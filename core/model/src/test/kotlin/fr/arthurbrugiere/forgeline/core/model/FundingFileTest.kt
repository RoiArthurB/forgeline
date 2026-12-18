package fr.arthurbrugiere.forgeline.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FundingFileTest {
    private fun urls(yaml: String) = FundingFile.parse(yaml).map { it.url }

    @Test
    fun github_s_own_example_reads_as_its_links() {
        val yaml = """
            # These are supported funding model platforms

            github: [octocat, surftocat]
            patreon: octocat
            open_collective: octo-collective
            ko_fi: # Replace with a single Ko-fi username
            tidelift: npm/octo-package
            community_bridge: # Replace with a single Community Bridge project-name
            liberapay: octo
            issuehunt: # Replace with a single IssueHunt username
            lfx_crowdfunding: octo-project
            polar: octocat
            buy_me_a_coffee: octocat
            thanks_dev: u/gh/octocat
            custom: ["https://www.paypal.me/octocat", octocat.com]
        """.trimIndent()

        assertThat(urls(yaml)).containsExactly(
            "https://github.com/sponsors/octocat",
            "https://github.com/sponsors/surftocat",
            "https://www.patreon.com/octocat",
            "https://opencollective.com/octo-collective",
            "https://tidelift.com/funding/github/npm/octo-package",
            "https://liberapay.com/octo",
            "https://crowdfunding.lfx.linuxfoundation.org/projects/octo-project",
            "https://polar.sh/octocat",
            "https://buymeacoffee.com/octocat",
            "https://thanks.dev/u/gh/octocat",
            "https://www.paypal.me/octocat",
            "https://octocat.com",
        ).inOrder()
    }

    @Test
    fun block_lists_quotes_and_case_are_understood() {
        val yaml = "GitHub:\n  - 'ada'\n  - \"bob\"\nLiberapay: \"ada\" # mine\ncustom:\n- https://example.org/donate#monthly\n"

        assertThat(urls(yaml)).containsExactly(
            "https://github.com/sponsors/ada",
            "https://github.com/sponsors/bob",
            "https://liberapay.com/ada",
            "https://example.org/donate#monthly",
        ).inOrder()
    }

    @Test
    fun unknown_platforms_empty_values_unsafe_links_and_repeats_are_left_out() {
        val yaml = """
            unknown_site: ada
            github: ~
            patreon: null
            ko_fi: "two words"
            custom: [javascript:alert(1), "ftp://files.example.org", https://ok.example.org, HTTPS://OK.example.org]
            polar: [ada, ada]
            buy_me_a_coffee:
              github: hidden
            nested:
              github: hidden
        """.trimIndent()

        assertThat(urls(yaml)).containsExactly("https://ok.example.org", "https://polar.sh/ada").inOrder()
    }

    @Test
    fun a_platform_written_twice_keeps_the_other_links() {
        val yaml = "github: ~\nliberapay: ada\ngithub: [ada]\n"

        assertThat(urls(yaml)).containsExactly("https://github.com/sponsors/ada", "https://liberapay.com/ada")
    }

    @Test
    fun any_yaml_github_accepts_reads_the_same() {
        val yaml = "{github: ada, liberapay: [\"bob\"]}\n"
        val anchored = "people: &people [ada]\ngithub: *people\npatreon: >-\n  octo\n"

        assertThat(urls(yaml)).containsExactly("https://github.com/sponsors/ada", "https://liberapay.com/bob").inOrder()
        assertThat(urls(anchored)).containsExactly("https://github.com/sponsors/ada", "https://www.patreon.com/octo").inOrder()
    }

    @Test
    fun each_link_is_named_for_its_platform_or_its_site() {
        val links = FundingFile.parse("liberapay: ada\ncustom: [https://www.example.org/give/, https://a-very-long-domain-name.example.org/some/long/path]")

        assertThat(links.map { it.label }).containsExactly("Liberapay", "example.org/give", "a-very-long-domain-name.example.org").inOrder()
        assertThat(links.first().platform).isEqualTo(FundingPlatform.LIBERAPAY)
    }

    @Test
    fun nothing_or_not_yaml_gives_no_links() {
        assertThat(FundingFile.parse("")).isEmpty()
        assertThat(FundingFile.parse("github: [ada")).isEmpty()
        assertThat(FundingFile.parse("- github")).isEmpty()
        assertThat(FundingFile.ofKeyCheck()).isTrue()
    }

    private fun FundingFile.ofKeyCheck() = FundingPlatform.ofKey(" KO_FI ") == FundingPlatform.KO_FI && FundingPlatform.ofKey("radio") == null
}
