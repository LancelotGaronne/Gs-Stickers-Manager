package person.lancelotgaronne.gstickers.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/** 通过 SAF 完成 zip 的导出与导入。 */
class ArchiveService(
    context: Context,
    private val repository: PackRepository,
) {

    private val appContext = context.applicationContext

    /** 导出选中的表情包到用户选择的位置，返回导出的表情数量。 */
    suspend fun exportPacks(packIds: Collection<String>, target: Uri): Int = withContext(Dispatchers.IO) {
        val dirs = packIds.map { repository.packDir(it) }.filter { it.isDirectory }
        require(dirs.isNotEmpty()) { "没有可导出的表情包" }

        val output = appContext.contentResolver.openOutputStream(target)
            ?: throw IOException("无法写入所选位置")
        output.use { StickerZip.write(dirs, it) }
    }

    suspend fun importArchive(uri: Uri): ImportSummary = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        val fallbackName = queryDisplayName(resolver, uri)
            ?.substringBeforeLast('.', "")
            ?.ifBlank { null }
            ?: "导入的表情包"

        val workRoot = File(appContext.cacheDir, "import/zip-${UUID.randomUUID()}")
        if (!workRoot.mkdirs()) throw IOException("无法创建临时目录")
        try {
            val zipFile = File(workRoot, "archive.zip")
            val input = resolver.openInputStream(uri) ?: throw IOException("无法读取所选文件")
            input.use { source ->
                zipFile.outputStream().use { target -> source.copyTo(target) }
            }

            val parsed = StickerZip.extract(zipFile, File(workRoot, "content"), fallbackName)
            if (parsed.packs.isEmpty()) throw IOException("压缩包中没有可导入的表情")

            val summary = repository.importPacks(parsed.packs)
            if (summary.packs == 0) throw IOException("压缩包中没有可导入的表情")
            summary
        } finally {
            workRoot.deleteRecursively()
        }
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        } ?: uri.lastPathSegment
    } catch (e: Exception) {
        uri.lastPathSegment
    }
}
