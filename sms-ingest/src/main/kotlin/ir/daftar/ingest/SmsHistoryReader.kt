package ir.daftar.ingest

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony
import androidx.core.content.ContextCompat
import ir.daftar.core.model.MessageType
import ir.daftar.parser.SmsClassifier
import ir.daftar.parser.TextNormalizer
import java.time.Instant

/**
 * Reads the inbox through ContentResolver for the "import history" step. Nothing is
 * stored here; the coordinator decides what to keep.
 */
class SmsHistoryReader(private val context: Context) {

    data class SenderSummary(
        val address: String,
        val count: Int,
        val sample: String,
        val lastAt: Instant,
        val suggestedType: MessageType?,
        val suggestionConfidence: Double,
    )

    data class HistoryMessage(
        val providerId: String,
        val address: String,
        val body: String,
        val receivedAt: Instant,
        val subscriptionId: Int?,
    )

    fun hasSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /** Every sender in the inbox with a message count and an auto-detected suggestion. */
    fun readSenders(limit: Int = 4000): List<SenderSummary> {
        if (!hasSmsPermission()) return emptyList()
        val projection = arrayOf(
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
        )
        val uri: Uri = Telephony.Sms.Inbox.CONTENT_URI
        val result = mutableListOf<HistoryMessage>()
        runCatching {
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC",
            )?.use { cursor ->
                val addressIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                while (cursor.moveToNext() && result.size < limit) {
                    val address = cursor.getString(addressIdx) ?: continue
                    val body = cursor.getString(bodyIdx).orEmpty()
                    val date = cursor.getLong(dateIdx)
                    result += HistoryMessage(
                        providerId = "inbox-$date-${address.hashCode()}",
                        address = address,
                        body = body,
                        receivedAt = Instant.ofEpochMilli(date),
                        subscriptionId = null,
                    )
                }
            }
        }
        return result
            .groupBy { it.address }
            .map { (address, messages) ->
                val sample = messages.firstOrNull { (it.body.length) > 20 }?.body ?: messages.first().body
                val normalized = TextNormalizer.normalizeSingleLine(sample)
                val classified = SmsClassifier.classify(normalized)
                SenderSummary(
                    address = address,
                    count = messages.size,
                    sample = normalized.take(160),
                    lastAt = messages.maxOf { it.receivedAt },
                    suggestedType = classified.type.takeIf { it.isActionable },
                    suggestionConfidence = classified.confidence,
                )
            }
            .sortedByDescending { it.count }
    }

    fun readMessages(limit: Int = 3000, senderFilter: Set<String>? = null): List<HistoryMessage> {
        if (!hasSmsPermission()) return emptyList()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
        )
        val output = mutableListOf<HistoryMessage>()
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val addressIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                while (cursor.moveToNext() && output.size < limit) {
                    val address = cursor.getString(addressIdx) ?: continue
                    if (senderFilter != null && address !in senderFilter) continue
                    output += HistoryMessage(
                        providerId = "inbox-${cursor.getLong(idIdx)}",
                        address = address,
                        body = cursor.getString(bodyIdx).orEmpty(),
                        receivedAt = Instant.ofEpochMilli(cursor.getLong(dateIdx)),
                        subscriptionId = null,
                    )
                }
            }
        }
        return output
    }
}
