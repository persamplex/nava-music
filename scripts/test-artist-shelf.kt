// Compile with the app's Kotlin classes as a friend path; no network or media.
package ir.nava.music

fun main() {
    var cases = 0
    fun checkCase(ok: Boolean, message: String) { check(ok) { message }; cases++ }
    checkCase(ArtistShelf.names("Hiphopologist (feat. Gdaal)") == listOf("Hiphopologist", "Gdaal"), "parenthetical credits")
    checkCase(ArtistShelf.names("Big Shaggy & Sepehr Khalse") == listOf("Big Shaggy", "Sepehr Khalse"), "ampersand credits")
    checkCase(ArtistShelf.names("Unknown").isEmpty() && ArtistShelf.names("نامشخص").isEmpty(), "unknown not recommended")
    checkCase(ArtistShelf.names("Hiphopologist / هیپهاپولوژیست").size == 1, "alias dedup")
    checkCase(ArtistShelf.matches("Hiphopologist (feat. Gdaal)", "جی‌دال"), "collaborator match")
    checkCase(!ArtistShelf.matches("Hiphopologist", "Gdaal"), "unrelated artist not included")
    val recommended = ArtistShelf.recommend(listOf("Yas", "یاس"), listOf("Gdaal", "Big Shaggy"),
        listOf("Big Shaggy", "Hiphopologist", "Sorena", "Amin Tijay", "Neemski", "Ho3ein", "Benny"))
    checkCase(recommended.first() == "Yas" && recommended.size == 8, "rank and bound")
    checkCase(recommended.map(ArtistNames::primary).distinct().size == recommended.size, "normalized unique names")
    checkCase(ArtistShelf.initials("Big Shaggy") == "BS", "avatar initials")
    val image = "https://cdn-images.dzcdn.net/images/artist/0123456789abcdef0123456789abcdef/250x250-000000-80-0-0.jpg"
    checkCase(ArtistPortraits.validImageUrl(image), "approved explicit portrait format")
    checkCase(!ArtistPortraits.validImageUrl(image.replace("/artist/","/cover/")), "album cover refused")
    checkCase(!ArtistPortraits.validImageUrl(image.replace("cdn-images.dzcdn.net","cdn-images.dzcdn.net.example.org")), "lookalike host refused")
    checkCase(!ArtistPortraits.validImageUrl(image.replace("https://","http://")), "non-TLS refused")
    checkCase(!ArtistPortraits.validImageUrl(image + "?next=audio.mp3"), "untrusted query refused")
    ArtistPortraits.remember("Big Shaggy", listOf(image))
    checkCase(ArtistPortraits.picture("بیگ شگی") == image, "portrait alias match")
    val before = ArtistPortraits.picture("Hiphopologist")
    ArtistPortraits.remember("Hiphopologist feat. Gdaal", listOf(image))
    checkCase(ArtistPortraits.picture("Hiphopologist") == before, "ambiguous artist refused")
    println("PASS: $cases artist shelf/portrait assertions")
}
