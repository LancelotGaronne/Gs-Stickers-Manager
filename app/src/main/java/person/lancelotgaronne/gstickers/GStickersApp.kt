package person.lancelotgaronne.gstickers

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import person.lancelotgaronne.gstickers.data.ArchiveService
import person.lancelotgaronne.gstickers.data.OverlaySettingsStore
import person.lancelotgaronne.gstickers.data.PackRepository
import person.lancelotgaronne.gstickers.data.StickerCaches

/**
 * 应用入口：初始化仓库、缓存与压缩包服务，并在后台完成首次扫描和缓存预热。
 */
class GStickersApp : Application() {

    lateinit var repository: PackRepository
        private set

    lateinit var caches: StickerCaches
        private set

    lateinit var archiveService: ArchiveService
        private set

    lateinit var overlaySettings: OverlaySettingsStore
        private set

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        repository = PackRepository(this)
        caches = StickerCaches(this, appScope)
        archiveService = ArchiveService(this, repository)
        overlaySettings = OverlaySettingsStore(this)
        repository.cacheInvalidator = caches

        appScope.launch {
            repository.refresh()
            caches.warmUp(repository.packs.value)
        }
    }
}
