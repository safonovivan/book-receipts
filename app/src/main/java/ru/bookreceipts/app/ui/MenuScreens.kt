package ru.bookreceipts.app.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.bookreceipts.app.R
import ru.bookreceipts.app.data.Menu
import ru.bookreceipts.app.data.MenuOps
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipePortion
import ru.bookreceipts.app.data.formatDuration
import kotlin.math.roundToInt

@Composable
fun MenuListScreen(
    menus: List<Menu>,
    recipes: List<Recipe>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    var deleteTarget by remember { mutableStateOf<Menu?>(null) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            HeaderRow(title = "Меню", onBack = onBack)
            if (menus.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Меню пока нет", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Выделите рецепты в книге долгим нажатием и нажмите «В меню».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp)) {
                    items(menus, key = { it.id }) { menu ->
                        val alive = menu.recipeUids.count { uid -> recipes.any { it.uid == uid } }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .clickable { onOpen(menu.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(menu.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (alive == menu.recipeUids.size) "Рецептов: ${menu.recipeUids.size}"
                                        else "Рецептов: ${menu.recipeUids.size} · недоступно: ${menu.recipeUids.size - alive}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { deleteTarget = menu }) {
                                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Удалить меню?") },
            text = { Text("«${target.title}» будет удалено. Рецепты в книге останутся.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target.id)
                    deleteTarget = null
                }) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
fun MenuDetailScreen(
    menu: Menu?,
    recipes: List<Recipe>,
    onBack: () -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onRemoveRecipe: (String) -> Unit,
    onRename: (String) -> Unit,
    onDeleteMenu: () -> Unit,
    onToShopping: (List<RecipePortion>) -> Unit
) {
    if (menu == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Меню не найдено", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onBack) { Text("Назад") }
            }
        }
        return
    }

    var renameOpen by remember(menu.id) { mutableStateOf(false) }
    var deleteOpen by remember(menu.id) { mutableStateOf(false) }
    var renameText by remember(menu.id) { mutableStateOf(menu.title) }
    var shoppingDialog by remember(menu.id) { mutableStateOf(false) }
    val ordered = remember(menu, recipes) { MenuOps.orderedFor(menu, recipes) }
    val availableRecipes: List<Recipe> = remember(ordered) {
        ordered.mapNotNull { it.second }.filter { it.ingredients.isNotEmpty() }
    }
    val density = LocalDensity.current.density
    val thumbTarget = remember(density) { (56 * density * 2).roundToInt().coerceAtLeast(120) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Button(
                    onClick = { shoppingDialog = true },
                    enabled = availableRecipes.isNotEmpty(),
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
                    Icon(
                        painter = painterResource(R.drawable.ic_shopping_add),
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("В закупку", fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            HeaderRow(title = "Меню", onBack = onBack)
            Column(Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(6.dp))
                Text(menu.title, style = MaterialTheme.typography.headlineMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            renameText = menu.title
                            renameOpen = true
                        }
                    ) {
                        Text("Изменить название", color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(onClick = { deleteOpen = true }) {
                        Text("Удалить", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (ordered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "В меню нет рецептов",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(ordered, key = { it.first }) { (uid, recipe) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = recipe != null) { recipe?.let { onOpenRecipe(it.id) } }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RecipeImage(
                                path = recipe?.coverPath,
                                modifier = Modifier
                                    .size(56.dp)
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        RoundedCornerShape(12.dp)
                                    ),
                                targetWidth = thumbTarget
                            )
                            Column(
                                Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    recipe?.title ?: "Рецепт недоступен",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (recipe == null) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                if (recipe != null) {
                                    Text(
                                        "${formatDuration(recipe.timeSeconds)} · ${recipe.servings} порц. · ${recipe.category}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TextButton(onClick = { onRemoveRecipe(uid) }) {
                                Text("Убрать", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (renameOpen) {
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            title = { Text("Название меню") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(MenuOps.MAX_TITLE) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = MenuOps.normalizeTitle(renameText) != null,
                    onClick = {
                        MenuOps.normalizeTitle(renameText)?.let {
                            onRename(it)
                            renameOpen = false
                        }
                    }
                ) {
                    Text("Сохранить", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameOpen = false }) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text("Удалить меню?") },
            text = { Text("«${menu.title}» будет удалено. Рецепты в книге останутся.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteOpen = false
                        onDeleteMenu()
                    }
                ) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteOpen = false }) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (shoppingDialog) {
        AddToShoppingDialog(
            recipes = availableRecipes,
            onDismiss = { shoppingDialog = false },
            onConfirm = { portions ->
                shoppingDialog = false
                onToShopping(portions)
            }
        )
    }
}

@Composable
private fun HeaderRow(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {}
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
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
            textAlign = TextAlign.Center
        )
        trailing()
    }
}
