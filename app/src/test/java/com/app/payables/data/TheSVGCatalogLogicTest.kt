package com.app.payables.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater

class TheSVGCatalogLogicTest {

    private fun buildSyntheticPack(entries: List<Pair<String, String>>): ByteArray {
        val compressedChunks = entries.map { (key, svg) ->
            val raw = svg.toByteArray(Charsets.UTF_8)
            val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, /* nowrap = */ true)
            deflater.setInput(raw)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
            }
            deflater.end()
            Triple(key, out.toByteArray(), raw.size)
        }

        // Compute header + index table size
        var indexSize = 12
        for ((key, _, _) in compressedChunks) {
            indexSize += 2 + key.toByteArray(Charsets.UTF_8).size + 16
        }

        val totalDataSize = compressedChunks.sumOf { it.second.size }
        val buffer = ByteBuffer.allocate(indexSize + totalDataSize).order(ByteOrder.LITTLE_ENDIAN)

        // Magic "TSVG", version = 1, count
        buffer.put('T'.code.toByte())
        buffer.put('S'.code.toByte())
        buffer.put('V'.code.toByte())
        buffer.put('G'.code.toByte())
        buffer.putInt(1)
        buffer.putInt(compressedChunks.size)

        var dataOffset = indexSize.toLong()
        for ((key, comp, uncompSize) in compressedChunks) {
            val keyBytes = key.toByteArray(Charsets.UTF_8)
            buffer.putShort(keyBytes.size.toShort())
            buffer.put(keyBytes)
            buffer.putLong(dataOffset)
            buffer.putInt(comp.size)
            buffer.putInt(uncompSize)
            dataOffset += comp.size
        }
        for ((_, comp, _) in compressedChunks) {
            buffer.put(comp)
        }
        return buffer.array()
    }

    @Test
    fun `TSVG pack reader parses index and decompresses raw DEFLATE SVGs`() {
        val sampleSvg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><circle cx="12" cy="12" r="10"/></svg>"""
        val packBytes = buildSyntheticPack(
            listOf(
                "spotify/default" to sampleSvg,
                "netflix/dark" to """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><path d="M0 0h24v24H0z"/></svg>""",
            ),
        )

        val reader = TheSVGPackReader.fromBytes(packBytes)
        assertNotNull(reader)
        assertEquals(2, reader!!.variantCount)
        assertTrue(reader.contains("spotify", "default"))
        assertFalse(reader.contains("spotify", "mono"))

        val decoded = reader.readSVGData("spotify", "default")?.toString(Charsets.UTF_8)
        assertEquals(sampleSvg, decoded)
    }

    @Test
    fun `bundled theSVG assets decompress and parse cleanly`() {
        val assetsDir = listOf(
            File("src/main/assets/thesvg"),
            File("app/src/main/assets/thesvg"),
        ).firstOrNull { it.exists() } ?: return

        val regFile = File(assetsDir, "thesvg_registry.json.zlib")
        val packFile = File(assetsDir, "thesvg_icons.pack")
        assertTrue("Bundled registry missing", regFile.exists())
        assertTrue("Bundled pack missing", packFile.exists())

        val inflated = TheSVGCatalogService.inflateRawDeflate(regFile.readBytes())
        assertNotNull(inflated)
        val registry = Json { ignoreUnknownKeys = true }.decodeFromString<TheSVGBundledRegistry>(
            String(inflated!!, Charsets.UTF_8),
        )
        assertTrue(registry.icons.size > 8000)

        val reader = TheSVGPackReader.fromBytes(packFile.readBytes())
        assertNotNull(reader)
        assertTrue(reader!!.variantCount > 14000)

        val spotifySvg = reader.readSVGData("spotify", "default")?.toString(Charsets.UTF_8)
        assertNotNull(spotifySvg)
        assertTrue(spotifySvg!!.contains("<svg"))
    }

    @Test
    fun `brand matching resolves domains, cleaned titles, and skips generic personal bills`() {
        val spotify = TheSVGBrand(
            slug = "spotify",
            title = "Spotify",
            aliases = listOf("Spotify Music"),
            categories = listOf("Music"),
            hex = "1DB954",
            url = "https://www.spotify.com",
            variants = listOf("default", "mono"),
        )
        val openai = TheSVGBrand(
            slug = "openai",
            title = "OpenAI",
            aliases = listOf("ChatGPT"),
            categories = listOf("AI"),
            hex = "#10A37F",
            url = "https://openai.com",
            variants = listOf("default", "dark"),
        )
        val all = listOf(spotify, openai)
        val bySlug = all.associateBy { it.slug }
        val byHost = all.mapNotNull { b -> b.domainHost?.let { it to b } }.toMap()
        val byTitle = all.associateBy { it.title.lowercase() }
        val byAlias = all.flatMap { b -> b.aliases.map { it.lowercase() to b } }.toMap()

        assertEquals(
            spotify,
            TheSVGCatalogService.matchBestBrand("Spotify Premium Family", "", bySlug, byHost, byTitle, byAlias),
        )
        assertEquals(
            openai,
            TheSVGCatalogService.matchBestBrand("ChatGPT Plus", "", bySlug, byHost, byTitle, byAlias),
        )
        assertEquals(
            spotify,
            TheSVGCatalogService.matchBestBrand("Unknown Plan", "https://spotify.com/billing", bySlug, byHost, byTitle, byAlias),
        )
        assertNull(
            TheSVGCatalogService.matchBestBrand("Monthly Rent", "", bySlug, byHost, byTitle, byAlias),
        )
        assertNull(
            TheSVGCatalogService.matchBestBrand("Electricity Bill", "", bySlug, byHost, byTitle, byAlias),
        )
    }

    @Test
    fun `search ranking prioritizes exact slug and domain over category matches`() {
        val brands = listOf(
            TheSVGBrand(slug = "music-helper", title = "Music Helper", categories = listOf("Spotify")),
            TheSVGBrand(slug = "spotify-kids", title = "Spotify Kids"),
            TheSVGBrand(slug = "spotify", title = "Spotify", url = "https://spotify.com"),
        )

        val ranked = TheSVGCatalogService.rankBrands(brands, "spotify", limit = 10)
        assertEquals(listOf("spotify", "spotify-kids", "music-helper"), ranked.map { it.slug })
    }

    @Test
    fun `parseRemoteRegistryJson supports both array and object variants`() {
        val json = """
            {
              "total": 2,
              "icons": [
                {"slug": "brand-a", "title": "Brand A", "hex": "#123456", "variants": ["dark", "default"]},
                {"slug": "brand-b", "title": "Brand B", "variants": {"mono": "mono.svg", "default": "default.svg"}}
              ]
            }
        """.trimIndent()

        val parsed = TheSVGCatalogService.parseRemoteRegistryJson(json)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.size)
        assertEquals(listOf("default", "dark"), parsed[0].variants)
        assertEquals(listOf("default", "mono"), parsed[1].variants)
        assertEquals("#123456", parsed[0].normalizedHexColor)
    }

    @Test
    fun `computeUpdateDiff reports new brands and missing variants accurately`() {
        val remote = listOf(
            TheSVGBrand(slug = "existing", title = "Existing", variants = listOf("default", "dark")),
            TheSVGBrand(slug = "brand-new", title = "Brand New", variants = listOf("default", "mono")),
        )
        val diff = TheSVGCatalogService.computeUpdateDiff(
            remoteBrands = remote,
            localBrandSlugs = setOf("existing"),
            hasLocalVariant = { slug, variant -> slug == "existing" && variant == "default" },
        )

        assertTrue(diff.hasUpdates)
        assertEquals(1, diff.newBrandCount)
        assertEquals(3, diff.newVariantCount)
        assertEquals(2, diff.pendingUpdates.size)
        assertEquals(listOf("dark"), diff.pendingUpdates[0].missingVariants)
        assertEquals(listOf("default", "mono"), diff.pendingUpdates[1].missingVariants)
    }
}
