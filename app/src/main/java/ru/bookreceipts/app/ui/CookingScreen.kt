package ru.bookreceipts.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import ru.bookreceipts.app.BookApplication
import ru.bookreceipts.app.cooking.CookingRun
import ru.bookreceipts.app.cooking.CookingRuntime
import ru.bookreceipts.app.cooking.CookingService
import ru.bookreceipts.app.cooking.CookingTimer
import ru.bookreceipts.app.cooking.formatTimerClock
import ru.bookreceipts.app.data.Ingredient
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeStep
import ru.bookreceipts.app.data.formatQuantity

private val CookBg = Color(0xFF241F1A)
private val CookCard = Color(0xFF302923)
private val CookBorder = Color(0xFF3C342C)
private val CookNext = Color(0xFF2C2621)
private val CookNextBorder = Color(0xFF3A322B)
private val CookText = Color(0xFFF6EDDF)
private val CookMuted = Color(0xFFC9BBA9)
private val CookDim = Color(0xFFA3927F)
private val CookAccentText = Color(0xFFD89A80)
private val CookCircle = Color(0xFF332C26)
private val CookOnAccent = Color(0xFFFFF6EE)
private val CookAccent = Color(0xFFB4553B)

private val Whitespace = Regex("\\s+")

private val CookingTimerSaver = mapSaver(
    save = {
        mapOf(
            "step" to it.stepIndex,
            "total" to it.totalSec,
            "left" to it.remainingSec,
            "running" to it.running,
            "anchor" to it.anchorMs
        )
    },
    restore = {
        CookingTimer(
            stepIndex = it["step"] as Int,
            totalSec = it["total"] as Int,
            remainingSec = it["left"] as Int,
            running = it["running"] as Boolean,
            anchorMs = it["anchor"] as Long
        )
    }
)

@Composable
fun CookingScreen(recipe: Recipe, onExit: () -> Unit) {
    if (recipe.steps.isEmpty()) {
        NoStepsScreen(title = recipe.title, onExit = onExit)
        return
    }
    CookingContent(recipe = recipe, onExit = onExit)
}

