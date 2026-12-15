package ru.bookreceipts.app.update

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateRelease(
    val version: String,
    val tag: String,
    val name: String,
    val htmlUrl: String,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String
)

sealed interface UpdateCheck {
    data class Available(val release: UpdateRelease) : UpdateCheck
    data object UpToDate : UpdateCheck
    data class Failure(val message: String) : UpdateCheck
}

private val VERSION_RE = Regex("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)$")
private val SHA256_RE = Regex("^[0-9a-fA-F]{64}$")

fun parseVersion(raw: String?): List<Int>? {
    val match = VERSION_RE.matchEntire(raw?.trim().orEmpty()) ?: return null
    return listOf(
        match.groupValues[1].toIntOrNull() ?: return null,
        match.groupValues[2].toIntOrNull() ?: return null,
        match.groupValues[3].toIntOrNull() ?: return null
    )
}

fun compareVersions(remote: String, current: String): Int? {
    val r = parseVersion(remote) ?: return null
    val c = parseVersion(current) ?: return null
    for (i in 0..2) {
        if (r[i] != c[i]) return r[i].compareTo(c[i])
    }
    return 0
}

fun parseGitHubRelease(json: String, currentVersion: String): UpdateCheck {
    val root = try {
        JSONObject(json)
    } catch (e: Exception) {
        return UpdateCheck.Failure("GitHub вернул неожиданный ответ")
    }
    if (root.optBoolean("draft") || root.optBoolean("prerelease")) {
        return UpdateCheck.Failure("Релиз ещё не опубликован")
    }
    val tag = root.optString("tag_name").trim()
    val parsed = parseVersion(tag)
        ?: return UpdateCheck.Failure("Не удалось разобрать версию релиза")
    val comparison = compareVersions(tag, currentVersion)
        ?: return UpdateCheck.Failure("Не удалось сравнить версии")
    if (comparison <= 0) return UpdateCheck.UpToDate

    val version = parsed.joinToString(".")
    val assets = root.optJSONArray("assets")
        ?: return UpdateCheck.Failure("В релизе не найден APK")
    val apkAssets = mutableListOf<JSONObject>()
    for (i in 0 until assets.length()) {
        val asset = assets.optJSONObject(i) ?: continue
        val name = asset.optString("name").trim()
        if (name.startsWith("book-receipts-", ignoreCase = true) &&
            name.endsWith(".apk", ignoreCase = true)
        ) {
            apkAssets += asset
        }
    }
    val preferredName = "book-receipts-$version.apk"
    val asset = apkAssets.firstOrNull {
        it.optString("name").trim().equals(preferredName, ignoreCase = true)
    } ?: apkAssets.firstOrNull()
        ?: return UpdateCheck.Failure("В релизе не найден APK")

    val apkName = asset.optString("name").trim()
    val apkUrl = asset.optString("browser_download_url").trim()
    if (!apkUrl.startsWith("https://")) {
        return UpdateCheck.Failure("В релизе указана небезопасная ссылка на APK")
    }
    val digest = asset.optString("digest").trim()
    val sha256 = if (digest.startsWith("sha256:", ignoreCase = true)) {
        digest.substring(7).trim()
    } else {
        ""
    }
    if (!SHA256_RE.matches(sha256)) {
        return UpdateCheck.Failure("В релизе не указана контрольная сумма APK")
    }
    return UpdateCheck.Available(
        UpdateRelease(
            version = version,
            tag = tag,
            name = root.optString("name").trim().ifBlank { "Версия $version" },
            htmlUrl = root.optString("html_url").trim(),
            apkName = apkName,
            apkUrl = apkUrl,
            apkSize = asset.optLong("size"),
            sha256 = sha256.lowercase()
        )
    )
}

object UpdateChecker {
    private const val LATEST_URL =
        "https://api.github.com/repos/safonovivan/book-receipts/releases/latest"

    fun check(currentVersion: String, userAgent: String): UpdateCheck {
        return try {
            val connection = URL(LATEST_URL).openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            connection.disconnect()
            when (code) {
                200 -> parseGitHubRelease(body, currentVersion)
                403 -> UpdateCheck.Failure("GitHub временно ограничил проверку обновлений. Попробуйте позже.")
                else -> UpdateCheck.Failure("GitHub ответил кодом $code")
            }
        } catch (e: Exception) {
            UpdateCheck.Failure("Не удалось проверить обновления. Проверьте подключение к интернету.")
        }
    }
}
