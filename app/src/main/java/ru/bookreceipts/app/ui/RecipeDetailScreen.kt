package ru.bookreceipts.app.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.bookreceipts.app.R
import ru.bookreceipts.app.data.Ingredient
import ru.bookreceipts.app.data.ListedIngredient
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeStep
import ru.bookreceipts.app.data.formatDuration
import ru.bookreceipts.app.data.formatQuantity
import ru.bookreceipts.app.data.generalIngredients
import kotlin.math.roundToInt

@Composable
fun DetailScreen(
    recipe: Recipe?,
    onBack: () -> Unit,
    onEdit: (Recipe) -> Unit,
    onCook: (Recipe) -> Unit,
    onDelete: (Recipe) -> Unit,
    onShareQr: (Recipe) -> Unit,
    onAddToShopping: (Recipe, Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var bySteps by remember(recipe?.uid) { mutableStateOf(true) }
    var shareOpen by remember(recipe?.uid) { mutableStateOf(false) }
    var excludeComment by remember(recipe?.uid) { mutableStateOf(false) }
    var addToShopping by remember(recipe?.uid) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    if (recipe == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Рецепт не найден", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onBack) { Text("Назад") }
            }
        }
        return
    }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val imageTargetWidth = remember(configuration.screenWidthDp, density) {
        fullImageTarget((configuration.screenWidthDp * density).roundToInt())
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(300.dp)
            ) {
                RecipeImage(
                    path = recipe.coverPath,
                    modifier = Modifier.fillMaxSize(),
                    targetWidth = imageTargetWidth
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        modifier = Modifier
                            .size(40.dp)
                            .clickable(onClick = onBack)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("‹", fontSize = 28.sp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            modifier = Modifier.clickable { onEdit(recipe) }
                        ) {
                            Text(
                                "Изменить",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            modifier = Modifier.clickable { confirmDelete = true }
                        ) {
                            Text(
                                "Удалить",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(Modifier.padding(20.dp)) {
                Text(recipe.title, style = MaterialTheme.typography.headlineMedium)
                Text(
                    listOf(
                        formatDuration(recipe.timeSeconds),
                        "${recipe.servings} порц.",
                        recipe.category
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )

                recipe.comment?.takeIf { it.isNotBlank() }?.let { comment ->
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "Комментарий",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                comment,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 18.dp), color = MaterialTheme.colorScheme.outline)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ViewModeChip("По шагам", bySteps) { bySteps = true }
                    ViewModeChip("Общий список", !bySteps) { bySteps = false }
                }
                Spacer(Modifier.height(14.dp))

                if (bySteps) {
                    if (recipe.steps.isEmpty()) {
                        Text(
                            "Шагов пока нет",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        recipe.steps.forEachIndexed { index, step ->
                            StepCard(index = index, step = step)
                        }
                    }
                } else {
                    val listed = generalIngredients(recipe)
                    if (listed.isEmpty()) {
                        Text(
                            "Ингредиентов пока нет",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        listed.forEach { ingredient ->
                            ListedIngredientRow(ingredient)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { shareOpen = true },
                        modifier = Modifier.size(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(0.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = "Поделиться",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    OutlinedButton(
                        onClick = { addToShopping = true },
                        enabled = recipe.ingredients.isNotEmpty(),
                        modifier = Modifier.size(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(0.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shopping_add),
                            contentDescription = "В закупку",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Button(
                        onClick = { onCook(recipe) },
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text("Готовлю", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить рецепт?") },
            text = {
                Text(
                    "«${recipe.title}» исчезнет из книги и удалится на втором телефоне " +
                        "при следующей синхронизации. Фотография останется в памяти."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete(recipe)
                    }
                ) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (shareOpen) {
        fun sharePdf(a4: Boolean) {
            if (busy) return
            busy = true
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        makeRecipePdf(context, recipe, !excludeComment, a4)
                    }
                }
                busy = false
                result.onSuccess { file ->
                    shareOpen = false
                    shareRecipePdf(context, file, recipe.title)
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
            onDismissRequest = { if (!busy) shareOpen = false },
            title = { Text("Поделиться рецептом") },
            text = {
                Column {
                    if (recipe.comment.isNullOrBlank()) {
                        Text(
                            "У рецепта нет комментария.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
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
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            shareOpen = false
                            onShareQr(recipe)
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text("Поделиться по QR", color = MaterialTheme.colorScheme.onSurface)
                    }
                    Text(
                        "По QR рецепт передаётся целиком — с комментарием и фото.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                    )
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
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        shareRecipeText(context, recipe, !excludeComment)
                        shareOpen = false
                    }
                ) {
                    Text("Текст", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { shareOpen = false }, enabled = !busy) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (addToShopping) {
        AddToShoppingDialog(
            recipes = listOf(recipe),
            onDismiss = { addToShopping = false },
            onConfirm = { portions ->
                addToShopping = false
                portions.firstOrNull()?.let { onAddToShopping(recipe, it.servings) }
            }
        )
    }
}

@Composable
private fun ViewModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.inverseSurface else Color.Transparent,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
        )
    }
}

@Composable
private fun StepCard(index: Int, step: RecipeStep) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface, modifier = Modifier.size(24.dp)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", color = MaterialTheme.colorScheme.inverseOnSurface, fontSize = 12.sp)
                    }
                }
                Text(
                    "Шаг ${index + 1}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 8.dp)
                )
                Spacer(Modifier.weight(1f))
                if (step.durationSec > 0) {
                    Text(
                        formatDuration(step.durationSec),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (step.text.isNotBlank()) {
                Text(
                    step.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            if (step.ingredients.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                step.ingredients.forEach { ingredient -> IngredientRow(ingredient) }
            }
        }
    }
}

@Composable
private fun IngredientRow(ingredient: Ingredient) {
    IngredientLine(
        name = ingredient.name,
        qty = ingredient.qty,
        unit = ingredient.unit,
        note = ingredient.note,
        optional = ingredient.optional
    )
}

@Composable
private fun ListedIngredientRow(ingredient: ListedIngredient) {
    IngredientLine(
        name = ingredient.name,
        qty = ingredient.qty,
        unit = ingredient.unit,
        note = ingredient.note,
        optional = ingredient.optional
    )
}

@Composable
private fun IngredientLine(
    name: String,
    qty: Double?,
    unit: String?,
    note: String?,
    optional: Boolean
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Column(horizontalAlignment = Alignment.End) {
            val amount = formatQuantity(qty, unit)
            if (amount.isNotBlank()) {
                Text(amount, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val extras = listOfNotNull(
                note?.takeIf { it.isNotBlank() },
                if (optional) "по желанию" else null
            )
            if (extras.isNotEmpty()) {
                Text(
                    extras.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
