package ru.bookreceipts.app

import android.app.Application
import android.content.pm.ApplicationInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import ru.bookreceipts.app.cooking.CookingRuntime
import ru.bookreceipts.app.data.ImageStore
import ru.bookreceipts.app.data.RecipeDb
import ru.bookreceipts.app.sync.ShareController
import ru.bookreceipts.app.sync.SyncController
import ru.bookreceipts.app.update.UpdateManager

class BookApplication : Application() {

    lateinit var db: RecipeDb
        private set

    lateinit var images: ImageStore
        private set

    lateinit var sync: SyncController
        private set

    lateinit var share: ShareController
        private set

    lateinit var update: UpdateManager
        private set

    lateinit var cooking: CookingRuntime
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        db = RecipeDb(this)
        images = ImageStore(this)
        val allowAnyInterface = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        sync = SyncController(
            context = this,
            db = db,
            images = images,
            scope = appScope,
            allowAnyInterface = allowAnyInterface
        )
        share = ShareController(
            context = this,
            db = db,
            images = images,
            scope = appScope,
            allowAnyInterface = allowAnyInterface
        )
        update = UpdateManager(this, appScope)
        cooking = CookingRuntime()
    }
}
