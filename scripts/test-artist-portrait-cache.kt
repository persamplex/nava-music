package ir.nava.music

import java.nio.file.Files
import java.io.File

fun main() {
    var n = 0
    fun verify(v: Boolean, label: String) { check(v) { label }; n++ }
    val dir = Files.createTempDirectory("nava-portraits-").toFile()
    try {
        val first = ArtistPortraitDiskCache(dir,maxBytes=12,maxEntries=2,entryLimit=8)
        verify(first.write("gdaal",byteArrayOf(1,2,3,4)),"cache stores first image bytes")
        verify(first.read("gdaal")!!.contentEquals(byteArrayOf(1,2,3,4)),"cache read")
        val reopened = ArtistPortraitDiskCache(dir,maxBytes=12,maxEntries=2,entryLimit=8)
        verify(reopened.read("gdaal")!!.contentEquals(byteArrayOf(1,2,3,4)),"restart/offline disk persistence")
        Thread.sleep(5)
        verify(reopened.write("poobon",byteArrayOf(5,6,7,8)),"second entry")
        Thread.sleep(5)
        verify(reopened.read("gdaal") != null,"read refreshes LRU")
        Thread.sleep(5)
        verify(reopened.write("another",byteArrayOf(9,10,11,12)),"third entry")
        verify(reopened.read("poobon") == null && reopened.read("gdaal") != null,"LRU entry bound")
        verify(!reopened.write("oversize",ByteArray(9)),"entry size bound")
        verify(reopened.write("../no-path-escape",ByteArray(8)),"hash key used for unsafe names")
        verify(dir.listFiles()!!.all { Regex("[a-f0-9]{64}\\.img").matches(it.name) },"cache filenames hashed")
        verify(dir.listFiles()!!.sumOf { it.length() } <= 12 && dir.listFiles()!!.size <= 2,"byte and entry limits")
        reopened.remove("../no-path-escape")
        verify(reopened.read("../no-path-escape") == null,"cache removal")
        verify(reopened.read("missing") == null,"offline unverified name has no image")
        val seed = VerifiedArtistPortraits.urls("Poobon")
        verify(seed.size == 3 && seed.all(ArtistPortraits::validImageUrl),"verified image URL seed")
        verify(VerifiedArtistPortraits.urls("Omid Roz").isEmpty(),"provider default not seeded")
        verify(VerifiedArtistPortraits.urls("Big Shaggy") == VerifiedArtistPortraits.urls("بیگ شگی"),"seed aliases share canonical key")
        verify(VerifiedArtistPortraits.urls("Gdaal").isEmpty(),"redirect-to-placeholder artist not seeded")
        verify(!ArtistPortraits.validImageUrl("https://cdn-images.dzcdn.net/images/artist/d41d8cd98f00b204e9800998ecf8427e/250x250-000000-80-0-0.jpg"),"generic empty-hash image refused")
        verify(VerifiedArtistPortraits.urls("Unknown Demo").isEmpty(),"no fabricated seed")
    } finally { dir.deleteRecursively() }
    println("PASS: $n persistent portrait cache assertions")
}
