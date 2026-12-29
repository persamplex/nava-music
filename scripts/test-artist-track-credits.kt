package ir.nava.music
fun main() {
    check(ArtistTrackCredits.names("Gdaal & Big Shaggy","Demo (feat. Hoomaan)") == listOf("Gdaal","Big Shaggy","Hoomaan"))
    check(ArtistTrackCredits.names("بیگ شگی","Demo (feat. Big Shaggy)") == listOf("بیگ شگی"))
    check(ArtistTrackCredits.names("Koorosh","Demo") == listOf("Koorosh"))
    check(ArtistTrackCredits.names("نامشخص","Demo").isEmpty())
    check(ArtistTrackCredits.names("Gdaal","Demo ft. Hoomaan - Single") == listOf("Gdaal","Hoomaan"))
    println("PASS: five artist credit checks")
}
