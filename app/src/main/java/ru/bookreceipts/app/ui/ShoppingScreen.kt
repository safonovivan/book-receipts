package ru.bookreceipts.app.ui

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeDb
import ru.bookreceipts.app.data.RecipePortion
import ru.bookreceipts.app.data.ShoppingGroup
import ru.bookreceipts.app.data.ShoppingItem
import ru.bookreceipts.app.data.buildShoppingLines
import ru.bookreceipts.app.data.formatQuantity
import ru.bookreceipts.app.data.groupFor
import ru.bookreceipts.app.data.parseAmount
import ru.bookreceipts.app.data.shareText

@Composable
fun ShoppingScreen(
    db: RecipeDb,
    recipes: List<Recipe>,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var items by remember { mutableStateOf<List<ShoppingItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var composing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var portions by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var addDialog by remember { mutableStateOf(false) }
    var confirmRebuild by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        items = withContext(Dispatchers.IO) { db.shoppingItems() }
        loading = false
        composing = items.isEmpty()
    }

    fun reload() {
        scope.launch {
            items = withContext(Dispatchers.IO) { db.shoppingItems() }
        }
    }

    fun build() {
        val chosen = recipes.filter { it.id in selected }.map { recipe ->
            RecipePortion(recipe, portions[recipe.id] ?: recipe.servings)
        }
        val newItems = buildShoppingLines(chosen).map { line ->
            ShoppingItem(
                name = line.name,
                qty = line.qty,
                unit = line.unit,
                group = line.group.title,
                source = line.source
            )
        }
        scope.launch {
            withContext(Dispatchers.IO) { db.replaceShopping(newItems) }
            items = withContext(Dispatchers.IO) { db.shoppingItems() }
            composing = false
            selected = emptySet()
            portions = emptyMap()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (composing) {
                BuildButton(
                    count = selected.size,
                    enabled = selected.isNotEmpty(),
                    onBuild = { build() }
                )
            } else if (items.isNotEmpty()) {
                Column(Modifier.padding(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { addDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text("Добавить", color = MaterialTheme.colorScheme.onSurface)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { db.clearCheckedShopping() }
                                    items = withContext(Dispatchers.IO) { db.shoppingItems() }
                                    if (items.isEmpty()) composing = true
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text("Очистить купленное", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = { confirmRebuild = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text("Собрать заново", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) {
                    Text("‹ Назад", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                Text("Закупка", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                if (!composing && items.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText(items))
                            }
                            context.startActivity(Intent.createChooser(intent, "Поделиться списком"))
                        }
                    ) {
                        Text("Поделиться", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                    }
                } else {
                    Spacer(Modifier.width(72.dp))
                }
            }

            if (loading) {
                Spacer(Modifier.height(24.dp))
                Text(
                    "Загружаем…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                return@Column
            }

            if (composing) {
                ComposeList(
                    recipes = recipes,
                    selected = selected,
                    portions = portions,
                    onToggle = { recipe ->
                        if (recipe.id in selected) {
                            selected = selected - recipe.id
                            portions = portions - recipe.id
                        } else {
                            selected = selected + recipe.id
                            portions = portions + (recipe.id to recipe.servings)
                        }
                    },
                    onServings = { recipe, value ->
                        portions = portions + (recipe.id to value.coerceIn(1, 99))
                    }
                )
            } else {
                ShoppingList(
                    items = items,
                    onToggle = { item ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                db.setShoppingChecked(item.uid, !item.checked)
                            }
                            items = withContext(Dispatchers.IO) { db.shoppingItems() }
                        }
                    }
                )
            }
        }
    }

    if (addDialog) {
        AddItemDialog(
            onDismiss = { addDialog = false },
            onAdd = { name, amountText ->
                val amount = parseAmount(amountText)
                val item = ShoppingItem(
                    name = name.trim(),
                    qty = amount.qty,
                    unit = amount.unit,
                    group = groupFor(name).title
                )
                scope.launch {
                    withContext(Dispatchers.IO) { db.addShopping(item) }
                    items = withContext(Dispatchers.IO) { db.shoppingItems() }
                    addDialog = false
                }
            }
        )
    }

    if (confirmRebuild) {
        AlertDialog(
            onDismissRequest = { confirmRebuild = false },
            title = { Text("Собрать заново?") },
            text = { Text("Текущий список заменится новым из выбранных рецептов.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRebuild = false
                        composing = true
                        selected = emptySet()
                        portions = emptyMap()
                    }
                ) {
                    Text("Собрать", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRebuild = false }) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
private fun ComposeList(
    recipes: List<Recipe>,
    selected: Set<Long>,
    portions: Map<Long, Int>,
    onToggle: (Recipe) -> Unit,
    onServings: (Recipe, Int) -> Unit
) {
    if (recipes.isEmpty()) {
        Text(
            "В книге пока нет рецептов",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                "Выберите рецепты и укажите, на сколько порций готовить",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(recipes, key = { it.id }) { recipe ->
            val checked = recipe.id in selected
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { onToggle(recipe) },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(recipe.title, style = MaterialTheme.typography.titleSmall)
                        if (checked) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    onServings(recipe, (portions[recipe.id] ?: recipe.servings) - 1)
                                }) { Text("−", color = MaterialTheme.colorScheme.onSurface) }
                                Text(
                                    "${portions[recipe.id] ?: recipe.servings} порц.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                TextButton(onClick = {
                                    onServings(recipe, (portions[recipe.id] ?: recipe.servings) + 1)
                                }) { Text("+", color = MaterialTheme.colorScheme.onSurface) }
                            }
                        } else {
                            Text(
                                "В рецепте ${recipe.servings} порц.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShoppingList(items: List<ShoppingItem>, onToggle: (ShoppingItem) -> Unit) {
    if (items.isEmpty()) {
        Text(
            "Список пуст",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
        ShoppingGroup.ordered.forEach { group ->
            val lines = items.filter { it.group == group.title }
            if (lines.isEmpty()) return@forEach
            item(key = "header-${group.title}") {
                Text(
                    group.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)
                )
            }
            items(lines, key = { it.uid }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggle(item) }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = item.checked,
                        onCheckedChange = { onToggle(item) },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            textDecoration = if (item.checked) TextDecoration.LineThrough else null
                        )
                        val amount = formatQuantity(item.qty, item.unit)
                        val details = listOfNotNull(amount.ifBlank { null }, item.source?.let { "из «$it»" })
                        if (details.isNotEmpty()) {
                            Text(
                                details.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun BuildButton(
    count: Int,
    enabled: Boolean,
    onBuild: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Button(
            onClick = onBuild,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                if (count == 0) "Собрать список" else "Собрать список · рецептов: $count",
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AddItemDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый пункт") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Количество, например 1 кг") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onAdd(name, amount) }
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
