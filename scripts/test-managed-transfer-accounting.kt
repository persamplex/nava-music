package ir.nava.music

import java.util.concurrent.Executor

private class Journal : TransferJournal {
    val entries=linkedMapOf<String,TransferRecord>()
    override fun all()=entries.values.toList()
    override fun put(record:TransferRecord):Boolean { entries[record.id]=record; return true }
    override fun remove(id:String)=entries.remove(id)!=null
}
private class FakeLedger(var balance:Int):TransferLedger {
    val states=mutableMapOf<String,String>(); var debits=0; var missReserve=false; var missCommit=false
    override fun reserve(id:String,done:(LedgerReply?)->Unit) {
        if(balance-states.count { it.value=="reserved" }<=0){done(LedgerReply(false,"not_reserved","insufficient_points"));return}
        states[id]="reserved"; val missing=missReserve; missReserve=false;done(if(missing)null else LedgerReply(true,"reserved"))
    }
    override fun finish(id:String,commit:Boolean,done:(LedgerReply?)->Unit) {
        if(commit && states[id]=="reserved"){ states[id]="committed";balance--;debits++ }
        if(!commit && states[id]!="committed") states[id]="released"
        if(commit&&missCommit){missCommit=false;done(null)}
        else done(LedgerReply(true,states[id] ?: "not_reserved"))
    }
}
private class Probe : ManagedTransferProbe {
    val ids=mutableMapOf<String,Long>();val statuses=mutableMapOf<Long,ManagedState>()
    override fun find(id:String)=ManagedLookup(true,ids[id] ?: -1)
    override fun status(managerId:Long)=statuses[managerId] ?: ManagedState.MISSING
}
fun main(){
    val sync=Executor { it.run() }; val store=Journal();val book=FakeLedger(2);val probe=Probe();var next=0;var enqueued=0
    fun actor()=TransferCoordinator(store,book,probe,sync,{"transfer-test-${++next}"})
    fun enqueue(marker:String):Long { val i=(++enqueued).toLong();probe.ids[marker]=i;probe.statuses[i]=ManagedState.ACTIVE;return i }
    val initial=actor()
    initial.begin(::enqueue){check(it==StartTransfer.QUEUED)}
    check(book.balance==2 && book.debits==0 && enqueued==1)
    initial.begin(::enqueue){check(it==StartTransfer.QUEUED)}
    initial.begin(::enqueue){check(it==StartTransfer.INSUFFICIENT)}
    check(enqueued==2 && book.debits==0)
    probe.statuses[1]=ManagedState.SUCCESS;book.missCommit=true
    initial.reconcile()
    check(book.balance==1 && book.debits==1 && store.all().any { it.stage==TransferStage.COMMIT })
    // Same journal and server after restart; retry committed ID, no second debit.
    val restarted=actor();restarted.reconcile();restarted.reconcile()
    check(book.debits==1 && store.all().none { it.id=="transfer-test-1" })
    probe.statuses[2]=ManagedState.FAILED; restarted.reconcile()
    check(book.balance==1 && book.debits==1 && store.all().isEmpty())
    book.missReserve=true
    restarted.begin(::enqueue){check(it==StartTransfer.UNAVAILABLE)}
    check(enqueued==2 && book.states["transfer-test-4"]=="released")
    // Crash happened after manager accepted but before recording numeric ID.
    val id="transfer-test-crash";book.states[id]="reserved"
    store.put(TransferRecord(id,TransferStage.ENQUEUEING))
    probe.ids[id]=99;probe.statuses[99]=ManagedState.SUCCESS
    actor().reconcile(); actor().reconcile()
    check(book.balance==0 && book.debits==2 && store.all().isEmpty())
    // No balance: not even the supplied enqueue callback can run.
    actor().begin(::enqueue){check(it==StartTransfer.INSUFFICIENT)}
    check(enqueued==2 && book.debits==2)
    // Cancelled/removed OS transfer releases, unavailable query does not infer.
    book.balance=1; val cancelled=actor();cancelled.begin(::enqueue){check(it==StartTransfer.QUEUED)}
    probe.statuses[3]=ManagedState.UNKNOWN;cancelled.reconcile()
    check(store.all().size==1 && book.debits==2)
    probe.statuses.remove(3);cancelled.reconcile()
    check(store.all().isEmpty() && book.balance==1 && book.debits==2)
    println("PASS: managed transfer reserve/commit/release, zero balance, retry, process restart and unknown/cancelled status")
}
