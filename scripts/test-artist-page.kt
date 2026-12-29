package ir.nava.music

fun main() {
    var n = 0
    fun verify(value: Boolean, label: String) { check(value) { label }; n++ }
    val detail = "https://music.apple.com/us/album/demo/123?i=456"
    val image = "https://is1-ssl.mzstatic.com/image/thumb/Music/example/100x100bb.jpg"
    val portrait = "https://cdn-images.dzcdn.net/images/artist/0123456789abcdef0123456789abcdef/250x250-000000-80-0-0.jpg"
    val big = portrait.replace("250x250","500x500")
    verify(ArtistCatalog.officialUrl(detail) == detail,"Apple detail accepted")
    verify(ArtistCatalog.officialUrl("https://music.apple.com.evil.test/us/album/demo/123") == null,"lookalike host rejected")
    verify(ArtistCatalog.officialUrl("https://music.apple.com/us/preview/demo/123") == null,"non-detail path rejected")
    verify(ArtistCatalog.officialUrl("https://audio-ssl.itunes.apple.com/demo.m4a") == null,"audio URL rejected")
    verify(ArtistCatalog.imageUrl(image) == image,"artwork URL accepted")
    verify(ArtistCatalog.imageUrl(image.replace("https:","http:")) == null,"non-TLS image rejected")
    verify(ArtistCatalog.imageUrl(image + "?next=audio") == null,"image query rejected")
    val parsed = ArtistCatalog.parse("""{"results":[
        {"kind":"song","trackName":"Example Record","artistName":"جی‌دال","trackViewUrl":"$detail","artworkUrl100":"$image","previewUrl":"https://example.invalid/fake.m4a"},
        {"kind":"song","trackName":"Example Record (Single)","artistName":"Gdaal","trackViewUrl":"https://example.invalid/other"},
        {"kind":"song","trackName":"Unrelated","artistName":"Unknown Demo","trackViewUrl":"$detail"},
        {"kind":"music-video","trackName":"Video","artistName":"Gdaal","trackViewUrl":"$detail"},
        {"kind":"song","trackName":"Other","artistName":"Gdaal","trackViewUrl":"https://audio-ssl.itunes.apple.com/not-a-detail.m4a"}]}""","Gdaal")
    verify(parsed.size == 2,"artist, kind and duplicate title filtering")
    verify(parsed[0].officialUrl == detail && parsed[0].artworkUrl == image,"verified detail and art preserved")
    verify(parsed[1].officialUrl == null,"stream URI cannot become a page link")
    verify(ArtistCatalogSong::class.java.declaredFields.none { it.name.contains("preview",true) || it.name == "uri" },"no stream field in catalog model")
    val match = """{"data":[{"id":1,"name":"Gdaal","picture_medium":"$portrait","picture_big":"$big"}]}"""
    verify(ArtistPortraits.selectPicture(match,"جی‌دال").first() == portrait,"exact alias portrait match")
    verify(ArtistPortraits.selectPicture(match,"Someone Else").isEmpty(),"unrelated portrait rejected")
    val ambiguous = """{"data":[{"id":1,"name":"Gdaal","picture_medium":"$portrait"},{"id":2,"name":"Gdaal","picture_medium":"$portrait"}]}"""
    verify(ArtistPortraits.selectPicture(ambiguous,"Gdaal").isEmpty(),"ambiguous exact matches rejected")
    ArtistPortraits.remember("Gdaal",listOf(portrait,"",big))
    verify(ArtistPortraits.picture("جی‌دال") == portrait && ArtistPortraits.picture("Gdaal",true) == big,"same artist hero image and thumbnail")
    val liked = ArtistLikes.updateNames(emptyList(),"جی‌دال")
    verify(liked == listOf("جی‌دال"),"favorite added")
    verify(ArtistLikes.updateNames(liked,"Gdaal").isEmpty(),"alias toggles same favorite")
    verify(ArtistLikes.updateNames(liked,"Big Shaggy") == listOf("Big Shaggy","جی‌دال"),"recent likes first")
    verify(ArtistLikes.updateNames(liked,"Gdaal & Big Shaggy") == liked,"ambiguous artist favorite refused")
    println("PASS: $n artist-page metadata, portrait and like assertions")
}
