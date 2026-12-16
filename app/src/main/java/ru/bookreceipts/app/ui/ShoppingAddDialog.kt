package ru.bookreceipts.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipePortion

@Composable
fun AddToShoppingDialog(
    recipes: List<Recipe>,
    onDismiss: () -> Unit,
    onConfirm: (List<RecipePortion>) -> Unit
) {
    val recipeIds = remember(recipes) { recipes.map { it.id } }
    val initialPortions = remember(recipeIds) {
        recipes.associate { it.id to it.servings.coerceIn(1, 99) }
    }
    var portions by remember(recipeIds) { mutableStateOf(initialPortions) }
    val hasAnyIngredients = recipes.any { it.ingredients.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (recipes.size == 1) "Добавить в закупку" else "Добавить в закупку · ${recipes.size}"
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (recipes.size == 1) {
                    Text(recipes.first().title, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    if (recipes.size == 1) "Укажите число порций" else "Укажите число порций для каждого рецепта",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                recipes.forEach { recipe ->
                    if (recipe.ingredients.isEmpty()) {
                        Text(
                            "${recipe.title} — нет ингредиентов",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    } else {
                        Column(Modifier.padding(top = 10.dp)) {
                            if (recipes.size > 1) {
                                Text(recipe.title, style = MaterialTheme.typography.titleSmall)
                            }
                            val current = (portions[recipe.id] ?: recipe.servings).coerceIn(1, 99)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = {
                                        portions = portions + (recipe.id to (current - 1).coerceAtLeast(1))
                                    }
                                ) {
                                    Text("−", color = MaterialTheme.colorScheme.onSurface)
                                }
                                Text(
                                    "$current порц.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                TextButton(
                                    onClick = {
                                        portions = portions + (recipe.id to (current + 1).coerceAtMost(99))
                                    }
                                ) {
                                    Text("+", color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }
                if (!hasAnyIngredients) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "В выбранных рецептах нет ингредиентов",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = hasAnyIngredients,
                onClick = {
                    onConfirm(
                        recipes.map { recipe ->
                            RecipePortion(
                                recipe = recipe,
                                servings = (portions[recipe.id] ?: recipe.servings).coerceIn(1, 99)
                            )
                        }
                    )
                }
            ) {
                Text("Добавить", color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}
