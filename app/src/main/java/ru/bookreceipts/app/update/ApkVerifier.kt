package ru.bookreceipts.app.update

import android.content.Context
import android.content.pm.PackageManager
import java.io.File

object ApkVerifier {

    fun verify(context: Context, apk: File): String? {
        if (!apk.exists() || apk.length() == 0L) {
            return "Файл обновления не найден"
        }
        val pm = context.packageManager
        val archive = runCatching {
            pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull() ?: return "Не удалось прочитать APK обновления"

        if (archive.packageName != context.packageName) {
            return "Файл относится к другому приложению"
        }
        val currentVersionCode = runCatching {
            pm.getPackageInfo(context.packageName, 0).longVersionCode
        }.getOrDefault(0L)
        if (archive.longVersionCode <= currentVersionCode) {
            return "В файле не более новая версия приложения"
        }

        val archiveSigners = archive.signingInfo?.apkContentsSigners
        val currentSigners = runCatching {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners
        }.getOrNull()
        if (archiveSigners.isNullOrEmpty() || currentSigners.isNullOrEmpty()) {
            return "Не удалось проверить подпись обновления"
        }
        val same = archiveSigners.size == currentSigners.size && archiveSigners.all { signer ->
            currentSigners.any { it.toByteArray().contentEquals(signer.toByteArray()) }
        }
        if (!same) {
            return "Подпись обновления не совпадает с установленным приложением"
        }
        return null
    }
}
