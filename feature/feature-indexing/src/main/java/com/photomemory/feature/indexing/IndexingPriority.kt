package com.photomemory.feature.indexing

object IndexingPriority {
    const val RECENT_WEEK = 100
    const val FAVORITE = 90
    const val SCREENSHOT = 85
    const val MANY_FACES = 80
    const val RECENT_MONTH = 70
    const val DEFAULT = 50

    private const val WEEK_MS = 7L * 24L * 60L * 60L * 1000L
    private const val MONTH_MS = 30L * 24L * 60L * 60L * 1000L

    fun compute(
        dateTaken: Long,
        isFavorite: Boolean,
        bucketName: String?,
        now: Long = System.currentTimeMillis(),
    ): Int {
        val age = (now - dateTaken).coerceAtLeast(0)
        if (isFavorite) return FAVORITE
        if (bucketName?.contains("screenshot", ignoreCase = true) == true) return SCREENSHOT
        return when {
            age <= WEEK_MS -> RECENT_WEEK
            age <= MONTH_MS -> RECENT_MONTH
            else -> DEFAULT
        }
    }
}
