package com.kidtube.app

/** A channel reference found in the whitelist document, not yet resolved. */
sealed interface Ref {
    data class Id(val id: String) : Ref
    data class Handle(val handle: String) : Ref
    data class Legacy(val url: String) : Ref
}

data class Parsed(val refs: List<Ref>, val unrecognized: List<String>)

/**
 * Very forgiving: works on .txt, .csv, Google Doc/Sheet exports, even JSON.
 * Each line may hold a channel ID (UCxxxxxxxxxxxxxxxxxxxxxx), an @handle,
 * or a youtube.com channel URL. Anything else on the line (names, notes) is ignored.
 * Lines starting with # or // are comments.
 */
object WhitelistParser {
    private val idRe = Regex("(?<![A-Za-z0-9_-])UC[A-Za-z0-9_-]{22}(?![A-Za-z0-9_-])")
    private val handleRe = Regex("(?<![\\w.])@([A-Za-z0-9._-]{3,30})")
    private val legacyRe = Regex("youtube\\.com/(?:c|user)/([^/?#\\s\"',;]+)")

    fun parse(text: String): Parsed {
        val refs = linkedSetOf<Ref>()
        val bad = mutableListOf<String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
            if (Regex("(?i)^\\W*api[ _-]?key\\b").containsMatchIn(line)) continue
            val found = mutableListOf<Ref>()
            idRe.findAll(line).forEach { found += Ref.Id(it.value) }
            if (found.isEmpty()) {
                handleRe.findAll(line).forEach { found += Ref.Handle(it.groupValues[1].trimEnd('.')) }
            }
            if (found.isEmpty()) {
                legacyRe.find(line)?.let { found += Ref.Legacy("https://www.youtube.com/" + it.value.substringAfter("youtube.com/")) }
            }
            if (found.isEmpty()) bad += line.take(80) else refs += found
        }
        return Parsed(refs.toList(), bad)
    }

    /** Turns a Google Docs / Sheets share link into its plain-text export link. */
    fun exportUrl(url: String): String {
        val u = url.trim()
        Regex("docs\\.google\\.com/document/d/([\\w-]+)").find(u)?.let {
            return "https://docs.google.com/document/d/${it.groupValues[1]}/export?format=txt"
        }
        Regex("docs\\.google\\.com/spreadsheets/d/([\\w-]+)").find(u)?.let {
            return "https://docs.google.com/spreadsheets/d/${it.groupValues[1]}/export?format=csv"
        }
        return u
    }
}
