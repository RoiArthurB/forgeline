package fr.arthurbrugiere.forgeline.notifications

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NotificationReason
import fr.arthurbrugiere.forgeline.core.model.SubjectType
import fr.arthurbrugiere.forgeline.core.testing.notificationThread
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SystemInboxNotifierTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val notifier = SystemInboxNotifier(context)

    @Test
    fun reasons_map_to_channels_by_urgency() {
        assertThat(InboxChannel.forReason(NotificationReason.MENTION)).isEqualTo(InboxChannel.DIRECT)
        assertThat(InboxChannel.forReason(NotificationReason.REVIEW_REQUESTED)).isEqualTo(InboxChannel.DIRECT)
        assertThat(InboxChannel.forReason(NotificationReason.ASSIGN)).isEqualTo(InboxChannel.DIRECT)
        assertThat(InboxChannel.forReason(NotificationReason.COMMENT)).isEqualTo(InboxChannel.PARTICIPATING)
        assertThat(InboxChannel.forReason(NotificationReason.SUBSCRIBED)).isEqualTo(InboxChannel.WATCHING)
        assertThat(InboxChannel.forReason(NotificationReason.CI_ACTIVITY)).isEqualTo(InboxChannel.CI)
        assertThat(InboxChannel.forReason(NotificationReason.SECURITY_ALERT)).isEqualTo(InboxChannel.SECURITY)
    }

    @Test
    fun threads_link_to_their_page_so_the_app_can_open_them() {
        assertThat(inboxLink(notificationThread("42", repo = "acme/rocket"))).isEqualTo("https://github.com/acme/rocket/issues/42")
        assertThat(inboxLink(notificationThread("43", repo = "acme/rocket", type = SubjectType.PULL_REQUEST)))
            .isEqualTo("https://github.com/acme/rocket/pull/43")
        assertThat(inboxLink(notificationThread("9", repo = "octo/tools", type = SubjectType.RELEASE, number = null)))
            .isEqualTo("https://github.com/octo/tools")
        // Tapped, a discussion's notification opens the discussion, not its repository.
        assertThat(inboxLink(notificationThread("6", repo = "acme/rocket", type = SubjectType.DISCUSSION)))
            .isEqualTo("https://github.com/acme/rocket/discussions/6")
    }

    @Test
    fun posts_one_notification_per_thread_on_its_channel() {
        notifier.show(
            listOf(
                notificationThread("42", repo = "acme/rocket", title = "Launch fails", reason = NotificationReason.MENTION),
                notificationThread("7", repo = "octo/tools", title = "CI run", reason = NotificationReason.CI_ACTIVITY),
            ),
        )

        val posted = shadowOf(manager).allNotifications
        assertThat(posted.map { it.channelId }).containsAtLeast(InboxChannel.DIRECT.id, InboxChannel.CI.id)
        val mention = posted.single { it.channelId == InboxChannel.DIRECT.id }
        assertThat(mention.extras.getString("android.title")).isEqualTo("acme/rocket")
        assertThat(mention.extras.getCharSequence("android.text").toString()).isEqualTo("Launch fails")
        val tap = shadowOf(mention.contentIntent).savedIntent
        assertThat(tap.dataString).isEqualTo("https://github.com/acme/rocket/issues/42")
        assertThat(tap.component?.className).isEqualTo("fr.arthurbrugiere.forgeline.MainActivity")
    }

    @Test
    fun every_channel_is_registered() {
        notifier.show(emptyList())

        assertThat(manager.notificationChannels.map { it.id }).containsAtLeastElementsIn(InboxChannel.entries.map { it.id })
    }

    @Test
    fun nothing_is_posted_when_notifications_are_blocked() {
        shadowOf(manager).setNotificationsEnabled(false)

        notifier.show(listOf(notificationThread("42")))

        assertThat(shadowOf(manager).allNotifications).isEmpty()
    }

    @Test
    fun a_codeberg_thread_names_its_forge_and_links_to_codeberg() {
        val codeberg = notificationThread("7", repo = "forgejo/forgejo", title = "Fix the retries", type = SubjectType.PULL_REQUEST)
            .let { it.copy(repo = it.repo.copy(forge = ForgeInstance.Codeberg), accountId = "forgejo:codeberg.org:me") }
        val github = notificationThread("7", repo = "forgejo/forgejo", title = "Same id on GitHub").copy(accountId = "github:github.com:me")

        notifier.show(listOf(codeberg, github))

        // The same thread id on two forges is two notifications.
        val posted = shadowOf(manager).allNotifications
        assertThat(posted).hasSize(2)
        val onCodeberg = posted.single { it.extras.getCharSequence("android.text").toString() == "Fix the retries" }
        assertThat(onCodeberg.extras.getCharSequence("android.subText").toString()).isEqualTo("Codeberg")
        assertThat(shadowOf(onCodeberg.contentIntent).savedIntent.dataString).isEqualTo("https://codeberg.org/forgejo/forgejo/pulls/7")
        assertThat(posted.single { it != onCodeberg }.extras.getCharSequence("android.subText")).isNull()
    }

    @Test
    fun large_batch_of_notifications_posts_all_with_unique_ids() {
        val threads = (1..50).map { i ->
            notificationThread(
                id = "$i",
                repo = "octo/repo_${i % 5}",
                title = "Notification number $i",
                reason = NotificationReason.entries[i % NotificationReason.entries.size],
            )
        }

        notifier.show(threads)

        val posted = shadowOf(manager).allNotifications
        assertThat(posted).hasSize(50)
    }

    @Test
    fun updating_existing_notifications_uses_stable_ids_without_duplicates() {
        val initialThreads = (1..10).map { i ->
            notificationThread(
                id = "$i",
                repo = "octo/repo",
                title = "Initial title $i",
            )
        }
        notifier.show(initialThreads)
        assertThat(shadowOf(manager).allNotifications).hasSize(10)

        // Resync with updated titles for the same threads
        val updatedThreads = (1..10).map { i ->
            notificationThread(
                id = "$i",
                repo = "octo/repo",
                title = "Updated title $i",
            )
        }
        notifier.show(updatedThreads)

        val posted = shadowOf(manager).allNotifications
        assertThat(posted).hasSize(10)
        assertThat(posted.map { it.extras.getCharSequence("android.text").toString() })
            .containsExactlyElementsIn((1..10).map { "Updated title $it" })
    }

    @Test
    fun channel_registration_is_idempotent_across_repeated_shows() {
        repeat(5) {
            notifier.show(listOf(notificationThread("1")))
        }

        val channelIds = manager.notificationChannels.map { it.id }
        assertThat(channelIds).containsNoDuplicates()
        assertThat(channelIds).containsAtLeastElementsIn(InboxChannel.entries.map { it.id })
    }

    @Test
    fun a_tap_carries_when_the_thread_was_last_read() {
        val lastRead = java.time.Instant.parse("2026-09-26T18:00:00Z")
        notifier.show(listOf(notificationThread("42", repo = "acme/rocket", title = "Launch fails").copy(unread = true, lastReadAt = lastRead)))

        val tap = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent
        assertThat(tap.getBooleanExtra(EXTRA_UNREAD, false)).isTrue()
        assertThat(tap.getLongExtra(EXTRA_LAST_READ_AT, -1)).isEqualTo(lastRead.toEpochMilli())
    }

    @Test
    fun a_tap_names_its_thread_so_opening_it_reads_it() {
        notifier.show(listOf(notificationThread("42", repo = "acme/rocket", title = "Launch fails").copy(unread = true, accountId = "github:github.com:me")))

        val tap = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent

        assertThat(tap.unreadThreadOpened(context)).isEqualTo("github:github.com:me" to "42")
        assertThat(tap.threadAccount(context)).isEqualTo("github:github.com:me")
    }

    @Test
    fun another_app_s_look_alike_of_a_tap_opens_its_page_and_nothing_more() {
        notifier.show(listOf(notificationThread("42", repo = "acme/rocket", title = "Launch fails").copy(unread = true, accountId = "github:github.com:me")))
        val tap = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent

        // What another app can send: the same link and extras, without the proof or with one it made up.
        val lookAlike = Intent(tap).apply { removeExtra(EXTRA_PROOF) }
        val forged = Intent(lookAlike).putExtra(EXTRA_PROOF, "guessed")

        for (intent in listOf(lookAlike, forged)) {
            assertThat(intent.unreadThreadOpened(context)).isNull()
            assertThat(intent.threadAccount(context)).isNull()
        }
    }

    @Test
    fun a_thread_already_read_is_not_read_again_when_opened() {
        notifier.show(listOf(notificationThread("42", repo = "acme/rocket", title = "Launch fails").copy(unread = false, accountId = "github:github.com:me")))

        val tap = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent

        assertThat(tap.unreadThreadOpened(context)).isNull()
    }

    @Test
    fun a_thread_never_read_carries_no_time() {
        notifier.show(listOf(notificationThread("42", repo = "acme/rocket", title = "Launch fails").copy(unread = true)))

        val tap = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent
        assertThat(tap.getBooleanExtra(EXTRA_UNREAD, false)).isTrue()
        assertThat(tap.hasExtra(EXTRA_LAST_READ_AT)).isFalse()
    }

    @Test
    fun an_unread_thread_can_be_marked_read_or_done_from_its_notification() {
        notifier.show(listOf(notificationThread("42", repo = "acme/rocket").copy(unread = true, accountId = "github:github.com:me")))

        val actions = shadowOf(manager).allNotifications.single().actions
        assertThat(actions.map { it.title.toString() }).containsExactly("Mark as read", "Done").inOrder()
        val done = shadowOf(actions[1].actionIntent).savedIntent
        assertThat(done.action).isEqualTo(ACTION_MARK_DONE)
        assertThat(done.component?.className).isEqualTo(InboxActionReceiver::class.java.name)
        assertThat(done.getStringExtra(EXTRA_ACCOUNT_ID)).isEqualTo("github:github.com:me")
        assertThat(done.getStringExtra(EXTRA_THREAD_ID)).isEqualTo("42")
    }

    @Test
    fun settings_can_add_unsubscribe_or_take_the_other_buttons_away() {
        val all = fr.arthurbrugiere.forgeline.core.model.NotificationButton.entries.toSet()
        notifier.show(listOf(notificationThread("42").copy(unread = true, accountId = "github:github.com:me")), buttons = all)

        val actions = shadowOf(manager).allNotifications.single().actions
        assertThat(actions.map { it.title.toString() }).containsExactly("Mark as read", "Done", "Unsubscribe").inOrder()
        val unsubscribe = shadowOf(actions[2].actionIntent).savedIntent
        assertThat(unsubscribe.action).isEqualTo(ACTION_UNSUBSCRIBE)
        assertThat(unsubscribe.getStringExtra(EXTRA_THREAD_ID)).isEqualTo("42")

        manager.cancelAll()
        notifier.show(listOf(notificationThread("43").copy(unread = true)), buttons = setOf(fr.arthurbrugiere.forgeline.core.model.NotificationButton.UNSUBSCRIBE))
        assertThat(shadowOf(manager).allNotifications.single().actions.map { it.title.toString() }).containsExactly("Unsubscribe")
    }

    @Test
    fun a_read_thread_offers_done_alone() {
        notifier.show(listOf(notificationThread("42").copy(unread = false)))

        assertThat(shadowOf(manager).allNotifications.single().actions.map { it.title.toString() }).containsExactly("Done")
    }

    @Test
    fun a_notification_s_button_tells_the_forge() = kotlinx.coroutines.test.runTest {
        val inbox = fr.arthurbrugiere.forgeline.core.testing.FakeInboxRepository()

        inbox.actOnNotification(fr.arthurbrugiere.forgeline.core.model.InboxAction.DONE, "github:github.com:me", "42")
        inbox.actOnNotification(fr.arthurbrugiere.forgeline.core.model.InboxAction.READ, "github:github.com:me", "43")
        inbox.actOnNotification(fr.arthurbrugiere.forgeline.core.model.InboxAction.UNSUBSCRIBE, "github:github.com:me", "44")

        assertThat(inbox.actions).containsExactly("done:42", "read:43", "unsubscribe:44").inOrder()
        // Answered, nothing is left waiting to be sent.
        assertThat(inbox.held).isEmpty()
    }
}
