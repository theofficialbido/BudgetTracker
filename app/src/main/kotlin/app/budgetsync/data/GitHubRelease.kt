package app.budgetsync.data

import org.json.JSONObject

/** The newest published release of the app on GitHub, as far as the updater needs it. */
data class GitHubRelease(
    val version: String,       // the tag without its leading "v"
    val name: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?,
    val apkSize: Long,
)

/** Reading GitHub's `releases/latest` answer and comparing version numbers. Pure, so it is unit-tested. */
object GitHubReleases {
    fun latestUrl(repo: String) = "https://api.github.com/repos/${repo.trim().trim('/')}/releases/latest"

    /** Parses the JSON of `GET /repos/{owner}/{repo}/releases/latest`; null for a draft or prerelease or when there is no tag. */
    fun parse(json: String): GitHubRelease? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val tag = o.optString("tag_name").trim().removePrefix("v").removePrefix("V")
        if (tag.isEmpty()) return null
        var apkUrl: String? = null
        var size = 0L
        o.optJSONArray("assets")?.let { assets ->
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apkUrl = a.optString("browser_download_url").ifBlank { null }
                    size = a.optLong("size", 0L)
                    if (apkUrl != null) break
                }
            }
        }
        return GitHubRelease(
            version = tag,
            name = o.optString("name").ifBlank { "Version $tag" },
            notes = o.optString("body").trim(),
            pageUrl = o.optString("html_url"),
            apkUrl = apkUrl,
            apkSize = size,
        )
    }

    /** The numeric parts of a version, ignoring a leading "v" and any suffix such as "-debug" ("1.22-debug" is 1, 22). */
    fun parts(version: String): List<Int> =
        version.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
            .split('.').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    /** Compares per dot-separated number: 1.9 < 1.10, and 1.0.0 equals 1.0. */
    fun compare(a: String, b: String): Int {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    fun isNewer(candidate: String, installed: String) = compare(candidate, installed) > 0
}
