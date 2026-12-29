package ir.nava.music

// Metadata fixtures only; no media is retrieved or played by this check.
fun main() {
    fun track(id:Long,title:String,artist:String,uri:String) = Track(id,title,artist,"",30000,0,0,0,uri,true)
    val demo = "https://cdnt-preview.dzcdn.net/fixture"
    val cases = listOf(track(1,"Demo one","Big Shaggy",demo),
        track(2,"Demo one (Single)","بیگ شگی",demo),
        track(3,"Demo two","Gdaal & Big Shaggy","https://audio-ssl.itunes.apple.com/fixture"),
        track(4,"Other","Shaggy",demo),
        track(5,"Invalid","Big Shaggy","https://cdnt-preview.dzcdn.net.invalid/fixture"))
    val rows=ArtistCatalog.selectPreviews("بیگ شگی",cases)
    check(rows.map { it.id } == listOf(1L,3L))
    check(rows.all { it.streamOnly && it.isPreview })
    check(ArtistNames.catalogNames("بیگ شگی").first()=="Big Shaggy")
    check(ArtistNames.catalogNames("Big Shaggy")==listOf("Big Shaggy"))
    check(!ArtistCatalog.validPreviewReference("http://cdnt-preview.dzcdn.net/fixture"))
    check(!ArtistCatalog.validPreviewReference("https://evil.test/fixture"))
    println("PASS: 6 artist preview routing checks (metadata only)")
}
