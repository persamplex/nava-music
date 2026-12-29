package ir.nava.music

fun main() {
    val artists = BrowseRanking.artists(listOf("Gdaal"), listOf("Big Shaggy", "بیگ شگی"),
        listOf("Hoomaan & Koorosh"), listOf("Yas"), listOf("Yas", "Sorena", "Sorena", "نامشخص", "New Artist"))
    check(artists.first() == "Gdaal")
    check(artists[1] == "Big Shaggy")
    check(artists.count { ArtistNames.primary(it) == ArtistNames.primary("بیگ شگی") } == 1)
    check("Hoomaan" in artists && "Koorosh" in artists)
    check(artists.indexOf("Sorena") < artists.indexOf("New Artist"))
    check(artists.none { it == "نامشخص" })
    check(artists.size == 7)
    val labels = BrowseRanking.rankedLabels(listOf("راک", "پاپ", "جاز", "نامشخص"),
        listOf("راک", "راک", "کلاسیک"),listOf("پاپ" to .7,"جاز" to .2))
    check(labels.take(2) == listOf("پاپ","جاز"))
    check(labels.indexOf("راک") < labels.indexOf("کلاسیک"))
    check(labels.toSet() == setOf("راک","پاپ","جاز","کلاسیک"))
    println("PASS: 10 browse ranking checks")
}
