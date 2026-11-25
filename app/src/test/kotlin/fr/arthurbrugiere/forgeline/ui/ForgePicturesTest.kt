package fr.arthurbrugiere.forgeline.ui

import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.KnownForges
import org.junit.After
import org.junit.Test

class ForgePicturesTest {
    @After
    fun forget() = KnownForges.clear()

    @Test
    fun the_forges_own_pictures_are_told_from_other_sites() {
        KnownForges.remember(ForgeInstance(ForgeType.FORGEJO, "git.example.org"))
        mapOf(
            "https://raw.githubusercontent.com/me/app/main/shot.png" to true,
            "https://user-images.githubusercontent.com/1/shot.png" to true,
            "https://github.com/user-attachments/assets/1" to true,
            "https://codeberg.org/me/app/raw/branch/main/shot.png" to true,
            "https://gitlab.com/me/app/-/raw/main/shot.png" to true,
            "https://git.sr.ht/~me/app/blob/main/shot.png" to true,
            "https://git.example.org/me/app/raw/branch/main/shot.png" to true,
            "https://img.shields.io/badge/build-passing-green" to false,
            "https://tracker.example/pixel.gif" to false,
            "https://evilgithub.com/shot.png" to false,
            "https://github.com.evil.example/shot.png" to false,
            "data:image/png;base64,AAAA" to false,
        ).forEach { (url, own) -> assertWithMessage(url).that(isForgePicture(url)).isEqualTo(own) }
    }
}
