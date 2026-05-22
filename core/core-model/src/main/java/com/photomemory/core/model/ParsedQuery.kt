package com.photomemory.core.model

data class DateRange(
    val start: Long,
    val end: Long,
) {
    init {
        require(start <= end) { "DateRange.start must be <= end (start=$start, end=$end)" }
    }
}

data class ParsedQuery(
    val raw: String,
    val personLabels: List<String> = emptyList(),
    val dateRange: DateRange? = null,
    val colorTerms: List<String> = emptyList(),
    val locationTerms: List<String> = emptyList(),
    val textTerms: List<String> = emptyList(),
    val semanticQuery: String = "",
    val isScreenshotQuery: Boolean = false,
    val recencyBoost: Boolean = false,
) {
    val hasStructuralFilter: Boolean
        get() = personLabels.isNotEmpty() ||
            dateRange != null ||
            isScreenshotQuery ||
            textTerms.isNotEmpty()

    val isEmpty: Boolean
        get() = personLabels.isEmpty() &&
            dateRange == null &&
            textTerms.isEmpty() &&
            semanticQuery.isBlank() &&
            !isScreenshotQuery
}
