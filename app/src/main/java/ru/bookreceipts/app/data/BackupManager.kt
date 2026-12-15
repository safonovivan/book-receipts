package ru.bookreceipts.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object BackupManager {

    private const val DB_NAME = "recipes.db"

    fun export(context: Context, db: RecipeDb, images: ImageStore, uri: Uri): Result<Int> =
        runCatching {
            val output = context.contentResolver.openOutputStream(uri)
                ?: error("Не удалось открыть файл для записи")
            output.use { stream -> writeArchive(context, db, images, stream) }
        }

    fun writeArchive(
        context: Context,
        db: RecipeDb,
        images: ImageStore,
        output: OutputStream
    ): Int {
        val recipeCount = db.count()
        val photos = images.photoFiles()
        val dbFile = context.getDatabasePath(DB_NAME)
        db.writableDatabase.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { }
        db.close()

        val tempDb = File(context.cacheDir, "backup-$DB_NAME")
        dbFile.copyTo(tempDb, overwrite = true)
        try {
            ZipOutputStream(output.buffered()).use { zip ->
                addFile(zip, tempDb, DB_NAME)
                photos.forEach { photo ->
                    addFile(zip, photo, "photos/${photo.name}")
                }
                val manifest = JSONObject().apply {
                    put("app", "book-receipts")
                    put("version", 1)
                    put("createdAt", System.currentTimeMillis())
                    put("recipes", recipeCount)
                    put("photos", photos.size)
                }
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toString(2).toByteArray())
                zip.closeEntry()
            }
        } finally {
            tempDb.delete()
        }
        runCatching { db.count() }
        return recipeCount
    }

    fun import(context: Context, db: RecipeDb, uri: Uri): Result<Int> {
        val result = runCatching {
            val tempDir = File(context.cacheDir, "import-${System.currentTimeMillis()}").apply { mkdirs() }
            var total = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input.buffered()).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (name.contains("..")) error("Некорректный архив")
                        if (!entry.isDirectory && isAllowed(name)) {
                            val target = File(tempDir, name)
                            if (!target.canonicalPath.startsWith(tempDir.canonicalPath + File.separator)) {
                                error("Некорректный архив")
                            }
                            target.parentFile?.mkdirs()
                            FileOutputStream(target).use { out -> zip.copyTo(out) }
                            total += target.length()
                            if (total > 600L * 1024 * 1024) error("Архив слишком большой")
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } ?: error("Не удалось открыть архив")

            val manifestFile = File(tempDir, "manifest.json")
            if (manifestFile.isFile) {
                val manifest = JSONObject(manifestFile.readText())
                if (manifest.optInt("version", 1) > 1) error("Версия архива новее")
            }

            val importedDb = File(tempDir, DB_NAME)
            if (!importedDb.isFile) error("В архиве нет recipes.db")
            val importedCount = SQLiteDatabase.openDatabase(
                importedDb.path,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { test ->
                test.rawQuery("SELECT COUNT(*) FROM recipes", null).use { cursor ->
                    if (cursor.moveToFirst()) cursor.getInt(0) else 0
                }
            }

            db.close()
            val stamp = System.currentTimeMillis()
            val dbFile = context.getDatabasePath(DB_NAME)
            if (dbFile.exists()) {
                dbFile.copyTo(File(context.filesDir, "recipes-before-import-$stamp.db"), overwrite = true)
            }
            importedDb.copyTo(dbFile, overwrite = true)
            File(dbFile.path + "-wal").delete()
            File(dbFile.path + "-shm").delete()
            File(dbFile.path + "-journal").delete()

            val photosDir = File(context.filesDir, "photos")
            val oldPhotos = File(context.filesDir, "photos-before-import-$stamp")
            if (photosDir.exists() && !photosDir.renameTo(oldPhotos)) {
                error("Не удалось сохранить старые фото")
            }
            photosDir.mkdirs()
            File(tempDir, "photos").listFiles()?.filter { it.isFile }?.forEach { photo ->
                photo.copyTo(File(photosDir, photo.name), overwrite = true)
            }
            importedCount
        }
        runCatching { db.count() }
        return result
    }

    private fun isAllowed(name: String): Boolean {
        return name == "manifest.json" || name == DB_NAME || name.startsWith("photos/")
    }

    private fun addFile(zip: ZipOutputStream, file: File, name: String) {
        if (!file.isFile) return
        zip.putNextEntry(ZipEntry(name))
        file.inputStream().buffered().use { it.copyTo(zip) }
        zip.closeEntry()
    }
}
