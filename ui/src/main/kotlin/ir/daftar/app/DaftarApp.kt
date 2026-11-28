package ir.daftar.app

import android.app.Application
import ir.daftar.ingest.IngestModule
import ir.daftar.ingest.MaintenanceWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DaftarApp : Application() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            runCatching { IngestModule.notifier(this@DaftarApp).ensureChannels() }
            runCatching { IngestModule.ledger(this@DaftarApp).ensureSeeded() }
            runCatching { MaintenanceWorker.schedule(this@DaftarApp) }
        }
    }
}
