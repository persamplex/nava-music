package ir.nava.music

fun main() {
    fun t(artist:String,title:String="Fixture Tune") = Track(1,title,artist,"",30000,0,0,0,"content://fixture",false)
    val track=t("Sijal, Sami Beigi & Behzad Leito")
    check(ArtistNames.accepts(track,"Behzad Leito & Sijal & Sami Beigi - Fixture Tune.mp3"))
    check(ArtistNames.accepts(track,"Fixture Tune - Sami Beigi & Behzad Leito & Sijal.mp3"))
    check(ArtistNames.accepts(track,"سیجل، سامی بیگی و بهزاد لیتو - Fixture Tune.mp3"))
    check(ArtistNames.accepts(track,"Sijal - Sami Beigi - Behzad Leito - Fixture Tune.mp3"))
    check(ArtistNames.accepts(track,"Sijal - Fixture Tune (feat. Sami Beigi & Behzad Leito).mp3"))
    check(!ArtistNames.accepts(track,"Sijal - Fixture Tune.mp3"))
    check(!ArtistNames.accepts(track,"Other Artist - Fixture Tune.mp3"))
    check(!ArtistNames.accepts(track,"Sijal & Sami Beigi & Behzad Leito - Fixture Tune (Remix).mp3"))
    check(!ArtistNames.accepts(track,"Sijal & Other Artist & Behzad Leito - Fixture Tune.mp3"))
    check(ArtistNames.accepts(track,"Sijal - Fixture Tune.mp3","Sijal & Behzad Leito & Sami Beigi - Fixture Tune"))
    check(!ArtistNames.accepts(track,"Other Artist - Fixture Tune.mp3","Sijal & Behzad Leito & Sami Beigi - Fixture Tune"))
    check(!ArtistNames.accepts(track,"Sijal - Fixture Tune (Live).mp3","Sijal & Behzad Leito & Sami Beigi - Fixture Tune"))
    check(ArtistNames.accepts(t("Yas"),"Yas - Fixture Tune.mp3"))
    check(!ArtistNames.accepts(t("Yas"),"Another Artist - Fixture Tune.mp3"))
    check(!ArtistNames.accepts(t("نامشخص"),"Yas - Fixture Tune.mp3"))
    println("PASS: 15 collaborative identity cases")
}
