package ir.nava.music

import java.util.concurrent.Executor

/** Accounting only: no media names, paths, URLs or bytes enter this journal. */
internal enum class TransferStage { RESERVING, ENQUEUEING, MANAGED, COMMIT, RELEASE }
internal enum class ManagedState { ACTIVE, SUCCESS, FAILED, MISSING, UNKNOWN }
internal enum class StartTransfer { QUEUED, INSUFFICIENT, UNAVAILABLE, ENQUEUE_FAILED }
internal data class TransferRecord(val id: String, val stage: TransferStage, val managerId: Long = -1)
internal data class LedgerReply(val ok: Boolean, val state: String, val error: String = "")
internal data class ManagedLookup(val known: Boolean, val managerId: Long = -1)
internal interface TransferJournal {
    fun all(): List<TransferRecord>
    fun put(record: TransferRecord): Boolean
    fun remove(id: String): Boolean
}
internal interface TransferLedger {
    fun reserve(id: String, done: (LedgerReply?) -> Unit)
    fun finish(id: String, commit: Boolean, done: (LedgerReply?) -> Unit)
}
internal interface ManagedTransferProbe {
    fun find(id: String): ManagedLookup
    fun status(managerId: Long): ManagedState
}

/** Single actor. Journal before any remote operation or enqueue; retried final
 * operations use the original ID so the server can debit at most once. */
internal class TransferCoordinator(
    private val journal: TransferJournal,
    private val ledger: TransferLedger,
    private val probe: ManagedTransferProbe,
    private val worker: Executor,
    private val newId: () -> String,
) {
    private val busy = mutableSetOf<String>()
    fun begin(enqueue: (String) -> Long, done: (StartTransfer) -> Unit) = worker.execute {
        val id = newId()
        val first = TransferRecord(id, TransferStage.RESERVING)
        if (!journal.put(first)) { done(StartTransfer.UNAVAILABLE); return@execute }
        busy += id
        ledger.reserve(id) { reply ->
            worker.execute reserved@ {
                busy -= id
                if (reply?.ok != true || reply.state != "reserved") {
                    // Even a timed-out reserve may have reached the server.
                    finish(first, false)
                    done(if (reply?.error == "insufficient_points") StartTransfer.INSUFFICIENT else StartTransfer.UNAVAILABLE)
                    return@reserved
                }
                val preparing = first.copy(stage = TransferStage.ENQUEUEING)
                if (!journal.put(preparing)) {
                    finish(first, false)
                    done(StartTransfer.UNAVAILABLE)
                    return@reserved
                }
                val managerId = runCatching { enqueue(id) }.getOrNull() ?: -1
                if (managerId > 0) {
                    val managed = preparing.copy(stage = TransferStage.MANAGED, managerId = managerId)
                    // ENQUEUEING and its opaque marker are durable if this write fails.
                    journal.put(managed)
                    done(StartTransfer.QUEUED)
                    observe(managed)
                } else {
                    // A binder error can occur after enqueue; recover before releasing.
                    val found = probe.find(id)
                    if (found.known && found.managerId > 0) {
                        val managed = preparing.copy(stage = TransferStage.MANAGED, managerId = found.managerId)
                        journal.put(managed); done(StartTransfer.QUEUED); observe(managed)
                    } else {
                        if (found.known) finish(preparing, false)
                        done(if (found.known) StartTransfer.ENQUEUE_FAILED else StartTransfer.UNAVAILABLE)
                    }
                }
            }
        }
    }

    fun reconcile() = worker.execute {
        for (record in journal.all()) {
            if (record.id in busy) continue
            when (record.stage) {
                TransferStage.RESERVING -> finish(record, false) // interrupted before enqueue
                TransferStage.ENQUEUEING -> {
                    val found = probe.find(record.id)
                    if (found.known) {
                        if (found.managerId > 0) {
                            val managed = record.copy(stage = TransferStage.MANAGED, managerId = found.managerId)
                            journal.put(managed); observe(managed)
                        } else finish(record, false)
                    }
                }
                TransferStage.MANAGED -> observe(record)
                TransferStage.COMMIT -> finish(record, true)
                TransferStage.RELEASE -> finish(record, false)
            }
        }
    }

    private fun observe(record: TransferRecord) {
        when (probe.status(record.managerId)) {
            ManagedState.SUCCESS -> finish(record, true)
            ManagedState.FAILED, ManagedState.MISSING -> finish(record, false)
            else -> Unit  // Active or unknown: never infer success.
        }
    }

    private fun finish(record: TransferRecord, commit: Boolean) {
        if (record.id in busy) return
        val pending = record.copy(stage = if (commit) TransferStage.COMMIT else TransferStage.RELEASE)
        if (!journal.put(pending)) return
        busy += record.id
        ledger.finish(record.id, commit) { reply ->
            worker.execute {
                busy -= record.id
                // Retain and retry unknown transport outcomes. Server final states
                // are authoritative and cannot be changed by another observation.
                if (reply != null && (reply.state in setOf("committed", "released", "expired"))) {
                    journal.remove(record.id)
                } else if (commit && (reply?.error == "insufficient_points" || reply?.state == "not_reserved")) {
                    finish(pending, false)
                }
            }
        }
    }
}
