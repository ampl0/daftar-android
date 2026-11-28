package ir.daftar.ingest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import ir.daftar.parser.SmsInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * New SMS arrives here. The message is only kept when its sender was enabled by the
 * user; everything else is just counted for the "choose senders" screen.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val coordinator = IngestModule.coordinator(appContext)
                val grouped = messages.groupBy { it.originatingAddress.orEmpty() }
                for ((address, parts) in grouped) {
                    if (address.isBlank()) continue
                    val body = parts.joinToString(separator = "") { it.messageBody.orEmpty() }
                    if (body.isBlank()) continue
                    val timestamp = parts.minOfOrNull { it.timestampMillis } ?: System.currentTimeMillis()
                    val subscriptionId = intent.getIntExtra("subscription", -1).takeIf { it >= 0 }
                    coordinator.ingest(
                        input = SmsInput(
                            id = "live-$timestamp-${address.hashCode()}",
                            address = address,
                            body = body,
                            receivedAt = Instant.ofEpochMilli(timestamp),
                            subscriptionId = subscriptionId,
                        ),
                        providerId = "$address@$timestamp",
                    )
                }
            } catch (t: Throwable) {
                Log.w("SmsReceiver", "ingest failed: ${t.javaClass.simpleName}")
            } finally {
                pending.finish()
            }
        }
    }
}
