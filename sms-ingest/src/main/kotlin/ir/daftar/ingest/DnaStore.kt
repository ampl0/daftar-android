package ir.daftar.ingest

import android.content.Context
import ir.daftar.parser.DnaClusterer
import java.io.File

/**
 * Keeps the on-device DNA learner across app runs.
 *
 * The clusterer is a compact text blob (see [DnaClusterer.serialize]); we store it in
 * the app's private files dir. Learning accumulates as messages are ingested, so a
 * bank we have only seen a few times eventually becomes extractable automatically.
 * Nothing here leaves the device.
 */
object DnaStore {

    private const val FILE = "dna_clusters.txt"
    private const val MAX_BYTES = 256 * 1024

    @Volatile
    private var cached: DnaClusterer? = null

    @Synchronized
    fun get(context: Context): DnaClusterer {
        cached?.let { return it }
        val clusterer = DnaClusterer()
        runCatching {
            val f = File(context.filesDir, FILE)
            if (f.exists() && f.length() <= MAX_BYTES) clusterer.loadFrom(f.readText())
        }
        cached = clusterer
        return clusterer
    }

    /** Persists the current cluster state. Safe to call often; cheap for small blobs. */
    @Synchronized
    fun persist(context: Context) {
        val clusterer = cached ?: return
        runCatching {
            val text = clusterer.serialize()
            if (text.length <= MAX_BYTES) {
                File(context.filesDir, FILE).writeText(text)
            }
        }
    }

    /** Forgets everything learned (used by "delete all data"). */
    @Synchronized
    fun clear(context: Context) {
        cached = null
        runCatching { File(context.filesDir, FILE).delete() }
    }
}
