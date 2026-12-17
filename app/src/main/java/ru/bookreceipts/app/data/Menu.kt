package ru.bookreceipts.app.data

data class Menu(
    val id: String,
    val title: String,
    val recipeUids: List<String>,
    val updatedAt: Long
)

internal object MenuOps {
    const val DEFAULT_TITLE = "Меню"
    const val MAX_TITLE = 40

    fun normalizeTitle(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return trimmed.take(MAX_TITLE)
    }

    fun normalize(raw: List<Menu>): List<Menu> = raw
        .map { menu ->
            menu.copy(
                title = menu.title.trim().take(MAX_TITLE),
                recipeUids = menu.recipeUids.filter { it.isNotBlank() }.distinct()
            )
        }
        .filter { it.title.isNotEmpty() && it.recipeUids.isNotEmpty() }

    fun create(
        existing: List<Menu>,
        rawTitle: String,
        recipeUids: List<String>,
        now: Long,
        newId: () -> String
    ): List<Menu> {
        val title = normalizeTitle(rawTitle) ?: return existing
        val unique = recipeUids.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return existing
        val menu = Menu(id = newId(), title = title, recipeUids = unique, updatedAt = now)
        return existing + menu
    }

    fun addRecipes(
        menus: List<Menu>,
        menuId: String,
        recipeUids: List<String>,
        now: Long
    ): List<Menu> {
        val unique = recipeUids.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return menus
        return menus.map { menu ->
            if (menu.id != menuId) return@map menu
            val merged = menu.recipeUids + unique.filter { it !in menu.recipeUids }
            if (merged == menu.recipeUids) menu else menu.copy(recipeUids = merged, updatedAt = now)
        }
    }

    fun removeRecipe(menus: List<Menu>, menuId: String, recipeUid: String, now: Long): List<Menu> =
        menus.map { menu ->
            if (menu.id != menuId || recipeUid !in menu.recipeUids) return@map menu
            val remaining = menu.recipeUids - recipeUid
            if (remaining.isEmpty()) null else menu.copy(recipeUids = remaining, updatedAt = now)
        }.filterNotNull()

    fun rename(
        menus: List<Menu>,
        menuId: String,
        rawTitle: String,
        now: Long
    ): List<Menu> {
        val title = normalizeTitle(rawTitle) ?: return menus
        return menus.map { menu ->
            if (menu.id != menuId || menu.title == title) menu
            else menu.copy(title = title, updatedAt = now)
        }
    }

    fun delete(menus: List<Menu>, menuId: String): List<Menu> =
        menus.filter { it.id != menuId }

    fun find(menus: List<Menu>, menuId: String): Menu? = menus.firstOrNull { it.id == menuId }

    fun orderedFor(
        menu: Menu,
        recipes: List<Recipe>
    ): List<Pair<String, Recipe?>> =
        menu.recipeUids.map { uid -> uid to recipes.firstOrNull { it.uid == uid } }
}
