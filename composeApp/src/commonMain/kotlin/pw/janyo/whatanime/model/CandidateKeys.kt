package pw.janyo.whatanime.model

internal fun candidateKeys(results: List<SearchAnimeResultItem>): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return results.map { item ->
        val base = "${item.aniList.id ?: 0}|${item.fileName}|${item.from}|${item.to}|${item.image}"
        val occurrence = occurrences[base] ?: 0
        occurrences[base] = occurrence + 1
        "$base#$occurrence"
    }
}

internal fun resolveFocusedCandidateKey(results: List<SearchAnimeResultItem>, currentKey: String?): String? {
    val keys = candidateKeys(results)
    return currentKey?.takeIf { it in keys } ?: keys.firstOrNull()
}
