package ru.bookreceipts.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class MenuStore(private val file: File) {

    constructor(context: android.content.Context) : this(File(context.filesDir, FILE_NAME))

    fun load(): List<Menu> {
        if (!file.exists()) return emptyList()
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return MenuCodec.decode(text)
    }

    fun create(rawTitle: String, recipeUids: List<String>): List<Menu> {
        val updated = MenuOps.create(
            existing = load(),
            rawTitle = rawTitle,
            recipeUids = recipeUids,
            now = System.currentTimeMillis(),
            newId = { UUID.randomUUID().toString() }
        )
        save(updated)
        return updated
    }

    fun addRecipes(menuId: String, recipeUids: List<String>): List<Menu> {
        val updated = MenuOps.addRecipes(load(), menuId, recipeUids, System.currentTimeMillis())
        save(updated)
        return updated
    }

    fun removeRecipe(menuId: String, recipeUid: String): List<Menu> {
        val updated = MenuOps.removeRecipe(load(), menuId, recipeUid, System.currentTimeMillis())
        save(updated)
        return updated
    }

    fun rename(menuId: String, rawTitle: String): List<Menu> {
        val updated = MenuOps.rename(load(), menuId, rawTitle, System.currentTimeMillis())
        save(updated)
        return updated
    }

    fun delete(menuId: String): List<Menu> {
        val updated = MenuOps.delete(load(), menuId)
        save(updated)
        return updated
    }

    private fun save(menus: List<Menu>) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "$FILE_NAME.tmp")
        temp.writeText(MenuCodec.encode(menus), Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            file.writeText(MenuCodec.encode(menus), Charsets.UTF_8)
            temp.delete()
        }
    }

    companion object {
        const val FILE_NAME = "menus.json"
    }
}

object MenuCodec {
    fun encode(menus: List<Menu>): String {
        val array = JSONArray()
        menus.forEach { menu ->
            val obj = JSONObject()
            obj.put("id", menu.id)
            obj.put("title", menu.title)
            obj.put("updatedAt", menu.updatedAt)
            val uids = JSONArray()
            menu.recipeUids.forEach { uids.put(it) }
            obj.put("recipes", uids)
            array.put(obj)
        }
        return array.toString()
    }

    fun decode(text: String): List<Menu> {
        if (text.isBlank()) return emptyList()
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<Menu>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val title = obj.optString("title").trim()
            if (id.isEmpty() || title.isEmpty()) continue
            val uids = obj.optJSONArray("recipes")
            val list = mutableListOf<String>()
            if (uids != null) {
                for (j in 0 until uids.length()) {
                    val uid = uids.optString(j).trim()
                    if (uid.isNotEmpty()) list += uid
                }
            }
            result += Menu(
                id = id,
                title = title.take(MenuOps.MAX_TITLE),
                recipeUids = list.distinct(),
                updatedAt = obj.optLong("updatedAt", 0L)
            )
        }
        return MenuOps.normalize(result)
    }
}
