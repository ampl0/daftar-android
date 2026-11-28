package ir.daftar.core.model

import java.time.ZoneId

/**
 * SMS timestamps written by Iranian banks are Iran local time. Parsing uses this
 * zone by default instead of the device zone, so a phone set to another time zone
 * still reads the message correctly. Users can override it in settings.
 */
object Zones {
    val IRAN: ZoneId = ZoneId.of("Asia/Tehran")

    fun resolve(id: String?): ZoneId = when (id) {
        null, "", "iran" -> IRAN
        else -> runCatching { ZoneId.of(id) }.getOrDefault(IRAN)
    }
}
