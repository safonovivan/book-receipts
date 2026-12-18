package ru.bookreceipts.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ru.bookreceipts.app.cooking.CookingService
import ru.bookreceipts.app.ui.AppThemeMode
import ru.bookreceipts.app.ui.BookApp
import ru.bookreceipts.app.ui.BookTheme
import ru.bookreceipts.app.ui.ThemePrefs
import ru.bookreceipts.app.ui.applyWindowTheme

class MainActivity : ComponentActivity() {

    private var syncRequest by mutableIntStateOf(0)
    private var cookingRequest by mutableIntStateOf(0)
    private var cookingRecipeId by mutableLongStateOf(-1L)
    private var themeMode by mutableStateOf(AppThemeMode.SYSTEM)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as BookApplication
        themeMode = ThemePrefs.read(this)
        applyWindowTheme(this, themeMode)
        handleIntent(intent)

        setContent {
            BookTheme(mode = themeMode) {
                BookApp(
                    db = app.db,
                    images = app.images,
                    syncController = app.sync,
                    shareController = app.share,
                    updateManager = app.update,
                    cookingRuntime = app.cooking,
                    syncRequest = syncRequest,
                    cookingRecipeId = cookingRecipeId,
                    cookingRequest = cookingRequest,
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        themeMode = mode
                        ThemePrefs.write(this, mode)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra("open_sync", false)) syncRequest++
        val recipeId = intent.getLongExtra(CookingService.EXTRA_OPEN_COOKING, -1L)
        if (recipeId > 0L) {
            cookingRecipeId = recipeId
            cookingRequest++
        }
    }
}
