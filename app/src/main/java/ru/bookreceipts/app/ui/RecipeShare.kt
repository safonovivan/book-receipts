package ru.bookreceipts.app.ui

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.recipeShareText
import ru.bookreceipts.app.pdf.RecipePdf
import java.io.File

fun recipeCoverFile(context: Context, recipe: Recipe): File? {
    val path = recipe.coverPath ?: return null
    val file = if (path.startsWith("/")) File(path) else File(context.filesDir, "photos/$path")
    return file.takeIf { it.isFile }
}

fun shareRecipeText(context: Context, recipe: Recipe, includeComment: Boolean) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, recipe.title)
        putExtra(Intent.EXTRA_TEXT, recipeShareText(recipe, includeComment))
    }
    context.startActivity(Intent.createChooser(intent, "Поделиться рецептом"))
}

fun makeRecipePdf(
    context: Context,
    recipe: Recipe,
    includeComment: Boolean,
    a4: Boolean
): File {
    val directory = File(context.cacheDir, "share").apply { mkdirs() }
    val suffix = if (a4) "a4" else "card"
    val output = File(directory, RecipePdf.fileName(recipe, suffix))
    val cover = recipeCoverFile(context, recipe)
    return if (a4) {
        RecipePdf.writeA4(context, recipe, cover, includeComment, output)
    } else {
        RecipePdf.writeCard(context, recipe, cover, includeComment, output)
    }
}

fun shareRecipePdf(context: Context, file: File, title: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Поделиться PDF"))
}
