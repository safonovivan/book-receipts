package ru.bookreceipts.app.update

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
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

        val archiveCertificates = archiveCertificates(pm, apk.absolutePath, archive.signingInfo?.apkContentsSigners)
        val currentCertificates = currentCertificates(pm, context.packageName)
        if (archiveCertificates.isEmpty() || currentCertificates.isEmpty()) {
            return "Не удалось проверить подпись обновления"
        }
        if (!signaturesMatch(archiveCertificates, currentCertificates)) {
            return "Подпись обновления не совпадает с установленным приложением"
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun archiveCertificates(
        pm: PackageManager,
        apkPath: String,
        signingInfoSigners: Array<Signature>?
    ): List<ByteArray> {
        signingInfoSigners?.takeIf { it.isNotEmpty() }?.let { signers ->
            return signers.map { it.toByteArray() }
        }
        val legacy = runCatching {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)?.signatures
        }.getOrNull()
        return legacy?.map { it.toByteArray() }.orEmpty()
    }

    @Suppress("DEPRECATION")
    private fun currentCertificates(pm: PackageManager, packageName: String): List<ByteArray> {
        val signing = runCatching {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners
        }.getOrNull()
        if (!signing.isNullOrEmpty()) {
            return signing.map { it.toByteArray() }
        }
        val legacy = runCatching {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)?.signatures
        }.getOrNull()
        return legacy?.map { it.toByteArray() }.orEmpty()
    }
}

internal fun signaturesMatch(candidate: List<ByteArray>, current: List<ByteArray>): Boolean {
    if (candidate.isEmpty() || current.isEmpty()) return false
    return candidate.size == current.size && candidate.all { signer ->
        current.any { it.contentEquals(signer) }
    }
}
