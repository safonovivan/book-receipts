package ru.bookreceipts.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.bookreceipts.app.data.DraftKeys
import ru.bookreceipts.app.data.ImageStore
import ru.bookreceipts.app.data.IngredientDraft
import ru.bookreceipts.app.data.MAX_STEP_MINUTES
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeDraft
import ru.bookreceipts.app.data.StepDraft
import ru.bookreceipts.app.data.filterCategoryChips
import ru.bookreceipts.app.data.draftTotalSeconds
import ru.bookreceipts.app.data.formatDuration
import ru.bookreceipts.app.data.newDraft
import ru.bookreceipts.app.data.newIngredient
import ru.bookreceipts.app.data.newStep
import ru.bookreceipts.app.data.toDraft
import ru.bookreceipts.app.data.toRecipe
import ru.bookreceipts.app.data.validateDraft
import java.io.File
import kotlin.math.roundToInt

private val COMMON_UNITS = listOf(
    "г", "кг", "мл", "л", "шт", "ст. л.", "ч. л.", "зубч.", "пучок", "щепотка",
    "стакан", "по вкусу"
)

@Composable
fun RecipeEditorScreen(
    initial: Recipe?,
    images: ImageStore,
    categories: List<String>,
    onCancel: () -> Unit,
    onSave: (Recipe) -> Unit
) {
    val scope = rememberCoroutineScope()
    val keys = remember(initial) { DraftKeys() }
    var draft by remember(initial) {
        mutableStateOf(initial?.toDraft(keys) ?: newDraft(keys))
    }
    var coverPath by remember(initial) { mutableStateOf(initial?.coverPath) }
    var saving by remember { mutableStateOf(false) }
    var showErrors by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val hasCamera = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    var showPhotoSource by remember { mutableStateOf(false) }
    var showCameraDenied by remember { mutableStateOf(false) }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }

    val errors = validateDraft(draft)
    val totalSeconds = draftTotalSeconds(draft)
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val coverTargetWidth = remember(configuration.screenWidthDp, density) {
        fullImageTarget((configuration.screenWidthDp * density).roundToInt())
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = withContext(Dispatchers.IO) { images.importUri(uri) }
                if (path != null) coverPath = path
            }
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val path = pendingCameraPath
        pendingCameraPath = null
        if (path != null) {
            val file = File(path)
            if (success && file.exists()) {
                scope.launch {
                    val imported = withContext(Dispatchers.IO) { images.importFile(file) }
                    file.delete()
                    if (imported != null) coverPath = imported
                }
            } else {
                file.delete()
            }
        }
    }

    fun launchCamera() {
        if (!hasCamera) {
            Toast.makeText(context, "Камера недоступна", Toast.LENGTH_SHORT).show()
            return
        }
        val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo_${System.currentTimeMillis()}.jpg")
        pendingCameraPath = file.absolutePath
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            camera.launch(uri)
        } catch (t: Throwable) {
            pendingCameraPath = null
            file.delete()
            Toast.makeText(context, "Не удалось открыть камеру", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchCamera()
        } else {
            showCameraDenied = true
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (initial == null) {
                    TextButton(onClick = onCancel) {
                        Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    BackIconButton(onClick = onCancel)
                }
                Text(
                    if (initial == null) "Новый рецепт" else "Редактировать",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        if (!errors.isValid) {
                            showErrors = true
                        } else if (!saving) {
                            saving = true
                            onSave(draft.toRecipe(initial, coverPath))
                        }
                    },
                    enabled = !saving
                ) {
                    Text(
                        "Сохранить",
                        color = if (errors.isValid && !saving) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clickable { showPhotoSource = true }
                ) {
                    if (coverPath != null) {
                        RecipeImage(
                            path = coverPath,
                            modifier = Modifier.fillMaxSize(),
                            targetWidth = coverTargetWidth
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text(
                                "Добавить фото",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                if (coverPath != null) {
                    TextButton(
                        onClick = { coverPath = null },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Убрать фото", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                } else {
                    Spacer(Modifier.height(14.dp))
                }

                OutlinedTextField(
                    value = draft.title,
                    onValueChange = { draft = draft.copy(title = it) },
                    label = { Text("Название") },
                    isError = showErrors && errors.title != null,
                    supportingText = {
                        val hint = errors.title
                        if (showErrors && hint != null) Text(hint, color = MaterialTheme.colorScheme.error)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(10.dp))
                val visibleCategories = filterCategoryChips(categories, draft.category)
                if (visibleCategories.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(visibleCategories) { item ->
                            val selected = item == draft.category.trim()
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) MaterialTheme.colorScheme.inverseSurface else Color.Transparent,
                                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.clickable { draft = draft.copy(category = item) }
                            ) {
                                Text(
                                    item,
                                    color = if (selected) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = draft.category,
                    onValueChange = { draft = draft.copy(category = it) },
                    label = { Text("Категория") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(12.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = draft.servings,
                        onValueChange = { value ->
                            draft = draft.copy(servings = value.filter { it.isDigit() })
                        },
                        label = { Text("Порции") },
                        isError = showErrors && errors.servings != null,
                        supportingText = {
                            val hint = errors.servings
                            if (showErrors && hint != null) Text(hint, color = MaterialTheme.colorScheme.error)
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = formatDuration(totalSeconds),
                        onValueChange = {},
                        label = { Text("Общее время") },
                        readOnly = true,
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = draft.comment,
                    onValueChange = { draft = draft.copy(comment = it) },
                    label = { Text("Комментарий") },
                    placeholder = { Text("Заметка к рецепту, по желанию") },
                    isError = showErrors && errors.comment != null,
                    supportingText = {
                        val hint = errors.comment
                        if (showErrors && hint != null) Text(hint, color = MaterialTheme.colorScheme.error)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Шаги", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Всего: ${formatDuration(totalSeconds)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (showErrors && errors.totalTime != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (showErrors && errors.totalTime != null) {
                    Text(
                        errors.totalTime,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))

                draft.steps.forEachIndexed { index, step ->
                    key(step.key) {
                        StepEditorCard(
                            index = index,
                            step = step,
                            keys = keys,
                            canMoveUp = index > 0,
                            canMoveDown = index < draft.steps.lastIndex,
                            onChange = { updated ->
                                draft = draft.copy(
                                    steps = draft.steps.map { if (it.key == updated.key) updated else it }
                                )
                            },
                            onRemove = {
                                draft = draft.copy(
                                    steps = draft.steps.filterNot { it.key == step.key }
                                )
                            },
                            onMoveUp = {
                                draft = draft.copy(steps = draft.steps.swap(index, index - 1))
                            },
                            onMoveDown = {
                                draft = draft.copy(steps = draft.steps.swap(index, index + 1))
                            }
                        )
                    }
                }

                OutlinedButton(
                    onClick = { draft = draft.copy(steps = draft.steps + newStep(keys)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text("Добавить шаг", color = MaterialTheme.colorScheme.onSurface)
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showPhotoSource) {
        AlertDialog(
            onDismissRequest = { showPhotoSource = false },
            title = { Text(if (coverPath == null) "Добавить фото" else "Заменить фото") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            showPhotoSource = false
                            picker.launch("image/*")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Из галереи")
                    }
                    if (hasCamera) {
                        TextButton(
                            onClick = {
                                showPhotoSource = false
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                    launchCamera()
                                } else {
                                    cameraPermission.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Сделать фото")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPhotoSource = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showCameraDenied) {
        AlertDialog(
            onDismissRequest = { showCameraDenied = false },
            title = { Text("Нужен доступ к камере") },
            text = { Text("Чтобы сделать фото блюда, разрешите приложению использовать камеру в настройках.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCameraDenied = false
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        runCatching { context.startActivity(intent) }.onFailure {
                            Toast.makeText(context, "Не удалось открыть настройки", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Открыть настройки")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCameraDenied = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

private fun List<StepDraft>.swap(from: Int, to: Int): List<StepDraft> {
    if (from !in indices || to !in indices) return this
    val items = toMutableList()
    val value = items.removeAt(from)
    items.add(to, value)
    return items
}

@Composable
private fun StepEditorCard(
    index: Int,
    step: StepDraft,
    keys: DraftKeys,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onChange: (StepDraft) -> Unit,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Шаг ${index + 1}", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onMoveUp, enabled = canMoveUp) {
                    Text("↑", color = if (canMoveUp) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant, fontSize = 16.sp)
                }
                TextButton(onClick = onMoveDown, enabled = canMoveDown) {
                    Text("↓", color = if (canMoveDown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant, fontSize = 16.sp)
                }
                TextButton(onClick = onRemove) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }

            OutlinedTextField(
                value = step.text,
                onValueChange = { onChange(step.copy(text = it)) },
                label = { Text("Что делаем") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(12.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = step.minutes,
                    onValueChange = { value ->
                        val digits = value.filter { it.isDigit() }.take(3)
                        onChange(step.copy(minutes = digits))
                    },
                    label = { Text("Мин") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = step.seconds,
                    onValueChange = { value ->
                        val digits = value.filter { it.isDigit() }.take(2)
                        onChange(step.copy(seconds = digits))
                    },
                    label = { Text("Сек") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                Text(
                    "до $MAX_STEP_MINUTES мин",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .width(84.dp)
                )
            }

            if (step.ingredients.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }

            step.ingredients.forEach { ingredient ->
                key(ingredient.key) {
                    IngredientEditorRow(
                        ingredient = ingredient,
                        onChange = { updated ->
                            onChange(
                                step.copy(
                                    ingredients = step.ingredients.map {
                                        if (it.key == updated.key) updated else it
                                    }
                                )
                            )
                        },
                        onRemove = {
                            onChange(
                                step.copy(
                                    ingredients = step.ingredients.filterNot {
                                        it.key == ingredient.key
                                    }
                                )
                            )
                        }
                    )
                }
            }

            TextButton(
                onClick = {
                    onChange(step.copy(ingredients = step.ingredients + newIngredient(keys)))
                },
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text("+ Ингредиент", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun IngredientEditorRow(
    ingredient: IngredientDraft,
    onChange: (IngredientDraft) -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        Column(Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = ingredient.name,
                    onValueChange = { onChange(ingredient.copy(name = it)) },
                    label = { Text("Название") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(Modifier.width(6.dp))
                OutlinedTextField(
                    value = ingredient.qty,
                    onValueChange = { value ->
                        onChange(
                            ingredient.copy(
                                qty = value.filter { it.isDigit() || it == ',' || it == '.' }
                            )
                        )
                    },
                    label = { Text("Кол-во") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(84.dp),
                    shape = RoundedCornerShape(10.dp)
                )
                TextButton(onClick = onRemove) {
                    Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UnitField(
                    value = ingredient.unit,
                    onValueChange = { onChange(ingredient.copy(unit = it)) },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                OutlinedTextField(
                    value = ingredient.note,
                    onValueChange = { onChange(ingredient.copy(note = it)) },
                    label = { Text("Заметка") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .clickable { onChange(ingredient.copy(optional = !ingredient.optional)) }
            ) {
                Checkbox(
                    checked = ingredient.optional,
                    onCheckedChange = { onChange(ingredient.copy(optional = it)) },
                    colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                )
                Text("по желанию", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun UnitField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier
) {
    var picker by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("Ед.") },
        singleLine = true,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        trailingIcon = {
            TextButton(
                onClick = { picker = true },
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )

    if (picker) {
        AlertDialog(
            onDismissRequest = { picker = false },
            title = { Text("Единица") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    COMMON_UNITS.forEach { unit ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onValueChange(unit)
                                    picker = false
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(unit, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { picker = false }) {
                    Text("Закрыть", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}
