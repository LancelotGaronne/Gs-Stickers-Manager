package person.lancelotgaronne.gstickers.data

/** 表情包内的一个表情，文件以 `<hash>.<ext>` 落盘。 */
data class Sticker(
    val hash: String,
    val name: String,
    val ext: String,
    val size: Long,
    val addedAt: Long,
)

/** 表情包，对应 `files/packs/<id>/` 目录。 */
data class StickerPack(
    val id: String,
    val name: String,
    val author: String = "",
    val coverHash: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val stickers: List<Sticker> = emptyList(),
) {
    fun stickerByHash(hash: String?): Sticker? =
        if (hash == null) null else stickers.firstOrNull { it.hash == hash }
}
