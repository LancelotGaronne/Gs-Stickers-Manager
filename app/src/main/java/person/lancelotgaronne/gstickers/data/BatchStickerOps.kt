package person.lancelotgaronne.gstickers.data

/** 批量排序与批量改名的纯逻辑，便于单元测试。 */
object BatchStickerOps {

    /**
     * 按用户点击顺序排列：
     * - [orderedHashes] 中的表情按列表顺序排在前面；
     * - 未选中的表情保持原有相对顺序排在后面。
     */
    fun reorder(stickers: List<Sticker>, orderedHashes: Collection<String>): List<Sticker> {
        if (orderedHashes.isEmpty()) return stickers
        val byHash = stickers.associateBy { it.hash }
        val seen = HashSet<String>()
        val ordered = orderedHashes.mapNotNull { hash ->
            if (seen.add(hash)) byHash[hash] else null
        }
        val orderedSet = ordered.mapTo(HashSet()) { it.hash }
        return ordered + stickers.filter { it.hash !in orderedSet }
    }

    /**
     * 计算批量改名中真正发生变化的项：去首尾空白；空名称保留原名。
     * 返回 hash -> 新名称。
     */
    fun changedNames(stickers: List<Sticker>, drafts: Map<String, String>): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        stickers.forEach { sticker ->
            val draft = drafts[sticker.hash] ?: return@forEach
            val normalized = draft.trim()
            if (normalized.isNotEmpty() && normalized != sticker.name) {
                result[sticker.hash] = normalized
            }
        }
        return result
    }
}
