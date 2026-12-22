package ru.bookreceipts.app.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.bookreceipts.app.data.Recipe

@Composable
internal fun RecipeShareDialog(
    recipes: List<Recipe>,
    onDismiss: () -> Unit,
    onShareQr: () -> Unit,
    onShared: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val key = remember(recipes) { recipes.map { it.uid } }
    var excludeComment by remember(key) { mutableStateOf(false) }
    var stepIngredients by remember(key) { mutableStateOf(false) }
    var busy by remember(key) { mutableStateOf(false) }

    val single = recipes.size == 1
    val hasComment = recipes.any { !it.comment.isNullOrBlank() }

    fun sharePdf(a4: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    makeRecipesPdf(
                        context = context,
                        recipes = recipes,
                        includeComment = !excludeComment,
                        a4 = a4,
                        stepIngredients = stepIngredients
                    )
                }
            }
            busy = false
            result.onSuccess { file ->
                val title = if (single) recipes.first().title else "Рецепты (${recipes.size})"
                shareRecipePdf(context, file, title)
                onShared()
            }.onFailure { error ->
                Toast.makeText(
                    context,
                    "Не удалось создать PDF: ${error.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (single) "Поделиться рецептом" else "Поделиться рецептами") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (hasComment) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable {
                            if (!busy) excludeComment = !excludeComment
                        }
                    ) {
                        Checkbox(
                            checked = excludeComment,
                            onCheckedChange = { excludeComment = it },
                            enabled = !busy,
                            colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                        )
                        Text(
                            "Не включать комментарий",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    Text(
                        if (single) "У рецепта нет комментария." else "У выбранных рецептов нет комментариев.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        if (!busy) stepIngredients = !stepIngredients
                    }
                ) {
                    Text(
                        "Ингредиенты под шагами в PDF",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = stepIngredients,
                        onCheckedChange = { if (!busy) stepIngredients = it },
                        enabled = !busy
                    )
                }
                Text(
                    "В PDF под каждым шагом будут его ингредиенты; общий список остаётся.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onShareQr,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text("Поделиться по QR", color = MaterialTheme.colorScheme.onSurface)
                }
                Text(
                    if (single) {
                        "По QR рецепт передаётся целиком — с комментарием и фото."
                    } else {
                        "По QR рецепты передаются целиком — с комментарием и фото."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
                OutlinedButton(
                    onClick = {
                        shareRecipesText(context, recipes, !excludeComment)
                        onShared()
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text("Текст", color = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { sharePdf(false) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text("PDF-карточка для телефона", color = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { sharePdf(true) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text("PDF A4", color = MaterialTheme.colorScheme.onSurface)
                }
                if (busy) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "  Готовим PDF…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}
