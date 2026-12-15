package ru.bookreceipts.app.sync

import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.ShoppingItem
import java.io.File
import java.security.MessageDigest
import kotlin.math.round

object ContentHash {

    private const val RECIPE_PREFIX = "recipe-v2"
    private const val SHOPPING_PREFIX = "shopping-v1"

    fun of(recipe: Recipe, coverSha: String?): String {
        val sb = StringBuilder(512)
        sb.append(RECIPE_PREFIX)
        appendField(sb, recipe.title)
        appendField(sb, recipe.category)
        appendField(sb, recipe.servings.toString())
        appendField(sb, recipe.comment?.trim()?.ifBlank { null })
        appendField(sb, coverSha)
        appendField(sb, recipe.steps.size.toString())
        recipe.steps.forEach { step ->
            appendField(sb, step.text)
            appendField(sb, step.durationSec.toString())
            appendField(sb, step.ingredients.size.toString())
            step.ingredients.forEach { ingredient ->
                appendField(sb, ingredient.name)
                appendField(sb, qtyBits(ingredient.qty))
                appendField(sb, unitKey(ingredient.unit))
                appendField(sb, ingredient.note?.trim()?.ifBlank { null })
                appendField(sb, if (ingredient.optional) "1" else "0")
            }
        }
        return sha256Hex(sb.toString().toByteArray(Charsets.UTF_8))
    }

    fun of(item: ShoppingItem): String {
        val sb = StringBuilder(256)
        sb.append(SHOPPING_PREFIX)
        appendField(sb, item.name.trim())
        appendField(sb, item.qty?.let { java.lang.Double.doubleToLongBits(it).toString() })
        appendField(sb, item.unit.normalized())
        appendField(sb, item.group.trim())
        appendField(sb, if (item.checked) "1" else "0")
        appendField(sb, item.source.normalized())
        appendField(sb, item.note.normalized())
        appendField(sb, item.sort.toString())
        return sha256Hex(sb.toString().toByteArray(Charsets.UTF_8))
    }

    private fun qtyBits(qty: Double?): String? {
        if (qty == null) return null
        val rounded = round(qty * 1000) / 1000
        return java.lang.Double.doubleToLongBits(rounded).toString()
    }

    private fun unitKey(unit: String?): String? =
        unit?.trim()?.lowercase()?.replace('ё', 'е')?.ifBlank { null }

    private fun String?.normalized(): String? = if (isNullOrBlank()) null else trim()

    fun sha256File(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().toHex()
    }.getOrNull()

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun appendField(sb: StringBuilder, value: String?) {
        if (value == null) {
            sb.append("-1:")
            return
        }
        sb.append(value.length).append(':').append(value)
    }

    private fun ByteArray.toHex(): String {
        val out = StringBuilder(size * 2)
        forEach { byte ->
            val value = byte.toInt() and 0xFF
            out.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
        }
        return out.toString()
    }

    private const val HEX = "0123456789abcdef"
}
