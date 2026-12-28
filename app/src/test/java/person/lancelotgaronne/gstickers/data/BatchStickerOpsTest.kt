package person.lancelotgaronne.gstickers.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchStickerOpsTest {

    private fun stickers(vararg names: String): List<Sticker> = names.mapIndexed { index, name ->
        Sticker(
            hash = "%016x".format(index + 1),
            name = name,
            ext = "gif",
            size = 10L,
            addedAt = 1L,
        )
    }

    @Test
    fun `selected stickers are placed first in click order and rest keep original order`() {
        val list = stickers("A", "B", "C", "D", "E")
        val reordered = BatchStickerOps.reorder(list, listOf(list[3].hash, list[1].hash))
        assertEquals(listOf("D", "B", "A", "C", "E"), reordered.map { it.name })
    }

    @Test
    fun `empty selection keeps original order`() {
        val list = stickers("A", "B", "C")
        assertEquals(list, BatchStickerOps.reorder(list, emptyList()))
    }

    @Test
    fun `duplicate and unknown hashes are ignored`() {
        val list = stickers("A", "B", "C")
        val reordered = BatchStickerOps.reorder(
            list,
            listOf(list[2].hash, "ffffffffffffffff", list[2].hash, list[0].hash),
        )
        assertEquals(listOf("C", "A", "B"), reordered.map { it.name })
        assertTrue(reordered.size == list.size)
    }

    @Test
    fun `changed names trims input and ignores blank or unchanged`() {
        val list = stickers("A", "B", "C")
        val changes = BatchStickerOps.changedNames(
            list,
            mapOf(
                list[0].hash to "  New A  ",
                list[1].hash to "   ",
                list[2].hash to "C",
            ),
        )
        assertEquals(mapOf(list[0].hash to "New A"), changes)
    }

    @Test
    fun `empty drafts leave all names unchanged`() {
        val list = stickers("A", "B", "C")
        assertEquals(emptyMap<String, String>(), BatchStickerOps.changedNames(list, emptyMap()))
        assertEquals(
            emptyMap<String, String>(),
            BatchStickerOps.changedNames(list, mapOf(list[0].hash to "")),
        )
    }
}
