package person.lancelotgaronne.gstickers.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID

/** 待安装的导入项：已确定哈希、扩展名与原始文件名。 */
data class PendingImport(
    val file: File,
    val hash: String,
    val ext: String,
    val name: String,
    val size: Long,
)

/** 与 Android 框架无关的命名/哈希逻辑，便于单元测试。 */
object StickerNaming {

    val ALLOWED_EXTENSIONS = setOf("gif", "png", "jpg", "jpeg", "webp")
    private val HASH_PATTERN = Regex("^[0-9a-f]{16}$")

    fun resolveExtension(displayName: String?, mimeType: String?): String? {
        val fromName = displayName
            ?.substringAfterLast('.', "")
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it in ALLOWED_EXTENSIONS }
        if (fromName != null) return fromName

        return when (mimeType?.lowercase(Locale.ROOT)) {
            "image/gif" -> "gif"
            "image/png" -> "png"
            "image/jpeg" -> "jpg"
            "image/webp" -> "webp"
            else -> null
        }
    }

    fun isValidHash(value: String?): Boolean = value != null && HASH_PATTERN.matches(value)

    /** SHA-256 前 8 字节，16 位小写十六进制。 */
    fun hash16(bytes: ByteArray): String = bytes.take(8).joinToString("") { "%02x".format(it) }

    fun newPackId(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(8)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

/**
 * 表情包文件的落盘管理：目录布局、manifest 读写、导入文件的哈希与安装。
 */
class StickerStore(private val context: Context) {

    private val filesDir: File get() = context.filesDir
    private val cacheDir: File get() = context.cacheDir

    val packsDir: File get() = File(filesDir, "packs").apply { mkdirs() }

    fun packDir(packId: String): File = File(packsDir, packId)

    fun manifestFile(packId: String): File = File(packDir(packId), PackManifestCodec.FILE_NAME)

    fun stickerFile(packId: String, sticker: Sticker): File =
        File(packDir(packId), "${sticker.hash}.${sticker.ext}")

    fun listPackIds(): List<String> = packsDir.listFiles()
        ?.filter { it.isDirectory && StickerNaming.isValidHash(it.name) }
        ?.map { it.name }
        ?.sorted()
        .orEmpty()

    /** 从磁盘读取全部表情包；损坏的 manifest 会被跳过。 */
    fun readPacks(): List<StickerPack> = buildList {
        listPackIds().forEach { packId ->
            val pack = readPack(packId)
            if (pack != null) add(pack)
        }
    }

    fun readPack(packId: String): StickerPack? {
        val file = manifestFile(packId)
        if (!file.isFile) return null
        val pack = runCatching { PackManifestCodec.decode(file.readText()) }
            .onFailure { Log.w(TAG, "读取 $packId manifest 失败", it) }
            .getOrNull() ?: return null
        if (pack.id != packId) {
            Log.w(TAG, "manifest id 与目录名不一致，跳过：$packId")
            return null
        }
        return pack
    }

    fun writeManifest(pack: StickerPack) {
        val dir = packDir(pack.id).apply { mkdirs() }
        val target = File(dir, PackManifestCodec.FILE_NAME)
        val temp = File(dir, "${PackManifestCodec.FILE_NAME}.tmp")
        temp.writeText(PackManifestCodec.encode(pack))
        if (target.exists() && !target.delete()) {
            Log.w(TAG, "旧 manifest 删除失败：${target.absolutePath}")
        }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    fun createPackDir(packId: String): File = packDir(packId).apply {
        if (exists() && !isDirectory) {
            throw IllegalStateException("包目录被同名文件占用：$packId")
        }
        mkdirs()
    }

    fun deletePackDir(packId: String) {
        packDir(packId).deleteRecursively()
    }

    fun deleteStickerFile(packId: String, sticker: Sticker) {
        File(packDir(packId), "${sticker.hash}.${sticker.ext}").delete()
    }

    /** 从 SAF Uri 复制到临时文件，同时计算哈希。 */
    fun pendingFromUri(resolver: ContentResolver, uri: Uri): PendingImport? {
        val displayName = queryDisplayName(resolver, uri)
        val mimeType = resolver.getType(uri)
        val ext = StickerNaming.resolveExtension(displayName, mimeType) ?: return null

        val temp = newTempFile()
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        try {
            val input = resolver.openInputStream(uri) ?: return null
            input.use { raw ->
                FileOutputStream(temp).use { out ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = raw.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                        size += read
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "复制 Uri 失败：$uri", e)
            temp.delete()
            return null
        }

        if (size <= 0L) {
            temp.delete()
            return null
        }

        val hash = StickerNaming.hash16(digest.digest())
        return PendingImport(
            file = temp,
            hash = hash,
            ext = ext,
            name = displayName ?: "$hash.$ext",
            size = size,
        )
    }

    /** 从已落盘文件（例如 zip 解压结果）创建导入项，不复制内容。 */
    fun pendingFromFile(file: File, displayName: String?, mimeType: String? = null): PendingImport? {
        if (!file.isFile || file.length() <= 0L) return null
        val ext = StickerNaming.resolveExtension(displayName, mimeType) ?: return null
        val hash = hashFile(file) ?: return null
        return PendingImport(
            file = file,
            hash = hash,
            ext = ext,
            name = displayName ?: "${file.nameWithoutExtension}.$ext",
            size = file.length(),
        )
    }

    /** 把导入项移动到包目录。返回最终文件；若目标已存在则删除临时文件。 */
    fun install(packId: String, pending: PendingImport): Sticker {
        val dir = createPackDir(packId)
        val target = File(dir, "${pending.hash}.${pending.ext}")
        if (target.exists()) {
            pending.file.delete()
        } else if (!pending.file.renameTo(target)) {
            pending.file.copyTo(target, overwrite = true)
            pending.file.delete()
        }
        return Sticker(
            hash = pending.hash,
            name = pending.name,
            ext = pending.ext,
            size = pending.size,
            addedAt = System.currentTimeMillis(),
        )
    }

    fun discard(pending: PendingImport) {
        pending.file.delete()
    }

    fun newTempFile(prefix: String = "import"): File {
        val dir = File(cacheDir, "import").apply { mkdirs() }
        return File(dir, "$prefix-${UUID.randomUUID()}.tmp")
    }

    private fun hashFile(file: File): String? = try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> updateDigest(input, digest) }
        StickerNaming.hash16(digest.digest())
    } catch (e: Exception) {
        Log.w(TAG, "计算哈希失败：${file.absolutePath}", e)
        null
    }

    private fun updateDigest(input: InputStream, digest: MessageDigest) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        // API 29+ 的 Uri 不再保证可查询，查询失败时退回最后一段路径。
        return try {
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

    companion object {
        private const val TAG = "StickerStore"
    }
}
