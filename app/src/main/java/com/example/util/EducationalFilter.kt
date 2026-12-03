package com.example.util

import java.util.Locale

data class TrustedEducationalChannel(
    val channelId: String,
    val name: String,
) {
    /**
     * Every YouTube channel's official uploads playlist ID replaces the leading "UC" with "UU".
     */
    val uploadsPlaylistId: String
        get() = if (channelId.startsWith("UC")) "UU" + channelId.drop(2) else channelId
}

object EducationalFilter {

    /** Minimum lecture duration in seconds (4 minutes) to eliminate Shorts and meme clips. */
    const val MIN_LECTURE_DURATION_SECONDS = 240L
    const val MEDIUM_MAX_DURATION_SECONDS = 1200L

    /**
     * Hardcoded verified educational YouTube channels powering the default Home feed.
     * Guarantees 100% genuine study material on app launch without any external database.
     */
    val TRUSTED_CHANNELS: List<TrustedEducationalChannel> = listOf(
        TrustedEducationalChannel("UC4a-Gbdw7vOaccHmFo40b9g", "Khan Academy"),
        TrustedEducationalChannel("UC8butISFwT-Wl7EV0hUK0BQ", "freeCodeCamp.org"),
        TrustedEducationalChannel("UCEBb1b_L6zDS3xTUrIALZOw", "MIT OpenCourseWare"),
        TrustedEducationalChannel("UCYO_jab_esuFRV4b17AJtAw", "3Blue1Brown"),
        TrustedEducationalChannel("UCX6b17PVsYBQ0ip5gyeme-Q", "CrashCourse"),
        TrustedEducationalChannel("UCJihyK0A38SZ6SdJirEdIOw", "Gate Smashers"),
        TrustedEducationalChannel("UCM-yUTYGmrNvKOCcAl21g3w", "Jenny's Lectures CS IT"),
        TrustedEducationalChannel("UCiGyWN6DEbnj2alu7iapuKQ", "Physics Wallah"),
        TrustedEducationalChannel("UC640y4UvDAlya_WOj5U4pfA", "NPTEL-NOC IITM"),
    )

    val TRUSTED_CHANNEL_IDS: Set<String> = TRUSTED_CHANNELS.map { it.channelId }.toSet()

    /**
     * Strict client-side distraction and entertainment keyword blocklist.
     */
    private val BLOCKED_PHRASES: List<String> = listOf(
        "music video",
        "whatsapp status",
        "cricket highlights",
        "#shorts",
    )

    private val BLOCKED_SINGLE_KEYWORDS: List<String> = listOf(
        "vlog",
        "prank",
        "meme",
        "funny",
        "roast",
        "comedy",
        "song",
        "lyric",
        "movie",
        "trailer",
        "teaser",
        "gaming",
        "gameplay",
        "bgmi",
        "pubg",
        "minecraft",
        "reaction",
        "shorts",
        "status",
        "challenge",
        "unboxing",
        "gossip",
        "celebrity",
        "episode",
        "standup",
        "tiktok",
        "reels",
        "drama",
    )

    // Precompiled word-boundary regexes catching plurals/hashtags (e.g., "memes", "#vlog", "songs")
    private val BLOCKED_WORD_REGEXES: List<Regex> = BLOCKED_SINGLE_KEYWORDS.map { keyword ->
        Regex("(?i)(?:^|[^a-z0-9])${Regex.escape(keyword)}(?:s|es|ing|ed|er|ers)?(?:$|[^a-z0-9])")
    }

    private val STUDY_CONTEXT_TERMS: Set<String> = setOf(
        "lecture", "lectures", "tutorial", "tutorials", "course", "courses",
        "explained", "lesson", "lessons", "class", "classes", "syllabus",
        "exam", "notes", "revision", "algorithm", "algorithms", "theorem",
        "derivation", "programming", "coding", "physics", "mathematics",
        "calculus", "algebra", "electronics", "gate", "jee", "neet", "ncert",
        "iit", "mit", "study", "chapter", "unit", "fundamentals", "introduction",
    )

    /**
     * Returns true if the text contains ANY blocked entertainment/distraction keyword.
     */
    fun containsDistractionKeyword(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val normalized = text.lowercase(Locale.US)
        if (BLOCKED_PHRASES.any { phrase -> normalized.contains(phrase) }) {
            return true
        }
        return BLOCKED_WORD_REGEXES.any { regex -> regex.containsMatchIn(normalized) }
    }

    /**
     * Returns true if the user's search query asks for blocked entertainment content.
     * When true, StudyTube refuses to call the YouTube API and displays the study-only notice.
     */
    fun isBlockedSearchQuery(query: String): Boolean {
        return containsDistractionKeyword(query)
    }

    /**
     * Automatically appends study context (" lecture OR tutorial OR course OR explained")
     * if the user's search query does not already contain an educational cue.
     */
    fun enrichSearchQueryWithStudyContext(rawQuery: String): String {
        val cleaned = rawQuery.trim()
        if (cleaned.isBlank()) return cleaned
        val words = cleaned.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
        val alreadyHasStudyCue = words.any { it in STUDY_CONTEXT_TERMS }
        return if (alreadyHasStudyCue) {
            cleaned
        } else {
            "$cleaned lecture OR tutorial OR course OR explained"
        }
    }

    /**
     * Mandatory client-side gate run on EVERY video before displaying in Home,
     * Search, Subscriptions, Library, Playlists, or Related Videos.
     */
    fun isAllowedEducationalVideo(
        title: String,
        description: String,
        channelTitle: String,
        durationSeconds: Long?,
        enforceMinimumFourMinutes: Boolean = true,
    ): Boolean {
        if (title.isBlank()) return false
        if (containsDistractionKeyword(title)) return false
        if (containsDistractionKeyword(description)) return false
        if (containsDistractionKeyword(channelTitle)) return false
        if (enforceMinimumFourMinutes && durationSeconds != null && durationSeconds < MIN_LECTURE_DURATION_SECONDS) {
            return false
        }
        return true
    }

    /**
     * Checks whether a duration matches the selected length filter ("medium": 4-20 min, "long": 20+ min).
     */
    fun matchesDurationBucket(durationSeconds: Long?, apiDurationValue: String): Boolean {
        if (durationSeconds == null) return true
        if (durationSeconds < MIN_LECTURE_DURATION_SECONDS) return false
        return when (apiDurationValue) {
            "medium" -> durationSeconds in MIN_LECTURE_DURATION_SECONDS..MEDIUM_MAX_DURATION_SECONDS
            "long" -> durationSeconds > MEDIUM_MAX_DURATION_SECONDS
            else -> durationSeconds >= MIN_LECTURE_DURATION_SECONDS
        }
    }
}
