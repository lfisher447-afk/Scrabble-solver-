package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object AppMetadata {
    const val GITHUB_REPO_URL = "https://github.com/lfisher447-afk/Scrabble-solver-"
    const val GITHUB_RELEASES_URL = "https://github.com/lfisher447-afk/Scrabble-solver-/releases"
    const val GITHUB_LATEST_API_URL = "https://api.github.com/repos/lfisher447-afk/Scrabble-solver-/releases/latest"
}

data class ChangelogEntry(
    val version: String,
    val dateLabel: String,
    val highlights: List<String>,
    val isCurrent: Boolean = false
)

object AppChangelog {
    val entries: List<ChangelogEntry> = listOf(
        ChangelogEntry(
            version = "v2.0.0",
            dateLabel = "Current Build",
            isCurrent = true,
            highlights = listOf(
                "Unified single-tab Solve-From-Screenshot hub with interactive 15×15 board, tactile 7-tile rack, and instant ranked moves.",
                "Bundled official NWL2023 / NSWL2023 (195K words & instant Scrabble definitions) as primary Scrabble GO dictionary, plus SOWPODS (267K), 25K frequency ranks & 112K etymologies.",
                "Upgraded Scrabble GO solver with tournament rack-leave equity scoring, cross-word math breakdown, bonus hits, and front/back hooks.",
                "Added live Unseen Tile Tracker (100/104 tile bag), Move Detail inspection sheet, and Word Tools sheet (Check, Unscramble & Puzzles).",
                "Upgraded ML Kit screenshot scanner with automatic Scrabble GO vs. WWF board detection and confidence scoring."
            )
        ),
        ChangelogEntry(
            version = "v1.0.2",
            dateLabel = "Previous",
            highlights = listOf(
                "Upgraded to Material 3 Expressive (material3 1.5.0) with MaterialExpressiveTheme and physics-based MotionScheme.expressive().",
                "Added Theme Studio in Settings: System/Dark/Light modes, 5 tabletop accent palettes, Material You dynamic color toggle, and expressive motion toggle.",
                "Added GitHub repository link, in-app release update checker, and full update log.",
                "Added expressive wavy progress indicators during dictionary loading, unscrambling, and OCR scans."
            )
        ),
        ChangelogEntry(
            version = "v1.0.1",
            dateLabel = "Previous",
            highlights = listOf(
                "Added dedicated 7-tile rack screenshot detection on both Unscrambler and Board Solver screens.",
                "Improved ML Kit OCR baseline clustering, corner point-numeral filtering, 2× upscaled bright-strip retry, and blank (?) tile color detection."
            )
        ),
        ChangelogEntry(
            version = "v1.0.0",
            dateLabel = "Initial Release",
            highlights = listOf(
                "Offline Trie-based Unscrambler supporting up to 15 letters + 3 wildcards with filters, sorting, and tap-to-copy.",
                "Interactive 15×15 Board Solver with custom bonus board editor, live auto-suggest, top-15 moves, and screenshot OCR import.",
                "Multi-dictionary Word Check (Scrabble GO NWL2023, UK SOWPODS, Words With Friends) and Daily Puzzles (Wordle, Spelling Bee, Queens).",
                "Custom .txt dictionary importer (NWL2023/CSW21) using zero-permission Storage Access Framework and GitHub Actions APK builder."
            )
        )
    )
}

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String, val latestTag: String) : UpdateCheckState
    data class UpdateAvailable(
        val latestTag: String,
        val releaseName: String,
        val releaseUrl: String,
        val notes: String
    ) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

object UpdateChecker {
    suspend fun checkLatestRelease(currentVersion: String): UpdateCheckState =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(AppMetadata.GITHUB_LATEST_API_URL)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "TileFinder-Android/$currentVersion")
                }

                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext UpdateCheckState.UpToDate(
                        currentVersion = currentVersion,
                        latestTag = "v$currentVersion (no releases published yet)"
                    )
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckState.Error("GitHub returned HTTP $code")
                }

                val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "").ifBlank { "v$currentVersion" }
                val name = json.optString("name", tag)
                val htmlUrl = json.optString("html_url", AppMetadata.GITHUB_RELEASES_URL)
                val notes = json.optString("body", "").take(260)

                if (isNewerVersion(latestTag = tag, currentVersion = currentVersion)) {
                    UpdateCheckState.UpdateAvailable(
                        latestTag = tag,
                        releaseName = name,
                        releaseUrl = htmlUrl,
                        notes = notes
                    )
                } else {
                    UpdateCheckState.UpToDate(currentVersion = currentVersion, latestTag = tag)
                }
            } catch (e: Exception) {
                UpdateCheckState.Error("Unable to reach GitHub: ${e.localizedMessage ?: "Check connection"}")
            } finally {
                connection?.disconnect()
            }
        }

    fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
        val latestParts = parseVersionParts(latestTag)
        val currentParts = parseVersionParts(currentVersion)
        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        return cleaned.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    }
}
