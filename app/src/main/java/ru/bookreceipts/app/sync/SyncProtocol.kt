package ru.bookreceipts.app.sync

import org.json.JSONArray
import org.json.JSONObject
import ru.bookreceipts.app.data.Ingredient
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeStep
import ru.bookreceipts.app.data.ShoppingItem
import java.security.MessageDigest
import java.security.SecureRandom

class SyncException(
    val code: String,
    val httpStatus: Int,
    message: String
) : Exception(message)

object SyncProtocol {

    const val VERSION = 1
    const val PREFIX = "/v1"

    const val FEATURE_SHOPPING = "shopping"
    const val FEATURE_SHARE = "share"

    const val MAX_PAGE = 500
    const val MAX_BATCH = 50
    const val MAX_SHOPPING_BATCH = 100
    const val MAX_JSON_BYTES = 16 * 1024 * 1024
    const val MAX_PHOTO_BYTES = 8 * 1024 * 1024
    const val MAX_HEADERS = 64
    const val MAX_HEADER_BYTES = 8 * 1024

    const val TOKEN_TTL_MS = 300_000L
    const val CONFIRM_TIMEOUT_MS = 120_000L
    const val IDLE_TIMEOUT_MS = 120_000L
    const val SESSION_CAP_MS = 600_000L
    const val MAX_AUTH_FAILURES = 5

    private val random = SecureRandom()

    fun randomHex(bytes: Int): String {
        val buffer = ByteArray(bytes)
        random.nextBytes(buffer)
        return buffer.joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    }

    fun pairCode(token: String, libraryId: String, serverNonce: String, clientNonce: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((token + libraryId + serverNonce + clientNonce).toByteArray(Charsets.UTF_8))
        val value = ((digest[0].toLong() and 0xFF) shl 24) or
            ((digest[1].toLong() and 0xFF) shl 16) or
            ((digest[2].toLong() and 0xFF) shl 8) or
            (digest[3].toLong() and 0xFF)
        return (value % 10000).toString().padStart(4, '0')
    }

    fun errorJson(code: String, message: String): JSONObject = JSONObject().apply {
        put("error", JSONObject().apply {
            put("code", code)
            put("message", message)
        })
    }

    fun recipeJson(recipe: Recipe, coverSha: String?): JSONObject {
        val steps = JSONArray()
        recipe.steps.forEach { step ->
            val ingredients = JSONArray()
            step.ingredients.forEach { ingredient ->
                ingredients.put(JSONObject().apply {
                    put("name", ingredient.name)
                    put("qty", ingredient.qty ?: JSONObject.NULL)
                    put("unit", ingredient.unit ?: JSONObject.NULL)
                    put("note", ingredient.note ?: JSONObject.NULL)
                    put("optional", ingredient.optional)
                })
            }
            steps.put(JSONObject().apply {
                put("text", step.text)
                put("durationSec", step.durationSec)
                put("ingredients", ingredients)
            })
        }

        return JSONObject().apply {
            put("uid", recipe.uid)
            put("title", recipe.title)
            put("category", recipe.category)
            put("servings", recipe.servings)
            put("comment", recipe.comment ?: JSONObject.NULL)
            put("timeSec", recipe.timeSeconds)
            put("coverSha256", coverSha ?: JSONObject.NULL)
            put("steps", steps)
            put("updatedAt", recipe.updatedAt)
            put("updatedBy", recipe.updatedBy ?: JSONObject.NULL)
            put("deletedAt", recipe.deletedAt ?: JSONObject.NULL)
            put("hash", ContentHash.of(recipe, coverSha))
        }
    }

    fun recipeFromJson(json: JSONObject, coverPath: String?): Recipe {
        val steps = mutableListOf<RecipeStep>()
        val stepsJson = json.optJSONArray("steps")
        if (stepsJson != null) {
            for (index in 0 until stepsJson.length()) {
                val stepJson = stepsJson.optJSONObject(index) ?: continue
                val ingredients = mutableListOf<Ingredient>()
                val ingredientsJson = stepJson.optJSONArray("ingredients")
                if (ingredientsJson != null) {
                    for (itemIndex in 0 until ingredientsJson.length()) {
                        val item = ingredientsJson.optJSONObject(itemIndex) ?: continue
                        ingredients += Ingredient(
                            name = item.optString("name"),
                            qty = if (item.isNull("qty")) null else item.optDouble("qty"),
                            unit = if (item.isNull("unit")) null else
                                item.optString("unit").ifBlank { null },
                            note = if (item.isNull("note")) null else
                                item.optString("note").ifBlank { null },
                            optional = item.optBoolean("optional")
                        )
                    }
                }
                steps += RecipeStep(
                    text = stepJson.optString("text"),
                    durationSec = stepJson.optInt("durationSec").coerceAtLeast(0),
                    ingredients = ingredients
                )
            }
        }
        return Recipe(
            uid = json.optString("uid"),
            title = json.optString("title"),
            category = json.optString("category"),
            servings = json.optInt("servings"),
            coverPath = coverPath,
            comment = if (json.isNull("comment")) null else json.optString("comment").ifBlank { null },
            steps = steps,
            updatedAt = json.optLong("updatedAt"),
            updatedBy = if (json.isNull("updatedBy")) null else json.optString("updatedBy"),
            deletedAt = if (json.isNull("deletedAt")) null else json.optLong("deletedAt")
        )
    }

