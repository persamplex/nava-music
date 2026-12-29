package ir.nava.music

fun main() {
    val artists = listOf("Yas","Big Shaggy","Sina Derakhshandeh","Koorosh","Coldplay","Unknown Artist X")
    val evidence = listOf(
        ArtistBrowse.Evidence("Yas","رپ فارسی"),
        ArtistBrowse.Evidence("یاس","رپ فارسی"),
        ArtistBrowse.Evidence("Yas","راک"),
        ArtistBrowse.Evidence("بیگ شگی & Koorosh","رپ فارسی"),
        ArtistBrowse.Evidence("Big Shaggy","پاپ فارسی"),
        ArtistBrowse.Evidence("Coldplay","نامشخص"),
        ArtistBrowse.Evidence("Unknown Artist X","نامشخص")
    )
    val kb = mapOf("Yas" to "راک","Big Shaggy" to "رپ فارسی",
        "Sina Derakhshandeh" to "پاپ فارسی","Coldplay" to "راک خارجی")
    val entries = ArtistBrowse.index(artists,evidence) { kb[it] ?: "نامشخص" }
    check(entries.map { it.name } == artists)
    check(entries[0].genre == "رپ فارسی") // actual local majority wins over KB
    check(entries[1].genre == "رپ فارسی") // known KB breaks local tie
    check(entries[2].genre == "پاپ فارسی") // fallback only without local tagged evidence
    check(entries[3].genre == "رپ فارسی") // collaborator credit
    check(entries[4].genre == "راک خارجی") // ignore unknown evidence, use KB
    check(entries[5].genre.isBlank())
    check(ArtistBrowse.filter(entries,"بیگ شگی","").single().name == "Big Shaggy")
    check(ArtistBrowse.filter(entries,"بیگ","").single().name == "Big Shaggy")
    check(ArtistBrowse.filter(entries," BIG SHAGGY ","").single().name == "Big Shaggy")
    check(ArtistBrowse.filter(entries,"سينا","").single().name == "Sina Derakhshandeh")
    check(ArtistBrowse.filter(entries,"yas","رپ فارسی").single().name == "Yas")
    check(ArtistBrowse.filter(entries,"yas","پاپ فارسی").isEmpty())
    check(ArtistBrowse.filter(entries,"","رپ فارسی").map { it.name } == listOf("Yas","Big Shaggy","Koorosh"))
    check(ArtistBrowse.filter(entries,"unknownar","").single().name == "Unknown Artist X")
    check(ArtistBrowse.filter(entries,"unrelated","").isEmpty())
    check(ArtistBrowse.filter(entries,"","").map { it.name } == artists)
    val genres = ArtistBrowse.genres(entries,listOf("پاپ فارسی" to 0.8,"جاز" to 1.0))
    check(genres == listOf("پاپ فارسی","رپ فارسی","راک خارجی"))
    check(ArtistNames.catalogNames("Big Shaggy") == listOf("Big Shaggy"))
    check(ArtistNames.catalogNames("بیگ شگی") == listOf("Big Shaggy","بیگ شگی"))
    check(ArtistNames.portraitCatalogNames("Big Shaggy").take(2) == listOf("Big Shaggy","بیگ شگی"))
    println("PASS: 21 artist browse checks")
}
