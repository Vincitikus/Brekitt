package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.library.LibrarySync.Companion.toEntity
import com.vincitikus.brekitt.data.romm.Rom
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The pictures the user chooses, and those that come with a RomM server's games. */
class OwnArtTest {
    @get:Rule val temp = TemporaryFolder()

    private fun picks() = ArtPicks(File(temp.root, "own.json"), File(temp.root, "own"))

    @Test fun choicesAreKeptAndPutBack() = runBlocking {
        val first = picks()
        val copy = first.keep("a picture".byteInputStream())
        first.set(ArtKey.game("snes/mario.sfc"), ArtKind.Cover, copy)
        first.set(ArtKey.console("snes"), ArtKind.Logo, "https://example.com/logo.png")
        val again = picks()
        assertEquals(copy, again.choices.value.game("snes/mario.sfc", ArtKind.Cover))
        assertEquals(mapOf("snes/mario.sfc" to copy), again.choices.value.covers())
        assertEquals("https://example.com/logo.png", again.choices.value.console("snes", ArtKind.Logo))
        again.set(ArtKey.game("snes/mario.sfc"), ArtKind.Cover, null)
        assertNull(again.choices.value.game("snes/mario.sfc", ArtKind.Cover))
        assertFalse("the copy nobody uses is gone", File(copy).exists())
    }

    /** A picture that was not copied by the app is never deleted, whatever a choice says. */
    @Test fun otherFilesAreLeftAlone() = runBlocking {
        val other = temp.newFile("holiday.jpg")
        val picks = picks()
        picks.set(ArtKey.console("snes"), ArtKind.Background, other.path)
        picks.clear()
        assertTrue(other.exists())
    }

    @Test fun rommPicturesAreRead() {
        val rom = Json { ignoreUnknownKeys = true; coerceInputValues = true }.decodeFromString<Rom>(
            """{"id":7,"platform_id":1,"platform_slug":"snes","fs_name":"Mario.sfc","name":"Mario",
                "ss_metadata":{"logo_path":"roms/1/7/logo/logo.png","fanart_path":null,"physical_path":"roms/1/7/physical/physical.png"},
                "launchbox_metadata":{"images":[{"url":"https://images.launchbox-app.com/fan.jpg","type":"Fanart - Background"},{"url":"https://images.launchbox-app.com/cart.png","type":"Cart - Front"},{"url":"https://images.launchbox-app.com/ad.png","type":"Advertisement Flyer - Front"}]}}""",
        )
        assertEquals(
            mapOf(
                ArtKind.Logo to listOf("/assets/romm/resources/roms/1/7/logo/logo.png"),
                ArtKind.Background to listOf("https://images.launchbox-app.com/fan.jpg"),
                ArtKind.Cartridge to listOf("/assets/romm/resources/roms/1/7/physical/physical.png", "https://images.launchbox-app.com/cart.png"),
            ),
            com.vincitikus.brekitt.data.library.LibraryRepository.decodeDetail(rom.toEntity("romm", "snes", "Super Nintendo").detailJson).art,
        )
    }
}
