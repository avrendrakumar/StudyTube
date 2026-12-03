package com.example.util

import androidx.core.text.HtmlCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object Formatters {

    private val VIDEO_ID_REGEX = Regex("^[a-zA-Z0-9_-]{6,20}$")
    private val ISO_DURATION_REGEX = Regex("^PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?$")
    private val SHORTS_TAG_REGEX = Regex("(?i)(#shorts\\b|#short\\b|\\bshorts\\b)")

    fun isValidVideoId(videoId: String): Boolean = VIDEO_ID_REGEX.matches(videoId)

    fun isShortVideo(title: String, description: String, durationSeconds: Long? = null): Boolean {
        val lowerTitle = title.lowercase(Locale.US)
        val lowerDesc = description.lowercase(Locale.US)
        if (lowerTitle.contains("#shorts") || lowerDesc.contains("#shorts")) return true
        if (SHORTS_TAG_REGEX.containsMatchIn(lowerTitle)) return true
        // Also exclude ultra-short vertical-style clips <= 60s when flagged with #short
        if (durationSeconds != null && durationSeconds in 1..60 && lowerDesc.contains("#short")) {
            return true
        }
        return false
    }

    fun decodeHtml(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()
    }

    fun parseIsoDurationSeconds(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val match = ISO_DURATION_REGEX.matchEntire(iso.trim()) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toLongOrNull() ?: 0L
        return hours * 3600 + minutes * 60 + seconds
    }

    fun formatDuration(totalSeconds: Long?): String? {
        if (totalSeconds == null || totalSeconds <= 0) return null
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatCompactCount(count: Long?, suffix: String = ""): String? {
        if (count == null || count < 0) return null
        val formatted = when {
            count >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0)
            count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
            count >= 10_000 -> String.format(Locale.US, "%.0fK", count / 1_000.0)
            count >= 1_000 -> String.format(Locale.US, "%.1fK", count / 1_000.0)
            else -> count.toString()
        }.replace(".0", "")
        return if (suffix.isNotEmpty()) "$formatted $suffix" else formatted
    }

    fun formatRelativeDate(isoDate: String?): String {
        if (isoDate.isNullOrBlank()) return ""
        val parsed = parseIsoDate(isoDate) ?: return isoDate.take(10)
        val diffMillis = abs(System.currentTimeMillis() - parsed.time)
        val minutes = diffMillis / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L
        val weeks = days / 7L
        val months = days / 30L
        val years = days / 365L

        return when {
            minutes < 60 -> if (minutes <= 1) "Just now" else "$minutes min ago"
            hours < 24 -> if (hours == 1L) "1 hour ago" else "$hours hours ago"
            days < 7 -> if (days == 1L) "1 day ago" else "$days days ago"
            weeks < 5 -> if (weeks == 1L) "1 week ago" else "$weeks weeks ago"
            months < 12 -> if (months == 1L) "1 month ago" else "$months months ago"
            else -> if (years == 1L) "1 year ago" else "$years years ago"
        }
    }

    fun extractRelatedQuery(title: String, channelTitle: String): String {
        val stopWords = setOf(
            "the", "and", "for", "with", "from", "this", "that", "your", "into", "about",
            "how", "what", "why", "full", "course", "video", "part", "episode", "lecture",
            "tutorial", "explained", "beginners", "complete", "2024", "2025", "2026"
        )
        val tokens = title
            .replace(Regex("[^a-zA-Z0-9\\s+#]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 3 && it.lowercase(Locale.US) !in stopWords }
            .distinct()
            .take(5)
        return if (tokens.isNotEmpty()) {
            tokens.joinToString(" ")
        } else {
            channelTitle.ifBlank { "education lecture" }
        }
    }

    private fun parseIsoDate(isoDate: String): Date? {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
        )
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                return sdf.parse(isoDate)
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return null
    }
}
