package ru.bookreceipts.app.ui

import android.content.pm.ApplicationInfo
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.bookreceipts.app.R
import ru.bookreceipts.app.cooking.CookingRuntime
import ru.bookreceipts.app.cooking.CookingService
import ru.bookreceipts.app.data.AutoBackup
import ru.bookreceipts.app.data.BackupManager
import ru.bookreceipts.app.data.ImageStore
import ru.bookreceipts.app.data.Menu
import ru.bookreceipts.app.data.MenuStore
import ru.bookreceipts.app.data.PhotoIndex
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeDb
import ru.bookreceipts.app.data.RecipePortion
import ru.bookreceipts.app.data.buildShoppingLines
import ru.bookreceipts.app.data.formatDuration
import ru.bookreceipts.app.data.recipeCategories
import ru.bookreceipts.app.sync.ShareController
import ru.bookreceipts.app.sync.SyncController
import ru.bookreceipts.app.sync.SyncState
import ru.bookreceipts.app.update.UpdateManager
import ru.bookreceipts.app.update.UpdateRelease
import ru.bookreceipts.app.update.UpdateState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private sealed interface Screen {
    data object Book : Screen
    data class Editor(val id: Long?) : Screen
    data object Settings : Screen
    data object Sync : Screen
    data object ShareScan : Screen
    data object ShareReceive : Screen
    data class ShareSend(val uids: List<String>, val backTo: Screen) : Screen
    data object Shopping : Screen
    data object Menus : Screen
    data class MenuDetail(val id: String) : Screen
    data class Detail(val id: Long) : Screen
    data class Cooking(val id: Long) : Screen
}

