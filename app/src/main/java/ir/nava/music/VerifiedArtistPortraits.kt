package ir.nava.music

/** Public image-only URLs from exact, unambiguous Deezer artist metadata,
 * verified 2026-12-29. A URL seed helps when search endpoint DNS fails;
 * images themselves are not bundled. Stale URLs can be refreshed via metadata. */
internal object VerifiedArtistPortraits {
    private val entries = mapOf(
        "Big Shaggy" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/52a3dee255927c909e68760d2e78db84/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/52a3dee255927c909e68760d2e78db84/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/52a3dee255927c909e68760d2e78db84/500x500-000000-80-0-0.jpg"
        ),
        "Poobon" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/a8e0d6f7f525f4365f8749b9ae2a6a08/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/a8e0d6f7f525f4365f8749b9ae2a6a08/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/a8e0d6f7f525f4365f8749b9ae2a6a08/500x500-000000-80-0-0.jpg"
        ),
        "Hiphopologist" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/50536ee109bda430d91dab5944c91c9d/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/50536ee109bda430d91dab5944c91c9d/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/50536ee109bda430d91dab5944c91c9d/500x500-000000-80-0-0.jpg"
        ),
        "Koorosh" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/53f6b12590429159fa06ba74613620e0/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/53f6b12590429159fa06ba74613620e0/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/53f6b12590429159fa06ba74613620e0/500x500-000000-80-0-0.jpg"
        ),
        "Sepehr Khalse" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/f52e5e83fa1d8ebe06617c73027eb613/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/f52e5e83fa1d8ebe06617c73027eb613/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/f52e5e83fa1d8ebe06617c73027eb613/500x500-000000-80-0-0.jpg"
        ),
        "Ashkan Kagan" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/75ae560d7f6a410bf437ee5c92a5c909/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/75ae560d7f6a410bf437ee5c92a5c909/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/75ae560d7f6a410bf437ee5c92a5c909/500x500-000000-80-0-0.jpg"
        ),
        "Ho3ein" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/710e29b116592877da1c6861b82cd007/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/710e29b116592877da1c6861b82cd007/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/710e29b116592877da1c6861b82cd007/500x500-000000-80-0-0.jpg"
        ),
        "021kid" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/ff6bde7193fb3f2a0e32283ad5309c09/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/ff6bde7193fb3f2a0e32283ad5309c09/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/ff6bde7193fb3f2a0e32283ad5309c09/500x500-000000-80-0-0.jpg"
        ),
        "Behzad Leito" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/17372d758331fb0e196a27671f8d95b0/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/17372d758331fb0e196a27671f8d95b0/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/17372d758331fb0e196a27671f8d95b0/500x500-000000-80-0-0.jpg"
        ),
        "Tohi" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/c3117334e4368e498ae1b396b38e2077/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/c3117334e4368e498ae1b396b38e2077/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/c3117334e4368e498ae1b396b38e2077/500x500-000000-80-0-0.jpg"
        ),
        "Arown" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/4fcd8d1ab528a92dd307126bfd5339f7/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/4fcd8d1ab528a92dd307126bfd5339f7/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/4fcd8d1ab528a92dd307126bfd5339f7/500x500-000000-80-0-0.jpg"
        ),
        "Sami Low" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/92cf6819d802bdff5c94107a8262fe7e/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/92cf6819d802bdff5c94107a8262fe7e/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/92cf6819d802bdff5c94107a8262fe7e/500x500-000000-80-0-0.jpg"
        ),
        "Arman Miladi" to listOf(
            "https://cdn-images.dzcdn.net/images/artist/a8ef33ac75b39c9f67a97bc17a2a0a99/250x250-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/a8ef33ac75b39c9f67a97bc17a2a0a99/56x56-000000-80-0-0.jpg",
            "https://cdn-images.dzcdn.net/images/artist/a8ef33ac75b39c9f67a97bc17a2a0a99/500x500-000000-80-0-0.jpg"
        ),
    ).mapKeys { ArtistNames.primary(it.key) }

    fun urls(name: String): List<String> = entries[ArtistNames.primary(name)].orEmpty()
}
