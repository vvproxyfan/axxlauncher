package app.olauncher.helper

import java.text.Normalizer

private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
private val separatorsRegex = Regex("[-_+,.`'\\s\\p{Z}]")

private const val NO_MATCH = Int.MAX_VALUE

/**
 * True if [appLabel] matches [query] for the app-drawer search: either a plain
 * case-insensitive substring match, or a match once both sides are normalised
 * (diacritics stripped, separator characters removed) — e.g. "cafe" matches
 * "Café", and "googlemaps" matches "Google Maps".
 */
fun appLabelMatches(appLabel: String, query: CharSequence): Boolean =
    appLabelSearchRank(appLabel, query) != NO_MATCH

/**
 * Ranks a match so app labels that start with the query sort before labels that
 * merely contain it. Lower is better; [NO_MATCH] means the label does not match.
 */
fun appLabelSearchRank(appLabel: String, query: CharSequence): Int {
    val trimmedQuery = query.trim()
    if (trimmedQuery.isEmpty()) return 0
    if (appLabel.startsWith(trimmedQuery, true)) return 0

    val normalizedQuery = trimmedQuery.normalizeForSearch()
    val normalizedLabel = appLabel.normalizeForSearch()
    if (normalizedQuery.isNotEmpty() && normalizedLabel.startsWith(normalizedQuery, true)) return 1
    if (appLabel.contains(trimmedQuery, true)) return 2
    if (normalizedQuery.isNotEmpty() && normalizedLabel.contains(normalizedQuery, true)) return 3
    return NO_MATCH
}

private fun CharSequence.normalizeForSearch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(diacriticsRegex, "")
        .replace(separatorsRegex, "")
