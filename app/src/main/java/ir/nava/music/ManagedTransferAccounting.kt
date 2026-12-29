package ir.nava.music

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Adapter for the existing generic OS-managed transfer lifecycle. This class
 * knows only an opaque accounting ID and DownloadManager's numeric ID/status. */
internal object ManagedTransferAccounting {
    private const val MARKER = "Nava transfer "
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var coordinator: TransferCoordinator? = null
    fun marker(id: String) = MARKER + id

    private fun get(context: Context): TransferCoordinator = synchronized(this) {
        coordinator?.let { return@synchronized it }
        val app = context.applicationContext
        val store = app.getSharedPreferences("nava_transfer_accounting", Context.MODE_PRIVATE)
        val journal = object : TransferJournal {
            override fun all(): List<TransferRecord> = store.all.mapNotNull { (id,value) ->
                val parts = (value as? String)?.split(':') ?: return@mapNotNull null
                if (!id.startsWith("transfer-") || parts.size != 2) return@mapNotNull null
                val stage = runCatching { TransferStage.valueOf(parts[0]) }.getOrNull() ?: return@mapNotNull null
                val managerId = parts[1].toLongOrNull() ?: return@mapNotNull null
                TransferRecord(id,stage,managerId)
            }
            override fun put(record: TransferRecord) =
                store.edit().putString(record.id, "${record.stage.name}:${record.managerId}").commit()
            override fun remove(id: String) = store.edit().remove(id).commit()
        }
        val ledger = object : TransferLedger {
            private fun TransferPointsResult?.reply() = this?.let { LedgerReply(it.ok,it.transferState,it.error) }
            override fun reserve(id: String, done: (LedgerReply?) -> Unit) =
                Points.reserveTransfer(app,id) { done(it.reply()) }
            override fun finish(id: String, commit: Boolean, done: (LedgerReply?) -> Unit) {
                if (commit) Points.commitTransfer(app,id) { done(it.reply()) }
                else Points.releaseTransfer(app,id) { done(it.reply()) }
            }
        }
        val manager = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val probe = object : ManagedTransferProbe {
            override fun find(id: String): ManagedLookup = runCatching {
                manager.query(DownloadManager.Query())?.use { cursor ->
                    val desc = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_DESCRIPTION)
                    val number = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                    while (cursor.moveToNext()) if (cursor.getString(desc) == marker(id))
                        return@use ManagedLookup(true,cursor.getLong(number))
                    ManagedLookup(true)
                } ?: ManagedLookup(false)
            }.getOrDefault(ManagedLookup(false))
            override fun status(managerId: Long): ManagedState = runCatching {
                manager.query(DownloadManager.Query().setFilterById(managerId))?.use { cursor ->
                    if (!cursor.moveToFirst()) ManagedState.MISSING
                    else when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                        DownloadManager.STATUS_SUCCESSFUL -> ManagedState.SUCCESS
                        DownloadManager.STATUS_FAILED -> ManagedState.FAILED
                        DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED -> ManagedState.ACTIVE
                        else -> ManagedState.UNKNOWN
                    }
                } ?: ManagedState.UNKNOWN
            }.getOrDefault(ManagedState.UNKNOWN)
        }
        TransferCoordinator(journal,ledger,probe,executor,Points::newTransferId).also { coordinator = it }
    }

    fun begin(context: Context, enqueue: (String) -> Long, done: (StartTransfer) -> Unit) =
        get(context).begin(enqueue,done)
    fun reconcile(context: Context) = get(context).reconcile()
}

/** Received even if the activity is closed; reconciliation verifies the actual
 * OS status, never trusts the broadcast's advertised outcome. Pending decisions
 * remain journaled if process/network interrupts the bounded receiver window. */
class ManagedTransferCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE ||
            intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID,-1) <= 0) return
        val pending = goAsync()
        try {
            ManagedTransferAccounting.reconcile(context)
        } finally {
            Handler(Looper.getMainLooper()).postDelayed({ pending.finish() },8_000)
        }
    }
}
