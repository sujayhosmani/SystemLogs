package com.systemlogs.tracker.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.model.SmsEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val db = AppDatabase.getInstance(context)
        val smsDao = db.smsDao()

        val grouped = mutableMapOf<String, StringBuilder>()
        var timestamp = System.currentTimeMillis()

        for (msg in messages) {
            val sender = msg.displayOriginatingAddress ?: "Unknown"
            timestamp = msg.timestampMillis
            grouped.getOrPut(sender) { StringBuilder() }.append(msg.displayMessageBody ?: "")
        }

        CoroutineScope(Dispatchers.IO).launch {
            for ((sender, body) in grouped) {
                smsDao.insert(
                    SmsEntry(
                        sender = sender,
                        body = body.toString(),
                        timestamp = timestamp
                    )
                )
            }
        }
    }
}
