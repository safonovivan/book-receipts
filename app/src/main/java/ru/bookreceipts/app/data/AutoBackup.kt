package ru.bookreceipts.app.data

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupFile(
    val name: String,
    val size: Long,
    val modifiedAt: Long
)

fun backupFingerprint(
    recipeStamp: Long,
    shoppingStamp: Long,
    recipes: Int,
    shopping: Int,
    photos: List<String>
): String {
    val payload = buildString {
        append(recipeStamp).append('|')
        append(shoppingStamp).append('|')
        append(recipes).append('|')
        append(shopping).append('|')
        photos.sorted().forEach { append(it).append(';') }
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray())
    return digest.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xFF) }
}

fun backupFileName(timestamp: Long, reason: String, index: Int = 0): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(timestamp))
    val suffix = if (index == 0) "" else "-$index"
    return "auto-$stamp-$reason$suffix.zip"
}

fun uniqueBackupName(existing: Set<String>, timestamp: Long, reason: String): String {
    var index = 0
    while (true) {
        val name = backupFileName(timestamp, reason, index)
        if (name !in existing) return name
        index++
    }
}

fun filesToDelete(files: List<BackupFile>, keep: Int, maxBytes: Long): List<BackupFile> {
    val limit = keep.coerceAtLeast(1)
    val sorted = files.sortedByDescending { it.modifiedAt }
    val delete = mutableListOf<BackupFile>()
    var kept = 0
    var total = 0L
    var stopped = false
    sorted.forEach { file ->
        val keepNewest = kept == 0
        val fits = !stopped && kept < limit && total + file.size <= maxBytes
        if (keepNewest || fits) {
            kept++
            total += file.size
        } else {
            stopped = true
            delete += file
        }
    }
    return delete
}

object AutoBackup {

    enum class Reason(val tag: String) {
        SYNC("sync"),
        IMPORT("import")
    }

    sealed interface Result {
        data class Created(val file: File) : Result
        data object Skipped : Result
        data class Failed(val error: Throwable) : Result
    }

    data class Info(
        val lastBackupAt: Long,
        val count: Int,
        val directory: File
    )

    const val KEEP_COUNT = 5
    const val MAX_BYTES = 200L * 1024 * 1024

    private const val KEY_FINGERPRINT = "auto_backup_fingerprint"
    private const val KEY_FILE = "auto_backup_file"

    fun directory(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "backups").apply { mkdirs() }
    }

    fun backupIfNeeded(
        context: Context,
        db: RecipeDb,
        images: ImageStore,
        reason: Reason
    ): Result {
        val fingerprint = fingerprint(db, images)
        if (reason == Reason.SYNC && fingerprint == db.meta(KEY_FINGERPRINT)) {
            val last = db.meta(KEY_FILE)?.let { File(directory(context), it) }
            if (last != null && last.isFile) return Result.Skipped
        }
        return create(context, db, images, reason, fingerprint)
    }

    fun backup(
        context: Context,
        db: RecipeDb,
        images: ImageStore,
        reason: Reason
    ): Result = create(context, db, images, reason, fingerprint(db, images))

    fun info(context: Context): Info {
        val dir = directory(context)
        val files = archives(dir).sortedByDescending { it.lastModified() }
        return Info(
            lastBackupAt = files.firstOrNull()?.lastModified() ?: 0L,
            count = files.size,
            directory = dir
        )
    }

    private fun fingerprint(db: RecipeDb, images: ImageStore): String = backupFingerprint(
        recipeStamp = db.recipeStamp(),
        shoppingStamp = db.shoppingStamp(),
        recipes = db.count(),
        shopping = db.shoppingCount(),
        photos = images.photoFiles().map { "${it.name}:${it.length()}" }
    )

    private fun create(
        context: Context,
        db: RecipeDb,
        images: ImageStore,
        reason: Reason,
        fingerprint: String
    ): Result {
        val dir = directory(context)
        val timestamp = System.currentTimeMillis()
        val name = uniqueBackupName(dir.list()?.toSet().orEmpty(), timestamp, reason.tag)
        val file = File(dir, name)
        return runCatching {
            FileOutputStream(file).use { output ->
                BackupManager.writeArchive(context, db, images, output)
            }
            db.putMeta(KEY_FINGERPRINT, fingerprint)
            db.putMeta(KEY_FILE, file.name)
            cleanup(dir)
            Result.Created(file) as Result
        }.getOrElse { error ->
            file.delete()
            Result.Failed(error)
        }
    }

    private fun cleanup(dir: File) {
        val files = archives(dir).map { BackupFile(it.name, it.length(), it.lastModified()) }
        filesToDelete(files, KEEP_COUNT, MAX_BYTES).forEach { file ->
            File(dir, file.name).delete()
        }
    }

    private fun archives(dir: File): List<File> = dir.listFiles { file ->
        file.isFile && file.name.startsWith("auto-") && file.name.endsWith(".zip")
    }?.toList().orEmpty()
}
