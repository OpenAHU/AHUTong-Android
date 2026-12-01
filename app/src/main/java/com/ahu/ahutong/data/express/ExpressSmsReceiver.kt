package com.ahu.ahutong.data.express

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/**
 * 新短信到达即解析入库。接收器只做「解析 + 落库」两件几毫秒的事，不碰网络。
 * 清单注册，应用不在前台时系统也会拉起进程投递。
 *
 */
class ExpressSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val receivedAt = System.currentTimeMillis()
        runCatching {
            val rules = ExpressRules.load(context)
            var added = 0
            messages.groupBy { it.displayOriginatingAddress.orEmpty() }.forEach { (sender, parts) ->
                val body = parts.joinToString("") { it.displayMessageBody.orEmpty() }
                added += ExpressStore.add(
                    ExpressSmsParser.parse(rules, sender, body, receivedAt),
                    receivedAt,
                    rules.dedupeWindowMs,
                )
            }
            if (added > 0) {
                ExpressInbox.notifyChanged()
            }
        }
    }
}
