package ru.bookreceipts.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Build
import ru.bookreceipts.app.R
import ru.bookreceipts.app.sync.ContentHash
import ru.bookreceipts.app.sync.ShoppingEntry
import ru.bookreceipts.app.sync.SyncEntry
import java.io.File
import java.util.UUID

class RecipeDb(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, SCHEMA_VERSION) {

    private val appContext = context.applicationContext
    private var cachedDeviceId: String? = null

    companion object {
        const val DB_NAME = "recipes.db"
        const val SCHEMA_VERSION = 4

        private const val PREFS = "bookreceipts"
        private const val PREF_DEVICE_ID = "device_id"
        private const val META_DEVICE_ID = "device_id"
        private const val META_DEVICE_NAME = "device_name"
        private const val META_LIBRARY_ID = "library_id"
        private const val META_LIBRARY_NAME = "library_name"
        private const val META_SCHEMA = "schema_version"
        private const val META_SEEDED = "seeded"
    }

    override fun onCreate(db: SQLiteDatabase) {
        createRecipeTables(db)
        createSyncTables(db)
        createShoppingTables(db)
        db.execSQL("CREATE UNIQUE INDEX idx_recipes_uid ON recipes(uid)")
        db.execSQL("CREATE INDEX idx_recipes_updated ON recipes(updated_at)")
        ensureIdentity(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) migrateToV2(db)
        if (oldVersion < 3) createShoppingTables(db)
        if (oldVersion < 4) migrateToV4(db)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        normalizePhotoPaths(db)
        ensureIdentity(db)
    }

