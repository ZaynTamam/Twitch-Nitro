package com.twitchnitro.app.data

import androidx.compose.runtime.Immutable

enum class DirectorySortUi(val label: String) {
    ViewersDesc("Viewers (High to Low)"),
    ViewersAsc("Viewers (Low to High)"),
    RecentlyStarted("Recently Started"),
    Recommended("Recommended"),
}

@Immutable
data class DirectoryLanguageOption(
    val code: String?,
    val label: String,
)

val DIRECTORY_LANGUAGE_OPTIONS: List<DirectoryLanguageOption> = listOf(
    DirectoryLanguageOption(null, "All"),
    DirectoryLanguageOption("EN", "English"),
    DirectoryLanguageOption("ID", "Indonesian"),
    DirectoryLanguageOption("JA", "Japanese"),
    DirectoryLanguageOption("KO", "Korean"),
    DirectoryLanguageOption("ES", "Spanish"),
    DirectoryLanguageOption("FR", "French"),
    DirectoryLanguageOption("DE", "German"),
    DirectoryLanguageOption("PT", "Portuguese"),
    DirectoryLanguageOption("RU", "Russian"),
    DirectoryLanguageOption("ZH", "Chinese"),
    DirectoryLanguageOption("TH", "Thai"),
)

private val STREAM_LANGUAGE_LABELS: Map<String, String> = mapOf(
    "EN" to "English",
    "ID" to "Bahasa Indonesia",
    "JA" to "日本語",
    "KO" to "한국어",
    "ES" to "Español",
    "FR" to "Français",
    "DE" to "Deutsch",
    "PT" to "Português",
    "RU" to "Русский",
    "ZH" to "中文",
    "TH" to "ไทย",
)

private val MULTI_SPACE_REGEX = Regex("\\s+")
private const val MAX_FILTER_TAG_LENGTH = 25

/**
 * Maps an ISO/GQL stream language code (e.g. `"EN"`, `"JA"`, `"ID"`) to a concise
 * native pill label (`"English"`, `"日本語"`, `"Bahasa Indonesia"`), falling back
 * to uppercase code if unrecognized, or `null` if blank.
 */
fun formatStreamLanguageLabel(rawCode: String?): String? {
    val clean = rawCode?.trim()?.uppercase().orEmpty()
    if (clean.isEmpty()) return null
    return STREAM_LANGUAGE_LABELS[clean] ?: clean
}

/**
 * Normalizes a freeform filter tag: trims whitespace, strips leading `#`, collapses
 * redundant whitespace, enforces max 25 characters, and returns `null` when empty.
 */
fun normalizeFilterTag(raw: String?): String? {
    val stripped = raw?.trim()?.trimStart('#')?.trim().orEmpty()
    if (stripped.isEmpty()) return null
    val collapsed = MULTI_SPACE_REGEX.replace(stripped, " ").trim()
    val capped = collapsed.take(MAX_FILTER_TAG_LENGTH).trim()
    return capped.ifEmpty { null }
}

/**
 * Returns `true` when any sort order other than default [DirectorySortUi.Recommended],
 * or any language/tag filter, is currently active.
 */
fun hasActiveDirectoryFilter(
    sort: DirectorySortUi,
    languageCode: String?,
    tag: String?,
): Boolean {
    return sort != DirectorySortUi.Recommended ||
        !languageCode.isNullOrBlank() ||
        normalizeFilterTag(tag) != null
}
