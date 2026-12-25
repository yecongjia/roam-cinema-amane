package com.roamcinema.app.domain

import com.roamcinema.app.data.MetadataItem
import java.text.Normalizer
import java.util.Locale

/** The Amane fields that take part in local search, in rough order of usefulness. */
enum class MovieSearchField(val label: String, val weight: Int, val orderedFuzzy: Boolean) {
    TITLE("片名", 100, true),
    NUMBER("番号", 96, true),
    ACTOR("演员", 86, true),
    SERIES("系列", 60, true),
    DIRECTOR("导演", 52, true),
    STUDIO("片商", 38, true),
    TAG("标签", 34, true),
    PUBLISHER("发行", 32, true),
    STORY("故事", 22, false),
    RELEASE("年份", 18, false),
}

/** A search result points back at the already downloaded Amane catalog item. */
data class MovieSearchHit(
    val item: MetadataItem,
    val primaryField: MovieSearchField,
    val matchedText: String?,
    val score: Int,
)

internal data class MovieSearchOutcome(
    val hits: List<MovieSearchHit>,
    val total: Int,
)

/**
 * A phone-local index over Amane metadata. Search never calls either server.
 * Multiple space-separated terms are ANDed; each term may match any indexed field.
 */
internal class MovieSearchIndex(items: List<MetadataItem>) {
    private data class FieldValue(
        val field: MovieSearchField,
        val raw: String,
        val normalized: String,
        val compact: String,
    )

    private data class Document(
        val item: MetadataItem,
        val order: Int,
        val fields: List<FieldValue>,
    )

    private data class TokenMatch(
        val token: String,
        val field: FieldValue,
        val quality: Int,
        val weighted: Int,
    )

    private val documents: List<Document> = items.mapIndexedNotNull { order, item ->
        val fields = buildList {
            fun add(field: MovieSearchField, value: String?) {
                val raw = value?.trim().orEmpty()
                if (raw.isEmpty()) return
                val normalized = normalizeMovieSearchText(raw)
                if (normalized.isEmpty()) return
                add(FieldValue(field, raw, normalized, normalized.replace(" ", "")))
            }
            add(MovieSearchField.TITLE, item.title)
            add(MovieSearchField.NUMBER, item.number)
            item.actors.forEach { add(MovieSearchField.ACTOR, it) }
            add(MovieSearchField.SERIES, item.series)
            item.directors.forEach { add(MovieSearchField.DIRECTOR, it) }
            add(MovieSearchField.STUDIO, item.studio)
            item.tags.forEach { add(MovieSearchField.TAG, it) }
            add(MovieSearchField.PUBLISHER, item.publisher)
            add(MovieSearchField.STORY, item.plot)
            add(MovieSearchField.RELEASE, item.release)
        }
        if (fields.isEmpty()) null else Document(item, order, fields)
    }

    fun search(rawQuery: String, limit: Int = DEFAULT_LIMIT): MovieSearchOutcome {
        require(limit > 0) { "搜索上限必须大于 0" }
        val normalized = normalizeMovieSearchText(rawQuery)
        if (normalized.isEmpty()) return MovieSearchOutcome(emptyList(), 0)
        val tokens = normalized.split(' ').filter { it.isNotEmpty() }.distinct()
        if (tokens.isEmpty()) return MovieSearchOutcome(emptyList(), 0)

        val scored = documents.mapNotNull { doc ->
            val matches = tokens.map { token -> bestMatch(doc, token) }
            if (matches.any { it == null }) return@mapNotNull null
            val resolved = matches.filterNotNull()
            val primary = resolved.maxWithOrNull(compareBy<TokenMatch> { it.weighted }.thenBy { it.quality })
                ?: return@mapNotNull null
            val score = resolved.sumOf { it.weighted }
            val text = if (primary.field.field == MovieSearchField.STORY) {
                excerptAround(primary.field.raw, primary.token)
            } else {
                clip(primary.field.raw, 90)
            }
            ScoredHit(doc.order, MovieSearchHit(doc.item, primary.field.field, text, score))
        }.sortedWith(compareByDescending<ScoredHit> { it.hit.score }.thenBy { it.order })

        return MovieSearchOutcome(
            hits = scored.take(limit).map { it.hit },
            total = scored.size,
        )
    }

    private data class ScoredHit(val order: Int, val hit: MovieSearchHit)

