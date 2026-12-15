package ru.bookreceipts.app.update

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class UpdateException(message: String) : Exception(message)

object UpdateDownloader {

    fun download(
        release: UpdateRelease,
        dir: File,
        userAgent: String,
        onProgress: (Long, Long) -> Unit
    ): File {
        if (!SHA256_RE.matches(release.sha256)) {
            throw UpdateException("В релизе не указана корректная контрольная сумма APK")
        }
        if (!dir.exists() && !dir.mkdirs()) {
            throw UpdateException("Не удалось создать папку для загрузки")
        }
        val target = File(dir, release.apkName)
        val part = File(dir, release.apkName + ".part")
        if (target.exists()) target.delete()
        if (part.exists()) part.delete()

        var url = URL(release.apkUrl)
        var redirects = 0
        var connection: HttpURLConnection? = null
        while (true) {
            if (!url.protocol.equals("https", ignoreCase = true)) {
                throw UpdateException("Ссылка на обновление должна быть HTTPS")
            }
            val conn = url.openConnection() as? HttpURLConnection
                ?: throw UpdateException("Не удалось открыть ссылку на обновление")
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Accept", "application/octet-stream")
            val code = conn.responseCode
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw UpdateException("GitHub не дал ссылку для скачивания")
                }
                redirects++
                if (redirects > 5) {
                    throw UpdateException("Слишком много перенаправлений при загрузке")
                }
                url = URL(url, location)
                continue
            }
            if (code != 200) {
                conn.disconnect()
                throw UpdateException("Не удалось скачать обновление: код $code")
            }
            connection = conn
            break
        }

        val conn = connection ?: throw UpdateException("Не удалось скачать обновление")
        try {
            val total = if (release.apkSize > 0) {
                release.apkSize
            } else {
                conn.contentLengthLong.takeIf { it > 0 } ?: -1L
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastReport = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 100 || (total > 0 && downloaded == total)) {
                            onProgress(downloaded, total)
                            lastReport = now
                        }
                    }
                }
            }
            onProgress(downloaded, total)
            if (release.apkSize > 0 && downloaded != release.apkSize) {
                throw UpdateException("Размер скачанного файла не совпал")
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(release.sha256, ignoreCase = true)) {
                throw UpdateException("Контрольная сумма APK не совпала")
            }
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            return target
        } catch (t: Throwable) {
            part.delete()
            if (t is UpdateException) throw t
            throw UpdateException("Ошибка загрузки обновления: ${t.message ?: "неизвестно"}")
        } finally {
            conn.disconnect()
        }
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}

private val SHA256_RE = Regex("^[0-9a-fA-F]{64}$")
