package ir.nava.music

// Standalone JVM checks (no Android/device or network needed).
fun main() {
    check(CatalogMode.saved() == CatalogMode.APPLE)
    check(CatalogMode.saved(false, false) == CatalogMode.OFF)
    check(CatalogMode.saved(false, true) == CatalogMode.OFF)
    check(CatalogMode.saved(true, false) == CatalogMode.APPLE)
    check(CatalogMode.saved(true, true) == CatalogMode.COMBINED)
    check(CatalogMode.saved(null, true) == CatalogMode.APPLE)
    fun progress(vararg counts: Pair<LookupState,Int>) = CatalogProgress.from(mapOf(*counts))
    check(progress().total == 0 && !progress().complete && progress().percent == 0)
    val mixed = progress(LookupState.FOUND to 229, LookupState.ARTIST to 50,
        LookupState.MISS to 22, LookupState.WAITING to 160, LookupState.SEARCHING to 4,
        LookupState.SHORT to 20, LookupState.INVALID to 10, LookupState.OFF to 5)
    check(mixed.total == 465 && mixed.checked == 301 && mixed.percent == 64 && !mixed.complete && !mixed.needsRetry)
    val offline = progress(LookupState.FOUND to 7, LookupState.MISS to 1, LookupState.ERROR to 2)
    check(offline.percent == 80 && offline.needsRetry && !offline.complete)
    val allOffline = progress(LookupState.ERROR to 4)
    check(allOffline.percent == 0 && allOffline.needsRetry)
    val inFlight = progress(LookupState.ERROR to 2, LookupState.SEARCHING to 1)
    check(!inFlight.needsRetry)
    val retryQueued = progress(LookupState.ERROR to 2, LookupState.WAITING to 1)
    check(!retryQueued.needsRetry)
    val complete = progress(LookupState.FOUND to 3, LookupState.INDEX to 1,
        LookupState.BOTH to 1, LookupState.ARTIST to 1, LookupState.MISS to 1,
        LookupState.INVALID to 40)
    check(complete.percent == 100 && complete.checked == 7 && complete.complete && !complete.needsRetry)
    val nearComplete = progress(LookupState.FOUND to 999, LookupState.ERROR to 1)
    check(nearComplete.percent == 99 && !nearComplete.complete)
    println("Catalog mode and progress: 13 scenario checks passed")
}
