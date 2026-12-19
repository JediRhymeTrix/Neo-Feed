package com.saulhdev.feeder.utils

import java.net.URI

/** Used only from an explicit Smry action, never when opening or preloading a feed item. */
internal fun articleSummaryUrl(articleUrl: String?): String? {
    val parsed = articleUrl?.trim()?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    if (!parsed.scheme.equals("http", true) && !parsed.scheme.equals("https", true)) return null
    val host = parsed.host ?: return null
    if (parsed.userInfo != null || '.' !in host || host.endsWith(".local", true) ||
        host.endsWith(".localhost", true) || host.endsWith(".internal", true) ||
        host.all { it.isDigit() || it == '.' }) return null
    return "https://smry.ai/" + parsed.toASCIIString().substringBefore('#')
}
