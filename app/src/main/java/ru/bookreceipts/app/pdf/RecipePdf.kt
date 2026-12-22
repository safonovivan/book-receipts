package ru.bookreceipts.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.res.ResourcesCompat
import ru.bookreceipts.app.R
import ru.bookreceipts.app.data.Ingredient
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeStep
import ru.bookreceipts.app.data.formatDuration
import ru.bookreceipts.app.data.formatQuantity
import ru.bookreceipts.app.data.generalIngredients
import ru.bookreceipts.app.data.recipeFileBase
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object RecipePdf {

    private const val INK = 0xFF2B2520.toInt()
    private const val MUTED = 0xFF8C7D6D.toInt()
    private const val TERRACOTTA = 0xFFB4553B.toInt()
    private const val PAPER = 0xFFFFFDF8.toInt()
    private const val SAND = 0xFFF1E6D6.toInt()
    private const val LINE = 0xFFE8DCCB.toInt()

    fun writeCard(
        context: Context,
        recipe: Recipe,
        coverFile: File?,
        includeComment: Boolean,
        output: File,
        stepIngredients: Boolean = false
    ): File = writeCardMany(
        context = context,
        recipes = listOf(recipe),
        coverFiles = listOf(coverFile),
        includeComment = includeComment,
        output = output,
        stepIngredients = stepIngredients
    )

    fun writeA4(
        context: Context,
        recipe: Recipe,
        coverFile: File?,
        includeComment: Boolean,
        output: File,
        stepIngredients: Boolean = false
    ): File = writeA4Many(
        context = context,
        recipes = listOf(recipe),
        coverFiles = listOf(coverFile),
        includeComment = includeComment,
        output = output,
        stepIngredients = stepIngredients
    )

    fun writeCardMany(
        context: Context,
        recipes: List<Recipe>,
        coverFiles: List<File?>,
        includeComment: Boolean,
        output: File,
        stepIngredients: Boolean = false
    ): File = write(
        context = context,
        recipes = recipes,
        coverFiles = coverFiles,
        includeComment = includeComment,
        output = output,
        style = Style(
            pageWidth = 360,
            pageHeight = 640,
            margin = 20f,
            coverHeight = 116f,
            titleSize = 18f,
            headingSize = 11f,
            bodySize = 8.8f,
            metaSize = 8f,
            keepStepsTogether = false
        ),
        stepIngredients = stepIngredients
    )

    fun writeA4Many(
        context: Context,
        recipes: List<Recipe>,
        coverFiles: List<File?>,
        includeComment: Boolean,
        output: File,
        stepIngredients: Boolean = false
    ): File = write(
        context = context,
        recipes = recipes,
        coverFiles = coverFiles,
        includeComment = includeComment,
        output = output,
        style = Style(
            pageWidth = 595,
            pageHeight = 842,
            margin = 42f,
            coverHeight = 178f,
            titleSize = 26f,
            headingSize = 15f,
            bodySize = 10.5f,
            metaSize = 9.5f,
            keepStepsTogether = true
        ),
        stepIngredients = stepIngredients
    )

    private data class Style(
        val pageWidth: Int,
        val pageHeight: Int,
        val margin: Float,
        val coverHeight: Float,
        val titleSize: Float,
        val headingSize: Float,
        val bodySize: Float,
        val metaSize: Float,
        val keepStepsTogether: Boolean
    )

    private fun write(
        context: Context,
        recipes: List<Recipe>,
        coverFiles: List<File?>,
        includeComment: Boolean,
        output: File,
        style: Style,
        stepIngredients: Boolean
    ): File {
        require(recipes.isNotEmpty()) { "Нет рецептов для PDF" }
        val serifBold = ResourcesCompat.getFont(context, R.font.pt_serif_bold)
            ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
        val sans = ResourcesCompat.getFont(context, R.font.inter_variable) ?: Typeface.SANS_SERIF

        val document = PdfDocument()
        val layout = Layout(document, style)
        recipes.forEachIndexed { index, recipe ->
            layout.newPage()
            drawRecipe(
                layout = layout,
                recipe = recipe,
                coverFile = coverFiles.getOrNull(index),
                includeComment = includeComment,
                style = style,
                sans = sans,
                serifBold = serifBold,
                stepIngredients = stepIngredients
            )
        }
        layout.finish()

        output.parentFile?.mkdirs()
        FileOutputStream(output).use { stream -> document.writeTo(stream) }
        document.close()
        return output
    }

    private fun drawRecipe(
        layout: Layout,
        recipe: Recipe,
        coverFile: File?,
        includeComment: Boolean,
        style: Style,
        sans: Typeface,
        serifBold: Typeface,
        stepIngredients: Boolean
    ) {
        drawCover(layout, coverFile, style)
        layout.gap(style.bodySize * 0.9f)
        layout.paragraph(
            text = recipe.title,
            paint = textPaint(serifBold, style.titleSize * 1.12f, INK),
            gapAfter = 4f
        )

        val meta = buildList {
            add("${recipe.servings} порц.")
            if (recipe.timeSeconds > 0) add(formatDuration(recipe.timeSeconds))
            if (recipe.category.isNotBlank()) add(recipe.category)
        }.joinToString(" · ")
        layout.paragraph(meta, textPaint(sans, style.metaSize * 1.4f, MUTED), gapAfter = 6f)

        val comment = recipe.comment?.trim().orEmpty()
        if (includeComment && comment.isNotEmpty()) {
            layout.commentBlock(
                label = "Комментарий",
                text = comment,
                labelPaint = textPaint(sans, style.metaSize * 1.25f, MUTED),
                textPaint = textPaint(sans, style.bodySize * 1.35f, INK),
                background = SAND
            )
            layout.gap(style.bodySize * 0.7f)
        }

        val ingredients = generalIngredients(recipe)
        if (ingredients.isNotEmpty()) {
            layout.heading("Ингредиенты", textPaint(serifBold, style.headingSize * 1.25f, INK))
            ingredients.forEach { ingredient ->
                layout.ingredientRow(
                    name = ingredient.name,
                    amount = formatQuantity(ingredient.qty, ingredient.unit) +
                        if (ingredient.optional) " · по желанию" else "",
                    namePaint = textPaint(sans, style.bodySize * 1.35f, INK),
                    amountPaint = textPaint(sans, style.bodySize * 1.25f, MUTED),
                    divider = LINE
                )
            }
        }

        if (recipe.steps.isNotEmpty()) {
            layout.gap(style.bodySize * 0.6f)
            val headingPaint = textPaint(serifBold, style.headingSize * 1.25f, INK)
            val numberPaint = textPaint(serifBold, style.bodySize * 1.4f, TERRACOTTA)
            val timePaint = textPaint(sans, style.metaSize * 1.2f, MUTED)
            val stepTextPaint = textPaint(sans, style.bodySize * 1.4f, INK)
            val ingredientNamePaint = textPaint(sans, style.bodySize * 1.25f, INK)
            val ingredientAmountPaint = textPaint(sans, style.bodySize * 1.15f, MUTED)
            val ingredientExtraPaint = textPaint(sans, style.metaSize * 1.15f, MUTED)

            if (style.keepStepsTogether) {
                val sectionHeight = layout.stepsHeight(
                    steps = recipe.steps,
                    headerPaint = numberPaint,
                    textPaint = stepTextPaint,
                    namePaint = ingredientNamePaint,
                    amountPaint = ingredientAmountPaint,
                    extraPaint = ingredientExtraPaint,
                    stepIngredients = stepIngredients
                ) + headingPaint.fontSpacing * 2f
                layout.requireSpace(sectionHeight)
            } else {
                layout.requireSpace(headingPaint.fontSpacing * 2f)
            }

            layout.heading("Шаги", headingPaint)
            val baseStepReserve = if (style.keepStepsTogether) {
                style.bodySize * 5f
            } else {
                numberPaint.fontSpacing + stepTextPaint.fontSpacing * 0.6f
            }
            recipe.steps.forEachIndexed { index, step ->
                val stepReserve = if (stepIngredients && step.ingredients.isNotEmpty()) {
                    baseStepReserve + ingredientNamePaint.fontSpacing
                } else {
                    baseStepReserve
                }
                layout.requireSpace(stepReserve)
                layout.stepHeader(
                    number = "${index + 1}",
                    time = if (step.durationSec > 0) formatDuration(step.durationSec) else "",
                    numberPaint = numberPaint,
                    timePaint = timePaint
                )
                val text = step.text.trim()
                if (text.isNotEmpty()) {
                    layout.paragraph(
                        text = text,
                        paint = stepTextPaint,
                        gapAfter = style.bodySize * 0.55f
                    )
                }
                if (stepIngredients && step.ingredients.isNotEmpty()) {
                    step.ingredients.forEach { ingredient ->
                        layout.stepIngredientRow(
                            ingredient = ingredient,
                            namePaint = ingredientNamePaint,
                            amountPaint = ingredientAmountPaint,
                            extraPaint = ingredientExtraPaint
                        )
                    }
                    layout.gap(style.bodySize * 0.35f)
                }
            }
        }
    }

    private fun ingredientExtras(ingredient: Ingredient): String = buildList {
        ingredient.note?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
        if (ingredient.optional) add("по желанию")
    }.joinToString(" · ")

    private fun drawCover(layout: Layout, coverFile: File?, style: Style) {
        if (coverFile == null || !coverFile.isFile) return
        val bitmap = decodeCover(coverFile, style.pageWidth) ?: return
        layout.image(bitmap, style.coverHeight, style.margin)
        bitmap.recycle()
    }

    private fun decodeCover(file: File, targetWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > targetWidth * 3 && sample < 8) sample *= 2
        return BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        )
    }

    private fun textPaint(typeface: Typeface, size: Float, color: Int): Paint = Paint().apply {
        this.typeface = typeface
        textSize = size
        this.color = color
        isAntiAlias = true
        isSubpixelText = true
    }

    private class Layout(
        private val document: PdfDocument,
        private val style: Style
    ) {
        private var page: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var pageNumber = 0
        private var y = 0f
        private val width = style.pageWidth - style.margin * 2
        private val metaSize = style.metaSize
        private val footerPaint = Paint().apply {
            textSize = metaSize
            color = MUTED
            isAntiAlias = true
        }

        fun newPage() {
            finishPage()
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(style.pageWidth, style.pageHeight, pageNumber).create()
            val next = document.startPage(info)
            page = next
            canvas = next.canvas
            val paper = Paint().apply { color = PAPER }
            next.canvas.drawRect(0f, 0f, style.pageWidth.toFloat(), style.pageHeight.toFloat(), paper)
            y = style.margin
        }

        private fun finishPage() {
            val current = page ?: return
            val currentCanvas = canvas
            if (currentCanvas != null) {
                val text = pageNumber.toString()
                val x = style.pageWidth - style.margin - footerPaint.measureText(text)
                currentCanvas.drawText(text, x, style.pageHeight - style.margin * 0.5f, footerPaint)
            }
            document.finishPage(current)
            page = null
            canvas = null
        }

        fun finish() {
            finishPage()
        }

        private fun requireCanvas(): Canvas = canvas ?: error("page not started")

        private fun ensure(space: Float) {
            val bottom = style.pageHeight - style.margin
            if (y + space > bottom) newPage()
        }

        fun requireSpace(space: Float) {
            ensure(space)
        }

        fun stepsHeight(
            steps: List<RecipeStep>,
            headerPaint: Paint,
            textPaint: Paint,
            namePaint: Paint,
            amountPaint: Paint,
            extraPaint: Paint,
            stepIngredients: Boolean
        ): Float {
            var total = 0f
            val indent = namePaint.textSize * 1.2f
            val available = width - indent
            steps.forEach { step ->
                total += headerPaint.fontSpacing
                total += wrap(step.text.trim(), textPaint, width).size * textPaint.fontSpacing
                if (stepIngredients) {
                    step.ingredients.forEach { ingredient ->
                        total += stepIngredientRowHeight(
                            ingredient = ingredient,
                            namePaint = namePaint,
                            amountPaint = amountPaint,
                            extraPaint = extraPaint,
                            available = available
                        )
                    }
                    if (step.ingredients.isNotEmpty()) total += textPaint.textSize * 0.35f
                }
                total += textPaint.textSize * 0.55f
            }
            return total
        }

        private fun stepIngredientRowHeight(
            ingredient: Ingredient,
            namePaint: Paint,
            amountPaint: Paint,
            extraPaint: Paint,
            available: Float
        ): Float {
            val amount = formatQuantity(ingredient.qty, ingredient.unit)
            val amountWidth = if (amount.isBlank()) 0f else amountPaint.measureText(amount)
            val nameWidth = (available - amountWidth - if (amountWidth > 0f) 8f else 0f)
                .coerceAtLeast(namePaint.textSize)
            var total = wrap(ingredient.name, namePaint, nameWidth).size * namePaint.fontSpacing
            val extras = ingredientExtras(ingredient)
            if (extras.isNotEmpty()) {
                total += wrap(extras, extraPaint, available).size * extraPaint.fontSpacing
            }
            total += extraPaint.textSize * 0.45f
            return total
        }

        fun stepIngredientRow(
            ingredient: Ingredient,
            namePaint: Paint,
            amountPaint: Paint,
            extraPaint: Paint
        ) {
            val indent = namePaint.textSize * 1.2f
            val left = style.margin + indent
            val available = width - indent
            val amount = formatQuantity(ingredient.qty, ingredient.unit)
            val amountWidth = if (amount.isBlank()) 0f else amountPaint.measureText(amount)
            val nameWidth = (available - amountWidth - if (amountWidth > 0f) 8f else 0f)
                .coerceAtLeast(namePaint.textSize)
            val lines = wrap(ingredient.name, namePaint, nameWidth)
            val lineHeight = namePaint.fontSpacing
            lines.forEachIndexed { index, line ->
                ensure(lineHeight)
                val c = requireCanvas()
                c.drawText(line, left, y - namePaint.fontMetrics.top, namePaint)
                if (index == 0 && amountWidth > 0f) {
                    val x = style.pageWidth - style.margin - amountWidth
                    c.drawText(amount, x, y - amountPaint.fontMetrics.top, amountPaint)
                }
                y += lineHeight
            }
            val extras = ingredientExtras(ingredient)
            if (extras.isNotEmpty()) {
                wrap(extras, extraPaint, available).forEach { line ->
                    ensure(extraPaint.fontSpacing)
                    requireCanvas().drawText(line, left, y - extraPaint.fontMetrics.top, extraPaint)
                    y += extraPaint.fontSpacing
                }
            }
            y += extraPaint.textSize * 0.45f
        }

        fun gap(value: Float) {
            y += value
        }

        fun image(bitmap: Bitmap, height: Float, margin: Float) {
            ensure(height + style.bodySize)
            val c = requireCanvas()
            val left = margin
            val right = style.pageWidth - margin
            val target = RectF(left, y, right, y + height)

            val srcRatio = bitmap.width.toFloat() / bitmap.height
            val dstRatio = (right - left) / height
            val src: Rect
            if (srcRatio > dstRatio) {
                val cropWidth = (bitmap.height * dstRatio).toInt().coerceAtLeast(1)
                val dx = (bitmap.width - cropWidth) / 2
                src = Rect(dx, 0, dx + cropWidth, bitmap.height)
            } else {
                val cropHeight = (bitmap.width / dstRatio).toInt().coerceAtLeast(1)
                val dy = (bitmap.height - cropHeight) / 2
                src = Rect(0, dy, bitmap.width, dy + cropHeight)
            }
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { isAntiAlias = true }
            val clip = RectF(target)
            c.save()
            c.clipRect(clip)
            c.drawBitmap(bitmap, src, target, paint)
            c.restore()
            y += height
        }

        fun paragraph(text: String, paint: Paint, gapAfter: Float) {
            val lines = wrap(text, paint, width)
            val lineHeight = paint.fontSpacing
            lines.forEach { line ->
                ensure(lineHeight)
                requireCanvas().drawText(line, style.margin, y - paint.fontMetrics.top, paint)
                y += lineHeight
            }
            y += gapAfter
        }

        fun heading(text: String, paint: Paint) {
            ensure(paint.fontSpacing * 2)
            y += paint.textSize * 0.4f
            requireCanvas().drawText(text, style.margin, y - paint.fontMetrics.top, paint)
            y += paint.fontSpacing
            val linePaint = Paint().apply {
                color = LINE
                strokeWidth = 0.8f
            }
            requireCanvas().drawLine(style.margin, y, style.pageWidth - style.margin, y, linePaint)
            y += paint.textSize * 0.6f
        }

        fun ingredientRow(
            name: String,
            amount: String,
            namePaint: Paint,
            amountPaint: Paint,
            divider: Int
        ) {
            val amountWidth = if (amount.isBlank()) 0f else amountPaint.measureText(amount)
            val nameWidth = width - amountWidth - (if (amountWidth > 0f) 10f else 0f)
            val lines = wrap(name, namePaint, nameWidth)
            val lineHeight = namePaint.fontSpacing
            ensure(lineHeight * maxOf(lines.size, 1) + 4f)

            lines.forEachIndexed { index, line ->
                requireCanvas().drawText(line, style.margin, y - namePaint.fontMetrics.top, namePaint)
                if (index == 0 && amountWidth > 0f) {
                    val x = style.pageWidth - style.margin - amountWidth
                    requireCanvas().drawText(amount, x, y - amountPaint.fontMetrics.top, amountPaint)
                }
                y += lineHeight
            }
            y += namePaint.textSize * 0.2f
            val line = Paint().apply {
                color = divider
                strokeWidth = 0.6f
            }
            requireCanvas().drawLine(style.margin, y, style.pageWidth - style.margin, y, line)
            y += 3.5f
        }

        fun stepHeader(number: String, time: String, numberPaint: Paint, timePaint: Paint) {
            ensure(numberPaint.fontSpacing * 2)
            val c = requireCanvas()
            c.drawText("Шаг $number", style.margin, y - numberPaint.fontMetrics.top, numberPaint)
            if (time.isNotBlank()) {
                val x = style.pageWidth - style.margin - timePaint.measureText(time)
                c.drawText(time, x, y - timePaint.fontMetrics.top, timePaint)
            }
            y += numberPaint.fontSpacing
        }

        fun commentBlock(
            label: String,
            text: String,
            labelPaint: Paint,
            textPaint: Paint,
            background: Int
        ) {
            val padding = textPaint.textSize * 0.8f
            val innerWidth = width - padding * 2
            val lines = wrap(text, textPaint, innerWidth)
            val blockHeight = padding * 2 + labelPaint.fontSpacing + textPaint.fontSpacing * lines.size

            ensure(blockHeight + 4f)
            val c = requireCanvas()
            val rect = RectF(
                style.margin,
                y,
                style.pageWidth - style.margin,
                y + blockHeight
            )
            val fill = Paint().apply {
                color = background
                isAntiAlias = true
            }
            c.drawRoundRect(rect, 8f, 8f, fill)

            var innerY = y + padding
            c.drawText(label, style.margin + padding, innerY - labelPaint.fontMetrics.top, labelPaint)
            innerY += labelPaint.fontSpacing
            lines.forEach { line ->
                c.drawText(line, style.margin + padding, innerY - textPaint.fontMetrics.top, textPaint)
                innerY += textPaint.fontSpacing
            }
            y += blockHeight
        }

        private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
            val result = mutableListOf<String>()
            text.split('\n').forEach { paragraph ->
                if (paragraph.isEmpty()) {
                    result.add("")
                    return@forEach
                }
                var line = StringBuilder()
                paragraph.split(' ').forEach { word ->
                    val candidate = if (line.isEmpty()) word else "$line $word"
                    if (paint.measureText(candidate) <= maxWidth) {
                        line = StringBuilder(candidate)
                        return@forEach
                    }
                    if (line.isNotEmpty()) {
                        result.add(line.toString())
                        line = StringBuilder()
                    }
                    if (paint.measureText(word) <= maxWidth) {
                        line = StringBuilder(word)
                    } else {
                        var rest = word
                        while (paint.measureText(rest) > maxWidth && rest.length > 1) {
                            var cut = rest.length - 1
                            while (cut > 1 && paint.measureText(rest.substring(0, cut)) > maxWidth) cut--
                            result.add(rest.substring(0, cut))
                            rest = rest.substring(cut)
                        }
                        line = StringBuilder(rest)
                    }
                }
                if (line.isNotEmpty()) result.add(line.toString())
            }
            return result
        }
    }

    fun fileName(recipe: Recipe, suffix: String): String {
        val base = recipeFileBase(recipe)
        return "$base-$suffix.pdf"
    }

    fun fileName(recipes: List<Recipe>, suffix: String): String {
        if (recipes.size == 1) return fileName(recipes.first(), suffix)
        val base = recipeFileBase(recipes.first())
        return "$base-i-eshchyo-${recipes.size - 1}-$suffix.pdf"
    }
}
