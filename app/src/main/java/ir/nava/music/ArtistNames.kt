package ir.nava.music

internal object ArtistNames {
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")
    private val split = Regex("""(?i)\s*(?:[,،&/+;]|\s+[-–—|]\s+|(?:\s+(?:x|و|featuring|feat|ft)\.?\s+))\s*""")
    private val credit = Regex("""(?i)(?:^|[\s(\[])(?:feat\.?|ft\.?|featuring)\s+.*""")
    private val quality = Regex("""(?i)[\s(\[-]+(?:128|192|256|320)(?:kbps)?[)\]]?$""")
    fun compact(s: String) = punctuation.replace(SongSearch.normalize(s).lowercase()
        .replace('ي','ی').replace('ك','ک').replace('آ','ا'),"")
    private val aliases = listOf(
        "Amin Tijay|امین تیجی|امین تی جی", "Neemski|نمسکی|نیمسکی",
        "Hiphopologist|هیپاپولوژیست|هیپ هاپولوژیست|هیپهاپولوژیست", "Big Shaggy|بیگ شگی|bigshaggy", "Koorosh|کوروش|Koorosh Vantons|کوروش وانتونز", "Gdaal|جی دال|جی‌دال", "Hoomaan|هومان",
        "Omid Roz|امید رز", "Amir Moadab|امیر مودب|امیر مؤدب",
        "Ho3ein|Hossein Eblis|حصین|حصین ابلیس", "Yas|یاس", "Reza Pishro|رضا پیشرو|پیشرو",
        "Shayea|شایع", "Hichkas|هیچکس", "Sorena|Ali Sorena|علی سورنا|سورنا",
        "Bahram|بهرام", "Shadmehr|Shadmehr Aghili|شادمهر|شادمهر عقیلی",
        "Mohsen Chavoshi|Mohsen Chavoushi|محسن چاوشی", "Mohsen Yeganeh|محسن یگانه",
        "Behnam Bani|بهنام بانی", "Sina Derakhshande|Sina Derakhshandeh|سینا درخشنده",
        "Homayoun Shajarian|همایون شجریان", "Alireza Ghorbani|علیرضا قربانی",
        "Amir Tataloo|Tataloo|امیر تتلو|تتلو", "Ebi|ابی", "Googoosh|گوگوش"
    ).map { it.split('|') }
    private val keys = buildMap<String,String> {
        for (group in aliases) for (a in group) put(compact(a),compact(group.first()))
    }
    fun primary(raw: String): String {
        val token = compact(split.split(raw.replace(credit,"")).first())
        return keys[token] ?: token
    }
    private fun aliasGroup(raw: String): List<String> {
        val key = primary(raw)
        return aliases.firstOrNull { primary(it.first()) == key }.orEmpty()
    }
    /** All known spellings, normalized for case, whitespace and Persian aliases.
        Only explicit identity groups are expanded; unknown artists stay exact. */
    fun searchKeys(raw: String): Set<String> =
        (listOf(raw,primary(raw)) + aliasGroup(raw)).map(::compact)
            .filter { it.isNotBlank() }.toSet()

    /** Query with the provider-facing canonical display name before a local alias. */
    fun catalogNames(raw: String): List<String> =
        listOfNotNull(aliasGroup(raw).firstOrNull(),raw.trim().takeIf { it.isNotBlank() })
            .distinctBy { it.lowercase() }

    /** Additional explicit aliases available only to bounded portrait lookup. */
    fun portraitCatalogNames(raw: String): List<String> {
        val group = aliasGroup(raw)
        val persian = group.filter { it.any { c -> c.code in 0x600..0x6ff } }
        return (catalogNames(raw) + persian + group).distinctBy { it.lowercase() }
    }
    fun credits(raw: String) = split.split(raw).map(::primary).filter { it.isNotBlank() }.toSet()
    /** Canonical title across sources: feat/parenthetical/version/site
        suffixes differ between iTunes and Deezer for the same song. */
    fun canonTitle(raw: String): String {
        var t = raw.replace(credit, "")
        t = t.replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ")
        t = t.replace(Regex("""(?i)\s*[-–—|]\s*(single|ep|explicit|clean|version|official.*|audio|video|lyrics?).*$"""), "")
        t = t.replace(quality, "")
        return compact(t)
    }
    /** All seen-keys for a track: every credited artist + canonical title,
        so "A feat. B – X" and "B – X (Single)" collide as the same song. */
    fun seenKeys(artist: String, title: String): Set<String> {
        val ct = canonTitle(title); if (ct.isBlank()) return emptySet()
        val names = credits(artist).ifEmpty { setOf(primary(artist)) }
        return names.map { "canon:$it|$ct" }.toSet()
    }
    fun same(a: String,b: String): Boolean {
        val x = primary(a)
        return x.isNotBlank() && x != "نامشخص" && x == primary(b)
    }
    fun fromTitle(raw: String): Pair<String,String>? {
        val text = raw.replace(Regex("""(?<=[a-z])(?=[A-Z])""")," ").trim()
        val words = text.split(' ')
        for (count in minOf(4,words.size-1) downTo 1) {
            val a = words.take(count).joinToString(" ")
            if (compact(a) in keys && (count > 1 || a.length >= 5))
                return a to words.drop(count).joinToString(" ")
        }
        return null
    }
    private fun title(s: String) = compact(s.replace(quality,"").replace(credit,""))
    fun accepts(track: Track, file: String): Boolean {
        val (artist,name) = Library.names(file)
        val target = title(track.title)
        if (target.isBlank() || track.artist == "نامشخص") return false
        if (artist != "نامشخص") {
            return (same(track.artist,artist) && target == title(name)) ||
                (same(track.artist,name) && target == title(artist))
        }
        val raw = title(name)
        val who = primary(track.artist)
        if (who.isBlank()) return false
        val names = keys.filterValues { it == who }.keys + who
        return names.any { raw == it+target || raw == target+it }
    }
}
