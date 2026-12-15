package ru.bookreceipts.app.data

data class Ingredient(
    val name: String,
    val qty: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val optional: Boolean = false
)

data class RecipeStep(
    val text: String,
    val durationSec: Int = 0,
    val ingredients: List<Ingredient> = emptyList()
)

data class Recipe(
    val id: Long = 0L,
    val uid: String = "",
    val title: String,
    val category: String,
    val servings: Int,
    val coverPath: String?,
    val comment: String? = null,
    val steps: List<RecipeStep> = emptyList(),
    val updatedAt: Long = 0L,
    val updatedBy: String? = null,
    val deletedAt: Long? = null
) {
    val timeSeconds: Int get() = steps.sumOf { it.durationSec.coerceAtLeast(0) }

    val timeMinutes: Int get() = if (timeSeconds <= 0) 0 else (timeSeconds + 59) / 60

    val ingredients: List<Ingredient> get() = steps.flatMap { it.ingredients }
}

fun formatDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val totalMinutes = safe / 60
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        safe == 0 -> "0 мин"
        safe < 60 -> "меньше минуты"
        hours == 0 -> "$minutes мин"
        minutes == 0 -> "$hours ч"
        else -> "$hours ч $minutes мин"
    }
}
