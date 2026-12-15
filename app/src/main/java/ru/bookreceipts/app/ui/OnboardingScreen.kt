package ru.bookreceipts.app.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

object OnboardingPrefs {
    private const val FILE = "ui"
    private const val KEY = "onboarding_done"

    fun read(context: Context): Boolean =
        decode(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, false))

    fun write(context: Context, done: Boolean = true) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY, done)
            .apply()
    }

    fun decode(value: Boolean?): Boolean = value == true
}

data class OnboardingPage(
    val title: String,
    val body: String
)

val OnboardingPages = listOf(
    OnboardingPage(
        title = "Книга рецептов",
        body = "Собирайте рецепты с фото, шагами и ингредиентами. Поиск по названию и ингредиентам быстро найдёт нужное."
    ),
    OnboardingPage(
        title = "Синхронизация по Wi-Fi",
        body = "Обменивайтесь рецептами, фото и списком закупки со вторым телефоном в одной Wi-Fi сети. QR-код и четыре цифры для сверки — без интернета и аккаунтов."
    ),
    OnboardingPage(
        title = "Готовьте по шагам",
        body = "Крупный текст шага, нужные ингредиенты и таймер перед глазами. Экран не погаснет, пока вы готовите."
    )
)

fun clampOnboardingStep(step: Int, lastIndex: Int = OnboardingPages.lastIndex): Int =
    step.coerceIn(0, lastIndex)

fun nextOnboardingStep(step: Int, lastIndex: Int = OnboardingPages.lastIndex): Int =
    (step + 1).coerceAtMost(lastIndex)

fun previousOnboardingStep(step: Int): Int = (step - 1).coerceAtLeast(0)

@Composable
fun OnboardingLoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun OnboardingScreen(
    onDone: () -> Unit,
    initialStep: Int = 0
) {
    val lastIndex = OnboardingPages.lastIndex
    val configuration = LocalConfiguration.current
    val compactWidth = configuration.screenWidthDp < 360
    val compactHeight = configuration.screenHeightDp < 360
    val titleStyle = if (compactWidth || compactHeight) {
        MaterialTheme.typography.headlineMedium
    } else {
        MaterialTheme.typography.headlineLarge
    }
    var step by rememberSaveable {
        mutableIntStateOf(clampOnboardingStep(initialStep, lastIndex))
    }
    val page = OnboardingPages[step]

    BackHandler {
        if (step > 0) step = previousOnboardingStep(step) else onDone()
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDone) {
                    Text(
                        "Пропустить",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(vertical = if (compactHeight) 8.dp else 16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!compactHeight) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "0${step + 1} / 0${OnboardingPages.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                    Text(
                        text = page.title,
                        style = titleStyle,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(if (compactHeight) 8.dp else 14.dp))
                    Text(
                        text = page.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OnboardingPages.indices.forEach { index ->
                    val active = index == step
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(width = if (active) 22.dp else 8.dp, height = 8.dp)
                    ) {}
                }
            }

            Spacer(Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                if (step > 0) {
                    TextButton(
                        onClick = { step = previousOnboardingStep(step) },
                        modifier = Modifier.align(Alignment.CenterStart)
                    ) {
                        Text(
                            "Назад",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Button(
                    onClick = {
                        if (step == lastIndex) {
                            onDone()
                        } else {
                            step = nextOnboardingStep(step)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .height(50.dp)
                        .widthIn(min = 140.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(if (step == lastIndex) "Начать" else "Далее")
                }
            }
        }
    }
}