@Composable
fun BookApp(
    db: RecipeDb,
    images: ImageStore,
    syncController: SyncController,
    shareController: ShareController,
    updateManager: UpdateManager,
    cookingRuntime: CookingRuntime,
    syncRequest: Int = 0,
    cookingRecipeId: Long = -1L,
    cookingRequest: Int = 0,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onThemeModeChange: (AppThemeMode) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val menuStore = remember(context) { MenuStore(context) }
    var menus by remember { mutableStateOf<List<Menu>>(emptyList()) }
    var onboardingDone by remember { mutableStateOf(OnboardingPrefs.read(context)) }
    var showOnboarding by rememberSaveable { mutableStateOf(false) }
    var dismissedUpdateVersion by rememberSaveable { mutableStateOf<String?>(null) }
    var updateFlowRelease by remember { mutableStateOf<UpdateRelease?>(null) }
    val updateState by updateManager.state.collectAsState()
    var recipes by remember { mutableStateOf<List<Recipe>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var screen by remember { mutableStateOf<Screen>(Screen.Book) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Все") }

    LaunchedEffect(syncRequest) {
        if (syncRequest > 0 && syncController.role != ru.bookreceipts.app.sync.SyncRole.NONE) {
            screen = Screen.Sync
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { db.seedIfEmpty(images) }
        recipes = withContext(Dispatchers.IO) { db.all() }
        menus = withContext(Dispatchers.IO) { menuStore.load() }
        loading = false
    }

    LaunchedEffect(cookingRequest, loading) {
        if (cookingRequest > 0 && !loading && cookingRecipeId > 0L) {
            val exists = recipes.any { it.id == cookingRecipeId }
            if (exists) {
                screen = Screen.Cooking(cookingRecipeId)
            } else {
                cookingRuntime.clearActive()
                CookingService.stopFromUi(context)
            }
        }
    }

    LaunchedEffect(Unit) {
        updateManager.autoCheckIfDue()
    }

    if (!onboardingDone || showOnboarding) {
        if (!onboardingDone && loading) {
            OnboardingLoadingScreen()
        } else {
            OnboardingScreen(
                onDone = {
                    if (!onboardingDone) {
                        OnboardingPrefs.write(context, true)
                        onboardingDone = true
                    } else {
                        showOnboarding = false
                    }
                }
            )
        }
        return
    }

    fun addToShopping(portions: List<RecipePortion>) {
        scope.launch {
            val lines = withContext(Dispatchers.Default) { buildShoppingLines(portions) }
            if (lines.isEmpty()) {
                Toast.makeText(context, "В выбранных рецептах нет ингредиентов", Toast.LENGTH_SHORT).show()
                return@launch
            }
            withContext(Dispatchers.IO) { db.mergeShopping(lines) }
            Toast.makeText(context, "Добавлено в закупку", Toast.LENGTH_SHORT).show()
        }
    }

    fun createMenu(title: String, chosen: List<Recipe>) {
        val uids = chosen.map { it.uid }
        val before = menus.size
        scope.launch {
            val updated = withContext(Dispatchers.IO) { menuStore.create(title, uids) }
            menus = updated
            if (updated.size > before) {
                val name = updated.lastOrNull()?.title ?: title
                Toast.makeText(context, "Добавлено в меню «$name»", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun addRecipesToMenu(menuId: String, chosen: List<Recipe>) {
        val uids = chosen.map { it.uid }
        scope.launch {
            val before = menus.firstOrNull { it.id == menuId }?.recipeUids?.size ?: 0
            val updated = withContext(Dispatchers.IO) { menuStore.addRecipes(menuId, uids) }
            menus = updated
            val target = updated.firstOrNull { it.id == menuId } ?: return@launch
            val text = if (target.recipeUids.size > before) {
                "Добавлено в меню «${target.title}»"
            } else {
                "Уже в меню «${target.title}»"
            }
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    fun removeMenu(id: String) {
        scope.launch {
            menus = withContext(Dispatchers.IO) { menuStore.delete(id) }
        }
    }

    BackHandler(enabled = screen != Screen.Book && screen !is Screen.Cooking) {
        val current = screen
        screen = when (current) {
            is Screen.MenuDetail -> Screen.Menus
            is Screen.ShareSend -> current.backTo
            Screen.ShareScan, Screen.ShareReceive -> Screen.Settings
            else -> Screen.Book
        }
    }

    when (val current = screen) {
        Screen.Book -> BookScreen(
            recipes = recipes,
            loading = loading,
            query = query,
            onQuery = { query = it },
            category = category,
            onCategory = { category = it },
            onOpen = { screen = Screen.Detail(it) },
            onAdd = { screen = Screen.Editor(null) },
            onShopping = { screen = Screen.Shopping },
            onMenus = { screen = Screen.Menus },
            onSettings = { screen = Screen.Settings },
            onAddToShopping = { portions -> addToShopping(portions) },
            onShareRecipes = { chosen ->
                val uids = chosen.map { it.uid }
                shareController.startHost(uids)
                screen = Screen.ShareSend(uids, Screen.Book)
            },
            menus = menus,
            onCreateMenu = { title, chosen -> createMenu(title, chosen) },
            onAddToMenu = { menuId, chosen -> addRecipesToMenu(menuId, chosen) }
        )

        is Screen.Editor -> {
            val editing = current.id?.let { id -> recipes.firstOrNull { it.id == id } }
            if (current.id != null && editing == null) {
                LaunchedEffect(current.id) { screen = Screen.Book }
            } else {
                RecipeEditorScreen(
                    initial = editing,
                    images = images,
                    categories = remember(recipes) { recipeCategories(recipes) },
                    onCancel = {
                        screen = if (editing == null) Screen.Book else Screen.Detail(editing.id)
                    },
                    onSave = { recipe ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                if (editing == null) db.insert(recipe) else db.update(recipe)
                            }
                            recipes = withContext(Dispatchers.IO) { db.all() }
                            screen = if (editing == null) Screen.Book else Screen.Detail(editing.id)
                        }
                    }
                )
            }
        }

        Screen.Settings -> SettingsScreen(
            db = db,
            images = images,
            updateManager = updateManager,
            themeMode = themeMode,
            onThemeModeChange = onThemeModeChange,
            onShowOnboarding = { showOnboarding = true },
            onBack = { screen = Screen.Book },
            onSync = { screen = Screen.Sync },
            onReceiveByQr = {
                shareController.reset()
                screen = Screen.ShareScan
            },
            onImported = {
                ImageCache.clear()
                scope.launch {
                    recipes = withContext(Dispatchers.IO) { db.all() }
                    screen = Screen.Book
                }
            }
        )

        Screen.Sync -> SyncScreen(
            controller = syncController,
            onBack = {
                screen = Screen.Settings
                scope.launch {
                    recipes = withContext(Dispatchers.IO) { db.all() }
                }
            }
        )

        Screen.ShareScan -> {
            BackHandler { screen = Screen.Settings }
            ShareScanScreen(
                onShareInvite = { invite ->
                    shareController.join(invite)
                    screen = Screen.ShareReceive
                },
                onCancel = { screen = Screen.Settings }
            )
        }

        Screen.ShareReceive -> ShareReceiveScreen(
            controller = shareController,
            onFinish = { openBook ->
                scope.launch {
                    recipes = withContext(Dispatchers.IO) { db.all() }
                    shareController.reset()
                    screen = if (openBook) Screen.Book else Screen.Settings
                }
            }
        )

        is Screen.ShareSend -> {
            val titles = remember(current.uids, recipes) {
                current.uids.mapNotNull { uid -> recipes.firstOrNull { it.uid == uid }?.title }
            }
            ShareSendScreen(
                titles = titles,
                controller = shareController,
                onFinish = { screen = current.backTo }
            )
        }

        Screen.Shopping -> ShoppingScreen(
            db = db,
            onBack = { screen = Screen.Book }
        )

        Screen.Menus -> MenuListScreen(
            menus = menus,
            recipes = recipes,
            onBack = { screen = Screen.Book },
            onOpen = { screen = Screen.MenuDetail(it) },
            onDelete = { removeMenu(it) }
        )

        is Screen.MenuDetail -> {
            val menu = menus.firstOrNull { it.id == current.id }
            MenuDetailScreen(
                menu = menu,
                recipes = recipes,
                onBack = { screen = Screen.Menus },
                onOpenRecipe = { screen = Screen.Detail(it) },
                onRemoveRecipe = { uid ->
                    scope.launch {
                        menus = withContext(Dispatchers.IO) {
                            menuStore.removeRecipe(current.id, uid)
                        }
                    }
                },
                onRename = { title ->
                    scope.launch {
                        menus = withContext(Dispatchers.IO) {
                            menuStore.rename(current.id, title)
                        }
                    }
                },
                onDeleteMenu = {
                    scope.launch {
                        menus = withContext(Dispatchers.IO) { menuStore.delete(current.id) }
                        screen = Screen.Menus
                    }
                },
                onToShopping = { portions -> addToShopping(portions) }
            )
        }

        is Screen.Detail -> DetailScreen(
            recipe = recipes.firstOrNull { it.id == current.id },
            onBack = { screen = Screen.Book },
            onEdit = { recipe -> screen = Screen.Editor(recipe.id) },
            onCook = { recipe -> screen = Screen.Cooking(recipe.id) },
            onShareQr = { recipe ->
                shareController.startHost(listOf(recipe.uid))
                screen = Screen.ShareSend(listOf(recipe.uid), Screen.Detail(recipe.id))
            },
            onAddToShopping = { recipe, servings ->
                addToShopping(listOf(RecipePortion(recipe, servings)))
            },
            onDelete = { recipe ->
                scope.launch {
                    withContext(Dispatchers.IO) { db.markDeleted(recipe.uid) }
                    recipes = withContext(Dispatchers.IO) { db.all() }
                    screen = Screen.Book
                }
            }
        )

        is Screen.Cooking -> {
            val recipe = recipes.firstOrNull { it.id == current.id }
            if (recipe == null) {
                LaunchedEffect(current.id) {
                    cookingRuntime.clearActive()
                    CookingService.stopFromUi(context)
                    screen = Screen.Book
                }
            } else {
                CookingScreen(
                    recipe = recipe,
                    onExit = { screen = Screen.Detail(recipe.id) }
                )
            }
        }
    }

    val autoOffer = updateState as? UpdateState.Available
    val offer = autoOffer?.takeIf {
        !it.manual && it.release.version != dismissedUpdateVersion
    }
    val flowRelease = updateFlowRelease
    if (screen == Screen.Book) {
        if (flowRelease == null && offer != null) {
            AutoUpdateDialog(
                manager = updateManager,
                release = offer.release,
                state = updateState,
                onStartDownload = { release ->
                    updateFlowRelease = release
                    updateManager.download(release)
                },
                onDismiss = { dismissedUpdateVersion = offer.release.version },
                onFinished = { dismissedUpdateVersion = offer.release.version }
            )
        } else if (flowRelease != null &&
            (updateState is UpdateState.Downloading ||
                updateState is UpdateState.Ready ||
                updateState is UpdateState.Failed)
        ) {
            AutoUpdateDialog(
                manager = updateManager,
                release = flowRelease,
                state = updateState,
                onStartDownload = { release ->
                    updateFlowRelease = release
                    updateManager.download(release)
                },
                onDismiss = {
                    dismissedUpdateVersion = flowRelease.version
                    updateFlowRelease = null
                },
                onFinished = {
                    dismissedUpdateVersion = flowRelease.version
                    updateFlowRelease = null
                }
            )
        }
    }
}

@Composable
private fun BookScreen(
    recipes: List<Recipe>,
    loading: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    category: String,
    onCategory: (String) -> Unit,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onShopping: () -> Unit,
    onMenus: () -> Unit,
    onSettings: () -> Unit,
    onAddToShopping: (List<RecipePortion>) -> Unit,
    onShareRecipes: (List<Recipe>) -> Unit,
    menus: List<Menu>,
    onCreateMenu: (String, List<Recipe>) -> Unit,
    onAddToMenu: (String, List<Recipe>) -> Unit
) {
    val categories = remember(recipes) {
        listOf("Все") + recipeCategories(recipes)
    }
    val filtered = remember(recipes, query, category) {
        recipes.filter { recipe ->
            val byCategory = category == "Все" || recipe.category == category
            val byQuery = query.isBlank() ||
                recipe.title.contains(query, ignoreCase = true) ||
                recipe.ingredients.any { it.name.contains(query, ignoreCase = true) }
            byCategory && byQuery
        }
    }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var addDialogRecipes by remember { mutableStateOf<List<Recipe>?>(null) }
    var menuDialogRecipes by remember { mutableStateOf<List<Recipe>?>(null) }
    var shareDialogRecipes by remember { mutableStateOf<List<Recipe>?>(null) }

    fun clearSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }

    BackHandler(enabled = selectionMode) {
        clearSelection()
    }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val cardTargetWidth = remember(configuration.screenWidthDp, density) {
        cardImageTarget((configuration.screenWidthDp * density).roundToInt(), density)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (!selectionMode) {
                FloatingActionButton(
                    onClick = onAdd,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text("+", fontSize = 28.sp, fontWeight = FontWeight.Light)
                }
            }
        },
        bottomBar = {
            if (selectionMode) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val selectedRecipes = recipes.filter { it.id in selectedIds }
                                if (selectedRecipes.isNotEmpty()) addDialogRecipes = selectedRecipes
                            },
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_shopping_add),
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("В закупку", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val selectedRecipes = recipes.filter { it.id in selectedIds }
                                if (selectedRecipes.isNotEmpty()) menuDialogRecipes = selectedRecipes
                            },
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_menu),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "В меню",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val selectedRecipes = recipes.filter { it.id in selectedIds }
                                if (selectedRecipes.isNotEmpty()) shareDialogRecipes = selectedRecipes
                            },
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier.size(48.dp, 52.dp),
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
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(12.dp))
                if (selectionMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Выбрано: ${selectedIds.size}",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                "Нажмите на рецепты, чтобы изменить выбор",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        TextButton(onClick = { clearSelection() }) {
                            Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Моя книга",
                                style = if (configuration.screenWidthDp < 360) {
                                    MaterialTheme.typography.headlineLarge.copy(
                                        fontSize = 24.sp,
                                        lineHeight = 28.sp
                                    )
                                } else {
                                    MaterialTheme.typography.headlineLarge
                                }
                            )
                            Text(
                                if (recipes.isEmpty()) "Пока пусто" else "Рецептов: ${recipes.size}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        IconButton(onClick = onMenus) {
                            Icon(
                                painter = painterResource(R.drawable.ic_menu),
                                contentDescription = "Меню",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onShopping) {
                            Icon(
                                painter = painterResource(R.drawable.ic_shopping_cart),
                                contentDescription = "Закупка",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onSettings) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = "Настройки",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = onQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    placeholder = {
                        Text("Найти рецепт или ингредиент", style = MaterialTheme.typography.bodyMedium)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 14.dp)
                ) {
                    listItems(categories) { item ->
                        val selected = item == category
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) MaterialTheme.colorScheme.inverseSurface else Color.Transparent,
                            border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.clickable { onCategory(item) }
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
            }

            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 16.dp,
                        bottom = if (selectionMode) 24.dp else 100.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    gridItems(filtered, key = { it.id }) { recipe ->
                        RecipeCard(
                            recipe = recipe,
                            imageTargetWidth = cardTargetWidth,
                            selected = recipe.id in selectedIds,
                            selectionMode = selectionMode,
                            onClick = {
                                if (selectionMode) {
                                    val updated = if (recipe.id in selectedIds) {
                                        selectedIds - recipe.id
                                    } else {
                                        selectedIds + recipe.id
                                    }
                                    selectedIds = updated
                                    if (updated.isEmpty()) selectionMode = false
                                } else {
                                    onOpen(recipe.id)
                                }
                            },
                            onLongClick = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedIds = setOf(recipe.id)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    addDialogRecipes?.let { chosen ->
        AddToShoppingDialog(
            recipes = chosen,
            onDismiss = { addDialogRecipes = null },
            onConfirm = { portions ->
                addDialogRecipes = null
                clearSelection()
                onAddToShopping(portions)
            }
        )
    }

    menuDialogRecipes?.let { chosen ->
        AddToMenuDialog(
            selectedCount = chosen.size,
            menus = menus,
            onDismiss = { menuDialogRecipes = null },
            onAddToExisting = { menu ->
                menuDialogRecipes = null
                clearSelection()
                onAddToMenu(menu.id, chosen)
            },
            onCreate = { title ->
                menuDialogRecipes = null
                clearSelection()
                onCreateMenu(title, chosen)
            }
        )
    }

    shareDialogRecipes?.let { chosen ->
        RecipeShareDialog(
            recipes = chosen,
            onDismiss = { shareDialogRecipes = null },
            onShareQr = {
                shareDialogRecipes = null
                clearSelection()
                onShareRecipes(chosen)
            },
            onShared = {
                shareDialogRecipes = null
                clearSelection()
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecipeCard(
    recipe: Recipe,
    imageTargetWidth: Int,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column {
            Box {
                RecipeImage(
                    path = recipe.coverPath,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    targetWidth = imageTargetWidth
                )
                if (selectionMode) {
                    Surface(
                        shape = CircleShape,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        },
                        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(26.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (selected) {
                                Text(
                                    "✓",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
            Column(Modifier.padding(10.dp)) {
                Text(
                    recipe.title,
                    style = MaterialTheme.typography.titleMedium,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${formatDuration(recipe.timeSeconds)} · ${recipe.servings} порц.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ThemeModeOption(
    label: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    db: RecipeDb,
    images: ImageStore,
    updateManager: UpdateManager,
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onShowOnboarding: () -> Unit,
    onBack: () -> Unit,
    onSync: () -> Unit,
    onReceiveByQr: () -> Unit,
    onImported: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    var backupInfo by remember { mutableStateOf<AutoBackup.Info?>(null) }
    val date = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.1.0"
    }

    LaunchedEffect(Unit) {
        backupInfo = withContext(Dispatchers.IO) { AutoBackup.info(context) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    BackupManager.export(context, db, images, uri)
                }
                busy = false
                message = result.fold(
                    onSuccess = { "Копия сохранена. Рецептов: $it" },
                    onFailure = { "Ошибка экспорта: ${it.message}" }
                )
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingImport = uri
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BackIconButton(onClick = onBack)
                Spacer(Modifier.weight(1f))
                Text("Настройки", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(48.dp))
            }

            Spacer(Modifier.height(20.dp))
            Text("Оформление", style = MaterialTheme.typography.titleLarge)
            Text(
                "Тема книги. Экран готовки всегда тёмный, PDF всегда светлый.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
            Spacer(Modifier.height(6.dp))
            ThemeModeOption(
                label = "Системная",
                hint = "Как в телефоне",
                selected = themeMode == AppThemeMode.SYSTEM,
                onClick = { onThemeModeChange(AppThemeMode.SYSTEM) }
            )
            ThemeModeOption(
                label = "Светлая",
                hint = "Тёплая бумага",
                selected = themeMode == AppThemeMode.LIGHT,
                onClick = { onThemeModeChange(AppThemeMode.LIGHT) }
            )
            ThemeModeOption(
                label = "Тёмная",
                hint = "Уголь и терракота",
                selected = themeMode == AppThemeMode.DARK,
                onClick = { onThemeModeChange(AppThemeMode.DARK) }
            )
            Text(
                "Выбор хранится на этом телефоне и не синхронизируется.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(18.dp))

            Text("Синхронизация", style = MaterialTheme.typography.titleLarge)
            Text(
                "Обмен рецептами, фотографиями и списком закупки со вторым телефоном по Wi-Fi. Без интернета.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onSync,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface
                )
            ) {
                Text("Синхронизировать с телефоном")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onReceiveByQr,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Получить рецепты по QR", color = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "Принять выбранные рецепты с другого телефона по Wi-Fi. Остальная книга не меняется.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(Modifier.height(28.dp))
            Text("Данные", style = MaterialTheme.typography.titleLarge)
            Text(
                "Копия базы и фотографий в ZIP. Файл можно сохранить в Downloads, на NAS или в облако.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { exportLauncher.launch("book-receipts-backup-$date.zip") },
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Экспортировать копию")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    importLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                },
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Импортировать копию", color = MaterialTheme.colorScheme.onSurface)
            }
            if (busy) {
                Spacer(Modifier.height(16.dp))
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            message?.let {
                Spacer(Modifier.height(14.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (it.startsWith("Ошибка")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(14.dp))
            Text("Автокопии", style = MaterialTheme.typography.titleMedium)
            val info = backupInfo
            when {
                info == null -> Unit
                info.count == 0 -> Text(
                    "Пока нет. Копия создаётся перед синхронизацией и импортом.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
                else -> {
                    val stamp = remember(info.lastBackupAt) {
                        SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale("ru"))
                            .format(Date(info.lastBackupAt))
                    }
                    Text(
                        "Последняя: $stamp · копий: ${info.count}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    Text(
                        "Папка: ${info.directory.absolutePath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            val debuggable = remember {
                (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            }
            if (debuggable) {
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val path = withContext(Dispatchers.IO) {
                                val photos = PhotoIndex(db, images.directory)
                                SyncState.write(
                                    db,
                                    photos,
                                    File(context.filesDir, "sync-state.json")
                                ).absolutePath
                            }
                            message = "Состояние: $path"
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text("Диагностика: состояние JSON", color = MaterialTheme.colorScheme.onSurface)
                }
            }

            Spacer(Modifier.height(28.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(20.dp))
            UpdateSection(manager = updateManager, versionName = versionName)

            Spacer(Modifier.height(28.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(20.dp))
            Text("О приложении", style = MaterialTheme.typography.titleLarge)
            Text(
                "Книга рецептов $versionName · ru.bookreceipts.app",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp)
            )
            Text(
                "Локально, без аккаунтов и облака",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = onShowOnboarding,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Показать знакомство", color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (pendingImport != null) {
        AlertDialog(
            onDismissRequest = { if (!busy) pendingImport = null },
            title = { Text("Импортировать копию?") },
            text = {
                Text("Текущие рецепты и фото будут заменены. Перед заменой база сохраняется локально.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val uri = pendingImport
                        pendingImport = null
                        if (uri != null) {
                            busy = true
                            scope.launch {
                                val auto = withContext(Dispatchers.IO) {
                                    AutoBackup.backup(context, db, images, AutoBackup.Reason.IMPORT)
                                }
                                if (auto is AutoBackup.Result.Failed) {
                                    Toast.makeText(
                                        context,
                                        "Автокопия не сделана: ${auto.error.message ?: "ошибка"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                val result = withContext(Dispatchers.IO) {
                                    BackupManager.import(context, db, uri)
                                }
                                busy = false
                                backupInfo = withContext(Dispatchers.IO) { AutoBackup.info(context) }
                                message = result.fold(
                                    onSuccess = { "Импортировано. Рецептов: $it" },
                                    onFailure = { "Ошибка импорта: ${it.message}" }
                                )
                                if (result.isSuccess) {
                                    Toast.makeText(context, "Импортировано. Рецептов: ${result.getOrNull()}", Toast.LENGTH_SHORT).show()
                                    onImported()
                                }
                            }
                        }
                    },
                    enabled = !busy
                ) {
                    Text("Импортировать", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingImport = null },
                    enabled = !busy
                ) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}
