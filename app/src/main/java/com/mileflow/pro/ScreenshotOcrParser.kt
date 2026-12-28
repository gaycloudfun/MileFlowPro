package com.mileflow.pro

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ParsedScreenshotResult(
    val grossAmount: Double?,
    val miles: Double?,
    val platformTag: PlatformTag,
    val notes: String?,
    val rawText: String
)

/**
 * On-device ML Kit OCR parser for Uber, Uber Eats, Lyft, and DoorDash
 * trip/earnings screenshots.
 */
object ScreenshotOcrParser {

    private val currencyRegex = Regex("""\$\s*(\d{1,4}(?:,\d{3})*(?:\.\d{2})?)""")
    private val milesRegex = Regex("""(\d+(?:\.\d{1,2})?)\s*(?:mi|miles)\b""", RegexOption.IGNORE_CASE)
    private val perMileRegex = Regex("""\$\s*\d+(?:\.\d{1,2})?\s*/\s*mi""", RegexOption.IGNORE_CASE)

    private val priorityAmountKeywords = listOf(
        "your earnings",
        "total payout",
        "payout",
        "total earnings",
        "earnings",
        "trip total",
        "net fare",
        "total",
        "fare",
        "dash total"
    )

    suspend fun parseUri(context: Context, uri: Uri): Result<ParsedScreenshotResult> {
        return runCatching {
            val image = InputImage.fromFilePath(context, uri)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val rawText = try {
                suspendCancellableCoroutine { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { visionText ->
                            if (cont.isActive) cont.resume(visionText.text)
                        }
                        .addOnFailureListener { error ->
                            if (cont.isActive) cont.resumeWithException(error)
                        }
                }
            } finally {
                recognizer.close()
            }
            parseText(rawText)
        }
    }

    /**
     * Pure Kotlin parser separated from ML Kit so it can be unit-tested cleanly.
     */
    fun parseText(rawText: String): ParsedScreenshotResult {
        val lines = rawText
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val platform = detectPlatform(rawText)
        val grossAmount = extractGrossAmount(lines)
        val miles = extractMiles(rawText)

        val notes = buildString {
            append("Imported from screenshot")
            if (miles != null) {
                append(" (${String.format(java.util.Locale.US, "%.2f", miles)} mi)")
            }
        }

        return ParsedScreenshotResult(
            grossAmount = grossAmount,
            miles = miles,
            platformTag = platform,
            notes = notes,
            rawText = rawText.trim()
        )
    }

    private fun detectPlatform(rawText: String): PlatformTag {
        val lower = rawText.lowercase()
        return when {
            lower.contains("uber eats") || lower.contains("ubereats") -> PlatformTag.UBER_EATS
            lower.contains("uber delivery") ||
                lower.contains("uber direct") ||
                (lower.contains("uber") && lower.contains("package")) -> PlatformTag.UBER_DELIVERY

            lower.contains("doordash") || lower.contains("dasher") -> PlatformTag.DOORDASH
            lower.contains("lyft") -> PlatformTag.LYFT
            lower.contains("uber") -> PlatformTag.UBER_RIDES
            else -> PlatformTag.UBER_RIDES
        }
    }

    private fun extractGrossAmount(lines: List<String>): Double? {
        val priorityCandidates = mutableListOf<Double>()
        val fallbackCandidates = mutableListOf<Double>()

        lines.forEachIndexed { index, line ->
            val sanitizedLine = perMileRegex.replace(line, "")
            val matches = currencyRegex.findAll(sanitizedLine).toList()
            val lowerLine = sanitizedLine.lowercase()
            val prevLower = lines.getOrNull(index - 1)?.lowercase().orEmpty()

            val isPriority = priorityAmountKeywords.any { keyword ->
                lowerLine.contains(keyword) || prevLower.contains(keyword)
            }

            for (match in matches) {
                val value = match.groupValues[1].replace(",", "").toDoubleOrNull() ?: continue
                if (value <= 0.0 || value > 10_000.0) continue
                if (isPriority) {
                    priorityCandidates.add(value)
                } else {
                    fallbackCandidates.add(value)
                }
            }
        }

        return priorityCandidates.maxOrNull() ?: fallbackCandidates.maxOrNull()
    }

    private fun extractMiles(rawText: String): Double? {
        val sanitized = perMileRegex.replace(rawText, "")
        val candidates = milesRegex.findAll(sanitized)
            .mapNotNull { it.groupValues[1].toDoubleOrNull() }
            .filter { it in 0.01..1_000.0 }
            .toList()
        return candidates.maxOrNull()
    }
}
