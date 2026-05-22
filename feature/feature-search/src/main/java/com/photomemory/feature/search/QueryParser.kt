package com.photomemory.feature.search

import androidx.annotation.VisibleForTesting
import com.photomemory.core.db.dao.ClusterDao
import com.photomemory.core.model.DateRange
import com.photomemory.core.model.ParsedQuery
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Deterministic, no-LLM query parser. Must complete in well under 5ms — pure string processing.
 *
 *   - Resolves person names against the live set of labelled clusters.
 *   - Extracts date ranges from absolute years, month names, and relative terms
 *     (today / yesterday / last week / last month / this week / this year).
 *   - Detects colour, location, and OCR-intent keywords.
 *   - Returns the cleaned residual as [ParsedQuery.semanticQuery] for the CLIP encoder.
 */
@Singleton
class QueryParser @Inject constructor(
    private val clusterDao: ClusterDao,
) {

    suspend fun parse(raw: String, now: Long = System.currentTimeMillis()): ParsedQuery {
        if (raw.isBlank()) return ParsedQuery(raw = raw)

        val lowered = raw.lowercase().trim()
        var residual = lowered

        // 1. People — resolved against ALL labelled cluster names. Done first because labels can
        //    contain common words (e.g. "Mom") that we don't want to leak into other fields.
        val labels = clusterDao.getLabeled().mapNotNull { it.label?.takeIf { l -> l.isNotBlank() } }
        val personMatches = mutableListOf<String>()
        for (label in labels.sortedByDescending { it.length }) {
            val pattern = "\\b${Regex.escape(label.lowercase())}\\b".toRegex()
            if (pattern.containsMatchIn(residual)) {
                personMatches += label
                residual = residual.replace(pattern, " ")
            }
        }

        // 2. Date ranges — absolute years, months, then relative phrases.
        val (dateRange, dateResidual) = extractDateRange(residual, now)
        residual = dateResidual

        // 3. Colour terms.
        val colours = mutableListOf<String>()
        for (c in COLOURS) {
            val pattern = "\\b$c\\b".toRegex()
            if (pattern.containsMatchIn(residual)) {
                colours += c
                // NOTE: keep the colour in the residual — CLIP benefits from it.
            }
        }

        // 4. Location hints.
        val locations = mutableListOf<String>()
        for (loc in LOCATION_HINTS) {
            val pattern = "\\b$loc\\b".toRegex()
            if (pattern.containsMatchIn(residual)) locations += loc
        }

        // 5. OCR / screenshot intent.
        val isScreenshot = OCR_KEYWORDS.any { kw -> "\\b$kw\\b".toRegex().containsMatchIn(lowered) }
        val textTerms = mutableListOf<String>()
        if (isScreenshot) {
            // Pull out tokens that look like literal text to find — e.g. an OTP code, an order ID.
            ALPHANUM_TOKEN.findAll(lowered).forEach { match ->
                val token = match.value
                if (token.length in 4..32 && (token.any { it.isDigit() } || token.length >= 6)) {
                    if (token !in STOP_WORDS && token !in OCR_KEYWORDS) {
                        textTerms += token
                    }
                }
            }
        }

        // 6. Recency boost.
        val recencyBoost = RECENCY_KEYWORDS.any { kw -> "\\b$kw\\b".toRegex().containsMatchIn(lowered) }

        // 7. Build the semantic query — strip stop words, OCR keywords, recency words, and the
        //    extracted person/date tokens we already removed.
        val semanticTokens = residual.split(NON_WORD).asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { it !in STOP_WORDS }
            .filter { it !in OCR_KEYWORDS }
            .filter { it !in RECENCY_KEYWORDS }
            .filter { it !in DATE_FILLER_WORDS }
            .toList()
        val semantic = semanticTokens.joinToString(" ")

        return ParsedQuery(
            raw = raw,
            personLabels = personMatches.distinct(),
            dateRange = dateRange,
            colorTerms = colours.distinct(),
            locationTerms = locations.distinct(),
            textTerms = textTerms.distinct(),
            semanticQuery = semantic,
            isScreenshotQuery = isScreenshot,
            recencyBoost = recencyBoost,
        )
    }

    // ------------------------- Date extraction -------------------------

    @VisibleForTesting
    internal fun extractDateRange(input: String, now: Long): Pair<DateRange?, String> {
        var residual = input

        // Relative phrases first (the most common case).
        val relative = RELATIVE_PHRASES.entries.firstOrNull { (phrase, _) ->
            phrase.toRegex().containsMatchIn(residual)
        }
        if (relative != null) {
            val days = relative.value
            val start = now - TimeUnit.DAYS.toMillis(days.toLong())
            val end = now
            residual = residual.replace(relative.key.toRegex(), " ")
            return Pair(DateRange(start, end), residual)
        }

        // Year-only.
        val yearMatch = YEAR_PATTERN.find(residual)
        val month = MONTH_PATTERN.find(residual)

        if (yearMatch != null && month != null) {
            val year = yearMatch.value.toInt()
            val monthNum = MONTHS.getValue(month.value)
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, monthNum - 1)
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis
            cal.add(Calendar.MONTH, 1)
            val end = cal.timeInMillis - 1
            residual = residual.replace(yearMatch.value, " ").replace(month.value, " ")
            return Pair(DateRange(start, end), residual)
        }
        if (month != null) {
            val monthNum = MONTHS.getValue(month.value)
            val cal = Calendar.getInstance()
            val curYear = cal.get(Calendar.YEAR)
            // If the month is in the future this year, assume last year.
            val year = if (monthNum - 1 > cal.get(Calendar.MONTH)) curYear - 1 else curYear
            cal.apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, monthNum - 1)
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis
            cal.add(Calendar.MONTH, 1)
            val end = cal.timeInMillis - 1
            residual = residual.replace(month.value, " ")
            return Pair(DateRange(start, end), residual)
        }
        if (yearMatch != null) {
            val year = yearMatch.value.toInt()
            val cal = Calendar.getInstance().apply {
                set(year, 0, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis
            cal.add(Calendar.YEAR, 1)
            val end = cal.timeInMillis - 1
            residual = residual.replace(yearMatch.value, " ")
            return Pair(DateRange(start, end), residual)
        }
        return Pair(null, residual)
    }

    companion object {
        private val NON_WORD = "[^a-z0-9]+".toRegex()
        private val ALPHANUM_TOKEN = "[a-z0-9]{2,}".toRegex()

        private val MONTHS = mapOf(
            "january" to 1, "february" to 2, "march" to 3, "april" to 4, "may" to 5, "june" to 6,
            "july" to 7, "august" to 8, "september" to 9, "october" to 10, "november" to 11, "december" to 12,
            "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "jun" to 6, "jul" to 7, "aug" to 8,
            "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
        )
        private val MONTH_PATTERN = "\\b(${MONTHS.keys.joinToString("|")})\\b".toRegex()
        private val YEAR_PATTERN = "\\b(19\\d{2}|20\\d{2})\\b".toRegex()

        private val RELATIVE_PHRASES = mapOf(
            "\\btoday\\b" to 1,
            "\\byesterday\\b" to 2,
            "\\bthis week\\b" to 7,
            "\\blast week\\b" to 14,
            "\\bthis month\\b" to 31,
            "\\blast month\\b" to 60,
            "\\bthis year\\b" to 365,
            "\\blast year\\b" to 730,
        )

        private val COLOURS = setOf(
            "red", "blue", "green", "yellow", "white", "black", "orange",
            "pink", "purple", "grey", "gray", "brown", "beige", "violet", "cyan",
        )

        private val LOCATION_HINTS = setOf(
            "beach", "park", "home", "office", "restaurant", "cafe", "mountain", "forest",
            "city", "street", "garden", "school", "stadium", "airport", "hotel", "kitchen",
            "bathroom", "bedroom", "living room", "desk",
        )

        private val OCR_KEYWORDS = setOf(
            "otp", "code", "receipt", "invoice", "ticket", "document", "note", "message",
            "screenshot", "text", "label", "sign",
        )

        private val RECENCY_KEYWORDS = setOf(
            "recent", "latest", "newest", "today", "yesterday",
        )

        private val DATE_FILLER_WORDS = setOf(
            "in", "on", "of", "from", "since", "ago", "the", "a", "an",
        )

        private val STOP_WORDS = setOf(
            "the", "a", "an", "and", "or", "of", "in", "on", "at", "for", "to", "from", "with",
            "by", "show", "find", "search", "me", "my", "all", "any", "some", "those", "these",
            "photo", "photos", "picture", "pictures", "pic", "pics", "image", "images",
        )
    }
}