    private fun bestMatch(doc: Document, token: String): TokenMatch? {
        var best: TokenMatch? = null
        for (field in doc.fields) {
            val quality = matchQuality(token, field)
            if (quality == 0) continue
            val candidate = TokenMatch(token, field, quality, quality * field.field.weight)
            val incumbent = best
            if (incumbent == null || candidate.weighted > incumbent.weighted ||
                (candidate.weighted == incumbent.weighted && candidate.quality > incumbent.quality)
            ) best = candidate
        }
        return best
    }

    private fun matchQuality(token: String, field: FieldValue): Int {
        val compactToken = token.replace(" ", "")
        return when {
            field.normalized == token -> 100
            field.compact == compactToken -> 97
            field.normalized.startsWith(token) || field.compact.startsWith(compactToken) -> 88
            field.normalized.split(' ').any { it.startsWith(token) } -> 84
            field.normalized.contains(token) || field.compact.contains(compactToken) -> 72
            field.field.orderedFuzzy && compactToken.length >= 2 -> {
                val span = orderedFuzzySpan(compactToken, field.compact)
                if (span < 0) 0 else (54 - (span - compactToken.length)).coerceAtLeast(38)
            }
            else -> 0
        }
    }
}

/**
 * Normalizes width, case, punctuation and whitespace so that "Ｅ２Ｅ－００１", "e2e 001"
 * and "e2e001" all describe the same searchable text. Returns "" for blank/punctuation only.
 */
internal fun normalizeMovieSearchText(value: String): String {
    val nfkc = Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    val out = StringBuilder(nfkc.length)
    var pendingSpace = false
    var index = 0
    while (index < nfkc.length) {
        val cp = nfkc.codePointAt(index)
        index += Character.charCount(cp)
        when {
            Character.isLetterOrDigit(cp) -> {
                if (pendingSpace && out.isNotEmpty()) out.append(' ')
                out.appendCodePoint(cp)
                pendingSpace = false
            }
            Character.isWhitespace(cp) || Character.isSpaceChar(cp) -> pendingSpace = true
            isCombiningMark(cp) -> out.appendCodePoint(cp)
            else -> pendingSpace = true
        }
    }
    return out.toString().trim()
}

private fun isCombiningMark(cp: Int): Boolean {
    val type = Character.getType(cp)
    return type == Character.NON_SPACING_MARK.toInt() ||
        type == Character.COMBINING_SPACING_MARK.toInt() ||
        type == Character.ENCLOSING_MARK.toInt()
}

/** In-order letters with small gaps catch typos such as 雨测试片 for 雨夜测试片. */
private fun orderedFuzzySpan(needle: String, haystack: String): Int {
    if (needle.length > haystack.length) return -1
    var cursor = 0
    var start = -1
    var end = -1
    for (char in needle) {
        val found = haystack.indexOf(char, cursor)
        if (found < 0) return -1
        if (start < 0) start = found
        end = found
        cursor = found + 1
    }
    val span = end - start + 1
    return if (span <= needle.length * 2 + 2) span else -1
}

private fun clip(raw: String, maxChars: Int): String {
    val clean = raw.replace(Regex("\\s+"), " ").trim()
    if (clean.length <= maxChars) return clean
    var end = maxChars
    if (end > 0 && Character.isHighSurrogate(clean[end - 1])) end -= 1
    return clean.substring(0, end) + "…"
}

private fun excerptAround(raw: String, normalizedToken: String, maxChars: Int = 72): String {
    val clean = raw.replace(Regex("\\s+"), " ").trim()
    if (clean.length <= maxChars) return clean
    val found = clean.indexOf(normalizedToken, ignoreCase = true)
    if (found < 0) return clip(clean, maxChars)
    val start = (found - maxChars / 3).coerceAtLeast(0).coerceAtMost(clean.length - maxChars)
    var end = (start + maxChars).coerceAtMost(clean.length)
    if (end < clean.length && Character.isHighSurrogate(clean[end - 1])) end -= 1
    return (if (start > 0) "…" else "") + clean.substring(start, end) + (if (end < clean.length) "…" else "")
}

internal const val SEARCH_RESULT_LIMIT = 80
internal const val MAX_SEARCH_QUERY_LENGTH = 80
private const val DEFAULT_LIMIT = SEARCH_RESULT_LIMIT
