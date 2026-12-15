package ru.bookreceipts.app.data

import kotlin.math.abs
import kotlin.math.round
import java.util.Locale

const val MAX_TITLE_LENGTH = 100
const val MAX_COMMENT_LENGTH = 2000
const val MAX_SERVINGS = 99
const val MAX_STEP_MINUTES = 599
const val MAX_TOTAL_SECONDS = 600 * 60

data class IngredientDraft(
    val key: Long,
    val name: String = "",
    val qty: String = "",
    val unit: String = "",
    val note: String = "",
    val optional: Boolean = false
)

data class StepDraft(
    val key: Long,
    val text: String = "",
    val minutes: String = "",
    val seconds: String = "",
    val ingredients: List<IngredientDraft> = emptyList()
)

data class RecipeDraft(
    val title: String = "",
    val category: String = "Горячее",
    val servings: String = "2",
    val comment: String = "",
    val steps: List<StepDraft> = emptyList()
)

class DraftKeys {
    private var value = 0L

    fun next(): Long = ++value
}

data class RecipeDraftErrors(
    val title: String? = null,
    val servings: String? = null,
    val comment: String? = null,
    val totalTime: String? = null
) {
    val isValid: Boolean
        get() = title == null && servings == null && comment == null && totalTime == null
}

fun newDraft(keys: DraftKeys): RecipeDraft = RecipeDraft(steps = listOf(StepDraft(keys.next())))

fun newStep(keys: DraftKeys): StepDraft = StepDraft(keys.next())

fun newIngredient(keys: DraftKeys): IngredientDraft = IngredientDraft(keys.next())

fun formatQtyInput(qty: Double?): String {
    if (qty == null) return ""
    val rounded = round(qty * 1000) / 1000
    return if (abs(rounded - round(rounded)) < 0.0001) {
        round(rounded).toInt().toString()
    } else {
        String.format(Locale("ru"), "%.3f", rounded).trimEnd('0').trimEnd('.')
    }
}

fun parseQtyInput(text: String): Double? {
    val cleaned = text.trim().replace(',', '.').replace(" ", "")
    if (cleaned.isEmpty()) return null
    return cleaned.toDoubleOrNull()?.takeIf { it >= 0 && it < 1_000_000 }
}

fun stepSeconds(step: StepDraft): Int {
    val minutes = step.minutes.trim().toIntOrNull()?.coerceIn(0, MAX_STEP_MINUTES) ?: 0
    val seconds = step.seconds.trim().toIntOrNull()?.coerceIn(0, 59) ?: 0
    return minutes * 60 + seconds
}

fun draftTotalSeconds(draft: RecipeDraft): Int = draft.steps.sumOf { stepSeconds(it) }

fun validateDraft(draft: RecipeDraft): RecipeDraftErrors {
    val title = draft.title.trim()
    val titleError = when {
        title.isEmpty() -> "Введите название"
        title.length > MAX_TITLE_LENGTH -> "Не длиннее $MAX_TITLE_LENGTH символов"
        else -> null
    }

    val servings = draft.servings.trim().toIntOrNull() ?: 1
    val servingsError = when {
        servings < 1 -> "Хотя бы одна порция"
        servings > MAX_SERVINGS -> "Не больше $MAX_SERVINGS порций"
        else -> null
    }

    val commentError = if (draft.comment.trim().length > MAX_COMMENT_LENGTH) {
        "Не длиннее $MAX_COMMENT_LENGTH символов"
    } else {
        null
    }

    val totalError = if (draftTotalSeconds(draft) > MAX_TOTAL_SECONDS) {
        "Общее время не больше 10 часов"
    } else {
        null
    }

    return RecipeDraftErrors(titleError, servingsError, commentError, totalError)
}

fun Recipe.toDraft(keys: DraftKeys): RecipeDraft = RecipeDraft(
    title = title,
    category = category,
    servings = servings.toString(),
    comment = comment.orEmpty(),
    steps = steps.map { step ->
        StepDraft(
            key = keys.next(),
            text = step.text,
            minutes = if (step.durationSec >= 60) (step.durationSec / 60).toString() else "",
            seconds = if (step.durationSec % 60 > 0) (step.durationSec % 60).toString() else "",
            ingredients = step.ingredients.map { ingredient ->
                IngredientDraft(
                    key = keys.next(),
                    name = ingredient.name,
                    qty = formatQtyInput(ingredient.qty),
                    unit = ingredient.unit.orEmpty(),
                    note = ingredient.note.orEmpty(),
                    optional = ingredient.optional
                )
            }
        )
    }
)

fun RecipeDraft.toRecipe(base: Recipe?, coverPath: String?): Recipe = Recipe(
    id = base?.id ?: 0L,
    uid = base?.uid.orEmpty(),
    title = title.trim(),
    category = category.trim().ifBlank { "Без категории" },
    servings = servings.trim().toIntOrNull()?.coerceIn(1, MAX_SERVINGS) ?: 1,
    coverPath = coverPath,
    comment = comment.trim().ifBlank { null },
    steps = draftSteps(),
    updatedAt = base?.updatedAt ?: 0L,
    updatedBy = base?.updatedBy,
    deletedAt = base?.deletedAt
)

private fun RecipeDraft.draftSteps(): List<RecipeStep> = steps.mapNotNull { step ->
    val ingredients = step.ingredients.mapNotNull { ingredient ->
        val name = ingredient.name.trim()
        if (name.isEmpty()) return@mapNotNull null
        Ingredient(
            name = name,
            qty = parseQtyInput(ingredient.qty),
            unit = ingredient.unit.trim().ifBlank { null },
            note = ingredient.note.trim().ifBlank { null },
            optional = ingredient.optional
        )
    }
    val duration = stepSeconds(step)
    val text = step.text.trim()
    if (text.isEmpty() && duration == 0 && ingredients.isEmpty()) return@mapNotNull null
    RecipeStep(text = text, durationSec = duration, ingredients = ingredients)
}
