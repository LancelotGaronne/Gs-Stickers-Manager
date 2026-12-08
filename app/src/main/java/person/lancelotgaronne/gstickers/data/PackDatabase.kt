package person.lancelotgaronne.gstickers.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** 数据库中的表情包索引行（manifest 的镜像，用于列表展示与后续扩展）。 */
data class PackRecord(
    val id: String,
    val name: String,
    val author: String,
    val coverHash: String?,
    val stickerCount: Int,
    val sortIndex: Int,
    val createdAt: Long,
    val updatedAt: Long,
)

class PackDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION,
) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_PACKS (
                id TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                author TEXT NOT NULL DEFAULT '',
                cover_hash TEXT,
                sticker_count INTEGER NOT NULL DEFAULT 0,
                sort_index INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 初版只有 v1；后续版本在此补充迁移。
    }

    fun replaceAll(records: List<PackRecord>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_PACKS, null, null)
            records.forEach { record -> db.insertOrThrow(TABLE_PACKS, null, record.toValues()) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun upsert(record: PackRecord) {
        writableDatabase.insertWithOnConflict(
            TABLE_PACKS,
            null,
            record.toValues(),
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun delete(id: String) {
        writableDatabase.delete(TABLE_PACKS, "id = ?", arrayOf(id))
    }

    fun getAll(): List<PackRecord> {
        val result = mutableListOf<PackRecord>()
        readableDatabase.query(
            TABLE_PACKS,
            null,
            null,
            null,
            null,
            null,
            "sort_index ASC, created_at ASC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += cursor.toRecord()
            }
        }
        return result
    }

    private fun PackRecord.toValues(): ContentValues = ContentValues().apply {
        put("id", id)
        put("name", name)
        put("author", author)
        put("cover_hash", coverHash)
        put("sticker_count", stickerCount)
        put("sort_index", sortIndex)
        put("created_at", createdAt)
        put("updated_at", updatedAt)
    }

    private fun Cursor.toRecord(): PackRecord = PackRecord(
        id = getString(getColumnIndexOrThrow("id")),
        name = getString(getColumnIndexOrThrow("name")),
        author = getString(getColumnIndexOrThrow("author")),
        coverHash = getString(getColumnIndexOrThrow("cover_hash")),
        stickerCount = getInt(getColumnIndexOrThrow("sticker_count")),
        sortIndex = getInt(getColumnIndexOrThrow("sort_index")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        updatedAt = getLong(getColumnIndexOrThrow("updated_at")),
    )

    companion object {
        private const val DB_NAME = "gstickers.db"
        private const val DB_VERSION = 1
        private const val TABLE_PACKS = "packs"
    }
}
