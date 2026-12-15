package ru.bookreceipts.app.data

import ru.bookreceipts.app.sync.ContentHash
import java.io.File

data class PhotoMeta(
    val sha256: String,
    val size: Long,
    val modified: Long
)

class PhotoIndex(private val db: RecipeDb, private val dir: File) {

    fun sha256(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val file = File(dir, name)
        if (!file.isFile) return null
        val size = file.length()
        val modified = file.lastModified()
        val cached = db.photoMeta(name)
        if (cached != null && cached.size == size && cached.modified == modified) {
            return cached.sha256
        }
        val sha = ContentHash.sha256File(file) ?: return null
        db.putPhotoMeta(name, sha, size, modified)
        return sha
    }

    fun fileBySha(sha: String): File? {
        val name = db.photoNameBySha(sha) ?: return null
        val file = File(dir, name)
        return if (file.isFile) file else null
    }

    fun nameBySha(sha: String): String? = db.photoNameBySha(sha)

    fun count(): Int = dir.listFiles()?.count { it.isFile } ?: 0

    fun store(sha: String, bytes: ByteArray): String? {
        val normalized = sha.lowercase()
        val actual = ContentHash.sha256Hex(bytes)
        if (actual != normalized) return null

        nameBySha(normalized)?.let { existing ->
            if (File(dir, existing).isFile) return existing
        }

        var name = "photo_${normalized.take(8)}.jpg"
        var file = File(dir, name)
        if (file.exists() && ContentHash.sha256File(file) != normalized) {
            name = "photo_${normalized.take(16)}.jpg"
            file = File(dir, name)
            if (file.exists() && ContentHash.sha256File(file) != normalized) {
                name = "photo_$normalized.jpg"
                file = File(dir, name)
            }
        }

        file.writeBytes(bytes)
        db.putPhotoMeta(name, normalized, file.length(), file.lastModified())
        return name
    }
}