    private fun createRecipeTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS recipes(
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                uid TEXT NOT NULL,
                title TEXT NOT NULL,
                category TEXT NOT NULL,
                time_min INTEGER NOT NULL,
                time_sec INTEGER NOT NULL DEFAULT 0,
                servings INTEGER NOT NULL,
                cover_path TEXT,
                comment TEXT,
                updated_at INTEGER NOT NULL DEFAULT 0,
                updated_by TEXT,
                deleted_at INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS steps(
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                recipe_id INTEGER NOT NULL,
                text TEXT NOT NULL,
                duration_sec INTEGER NOT NULL DEFAULT 0,
                sort INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ingredients(
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                recipe_id INTEGER NOT NULL,
                step_id INTEGER NOT NULL,
                name TEXT NOT NULL,
                qty REAL,
                unit TEXT,
                note TEXT,
                optional INTEGER NOT NULL DEFAULT 0,
                sort INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_steps_recipe ON steps(recipe_id, sort)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_ingredients_recipe ON ingredients(recipe_id, step_id, sort)"
        )
    }

    private fun createSyncTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS photos(
                name TEXT PRIMARY KEY,
                sha256 TEXT NOT NULL,
                size INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_photos_sha ON photos(sha256)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_meta(
                key TEXT PRIMARY KEY,
                value TEXT
            )
            """.trimIndent()
        )
    }

    private fun createShoppingTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS shopping_items(
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                uid TEXT NOT NULL,
                name TEXT NOT NULL,
                qty REAL,
                unit TEXT,
                grp TEXT NOT NULL,
                checked INTEGER NOT NULL DEFAULT 0,
                source_recipe TEXT,
                note TEXT,
                sort INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                deleted_at INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_shopping_uid ON shopping_items(uid)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_shopping_sort ON shopping_items(sort)")
    }

    private fun migrateToV2(db: SQLiteDatabase) {
        db.beginTransaction()
        try {
            if (!hasColumn(db, "recipes", "uid")) {
                db.execSQL("ALTER TABLE recipes ADD COLUMN uid TEXT")
            }
            if (!hasColumn(db, "recipes", "updated_at")) {
                db.execSQL("ALTER TABLE recipes ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
            }
            if (!hasColumn(db, "recipes", "deleted_at")) {
                db.execSQL("ALTER TABLE recipes ADD COLUMN deleted_at INTEGER")
            }
            if (!hasColumn(db, "recipes", "updated_by")) {
                db.execSQL("ALTER TABLE recipes ADD COLUMN updated_by TEXT")
            }

            createSyncTables(db)
            val deviceId = deviceId()
            val now = System.currentTimeMillis()

            val pendingIds = mutableListOf<Long>()
            db.rawQuery("SELECT _id FROM recipes WHERE uid IS NULL OR uid = ''", null).use { cursor ->
                while (cursor.moveToNext()) pendingIds += cursor.getLong(0)
            }

            if (pendingIds.isNotEmpty()) {
                db.compileStatement(
                    "UPDATE recipes SET uid = ?, updated_at = ?, updated_by = ? WHERE _id = ?"
                ).use { statement ->
                    pendingIds.forEach { id ->
                        statement.clearBindings()
                        statement.bindString(1, UUID.randomUUID().toString())
                        statement.bindLong(2, now)
                        statement.bindString(3, deviceId)
                        statement.bindLong(4, id)
                        statement.executeUpdateDelete()
                    }
                }
            }

            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_recipes_uid ON recipes(uid)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_recipes_updated ON recipes(updated_at)")
            ensureIdentity(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun migrateToV4(db: SQLiteDatabase) {
        db.beginTransaction()
        try {
            if (!hasColumn(db, "recipes", "comment")) {
                db.execSQL("ALTER TABLE recipes ADD COLUMN comment TEXT")
            }
            if (!hasColumn(db, "recipes", "time_sec")) {
                db.execSQL("ALTER TABLE recipes ADD COLUMN time_sec INTEGER NOT NULL DEFAULT 0")
            }
            if (!hasColumn(db, "steps", "duration_sec")) {
                db.execSQL("ALTER TABLE steps ADD COLUMN duration_sec INTEGER NOT NULL DEFAULT 0")
            }
            rebuildIngredients(db)
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_steps_recipe ON steps(recipe_id, sort)")
            putMeta(db, META_SCHEMA, SCHEMA_VERSION.toString())
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun rebuildIngredients(db: SQLiteDatabase) {
        if (hasColumn(db, "ingredients", "qty")) return

        val legacy = mutableListOf<LegacyRow>()
        db.rawQuery(
            "SELECT recipe_id, name, amount FROM ingredients ORDER BY recipe_id, sort",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                legacy += LegacyRow(cursor.getLong(0), cursor.getString(1), cursor.getString(2))
            }
        }

        val timeMinutes = mutableMapOf<Long, Int>()
        db.rawQuery("SELECT _id, time_min FROM recipes", null).use { cursor ->
            while (cursor.moveToNext()) timeMinutes[cursor.getLong(0)] = cursor.getInt(1)
        }

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ingredients_v4(
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                recipe_id INTEGER NOT NULL,
                step_id INTEGER NOT NULL,
                name TEXT NOT NULL,
                qty REAL,
                unit TEXT,
                note TEXT,
                optional INTEGER NOT NULL DEFAULT 0,
                sort INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("DELETE FROM ingredients_v4")

        val firstStep = mutableMapOf<Long, Long>()
        timeMinutes.forEach { (recipeId, minutes) ->
            val existingStep = firstStepId(db, recipeId)
            val hasIngredients = legacy.any { it.recipeId == recipeId }
            val stepId = when {
                existingStep != null -> existingStep
                needsLegacyStep(false, hasIngredients, minutes) ->
                    insertStep(db, recipeId, "", legacyStepDurationSec(minutes))
                else -> null
            }
            if (stepId != null) {
                firstStep[recipeId] = stepId
                val duration = legacyStepDurationSec(minutes)
                db.execSQL(
                    "UPDATE steps SET duration_sec = ? WHERE _id = ?",
                    arrayOf<Any>(duration, stepId)
                )
                db.execSQL(
                    "UPDATE recipes SET time_sec = ? WHERE _id = ?",
                    arrayOf<Any>(duration, recipeId)
                )
            }
        }

        val sortByStep = mutableMapOf<Long, Int>()
        db.compileStatement(
            "INSERT INTO ingredients_v4(recipe_id, step_id, name, qty, unit, note, optional, sort) " +
                "VALUES(?,?,?,?,?,?,0,?)"
        ).use { statement ->
            legacy.forEach { row ->
                val stepId = firstStep[row.recipeId] ?: return@forEach
                val ingredient = legacyIngredient(row.name, row.amount)
                if (ingredient.name.isEmpty()) return@forEach
                val sort = sortByStep[stepId] ?: 0
                sortByStep[stepId] = sort + 1
                statement.clearBindings()
                statement.bindLong(1, row.recipeId)
                statement.bindLong(2, stepId)
                statement.bindString(3, ingredient.name)
                if (ingredient.qty != null) {
                    statement.bindDouble(4, ingredient.qty)
                } else {
                    statement.bindNull(4)
                }
                if (ingredient.unit != null) {
                    statement.bindString(5, ingredient.unit)
                } else {
                    statement.bindNull(5)
                }
                statement.bindNull(6)
                statement.bindLong(7, sort.toLong())
                statement.executeInsert()
            }
        }

        db.execSQL("DROP TABLE ingredients")
        db.execSQL("ALTER TABLE ingredients_v4 RENAME TO ingredients")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_ingredients_recipe ON ingredients(recipe_id, step_id, sort)"
        )
    }

    private data class LegacyRow(val recipeId: Long, val name: String, val amount: String)

    private fun firstStepId(db: SQLiteDatabase, recipeId: Long): Long? =
        db.rawQuery(
            "SELECT _id FROM steps WHERE recipe_id = ? ORDER BY sort, _id LIMIT 1",
            arrayOf(recipeId.toString())
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

    private fun insertStep(db: SQLiteDatabase, recipeId: Long, text: String, durationSec: Int): Long =
        db.insert("steps", null, ContentValues().apply {
            put("recipe_id", recipeId)
            put("text", text)
            put("duration_sec", durationSec)
            put("sort", 0)
        })

    private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean {
        db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) {
                if (cursor.getString(nameIndex) == column) return true
            }
        }
        return false
    }

    fun deviceId(): String {
        cachedDeviceId?.let { return it }
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(PREF_DEVICE_ID, null)
        val value = if (!stored.isNullOrBlank()) {
            stored
        } else {
            UUID.randomUUID().toString().also { prefs.edit().putString(PREF_DEVICE_ID, it).apply() }
        }
        cachedDeviceId = value
        return value
    }

    private fun defaultDeviceName(): String {
        val model = Build.MODEL?.trim().orEmpty()
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        return when {
            model.isBlank() -> "Телефон"
            manufacturer.isBlank() || model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model"
        }
    }

    private fun ensureIdentity(db: SQLiteDatabase) {
        val deviceId = deviceId()
        if (readMeta(db, META_DEVICE_ID) == deviceId) return
        putMeta(db, META_DEVICE_ID, deviceId)
        if (readMeta(db, META_LIBRARY_ID).isNullOrBlank()) {
            putMeta(db, META_LIBRARY_ID, UUID.randomUUID().toString())
        }
        if (readMeta(db, META_LIBRARY_NAME).isNullOrBlank()) {
            putMeta(db, META_LIBRARY_NAME, "Наша книга")
        }
        if (readMeta(db, META_DEVICE_NAME).isNullOrBlank()) {
            putMeta(db, META_DEVICE_NAME, defaultDeviceName())
        }
        putMeta(db, META_SCHEMA, SCHEMA_VERSION.toString())
    }

    fun meta(key: String): String? = readMeta(readableDatabase, key)

    fun putMeta(key: String, value: String) = putMeta(writableDatabase, key, value)

    private fun readMeta(db: SQLiteDatabase, key: String): String? =
        db.rawQuery("SELECT value FROM sync_meta WHERE key = ?", arrayOf(key)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun putMeta(db: SQLiteDatabase, key: String, value: String) {
        db.execSQL("INSERT OR REPLACE INTO sync_meta(key, value) VALUES(?, ?)", arrayOf(key, value))
    }

    fun photoMeta(name: String): PhotoMeta? =
        readableDatabase.rawQuery(
            "SELECT sha256, size, updated_at FROM photos WHERE name = ?",
            arrayOf(name)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            PhotoMeta(cursor.getString(0), cursor.getLong(1), cursor.getLong(2))
        }

    fun putPhotoMeta(name: String, sha256: String, size: Long, modified: Long) {
        val values = ContentValues().apply {
            put("name", name)
            put("sha256", sha256)
            put("size", size)
            put("updated_at", modified)
        }
        writableDatabase.insertWithOnConflict(
            "photos",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun photoNameBySha(sha256: String): String? =
        readableDatabase.rawQuery(
            "SELECT name FROM photos WHERE sha256 = ? ORDER BY name LIMIT 1",
            arrayOf(sha256)
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun normalizePhotoPaths(db: SQLiteDatabase) {
        val updates = mutableListOf<Pair<Long, String>>()
        db.rawQuery("SELECT _id, cover_path FROM recipes WHERE cover_path LIKE '/%'", null).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val name = File(cursor.getString(1)).name
                if (name.isNotBlank()) updates += id to name
            }
        }
        updates.forEach { (id, name) ->
            db.update(
                "recipes",
                ContentValues().apply { put("cover_path", name) },
                "_id = ?",
                arrayOf(id.toString())
            )
        }
    }

    fun seedIfEmpty(images: ImageStore) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (readMeta(db, META_SEEDED) == "1") {
                db.setTransactionSuccessful()
                return
            }
            val count = db.rawQuery("SELECT COUNT(*) FROM recipes", null).use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
            if (count > 0) {
                putMeta(db, META_SEEDED, "1")
                db.setTransactionSuccessful()
                return
            }

            seedSamples(images)
            putMeta(db, META_SEEDED, "1")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun seedSamples(images: ImageStore) {
        val pasta = images.importSample(R.drawable.sample_pasta, "sample_pasta")
        val soup = images.importSample(R.drawable.sample_soup, "sample_soup")
        val pie = images.importSample(R.drawable.sample_pie, "sample_pie")
        val salad = images.importSample(R.drawable.sample_salad, "sample_salad")

        insert(
            Recipe(
                title = "Паста с томатами и базиликом",
                category = "Горячее",
                servings = 2,
                coverPath = pasta,
                comment = "Черри можно заменить обычными помидорами, тогда тушите на 3–4 минуты дольше.",
                steps = listOf(
                    RecipeStep(
                        text = "Поставьте воду на пасту: 1 л на 100 г спагетти, соль — после закипания.",
                        durationSec = 600,
                        ingredients = listOf(
                            Ingredient("Спагетти", 200.0, "г"),
                            Ingredient("Соль", 1.0, "ч. л.")
                        )
                    ),
                    RecipeStep(
                        text = "Обжарьте чеснок в масле до аромата, добавьте черри и тушите 8 минут.",
                        durationSec = 480,
                        ingredients = listOf(
                            Ingredient("Чеснок", 2.0, "зубч."),
                            Ingredient("Оливковое масло", 2.0, "ст. л."),
                            Ingredient("Помидоры черри", 250.0, "г")
                        )
                    ),
                    RecipeStep(
                        text = "Вмешайте базилик, снимите с огня и подавайте с пармезаном.",
                        durationSec = 420,
                        ingredients = listOf(
                            Ingredient("Базилик", null, "по вкусу"),
                            Ingredient("Пармезан", 40.0, "г")
                        )
                    )
                )
            )
        )

        insert(
            Recipe(
                title = "Крем-суп из тыквы",
                category = "Супы",
                servings = 4,
                coverPath = soup,
                comment = "Сливки добавляйте в конце и не кипятите, иначе суп может расслоиться.",
                steps = listOf(
                    RecipeStep(
                        text = "Нарежьте тыкву и лук, обжарьте на сливочном масле до мягкости.",
                        durationSec = 600,
                        ingredients = listOf(
                            Ingredient("Тыква", 800.0, "г"),
                            Ingredient("Лук репчатый", 1.0, "шт"),
                            Ingredient("Масло сливочное", 30.0, "г")
                        )
                    ),
                    RecipeStep(
                        text = "Добавьте воду и варите 20 минут до мягкости, посолите.",
                        durationSec = 1200,
                        ingredients = listOf(
                            Ingredient("Вода", 700.0, "мл"),
                            Ingredient("Соль", null, "по вкусу")
                        )
                    ),
                    RecipeStep(
                        text = "Пробейте блендером, влейте сливки и прогрейте, не доводя до кипения.",
                        durationSec = 600,
                        ingredients = listOf(Ingredient("Сливки 20%", 200.0, "мл"))
                    )
                )
            )
        )

        insert(
            Recipe(
                title = "Шарлотка с яблоками",
                category = "Выпечка",
                servings = 8,
                coverPath = pie,
                comment = "Яблоки берите кисло-сладкие — с ними тесто не расплывается.",
                steps = listOf(
                    RecipeStep(
                        text = "Взбейте яйца с сахаром до пышной массы, аккуратно вмешайте муку.",
                        durationSec = 600,
                        ingredients = listOf(
                            Ingredient("Яйца", 4.0, "шт"),
                            Ingredient("Сахар", 150.0, "г"),
                            Ingredient("Мука", 200.0, "г")
                        )
                    ),
                    RecipeStep(
                        text = "Выложите нарезанные яблоки в форму и залейте тестом.",
                        durationSec = 600,
                        ingredients = listOf(
                            Ingredient("Яблоки", 600.0, "г"),
                            Ingredient(
                                name = "Масло сливочное",
                                qty = 10.0,
                                unit = "г",
                                note = "для формы",
                                optional = true
                            )
                        )
                    ),
                    RecipeStep(
                        text = "Выпекайте 40 минут при 180 градусах, остудите и посыпьте пудрой.",
                        durationSec = 2400,
                        ingredients = listOf(Ingredient("Сахарная пудра", 2.0, "ст. л."))
                    )
                )
            )
        )

        insert(
            Recipe(
                title = "Салат с авокадо и черри",
                category = "Салаты",
                servings = 2,
                coverPath = salad,
                comment = "Авокадо нарезайте прямо перед подачей, чтобы не потемнело.",
                steps = listOf(
                    RecipeStep(
                        text = "Нарежьте авокадо и черри, сложите в салатник.",
                        durationSec = 420,
                        ingredients = listOf(
                            Ingredient("Авокадо", 1.0, "шт"),
                            Ingredient("Помидоры черри", 150.0, "г")
                        )
                    ),
                    RecipeStep(
                        text = "Добавьте зелень, посолите и заправьте маслом.",
                        durationSec = 480,
                        ingredients = listOf(
                            Ingredient("Зелень", null, "по вкусу"),
                            Ingredient("Оливковое масло", 1.0, "ст. л.")
                        )
                    )
                )
            )
        )
    }

    fun count(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM recipes WHERE deleted_at IS NULL",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun recipeStamp(): Long = readableDatabase.rawQuery(
        "SELECT COALESCE(MAX(updated_at), 0) FROM recipes",
        null
    ).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun shoppingStamp(): Long = readableDatabase.rawQuery(
        "SELECT COALESCE(MAX(updated_at), 0) FROM shopping_items",
        null
    ).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun all(): List<Recipe> {
        val result = mutableListOf<Recipe>()
        readableDatabase.rawQuery(
            "SELECT * FROM recipes WHERE deleted_at IS NULL ORDER BY _id DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) result += readRecipe(cursor)
        }
        return result
    }

    fun allIncludingDeleted(): List<Recipe> {
        val result = mutableListOf<Recipe>()
        readableDatabase.rawQuery("SELECT * FROM recipes ORDER BY _id DESC", null).use { cursor ->
            while (cursor.moveToNext()) result += readRecipe(cursor)
        }
        return result
    }

    fun byId(id: Long): Recipe? =
        readableDatabase.rawQuery("SELECT * FROM recipes WHERE _id = ?", arrayOf(id.toString()))
            .use { cursor -> if (cursor.moveToFirst()) readRecipe(cursor) else null }

    fun byUid(uid: String): Recipe? =
        readableDatabase.rawQuery("SELECT * FROM recipes WHERE uid = ?", arrayOf(uid))
            .use { cursor -> if (cursor.moveToFirst()) readRecipe(cursor) else null }

    fun insert(recipe: Recipe): Long {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        val uid = recipe.uid.ifBlank { UUID.randomUUID().toString() }
        val updatedAt = if (recipe.updatedAt > 0L) recipe.updatedAt else now
        val updatedBy = recipe.updatedBy ?: deviceId()

        db.beginTransaction()
        try {
            val values = valuesOf(recipe).apply {
                put("uid", uid)
                put("updated_at", updatedAt)
                put("updated_by", updatedBy)
            }
            val id = db.insert("recipes", null, values)
            insertChildren(db, id, recipe)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun upsertByUid(recipe: Recipe): Long {
        require(recipe.uid.isNotBlank()) { "uid is required" }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val existingId = db.rawQuery(
                "SELECT _id FROM recipes WHERE uid = ?",
                arrayOf(recipe.uid)
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

            val values = valuesOf(recipe).apply {
                put("uid", recipe.uid)
                put("updated_at", recipe.updatedAt)
                put("updated_by", recipe.updatedBy ?: deviceId())
            }

            val id = if (existingId == null) {
                db.insert("recipes", null, values)
            } else {
                db.update("recipes", values, "_id = ?", arrayOf(existingId.toString()))
                db.delete("ingredients", "recipe_id = ?", arrayOf(existingId.toString()))
                db.delete("steps", "recipe_id = ?", arrayOf(existingId.toString()))
                existingId
            }
            insertChildren(db, id, recipe)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun update(recipe: Recipe): Boolean {
        require(recipe.uid.isNotBlank()) { "uid is required" }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = valuesOf(recipe).apply {
                put("updated_at", System.currentTimeMillis())
                put("updated_by", deviceId())
            }
            val changed = db.update("recipes", values, "uid = ?", arrayOf(recipe.uid))
            if (changed == 0) return false

            val id = db.rawQuery(
                "SELECT _id FROM recipes WHERE uid = ?",
                arrayOf(recipe.uid)
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else return false }

            db.delete("ingredients", "recipe_id = ?", arrayOf(id.toString()))
            db.delete("steps", "recipe_id = ?", arrayOf(id.toString()))
            insertChildren(db, id, recipe)
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun shoppingItems(): List<ShoppingItem> {
        val result = mutableListOf<ShoppingItem>()
        readableDatabase.rawQuery(
            "SELECT * FROM shopping_items WHERE deleted_at IS NULL ORDER BY sort, name, uid",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) result += readShoppingItem(cursor)
        }
        return result
    }

    fun shoppingItemsIncludingDeleted(): List<ShoppingItem> {
        val result = mutableListOf<ShoppingItem>()
        readableDatabase.rawQuery(
            "SELECT * FROM shopping_items ORDER BY sort, name, uid",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) result += readShoppingItem(cursor)
        }
        return result
    }

    fun shoppingByUid(uid: String): ShoppingItem? =
        readableDatabase.rawQuery(
            "SELECT * FROM shopping_items WHERE uid = ?",
            arrayOf(uid)
        ).use { cursor -> if (cursor.moveToFirst()) readShoppingItem(cursor) else null }

    fun shoppingSyncEntries(): List<ShoppingEntry> =
        shoppingItemsIncludingDeleted().map { item ->
            ShoppingEntry(
                uid = item.uid,
                updatedAt = item.updatedAt,
                deletedAt = item.deletedAt,
                hash = ContentHash.of(item)
            )
        }

    fun shoppingCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM shopping_items WHERE deleted_at IS NULL AND checked = 0",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun replaceShopping(items: List<ShoppingItem>) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val existing = mutableListOf<ShoppingItem>()
            db.rawQuery(
                "SELECT * FROM shopping_items WHERE deleted_at IS NULL ORDER BY sort, name, uid",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) existing += readShoppingItem(cursor)
            }

            val used = mutableSetOf<Long>()
            items.forEachIndexed { index, item ->
                val key = shoppingMatchKey(item)
                val match = existing.firstOrNull { it.id !in used && shoppingMatchKey(it) == key }
                if (match == null) {
                    val inserted = item.copy(
                        id = 0L,
                        uid = item.uid.ifBlank { UUID.randomUUID().toString() },
                        sort = index,
                        updatedAt = now,
                        deletedAt = null
                    )
                    db.insert("shopping_items", null, shoppingValues(inserted).apply {
                        put("updated_at", now)
                    })
                } else {
                    used += match.id
                    val updated = item.copy(
                        id = match.id,
                        uid = match.uid.ifBlank { UUID.randomUUID().toString() },
                        sort = index,
                        updatedAt = now,
                        deletedAt = null
                    )
                    if (match.uid != updated.uid || !sameShoppingFields(match, updated)) {
                        db.update(
                            "shopping_items",
                            shoppingValues(updated).apply { put("updated_at", now) },
                            "_id = ?",
                            arrayOf(match.id.toString())
                        )
                    }
                }
            }

            existing.filter { it.id !in used }.forEach { removed ->
                db.update(
                    "shopping_items",
                    ContentValues().apply {
                        put("deleted_at", now)
                        put("updated_at", now)
                    },
                    "_id = ?",
                    arrayOf(removed.id.toString())
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun mergeShopping(lines: List<ShoppingLine>) {
        if (lines.isEmpty()) return
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val existing = mutableListOf<ShoppingItem>()
            db.rawQuery(
                "SELECT * FROM shopping_items WHERE deleted_at IS NULL ORDER BY sort, name, uid",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) existing += readShoppingItem(cursor)
            }
            val nextSort = db.rawQuery(
                "SELECT COALESCE(MAX(sort), -1) + 1 FROM shopping_items",
                null
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

            val plan = planShoppingMerge(
                existing = existing,
                additions = lines,
                now = now,
                nextSort = nextSort,
                newUid = { UUID.randomUUID().toString() }
            )
            plan.updates.forEach { item ->
                db.update(
                    "shopping_items",
                    shoppingValues(item).apply { put("updated_at", now) },
                    "_id = ?",
                    arrayOf(item.id.toString())
                )
            }
            plan.inserts.forEach { item ->
                db.insert(
                    "shopping_items",
                    null,
                    shoppingValues(item).apply { put("updated_at", now) }
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteShopping(uid: String) {
        val now = System.currentTimeMillis()
        writableDatabase.update(
            "shopping_items",
            ContentValues().apply {
                put("deleted_at", now)
                put("updated_at", now)
            },
            "uid = ? AND deleted_at IS NULL",
            arrayOf(uid)
        )
    }

    fun restoreShopping(uid: String) {
        val now = System.currentTimeMillis()
        writableDatabase.update(
            "shopping_items",
            ContentValues().apply {
                putNull("deleted_at")
                put("updated_at", now)
            },
            "uid = ?",
            arrayOf(uid)
        )
    }

    fun clearShopping() {
        val now = System.currentTimeMillis()
        writableDatabase.update(
            "shopping_items",
            ContentValues().apply {
                put("deleted_at", now)
                put("updated_at", now)
            },
            "deleted_at IS NULL",
            null
        )
    }

    fun addShopping(item: ShoppingItem) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val nextSort = db.rawQuery(
                "SELECT COALESCE(MAX(sort), -1) + 1 FROM shopping_items",
                null
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            val inserted = item.copy(
                id = 0L,
                uid = item.uid.ifBlank { UUID.randomUUID().toString() },
                sort = nextSort,
                updatedAt = now,
                deletedAt = null
            )
            db.insert("shopping_items", null, shoppingValues(inserted).apply {
                put("updated_at", now)
            })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun upsertShoppingByUid(item: ShoppingItem): Long {
        require(item.uid.isNotBlank()) { "uid is required" }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val existingId = db.rawQuery(
                "SELECT _id FROM shopping_items WHERE uid = ?",
                arrayOf(item.uid)
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

            val values = shoppingValues(item).apply {
                put("updated_at", item.updatedAt)
            }
            val id = if (existingId == null) {
                db.insert("shopping_items", null, values)
            } else {
                db.update("shopping_items", values, "_id = ?", arrayOf(existingId.toString()))
                existingId
            }
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun setShoppingChecked(uid: String, checked: Boolean) {
        writableDatabase.update(
            "shopping_items",
            ContentValues().apply {
                put("checked", if (checked) 1 else 0)
                put("updated_at", System.currentTimeMillis())
            },
            "uid = ? AND deleted_at IS NULL",
            arrayOf(uid)
        )
    }

    fun clearCheckedShopping() {
        val now = System.currentTimeMillis()
        writableDatabase.update(
            "shopping_items",
            ContentValues().apply {
                put("deleted_at", now)
                put("updated_at", now)
            },
            "checked = 1 AND deleted_at IS NULL",
            null
        )
    }

    private fun readShoppingItem(cursor: Cursor): ShoppingItem = ShoppingItem(
        id = cursor.getLong(cursor.getColumnIndexOrThrow("_id")),
        uid = cursor.getString(cursor.getColumnIndexOrThrow("uid")),
        name = cursor.getString(cursor.getColumnIndexOrThrow("name")),
        qty = cursor.nullableDouble("qty"),
        unit = cursor.text("unit"),
        group = cursor.getString(cursor.getColumnIndexOrThrow("grp")),
        checked = cursor.getInt(cursor.getColumnIndexOrThrow("checked")) != 0,
        source = cursor.text("source_recipe"),
        note = cursor.text("note"),
        sort = cursor.getInt(cursor.getColumnIndexOrThrow("sort")),
        updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at")),
        deletedAt = cursor.longOrNull("deleted_at")
    )

    private fun sameShoppingFields(a: ShoppingItem, b: ShoppingItem): Boolean =
        a.name == b.name &&
            a.qty == b.qty &&
            a.unit == b.unit &&
            a.group == b.group &&
            a.checked == b.checked &&
            a.source == b.source &&
            a.note == b.note &&
            a.sort == b.sort &&
            a.deletedAt == b.deletedAt

    private fun shoppingValues(item: ShoppingItem): ContentValues = ContentValues().apply {
        put("uid", item.uid)
        put("name", item.name)
        if (item.qty != null) put("qty", item.qty) else putNull("qty")
        if (item.unit != null) put("unit", item.unit) else putNull("unit")
        put("grp", item.group)
        put("checked", if (item.checked) 1 else 0)
        if (item.source != null) put("source_recipe", item.source) else putNull("source_recipe")
        if (item.note != null) put("note", item.note) else putNull("note")
        put("sort", item.sort)
        if (item.deletedAt != null) put("deleted_at", item.deletedAt) else putNull("deleted_at")
    }

    fun markDeleted(uid: String, at: Long = System.currentTimeMillis()): Boolean {
        val values = ContentValues().apply {
            put("deleted_at", at)
            put("updated_at", at)
            put("updated_by", deviceId())
        }
        return writableDatabase.update("recipes", values, "uid = ?", arrayOf(uid)) > 0
    }

    fun saveConflictCopy(recipe: Recipe, now: Long = System.currentTimeMillis()): Long {
        val copy = recipe.copy(
            id = 0L,
            uid = UUID.randomUUID().toString(),
            title = conflictTitle(recipe.title, now),
            updatedAt = now,
            updatedBy = deviceId(),
            deletedAt = null
        )
        return insert(copy)
    }

    private fun conflictTitle(title: String, now: Long): String {
        val stamp = ConflictTitles.formatDate(now)
        val titles = readableDatabase.rawQuery("SELECT title FROM recipes", null).use { cursor ->
            val result = mutableListOf<String>()
            while (cursor.moveToNext()) result += cursor.getString(0)
            result
        }
        return ConflictTitles.nextTitle(title, stamp, titles)
    }

    fun syncEntries(photos: PhotoIndex): List<SyncEntry> =
        allIncludingDeleted().map { recipe ->
            val coverSha = photos.sha256(recipe.coverPath)
            SyncEntry(
                uid = recipe.uid,
                updatedAt = recipe.updatedAt,
                updatedBy = recipe.updatedBy,
                deletedAt = recipe.deletedAt,
                hash = ContentHash.of(recipe, coverSha),
                coverSha = coverSha
            )
        }

    private fun valuesOf(recipe: Recipe): ContentValues = ContentValues().apply {
        put("title", recipe.title)
        put("category", recipe.category)
        put("time_min", recipe.timeMinutes)
        put("time_sec", recipe.timeSeconds)
        put("servings", recipe.servings)
        if (recipe.coverPath != null) put("cover_path", recipe.coverPath) else putNull("cover_path")
        if (recipe.comment != null) put("comment", recipe.comment) else putNull("comment")
        if (recipe.deletedAt != null) put("deleted_at", recipe.deletedAt) else putNull("deleted_at")
    }

    private fun insertChildren(db: SQLiteDatabase, id: Long, recipe: Recipe) {
        recipe.steps.forEachIndexed { stepIndex, step ->
            val stepId = db.insert("steps", null, ContentValues().apply {
                put("recipe_id", id)
                put("text", step.text)
                put("duration_sec", step.durationSec)
                put("sort", stepIndex)
            })
            step.ingredients.forEachIndexed { index, ingredient ->
                db.insert("ingredients", null, ContentValues().apply {
                    put("recipe_id", id)
                    put("step_id", stepId)
                    put("name", ingredient.name)
                    if (ingredient.qty != null) put("qty", ingredient.qty) else putNull("qty")
                    if (ingredient.unit != null) put("unit", ingredient.unit) else putNull("unit")
                    if (ingredient.note != null) put("note", ingredient.note) else putNull("note")
                    put("optional", if (ingredient.optional) 1 else 0)
                    put("sort", index)
                })
            }
        }
    }

    private fun readRecipe(cursor: Cursor): Recipe {
        val id = cursor.getLong(cursor.getColumnIndexOrThrow("_id"))
        return Recipe(
            id = id,
            uid = cursor.text("uid").orEmpty(),
            title = cursor.getString(cursor.getColumnIndexOrThrow("title")),
            category = cursor.getString(cursor.getColumnIndexOrThrow("category")),
            servings = cursor.getInt(cursor.getColumnIndexOrThrow("servings")),
            coverPath = cursor.text("cover_path"),
            comment = cursor.text("comment"),
            steps = readSteps(id),
            updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at")),
            updatedBy = cursor.text("updated_by"),
            deletedAt = cursor.longOrNull("deleted_at")
        )
    }

    private fun readSteps(recipeId: Long): List<RecipeStep> {
        val byStep = mutableMapOf<Long, MutableList<Ingredient>>()
        readableDatabase.rawQuery(
            "SELECT step_id, name, qty, unit, note, optional FROM ingredients " +
                "WHERE recipe_id = ? ORDER BY sort",
            arrayOf(recipeId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val stepId = cursor.getLong(0)
                val ingredient = Ingredient(
                    name = cursor.getString(1),
                    qty = cursor.nullableDoubleAt(2),
                    unit = cursor.textAt(3),
                    note = cursor.textAt(4),
                    optional = cursor.getInt(5) != 0
                )
                byStep.getOrPut(stepId) { mutableListOf() } += ingredient
            }
        }

        val steps = mutableListOf<RecipeStep>()
        readableDatabase.rawQuery(
            "SELECT _id, text, duration_sec FROM steps WHERE recipe_id = ? ORDER BY sort, _id",
            arrayOf(recipeId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val stepId = cursor.getLong(0)
                steps += RecipeStep(
                    text = cursor.getString(1),
                    durationSec = cursor.getInt(2),
                    ingredients = byStep[stepId].orEmpty()
                )
            }
        }
        return steps
    }
}

private fun Cursor.text(column: String): String? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getString(index)
}

private fun Cursor.textAt(index: Int): String? = if (isNull(index)) null else getString(index)

private fun Cursor.longOrNull(column: String): Long? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getLong(index)
}

private fun Cursor.nullableDouble(column: String): Double? {
    val index = getColumnIndexOrThrow(column)
    return nullableDoubleAt(index)
}

private fun Cursor.nullableDoubleAt(index: Int): Double? = if (isNull(index)) null else getDouble(index)
