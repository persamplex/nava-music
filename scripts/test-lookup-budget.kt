package ir.nava.music

import java.net.SocketTimeoutException

fun main() {
    check(LocalLookupNames.cleanTitle("1234567890123-Fixture Record.mp3")=="Fixture Record")
    check(LocalLookupNames.cleanTitle("Fixture Record موزیکدل ~")=="Fixture Record")
    check(LocalLookupNames.cleanTitle("Fixture Record [musicdel.ir]")=="Fixture Record")
    check(LocalLookupNames.cleanTitle("Fixture Record (Live)")=="Fixture Record (Live)")
    check(LocalLookupNames.cleanTitle("Fixture Record Pt. 2")=="Fixture Record Pt. 2")
    check(LocalLookupNames.sameIdentity("Fixture Artist","Fixture Record","دانلود آهنگ Fixture Record از Fixture Artist"))
    check(LocalLookupNames.sameIdentity("Fixture Artist","Fixture Record","Fixture Artist - Fixture Record"))
    check(!LocalLookupNames.sameIdentity("Fixture Artist","Fixture Record","Fixture Artist Presents Fixture Record"))
    check(!LocalLookupNames.sameIdentity("Fixture Artist","Fixture Record","Other Artist - Fixture Record"))
    check(!LocalLookupNames.sameIdentity("Fixture Artist","Fixture Record","Fixture Artist - Fixture Record (Live)"))
    check(!LocalLookupNames.sameIdentity("Fixture Artist","Fixture Record","Fixture Artist & Other - Fixture Record"))
    check(!LocalLookupNames.sameIdentity("نامشخص","Fixture Record","Fixture Artist - Fixture Record"))
    check(LookupDeadline.distinctQueries(listOf("Fixture Record","Fixture-Record","Fixture Artist Fixture Record","Other"))==listOf("Fixture Record","Fixture Artist Fixture Record"))
    var time=1_000_000_000L
    val d=LookupDeadline(18_000){time}
    check(d.timeout(6000)==6000)
    time+=15_000_000_000L
    check(d.remaining()==3000L && d.timeout(6000)==3000)
    time+=3_000_000_000L
    check(runCatching { d.timeout() }.exceptionOrNull() is SocketTimeoutException)
    println("PASS: 16 conservative metadata identity, cleanup, dedup and deadline checks")
}
