package com.nuvio.tv.core.server

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Runs the phone page's own script in Node, against a minimal stand-in for the DOM. */
class AddonWebPageSaveButtonTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun requireNode() {
        val hasNode = try {
            ProcessBuilder("node", "--version").start().waitFor() == 0
        } catch (_: IOException) {
            false
        }
        assumeTrue("Node.js is needed to run the page script", hasNode)
    }

    @Test
    fun `deleting the only collection makes save clickable and keeps the empty state`() {
        val result = runPage(
            """
            page.addCollection();
            report.afterAdd = snapshot();
            page.removeCollection(0);
            report.afterDelete = snapshot();
            """
        )

        val afterAdd = result.getJSONObject("afterAdd")
        assertEquals("0.35", afterAdd.getString("opacity"))
        assertEquals("none", afterAdd.getString("pointerEvents"))
        assertEquals("none", afterAdd.getString("emptyState"))

        val afterDelete = result.getJSONObject("afterDelete")
        assertEquals("", afterDelete.getString("opacity"))
        assertEquals("", afterDelete.getString("pointerEvents"))
        assertEquals("block", afterDelete.getString("emptyState"))
        assertEquals(0, afterDelete.getInt("cards"))
    }

    @Test
    fun `a new addon order is sent after adding and deleting a collection`() {
        val result = runPage(
            """
            page.moveAddon(0, 1);
            page.addCollection();
            page.removeCollection(0);
            await clickSave();
            """
        )

        val posts = result.getJSONArray("posts")
        assertEquals(1, posts.length())
        val body = posts.getJSONObject(0)
        assertEquals(
            listOf("https://b.example", "https://a.example"),
            body.getJSONArray("urls").strings()
        )
        assertEquals(0, body.getJSONArray("collections").length())
    }

    @Test
    fun `save stays blocked while another collection has no folders`() {
        val result = runPage(
            """
            page.addCollection();
            page.addCollection();
            page.removeCollection(0);
            report.afterDelete = snapshot();
            await clickSave();
            """
        )

        val afterDelete = result.getJSONObject("afterDelete")
        assertEquals("0.35", afterDelete.getString("opacity"))
        assertEquals("none", afterDelete.getString("pointerEvents"))
        assertEquals("none", afterDelete.getString("emptyState"))
        assertEquals(1, afterDelete.getInt("cards"))
        assertEquals(0, result.getJSONArray("posts").length())
    }

    private fun runPage(steps: String): JSONObject {
        val htmlFile = temp.newFile("page.html").apply { writeText(pageHtml()) }
        val scriptFile = temp.newFile("page.mjs")
        val outputFile = temp.newFile("output.txt")
        scriptFile.writeText(
            """
            import { readFileSync } from 'node:fs';
            import { runPageScript } from '${javaClass.getResource("/addon-web-page-dom.mjs")!!.toURI()}';
            $PAGE_HELPERS
            await new Promise(function(resolve) { setTimeout(resolve, 20); });
            if (page.addons.length !== 2) throw new Error('page state did not load');
            $steps
            console.log(JSON.stringify(report));
            """
        )
        val process = ProcessBuilder("node", scriptFile.path, htmlFile.path)
            .redirectErrorStream(true)
            .redirectOutput(outputFile)
            .start()
        val finished = process.waitFor(30, TimeUnit.SECONDS)
        if (!finished) process.destroyForcibly().waitFor()
        val output = outputFile.readText()
        assertTrue("page script timed out: $output", finished)
        assertEquals(output, 0, process.exitValue())
        return JSONObject(output)
    }

    private fun pageHtml(): String {
        val context = mockk<Context>(relaxed = true)
        every { context.getSharedPreferences(any(), any()).getString(any(), any()) } returns "en"
        every { context.createConfigurationContext(any()) } returns context
        every { context.getString(any()) } returns "text"
        return AddonWebPage.getHtml(context)
    }

    private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }

    private companion object {
        val PAGE_HELPERS = """
            var report = { posts: [] };
            var { page, elements } = runPageScript(readFileSync(process.argv[2], 'utf8'), async function(url, options) {
              if (options && options.method === 'POST') {
                report.posts.push(JSON.parse(options.body));
                return { ok: true, json: async function() { return { status: 'pending_confirmation', id: '1' }; } };
              }
              return { ok: true, json: async function() {
                return {
                  addons: [{ url: 'https://a.example', name: 'A' }, { url: 'https://b.example', name: 'B' }],
                  catalogs: [], collections: [], disabledCollectionKeys: []
                };
              } };
            });
            function snapshot() {
              var save = elements.get('saveBtn');
              return {
                opacity: save.style.opacity,
                pointerEvents: save.style.pointerEvents,
                emptyState: elements.get('collectionsEmptyState').style.display,
                cards: elements.get('collectionsList').children.length
              };
            }
            async function clickSave() {
              var save = elements.get('saveBtn');
              if (save.disabled || save.style.pointerEvents === 'none') return;
              await page.saveChanges();
            }
        """.trimIndent()
    }
}