@Composable
private fun CookingContent(recipe: Recipe, onExit: () -> Unit) {
    val steps = recipe.steps
    val context = LocalContext.current
    val view = LocalView.current
    val signal = remember { TimerSignal(context) }
    val runtime = remember(context) {
        (context.applicationContext as BookApplication).cooking
    }
    val uiPrefs = remember(context) {
        context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    }
    val activeOnEnter = remember(recipe.id) {
        runtime.current()?.takeIf { it.recipeId == recipe.id }
    }
    val enterNow = remember(recipe.id) { SystemClock.elapsedRealtime() }
    val initialIndex = activeOnEnter?.stepIndex?.coerceIn(0, steps.lastIndex) ?: 0
    val initialTimer = if (activeOnEnter != null) {
        if (activeOnEnter.isFinishedAt(enterNow)) {
            activeOnEnter.timer.tick(enterNow)
        } else {
            activeOnEnter.timer
        }
    } else {
        CookingTimer(initialIndex, steps[initialIndex].durationSec, steps[initialIndex].durationSec)
    }

    var stepIndex by rememberSaveable { mutableIntStateOf(initialIndex) }
    val index = stepIndex.coerceIn(0, steps.lastIndex)
    val step = steps[index]

    var timer by rememberSaveable(stateSaver = CookingTimerSaver) {
        mutableStateOf(initialTimer)
    }
    var signalled by rememberSaveable {
        mutableStateOf(activeOnEnter?.isFinishedAt(enterNow) == true)
    }
    var exitDialog by rememberSaveable { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val listState = rememberLazyListState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun stopBackground() {
        val hadRun = runtime.current()?.recipeId == recipe.id
        runtime.clearForRecipe(recipe.id)
        if (hadRun) CookingService.stopFromUi(context)
    }

    fun acknowledgeFinishedRun() {
        val now = SystemClock.elapsedRealtime()
        val active = runtime.current()
        if (active != null && active.recipeId == recipe.id && active.isFinishedAt(now)) {
            timer = active.timer.let { if (it.running) it.tick(now) else it }
            nowMs = now
            signalled = true
            runtime.clearActive(active.id)
            CookingService.stopFromUi(context)
        }
    }

    fun askNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) return
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return
        if (uiPrefs.getBoolean("cooking_notif_asked", false)) return
        uiPrefs.edit().putBoolean("cooking_notif_asked", true).apply()
        runCatching { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    DisposableEffect(runtime, recipe.id) {
        runtime.attach(recipe.id)
        onDispose {
            runtime.detach(recipe.id)
            signal.release()
        }
    }
    CookingWindow(keepAwake = true)
    BackHandler { exitDialog = true }

    LaunchedEffect(index, step.durationSec) {
        timer = timer.bindToStep(index, step.durationSec)
    }

    LaunchedEffect(index) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(recipe.id) {
        val active = runtime.current()
        if (active != null && active.recipeId != recipe.id) {
            runtime.clearActive(active.id)
            CookingService.stopFromUi(context)
        }
        acknowledgeFinishedRun()
    }

    LaunchedEffect(recipe.id) {
        runtime.stopRequests.collect { request ->
            if (request != null && request.run.recipeId == recipe.id) {
                timer = request.run.timer
                nowMs = SystemClock.elapsedRealtime()
                signalled = request.run.timer.isFinished
                runtime.consumeStop(request.runId)
            }
        }
    }

    val lifecycleOwner = context.findActivity() as? LifecycleOwner
    DisposableEffect(lifecycleOwner, recipe.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                acknowledgeFinishedRun()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(timer.running, timer.anchorMs) {
        if (!timer.running) return@LaunchedEffect
        while (true) {
            val now = SystemClock.elapsedRealtime()
            nowMs = now
            val current = timer
            if (!current.running) break
            if (current.remainingAt(now) <= 0) {
                timer = current.tick(now)
                break
            }
            delay(200)
        }
    }

    LaunchedEffect(timer.isFinished, index) {
        if (!timer.isFinished || signalled) return@LaunchedEffect
        signalled = true
        val active = runtime.current()
        if (active != null && active.recipeId == recipe.id) return@LaunchedEffect
        if (view.isShown && view.windowVisibility == View.VISIBLE) {
            signal.ring()
        }
    }

    fun goTo(target: Int) {
        val bounded = target.coerceIn(0, steps.lastIndex)
        if (bounded == index) return
        stopBackground()
        stepIndex = bounded
        timer = timer.bindToStep(bounded, steps[bounded].durationSec)
        signalled = false
    }

    fun toggleTimer() {
        val now = SystemClock.elapsedRealtime()
        nowMs = now
        if (timer.running) {
            signalled = false
            timer = timer.pause(now)
            stopBackground()
        } else {
            signalled = false
            val started = timer.start(now)
            timer = started
            if (started.hasDuration) {
                askNotificationsIfNeeded()
                val run = CookingRun(
                    id = nextRunId(runtime),
                    recipeId = recipe.id,
                    recipeTitle = recipe.title,
                    stepIndex = index,
                    stepCount = steps.size,
                    timer = started
                )
                runtime.setActive(run)
                if (!CookingService.start(context, run)) {
                    runtime.clearActive(run.id)
                }
            }
        }
    }

    fun resetTimer() {
        stopBackground()
        signalled = false
        timer = timer.reset()
        nowMs = SystemClock.elapsedRealtime()
    }

    fun leaveCooking() {
        stopBackground()
        signal.release()
        onExit()
    }

    val remaining = if (timer.running) {
        timer.remainingAt(nowMs)
    } else {
        timer.remainingSec.coerceIn(0, timer.totalSec)
    }
    val compact = LocalConfiguration.current.screenHeightDp < 520

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CookBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CloseCircle { exitDialog = true }
            Text(
                recipe.title,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
                color = CookMuted,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                "${index + 1} / ${steps.size}",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 12.sp,
                    color = CookMuted,
                    fontFeatureSettings = "tnum"
                )
            )
        }

        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 14.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(50))
                .background(CookText.copy(alpha = 0.15f))
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((index + 1f) / steps.size)
                    .clip(RoundedCornerShape(50))
                    .background(CookAccent)
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterVertically)
        ) {
            item {
                Text(
                    "ШАГ ${index + 1}",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 10.5.sp,
                        letterSpacing = 2.4.sp,
                        color = CookAccentText
                    )
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    step.text.ifBlank { "Текст шага не заполнен" },
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 28.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Normal,
                        fontStyle = if (step.text.isBlank()) FontStyle.Italic else FontStyle.Normal,
                        color = if (step.text.isBlank()) CookDim else CookText
                    )
                )
            }

            if (step.ingredients.isEmpty()) {
                item {
                    Spacer(Modifier.height(18.dp))
                    Text(
                        "Для этого шага ингредиентов нет",
                        color = CookDim,
                        fontSize = 13.sp
                    )
                }
            } else {
                itemsIndexed(step.ingredients) { position, ingredient ->
                    Column {
                        if (position == 0) {
                            Spacer(Modifier.height(18.dp))
                        }
                        CookIngredientRow(ingredient)
                        if (position != step.ingredients.lastIndex) {
                            HorizontalDivider(color = CookText.copy(alpha = 0.08f))
                        }
                    }
                }
            }
        }

        val next = steps.getOrNull(index + 1)

        if (step.durationSec > 0) {
            CookTimerCard(
                remaining = remaining,
                total = timer.totalSec,
                running = timer.running,
                finished = timer.isFinished,
                onToggle = { toggleTimer() },
                onReset = { resetTimer() },
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp)
            )
        }

        if (!compact) {
            Text(
                "Экран не гаснет, пока вы готовите",
                color = CookDim,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp)
            )

            NextStepCard(
                nextIndex = index + 2,
                next = next,
                onClick = if (next != null) ({ goTo(index + 1) }) else null,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BackCircle(enabled = index > 0) { goTo(index - 1) }
            if (steps.size <= 8) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center
                ) {
                    steps.indices.forEach { position ->
                        Box(
                            Modifier
                                .padding(horizontal = 3.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (position == index) CookText else CookDim.copy(alpha = 0.35f)
                                )
                        )
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = {
                    val next = index + 1
                    if (next < steps.size) {
                        goTo(next)
                    } else {
                        Toast.makeText(context, "Приятного аппетита!", Toast.LENGTH_SHORT).show()
                        leaveCooking()
                    }
                },
                modifier = Modifier.height(48.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CookAccent,
                    contentColor = CookOnAccent
                ),
                contentPadding = PaddingValues(horizontal = 20.dp)
            ) {
                Text(
                    if (index == steps.lastIndex) "Готово" else "Далее",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (exitDialog) {
        MaterialTheme(colorScheme = BookDarkColors) {
            AlertDialog(
                onDismissRequest = { exitDialog = false },
                title = { Text("Выйти из режима готовки?") },
                text = {
                    Text(
                        "Шаг ${index + 1} из ${steps.size}. Таймер остановится, позиция не сохранится."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            exitDialog = false
                            leaveCooking()
                        }
                    ) {
                        Text("Выйти", color = MaterialTheme.colorScheme.primary)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { exitDialog = false }) {
                        Text("Остаться", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            )
        }
    }
}

@Composable
private fun NoStepsScreen(title: String, onExit: () -> Unit) {
    BackHandler { onExit() }
    CookingWindow(keepAwake = false)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CookBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CloseCircle(onClick = onExit)
            Text(
                title,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
                color = CookMuted,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.width(36.dp))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "В рецепте нет шагов",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 24.sp,
                    color = CookText
                ),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Добавьте шаги в редакторе: текст, время и ингредиенты появятся здесь.",
                color = CookMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onExit,
                modifier = Modifier.height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CookAccent,
                    contentColor = CookOnAccent
                )
            ) {
                Text("Вернуться к рецепту", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CloseCircle(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(CookCircle)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Закрыть режим готовки" },
        contentAlignment = Alignment.Center
    ) {
        Text("×", color = CookText, fontSize = 20.sp)
    }
}

@Composable
private fun BackCircle(enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(CookCircle)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = "Предыдущий шаг" },
        contentAlignment = Alignment.Center
    ) {
        Text("‹", color = CookText, fontSize = 26.sp)
    }
}

@Composable
private fun CookIngredientRow(ingredient: Ingredient) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            ingredient.name,
            color = CookText,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f)
        )
        Column(horizontalAlignment = Alignment.End) {
            val amount = formatQuantity(ingredient.qty, ingredient.unit)
            if (amount.isNotBlank()) {
                Text(amount, color = CookMuted, fontSize = 13.sp)
            }
            val extras = listOfNotNull(
                ingredient.note?.takeIf { it.isNotBlank() },
                if (ingredient.optional) "по желанию" else null
            )
            if (extras.isNotEmpty()) {
                Text(extras.joinToString(" · "), color = CookDim, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun NextStepCard(
    nextIndex: Int,
    next: RecipeStep?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(CookNext)
            .border(1.dp, CookNextBorder, RoundedCornerShape(15.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 13.dp, vertical = 11.dp)
    ) {
        Text(
            if (next == null) "ФИНАЛ" else "ДАЛЕЕ",
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 9.5.sp,
                letterSpacing = 1.6.sp,
                color = CookDim
            )
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (next == null) {
                    "Последний шаг. Нажмите «Готово»."
                } else {
                    "Шаг $nextIndex${stepPreview(next.text)}"
                },
                color = if (next == null) CookMuted else Color(0xFFD9CCBA),
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onClick != null) {
                Text("›", color = Color(0xFF8D7F6F), fontSize = 18.sp)
            }
        }
    }
}

@Composable
private fun CookTimerCard(
    remaining: Int,
    total: Int,
    running: Boolean,
    finished: Boolean,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val started = running || remaining != total || finished
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CookCard)
            .border(1.dp, CookBorder, RoundedCornerShape(18.dp))
            .padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (finished) "Время вышло" else "Таймер шага",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    color = if (finished) CookAccentText else CookDim
                )
            )
            Text(
                formatTimerClock(remaining),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontFamily = FontFamily.Serif,
                    fontSize = 36.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Normal,
                    color = CookText,
                    fontFeatureSettings = "tnum"
                )
            )
        }
        if (started) {
            TextButton(
                onClick = onReset,
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text("Сброс", color = CookDim, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(CookAccent)
                .clickable(onClick = onToggle)
                .semantics { contentDescription = if (running) "Пауза" else "Старт" },
            contentAlignment = Alignment.Center
        ) {
            PlayPauseGlyph(running = running, color = CookOnAccent)
        }
    }
}

