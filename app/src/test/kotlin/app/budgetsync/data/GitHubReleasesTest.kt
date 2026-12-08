package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleasesTest {
    private val json = """
        {"tag_name":"v1.23","name":"BudgetSync 1.23","body":"Adds updates.\n- one","html_url":"https://github.com/o/r/releases/tag/v1.23",
         "draft":false,"prerelease":false,
         "assets":[{"name":"notes.txt","size":5,"browser_download_url":"https://x/notes.txt"},
                   {"name":"BudgetSync-1.23.apk","size":1234,"browser_download_url":"https://x/app.apk"}]}
    """.trimIndent()

    @Test fun parsesRelease() {
        val r = GitHubReleases.parse(json)!!
        assertEquals("1.23", r.version)
        assertEquals("BudgetSync 1.23", r.name)
        assertTrue(r.notes.startsWith("Adds updates."))
        assertEquals("https://github.com/o/r/releases/tag/v1.23", r.pageUrl)
        assertEquals("https://x/app.apk", r.apkUrl)
        assertEquals(1234L, r.apkSize)
    }

    @Test fun noApkAsset() {
        val r = GitHubReleases.parse("""{"tag_name":"1.24","assets":[{"name":"a.zip","browser_download_url":"u"}]}""")!!
        assertNull(r.apkUrl)
        assertEquals("1.24", r.version)
    }

    @Test fun skipsDraftsAndPrereleases() {
        assertNull(GitHubReleases.parse("""{"tag_name":"v2","draft":true}"""))
        assertNull(GitHubReleases.parse("""{"tag_name":"v2","prerelease":true}"""))
        assertNull(GitHubReleases.parse("""{"name":"no tag"}"""))
        assertNotNull(GitHubReleases.parse("""{"tag_name":"v2"}"""))
    }

    @Test fun comparesNumerically() {
        assertTrue(GitHubReleases.isNewer("1.23", "1.22"))
        assertTrue(GitHubReleases.isNewer("1.10", "1.9"))
        assertFalse(GitHubReleases.isNewer("1.9", "1.10"))
        assertFalse(GitHubReleases.isNewer("1.22", "1.22"))
        assertEquals(0, GitHubReleases.compare("1.0.0", "1.0"))
        assertTrue(GitHubReleases.isNewer("1.0.1", "1.0"))
        assertTrue(GitHubReleases.isNewer("2.0", "1.99.9"))
    }

    @Test fun ignoresSuffixAndPrefix() {
        assertEquals(0, GitHubReleases.compare("v1.22", "1.22-debug"))
        assertTrue(GitHubReleases.isNewer("v1.23", "1.22-debug"))
    }

    @Test fun latestUrl() {
        assertEquals("https://api.github.com/repos/o/r/releases/latest", GitHubReleases.latestUrl(" o/r/ "))
    }
}