    fun coverSha(json: JSONObject): String? =
        if (json.isNull("coverSha256")) null else json.optString("coverSha256").ifBlank { null }

    fun entryJson(entry: SyncEntry): JSONObject = JSONObject().apply {
        put("uid", entry.uid)
        put("updatedAt", entry.updatedAt)
        put("updatedBy", entry.updatedBy ?: JSONObject.NULL)
        put("deletedAt", entry.deletedAt ?: JSONObject.NULL)
        put("hash", entry.hash)
        put("coverSha", entry.coverSha ?: JSONObject.NULL)
    }

    fun entryFromJson(json: JSONObject): SyncEntry = SyncEntry(
        uid = json.optString("uid"),
        updatedAt = json.optLong("updatedAt"),
        updatedBy = if (json.isNull("updatedBy")) null else json.optString("updatedBy"),
        deletedAt = if (json.isNull("deletedAt")) null else json.optLong("deletedAt"),
        hash = json.optString("hash"),
        coverSha = if (json.isNull("coverSha")) null else json.optString("coverSha").ifBlank { null }
    )

    fun manifestJson(entries: List<SyncEntry>, nextCursor: String?): JSONObject {
        val array = JSONArray()
        entries.forEach { array.put(entryJson(it)) }
        return JSONObject().apply {
            put("generatedAt", System.currentTimeMillis())
            put("total", entries.size)
            put("nextCursor", nextCursor ?: JSONObject.NULL)
            put("entries", array)
        }
    }

    fun entriesFromManifest(json: JSONObject): List<SyncEntry> {
        val array = json.optJSONArray("entries") ?: return emptyList()
        val result = mutableListOf<SyncEntry>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            result += entryFromJson(item)
        }
        return result
    }

    fun shoppingItemJson(item: ShoppingItem): JSONObject = JSONObject().apply {
        put("uid", item.uid)
        put("name", item.name)
        if (item.qty != null) put("qty", item.qty) else put("qty", JSONObject.NULL)
        if (item.unit != null) put("unit", item.unit) else put("unit", JSONObject.NULL)
        put("group", item.group)
        put("checked", item.checked)
        if (item.source != null) put("source", item.source) else put("source", JSONObject.NULL)
        if (item.note != null) put("note", item.note) else put("note", JSONObject.NULL)
        put("sort", item.sort)
        put("updatedAt", item.updatedAt)
        if (item.deletedAt != null) put("deletedAt", item.deletedAt) else put("deletedAt", JSONObject.NULL)
        put("hash", ContentHash.of(item))
    }

    fun shoppingItemFromJson(json: JSONObject): ShoppingItem = ShoppingItem(
        uid = json.optString("uid"),
        name = json.optString("name"),
        qty = if (json.isNull("qty")) null else json.optDouble("qty"),
        unit = if (json.isNull("unit")) null else json.optString("unit").ifBlank { null },
        group = json.optString("group"),
        checked = json.optBoolean("checked"),
        source = if (json.isNull("source")) null else json.optString("source").ifBlank { null },
        note = if (json.isNull("note")) null else json.optString("note").ifBlank { null },
        sort = json.optInt("sort"),
        updatedAt = json.optLong("updatedAt"),
        deletedAt = if (json.isNull("deletedAt")) null else json.optLong("deletedAt")
    )

    fun shoppingEntryJson(entry: ShoppingEntry): JSONObject = JSONObject().apply {
        put("uid", entry.uid)
        put("updatedAt", entry.updatedAt)
        if (entry.deletedAt != null) put("deletedAt", entry.deletedAt) else put("deletedAt", JSONObject.NULL)
        put("hash", entry.hash)
    }

    fun shoppingEntryFromJson(json: JSONObject): ShoppingEntry = ShoppingEntry(
        uid = json.optString("uid"),
        updatedAt = json.optLong("updatedAt"),
        deletedAt = if (json.isNull("deletedAt")) null else json.optLong("deletedAt"),
        hash = json.optString("hash")
    )

    fun shoppingManifestJson(
        entries: List<ShoppingEntry>,
        nextCursor: String?,
        total: Int
    ): JSONObject {
        val array = JSONArray()
        entries.forEach { array.put(shoppingEntryJson(it)) }
        return JSONObject().apply {
            put("generatedAt", System.currentTimeMillis())
            put("total", total)
            put("nextCursor", nextCursor ?: JSONObject.NULL)
            put("entries", array)
        }
    }

    fun shoppingEntriesFromManifest(json: JSONObject): List<ShoppingEntry> {
        val array = json.optJSONArray("entries") ?: return emptyList()
        val result = mutableListOf<ShoppingEntry>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            result += shoppingEntryFromJson(item)
        }
        return result
    }
}