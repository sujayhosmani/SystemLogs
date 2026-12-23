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

        // Respect the Messages feature flag (super admin / device toggle).
        if (!com.systemlogs.tracker.util.PreferenceManager(context).isSmsEnabled) return

        val db = AppDatabase.getInstance(context)
        val smsDao = db.smsDao()

        // Multipart SMS arrive as several PDUs for the same message: concatenate the body parts but
        // key the row on (sender, timestamp) of the FIRST part, so it matches exactly what
        // SmsImporter would insert reading the same message from the inbox — preventing divergent
        // duplicate rows between the live receiver and the periodic importer.
        data class Grouped(var body: StringBuilder, val timestamp: Long)
        val grouped = linkedMapOf<String, Grouped>()

        for (msg in messages) {
            val sender = msg.displayOriginatingAddress ?: "Unknown"
            val entry = grouped.getOrPut(sender) { Grouped(StringBuilder(), msg.timestampMillis) }
            entry.body.append(msg.displayMessageBody ?: "")
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                for ((sender, g) in grouped) {
                    if (smsDao.existsBySenderAndTimestamp(sender, g.timestamp) > 0) continue
                    smsDao.insert(
                        SmsEntry(sender = sender, body = g.body.toString(), timestamp = g.timestamp)
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
