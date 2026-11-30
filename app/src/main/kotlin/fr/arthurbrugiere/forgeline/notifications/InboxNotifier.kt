package fr.arthurbrugiere.forgeline.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.annotation.StringRes
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import fr.arthurbrugiere.forgeline.MainActivity
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.NotificationButton
import fr.arthurbrugiere.forgeline.core.model.NotificationReason
import fr.arthurbrugiere.forgeline.core.model.NotificationThread
import fr.arthurbrugiere.forgeline.core.model.SubjectType
import fr.arthurbrugiere.forgeline.core.model.webUrl
import javax.inject.Inject

interface InboxNotifier {
    fun show(threads: List<NotificationThread>, buttons: Set<NotificationButton> = NotificationButton.defaults)
}

enum class InboxChannel(val id: String, @param:StringRes val label: Int, val importance: Int) {
    DIRECT("inbox_direct", R.string.channel_direct, NotificationManager.IMPORTANCE_HIGH),
    PARTICIPATING("inbox_participating", R.string.channel_participating, NotificationManager.IMPORTANCE_DEFAULT),
    WATCHING("inbox_watching", R.string.channel_watching, NotificationManager.IMPORTANCE_LOW),
    CI("inbox_ci", R.string.channel_ci, NotificationManager.IMPORTANCE_LOW),
    SECURITY("inbox_security", R.string.channel_security, NotificationManager.IMPORTANCE_HIGH),
    ;

    companion object {
        fun forReason(reason: NotificationReason): InboxChannel = when (reason) {
            NotificationReason.MENTION, NotificationReason.TEAM_MENTION,
            NotificationReason.REVIEW_REQUESTED, NotificationReason.ASSIGN,
            -> DIRECT
            NotificationReason.AUTHOR, NotificationReason.COMMENT, NotificationReason.STATE_CHANGE -> PARTICIPATING
            NotificationReason.CI_ACTIVITY -> CI
            NotificationReason.SECURITY_ALERT -> SECURITY
            else -> WATCHING
        }
    }
}

const val EXTRA_UNREAD = "fr.arthurbrugiere.forgeline.UNREAD"
const val EXTRA_LAST_READ_AT = "fr.arthurbrugiere.forgeline.LAST_READ_AT"

const val NOTIFICATION_TAG = "inbox"

fun notificationId(accountId: String, threadId: String): Int = "$accountId|$threadId".hashCode()

fun inboxLink(thread: NotificationThread): String {
    val number = thread.number ?: return thread.repo.webUrl
    return when (thread.type) {
        SubjectType.ISSUE -> IssueRef(thread.repo, number).webUrl(isPullRequest = false)
        SubjectType.PULL_REQUEST -> IssueRef(thread.repo, number).webUrl(isPullRequest = true)
        SubjectType.DISCUSSION -> "${thread.repo.webUrl}/discussions/$number"
        else -> thread.repo.webUrl
    }
}

class SystemInboxNotifier @Inject constructor(@param:ApplicationContext private val context: Context) : InboxNotifier {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override fun show(threads: List<NotificationThread>, buttons: Set<NotificationButton>) {
        manager.createNotificationChannels(
            InboxChannel.entries.map { NotificationChannel(it.id, context.getString(it.label), it.importance) },
        )
        if (!manager.areNotificationsEnabled()) return
        threads.forEach { thread -> manager.notify(NOTIFICATION_TAG, notificationId(thread.accountId, thread.id), build(thread, buttons)) }
    }

    private fun build(thread: NotificationThread, buttons: Set<NotificationButton>): Notification {
        val open = Intent(Intent.ACTION_VIEW, inboxLink(thread).toUri(), context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_UNREAD, thread.unread)
            .putExtra(EXTRA_ACCOUNT_ID, thread.accountId)
            .putExtra(EXTRA_THREAD_ID, thread.id)
            .apply { thread.lastReadAt?.let { putExtra(EXTRA_LAST_READ_AT, it.toEpochMilli()) } }
            .withProof(context)
        val tap = PendingIntent.getActivity(
            context,
            thread.key.hashCode(),
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(context, InboxChannel.forReason(thread.reason).id)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(thread.repo.fullName)
            .setContentText(thread.title)
            .apply { if (thread.repo.forge != ForgeInstance.GitHub) setSubText(thread.repo.forge.displayName) }
            .setWhen(thread.updatedAt.toEpochMilli())
            .setShowWhen(true)
            .setContentIntent(tap)
            .apply {
                if (NotificationButton.MARK_READ in buttons && thread.unread) addAction(action(thread, ACTION_MARK_READ, R.string.inbox_mark_read))
                if (NotificationButton.DONE in buttons) addAction(action(thread, ACTION_MARK_DONE, R.string.inbox_mark_done))
                if (NotificationButton.UNSUBSCRIBE in buttons) addAction(action(thread, ACTION_UNSUBSCRIBE, R.string.inbox_unsubscribe))
            }
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_SOCIAL)
            .build()
    }

    private fun action(thread: NotificationThread, what: String, @StringRes label: Int): Notification.Action {
        val intent = Intent(what, null, context, InboxActionReceiver::class.java)
            .putExtra(EXTRA_ACCOUNT_ID, thread.accountId)
            .putExtra(EXTRA_THREAD_ID, thread.id)
        val pending = PendingIntent.getBroadcast(
            context,
            "$what|${thread.key}".hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_notification), context.getString(label), pending).build()
    }
}
