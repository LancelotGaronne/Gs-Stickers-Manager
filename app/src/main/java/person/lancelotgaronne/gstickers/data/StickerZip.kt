package person.lancelotgaronne.gstickers.data

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ParsedArchive(val packs: List<ImportedPackData>)

/**
 * 与 Android 框架无关的 zip 读写：
 *
 * - 导出：每个包一个 `<packId>/` 目录，包含 manifest.json 与 `<hash>.<ext>`。
 * - 导入：识别 manifest 格式；没有 manifest 时按普通图片压缩包处理。
 * - 安全：拒绝绝对路径、`..`、盘符与超长/超大压缩包。
 */
object StickerZip {

    private const val MAX_ENTRIES = 20_000
    private const val MAX_TOTAL_BYTES = 8L * 1024 * 1024 * 1024

    private data class Extracted(
        val file: File,
        val relativePath: String,
        val hash: String,
        val size: Long,
    )

    fun write(packDirs: List<File>, output: OutputStream): Int {
        var stickerCount = 0
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            packDirs.forEach { dir ->
                if (!dir.isDirectory) return@forEach
                if (!File(dir, PackManifestCodec.FILE_NAME).isFile) return@forEach

                val files = dir.listFiles()
                    ?.filter { it.isFile && !it.name.endsWith(".tmp") }
                    ?.sortedBy { it.name }
                    .orEmpty()

                files.forEach { file ->
                    zip.putNextEntry(ZipEntry("${dir.name}/${file.name}"))
                    file.inputStream().use { input -> input.copyTo(zip) }
                    zip.closeEntry()
                    if (file.name != PackManifestCodec.FILE_NAME) stickerCount++
                }
            }
        }
        return stickerCount
    }

    fun extract(zipFile: File, workDir: File, fallbackName: String): ParsedArchive {
        workDir.mkdirs()
        val root = workDir.canonicalFile
        val extracted = mutableListOf<Extracted>()
        var totalBytes = 0L
        var entryCount = 0

        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ENTRIES) throw IOException("压缩包条目过多")

                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }

                val safePath = sanitizeEntryName(entry.name)
                if (safePath == null) {
                    zip.closeEntry()
                    continue
                }

                val target = File(root, safePath)
                if (!target.canonicalPath.startsWith(root.path + File.separator)) {
                    zip.closeEntry()
                    continue
                }
                target.parentFile?.mkdirs()

                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        size += read
                        totalBytes += read
                        if (totalBytes > MAX_TOTAL_BYTES) {
                            throw IOException("压缩包解压后体积过大")
                        }
                    }
                }
                zip.closeEntry()

                if (size <= 0L) {
                    target.delete()
                    continue
                }

                extracted += Extracted(
                    file = target,
                    relativePath = safePath,
                    hash = StickerNaming.hash16(digest.digest()),
                    size = size,
                )
            }
        }

        val manifests = extracted.filter {
            it.relativePath == PackManifestCodec.FILE_NAME ||
                it.relativePath.endsWith("/${PackManifestCodec.FILE_NAME}")
        }

        if (manifests.isNotEmpty()) {
            return ParsedArchive(parseManifestPacks(manifests, extracted))
        }

        return ParsedArchive(parsePlainImagePack(extracted, fallbackName))
    }

    private fun parseManifestPacks(
        manifests: List<Extracted>,
        extracted: List<Extracted>,
    ): List<ImportedPackData> {
        val byPath = extracted.associateBy { it.relativePath }
        return manifests.mapNotNull { manifestEntry ->
            val pack = PackManifestCodec.decode(
                runCatching { manifestEntry.file.readText() }.getOrNull() ?: return@mapNotNull null,
            ) ?: return@mapNotNull null

            val parent = manifestEntry.relativePath.substringBeforeLast('/', "")
            val pending = mutableListOf<PendingImport>()

            pack.stickers.forEach { sticker ->
                val relative = if (parent.isEmpty()) {
                    "${sticker.hash}.${sticker.ext}"
                } else {
                    "$parent/${sticker.hash}.${sticker.ext}"
                }
                val entry = byPath[relative] ?: return@forEach
                // 内容与 manifest 记录不一致时丢弃，避免缓存哈希错乱。
                if (!entry.hash.equals(sticker.hash, ignoreCase = true)) {
                    entry.file.delete()
                    return@forEach
                }
                if (pending.any { it.hash == sticker.hash }) return@forEach

                pending += PendingImport(
                    file = entry.file,
                    hash = sticker.hash,
                    ext = sticker.ext,
                    name = sticker.name,
                    size = entry.size,
                )
            }

            ImportedPackData(
                name = pack.name,
                author = pack.author,
                stickers = pending,
                coverHash = pack.coverHash?.takeIf { cover -> pending.any { it.hash == cover } },
            )
        }
    }

    private fun parsePlainImagePack(
        extracted: List<Extracted>,
        fallbackName: String,
    ): List<ImportedPackData> {
        val images = extracted.filter { entry ->
            StickerNaming.resolveExtension(entry.file.name, null) != null
        }
        if (images.isEmpty()) return emptyList()

        val pending = mutableListOf<PendingImport>()
        images.forEach { entry ->
            val ext = StickerNaming.resolveExtension(entry.file.name, null) ?: return@forEach
            if (pending.any { it.hash == entry.hash }) {
                entry.file.delete()
                return@forEach
            }
            pending += PendingImport(
                file = entry.file,
                hash = entry.hash,
                ext = ext,
                name = entry.file.name,
                size = entry.size,
            )
        }
        if (pending.isEmpty()) return emptyList()

        val topLevelDirs = images.map { it.relativePath.substringBefore('/', "") }
            .filter { it.isNotEmpty() }
            .distinct()
        val name = topLevelDirs.singleOrNull() ?: fallbackName.ifBlank { "导入的表情包" }

        return listOf(
            ImportedPackData(
                name = name,
                author = "",
                stickers = pending,
            ),
        )
    }

    /** 只接受相对路径，拒绝绝对路径、盘符、`.`/`..` 与控制字符。 */
    internal fun sanitizeEntryName(raw: String): String? {
        val normalized = raw.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.contains(':')) return null

        val parts = normalized.split('/')
            .filter { it.isNotBlank() }
            .filter { it != "." }

        if (parts.isEmpty()) return null
        if (parts.any { it == ".." || it.any { char -> char.code < 0x20 } }) return null

        return parts.joinToString("/")
    }
}