@Composable
private fun PlayPauseGlyph(running: Boolean, color: Color) {
    Canvas(Modifier.size(20.dp)) {
        if (running) {
            val barWidth = size.width * 0.16f
            val top = size.height * 0.14f
            val barHeight = size.height * 0.72f
            drawRect(
                color = color,
                topLeft = Offset(size.width * 0.26f, top),
                size = Size(barWidth, barHeight)
            )
            drawRect(
                color = color,
                topLeft = Offset(size.width * 0.58f, top),
                size = Size(barWidth, barHeight)
            )
        } else {
            val triangle = Path().apply {
                moveTo(size.width * 0.3f, size.height * 0.12f)
                lineTo(size.width * 0.3f, size.height * 0.88f)
                lineTo(size.width * 0.86f, size.height * 0.5f)
                close()
            }
            drawPath(triangle, color)
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun CookingWindow(keepAwake: Boolean) {
    val context = LocalContext.current
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    val currentScheme by rememberUpdatedState(scheme)

    SideEffect {
        val window = context.findActivity()?.window
        if (window != null) applySystemBars(window, view, dark = true, CookBg)
    }

    DisposableEffect(keepAwake) {
        val window = context.findActivity()?.window
        if (keepAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        onDispose {
            if (keepAwake) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            if (window != null) {
                val restore = currentScheme
                applySystemBars(
                    window,
                    view,
                    dark = restore.background.luminance() < 0.5f,
                    restore.background
                )
            }
        }
    }
}

private fun nextRunId(runtime: CookingRuntime): Long {
    val previous = runtime.current()?.id ?: 0L
    return maxOf(System.currentTimeMillis(), previous + 1L)
}

private fun stepPreview(text: String): String {
    val cleaned = text.trim().replace(Whitespace, " ")
    if (cleaned.isEmpty()) return ""
    val cut = if (cleaned.length > 80) cleaned.take(80).trimEnd() + "…" else cleaned
    return " · $cut"
}
