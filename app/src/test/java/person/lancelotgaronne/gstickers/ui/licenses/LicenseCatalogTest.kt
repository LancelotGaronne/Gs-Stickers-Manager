package person.lancelotgaronne.gstickers.ui.licenses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseCatalogTest {

    @Test
    fun parsesProjectsAndDocuments() {
        val projects = LicenseCatalog.parse(
            """
            {
              "projects": [
                {
                  "id": "sample",
                  "name": "Sample",
                  "author": "someone",
                  "url": "https://example.com/sample",
                  "licenseName": "Apache-2.0",
                  "favicon": "github",
                  "documents": [
                    { "title": "LICENSE", "asset": "licenses/sample/LICENSE" },
                    { "title": "NOTICE", "asset": "licenses/sample/NOTICE" }
                  ]
                }
              ]
            }
            """.trimIndent(),
        )
        assertEquals(1, projects.size)
        val project = projects.single()
        assertEquals("sample", project.id)
        assertEquals("Sample", project.name)
        assertEquals("someone", project.author)
        assertEquals("github", project.favicon)
        assertEquals(2, project.documents.size)
        assertEquals("licenses/sample/LICENSE", project.documents[0].asset)
    }

    @Test
    fun skipsEntriesWithInvalidUrlsOrNoDocuments() {
        val projects = LicenseCatalog.parse(
            """
            {
              "projects": [
                {
                  "id": "bad-url",
                  "name": "Bad",
                  "author": "someone",
                  "url": "javascript:alert(1)",
                  "licenseName": "MIT",
                  "documents": [{ "title": "LICENSE", "asset": "licenses/bad/LICENSE" }]
                },
                {
                  "id": "no-docs",
                  "name": "NoDocs",
                  "author": "someone",
                  "url": "https://example.com/nodocs",
                  "licenseName": "MIT",
                  "documents": []
                },
                {
                  "id": "ok",
                  "name": "OK",
                  "author": "someone",
                  "url": "http://example.com/ok",
                  "licenseName": "MIT",
                  "documents": [{ "title": "LICENSE", "asset": "licenses/ok/LICENSE" }]
                }
              ]
            }
            """.trimIndent(),
        )
        assertEquals(listOf("ok"), projects.map { it.id })
        assertTrue(projects.single().favicon == null)
        assertNull(projects.firstOrNull { it.id == "bad-url" })
    }
}
