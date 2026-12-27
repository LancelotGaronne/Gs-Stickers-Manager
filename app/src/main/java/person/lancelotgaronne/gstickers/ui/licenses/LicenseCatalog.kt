package person.lancelotgaronne.gstickers.ui.licenses

import android.content.Context
import android.util.Log
import org.json.JSONObject

data class LicenseDocument(
    val title: String,
    val asset: String,
)

data class OpenSourceProject(
    val id: String,
    val name: String,
    val author: String,
    val url: String,
    val licenseName: String,
    val favicon: String?,
    val documents: List<LicenseDocument>,
)

/** 读取 assets/licenses/projects.json 与各项目许可文本。 */
object LicenseCatalog {

    private const val TAG = "LicenseCatalog"
    const val CATALOG_ASSET = "licenses/projects.json"

    fun load(context: Context): List<OpenSourceProject> = try {
        context.assets.open(CATALOG_ASSET).bufferedReader(Charsets.UTF_8).use { reader ->
            parse(reader.readText())
        }
    } catch (e: Exception) {
        Log.w(TAG, "读取开源许可目录失败", e)
        emptyList()
    }

    fun parse(json: String): List<OpenSourceProject> {
        val root = JSONObject(json)
        val projects = root.optJSONArray("projects") ?: return emptyList()
        return buildList {
            for (index in 0 until projects.length()) {
                val item = projects.optJSONObject(index) ?: continue
                val project = parseProject(item) ?: continue
                add(project)
            }
        }
    }

    fun readDocument(context: Context, asset: String): String? {
        if (!asset.startsWith("licenses/") || asset.contains("..")) return null
        return try {
            context.assets.open(asset).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            Log.w(TAG, "读取许可文本失败：$asset", e)
            null
        }
    }

    private fun parseProject(item: JSONObject): OpenSourceProject? {
        val id = item.optString("id").trim()
        val name = item.optString("name").trim()
        val author = item.optString("author").trim()
        val url = item.optString("url").trim()
        val licenseName = item.optString("licenseName").trim()
        if (id.isEmpty() || name.isEmpty() || author.isEmpty() || licenseName.isEmpty()) return null
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null

        val documents = buildList {
            val array = item.optJSONArray("documents") ?: return@buildList
            for (index in 0 until array.length()) {
                val doc = array.optJSONObject(index) ?: continue
                val title = doc.optString("title").trim()
                val asset = doc.optString("asset").trim()
                if (title.isNotEmpty() && asset.isNotEmpty()) {
                    add(LicenseDocument(title, asset))
                }
            }
        }
        if (documents.isEmpty()) return null

        return OpenSourceProject(
            id = id,
            name = name,
            author = author,
            url = url,
            licenseName = licenseName,
            favicon = item.optString("favicon").trim().takeIf { it.isNotEmpty() },
            documents = documents,
        )
    }
}
