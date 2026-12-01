package com.ahu.ahutong.data.express

import android.app.Notification
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * 通知监听：短信 App 的每条通知都交给同一个解析器。
 *
 * 这是跨 ROM 的主路径——它由系统绑定，进程被清理后系统会重新绑定，
 * 不像短信广播那样在应用被冻结时直接停止投递。和短信广播重复到达的短信由 Store 去重。
 */
class ExpressNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val notification = sbn.notification ?: return
        if (sbn.isOngoing || notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val defaultSms = Telephony.Sms.getDefaultSmsPackage(this)
        val isSms = notification.category == Notification.CATEGORY_MESSAGE || sbn.packageName == defaultSms
        if (!isSms) return

        val parts = ExpressNotificationText.extract(notification)
        if (parts.body.isBlank()) return

        val receivedAt = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis()
        runCatching {
            val rules = ExpressRules.load(this)
            val added = ExpressStore.add(
                ExpressSmsParser.parse(rules, parts.title, parts.body, receivedAt),
                receivedAt,
                rules.dedupeWindowMs,
            )
            if (added > 0) ExpressInbox.notifyChanged()
        }
    }

    override fun onListenerConnected() {
        ExpressInbox.notifyChanged()
    }
}

/** 把通知拆成「标题 + 正文」的纯函数，便于单测。 */
object ExpressNotificationText {
    data class Parts(val title: String, val body: String)

    fun extract(notification: Notification): Parts {
        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val lines = listOf(
            extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
        ).mapNotNull { it?.takeIf(String::isNotBlank) }.distinct()
        return Parts(title = title.trim(), body = lines.joinToString("\n"))
    }
}
