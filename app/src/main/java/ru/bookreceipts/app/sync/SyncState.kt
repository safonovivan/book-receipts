package ru.bookreceipts.app.sync

import org.json.JSONArray
import org.json.JSONObject
import ru.bookreceipts.app.data.PhotoIndex
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeDb
import java.io.File

object SyncState {

    const val PROTOCOL_VERSION = 1

    fun build(db: RecipeDb, photos: PhotoIndex): JSONObject {
        val recipes = JSONArray()
        db.allIncludingDeleted().forEach { recipe ->
            recipes.put(recipeJson(recipe, photos.sha256(recipe.coverPath)))
        }
        val shopping = JSONArray()
        db.shoppingItemsIncludingDeleted().forEach { item ->
            shopping.put(SyncProtocol.shoppingItemJson(item))
        }
        return JSONObject().apply {
            put("app", "book-receipts")
            put("protocol", PROTOCOL_VERSION)
            put("schemaVersion", RecipeDb.SCHEMA_VERSION)
            put("libraryId", db.meta("library_id").orEmpty())
            put("libraryName", db.meta("library_name").orEmpty())
            put("deviceId", db.deviceId())
            put("deviceName", db.meta("device_name").orEmpty())
            put("generatedAt", System.currentTimeMillis())
            put("recipes", recipes)
            put("shopping", shopping)
        }
    }

    fun write(db: RecipeDb, photos: PhotoIndex, file: File): File {
        file.writeText(build(db, photos).toString(2), Charsets.UTF_8)
        return file
    }

    fun recipeJson(recipe: Recipe, coverSha: String?): JSONObject =
        SyncProtocol.recipeJson(recipe, coverSha).apply {
            put("coverPath", recipe.coverPath ?: JSONObject.NULL)
        }

    fun recipeFromJson(json: JSONObject): Recipe {
        val coverPath = if (json.isNull("coverPath")) null else json.optString("coverPath")
        return SyncProtocol.recipeFromJson(json, coverPath?.ifBlank { null })
    }
}
