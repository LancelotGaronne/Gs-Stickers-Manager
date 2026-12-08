package person.lancelotgaronne.gstickers.data

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * manifest.json 的编解码。
 *
 * 该文件是表情包内容的唯一事实来源：名称、作者、封面以及表情顺序都在这里，
 * 数据库只保存用于列表展示的索引副本。
 */
object PackManifestCodec {

    const val FILE_NAME = "manifest.json"
    const val FORMAT_VERSION = 1

    private const val TAG = "PackManifestCodec"
    private val HASH_PATTERN = Regex("^[0-9a-f]{16}$")
    val ALLOWED_EXTENSIONS = StickerNaming.ALLOWED_EXTENSIONS

    fun isHashValid(value: String?): Boolean = value != null && HASH_PATTERN.matches(value)

    fun encode(pack: StickerPack): String {
        val stickers = JSONArray()
        pack.stickers.forEach { sticker ->
            stickers.put(
                JSONObject().apply {
                    put("hash", sticker.hash)
                    put("name", sticker.name)
                    put("ext", sticker.ext)
                    put("size", sticker.size)
                    put("addedAt", sticker.addedAt)
                },
            )
        }

        return JSONObject().apply {
            put("formatVersion", FORMAT_VERSION)
            put("id", pack.id)
            put("name", pack.name)
            put("author", pack.author)
            put("createdAt", pack.createdAt)
            put("updatedAt", pack.updatedAt)
            if (pack.coverHash == null) put("cover", JSONObject.NULL) else put("cover", pack.coverHash)
            put("stickers", stickers)
        }.toString(2)
    }

    fun decode(json: String): StickerPack? {
        return try {
            val root = JSONObject(json)
            val id = root.optString("id")
            val name = root.optString("name")
            if (!isHashValid(id) || name.isBlank()) {
                Log.w(TAG, "manifest 缺少有效的 id/name，已跳过")
                return null
            }

            val stickers = mutableListOf<Sticker>()
            val array = root.optJSONArray("stickers") ?: JSONArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val sticker = parseSticker(item) ?: continue
                if (stickers.none { it.hash == sticker.hash }) {
                    stickers += sticker
                }
            }

            val cover = root.optString("cover").takeIf { isHashValid(it) }
                ?.takeIf { hash -> stickers.any { it.hash == hash } }

            StickerPack(
                id = id,
                name = name.trim(),
                author = root.optString("author").trim(),
                coverHash = cover,
                createdAt = root.optLong("createdAt", 0L).takeIf { it > 0 } ?: System.currentTimeMillis(),
                updatedAt = root.optLong("updatedAt", 0L).takeIf { it > 0 } ?: System.currentTimeMillis(),
                stickers = stickers,
            )
        } catch (e: Exception) {
            Log.w(TAG, "manifest 解析失败", e)
            null
        }
    }

    private fun parseSticker(item: JSONObject): Sticker? {
        val hash = item.optString("hash")
        if (!isHashValid(hash)) return null

        val ext = item.optString("ext").lowercase()
        if (ext !in ALLOWED_EXTENSIONS) return null

        val name = item.optString("name").takeIf { it.isNotBlank() } ?: "$hash.$ext"
        return Sticker(
            hash = hash,
            name = name,
            ext = ext,
            size = item.optLong("size", 0L).coerceAtLeast(0L),
            addedAt = item.optLong("addedAt", 0L).takeIf { it > 0 } ?: System.currentTimeMillis(),
        )
    }
}
