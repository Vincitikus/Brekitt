package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.library.LibraryGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Pictures from a folder on the device, matched to games by name. */
class ArtFolderTest {
    @get:Rule val temp = TemporaryFolder()
    private fun put(path: String) = File(temp.root, path).apply { parentFile!!.mkdirs(); writeText("x") }
    private fun game(file: String, title: String = "") = LibraryGame(file, "snes", "", title, "", file, null, 0, emptyList(), emptyList(), null, false, emptyList(), false)
    private fun find(file: String, kind: ArtKind, title: String = "") = ArtFolder.read(temp.root, "snes").find(game(file, title), kind)?.relativeTo(temp.root)?.path

    @Test fun foldersSayWhatThePicturesShow() {
        put("snes/covers/Chrono Trigger (USA).png"); put("snes/marquees/Chrono Trigger (USA).png"); put("snes/3dboxes/Chrono Trigger (USA).jpg")
        put("snes/physicalmedia/Chrono Trigger (USA).webp"); put("nes/covers/Chrono Trigger (USA).png"); put("snes/videos/Chrono Trigger (USA).mp4")
        assertEquals("snes/covers/Chrono Trigger (USA).png", find("Chrono Trigger (USA).sfc", ArtKind.Cover))
        assertEquals("snes/marquees/Chrono Trigger (USA).png", find("Chrono Trigger (USA).sfc", ArtKind.Logo))
        assertEquals("snes/3dboxes/Chrono Trigger (USA).jpg", find("Chrono Trigger (USA).sfc", ArtKind.Case))
        assertEquals("snes/physicalmedia/Chrono Trigger (USA).webp", find("Chrono Trigger (USA).sfc", ArtKind.Cartridge))
        assertNull(find("Chrono Trigger (USA).sfc", ArtKind.Background))
    }

    @Test fun plainFolders() {
        put("Super Metroid.png"); put("Super Metroid-logo.png"); put("Super Mario World 2 - Yoshi's Island.jpg")
        assertEquals("the region need not match", "Super Metroid.png", find("Super Metroid (Japan, USA) (En,Ja).sfc", ArtKind.Cover))
        assertEquals("Super Metroid-logo.png", find("Super Metroid (Japan, USA) (En,Ja).sfc", ArtKind.Logo))
        assertEquals("Super Mario World 2 - Yoshi's Island.jpg", find("smw2.sfc", ArtKind.Cover, title = "Super Mario World 2: Yoshi's Island"))
        assertNull("part of a name is another game", find("Super Mario World (USA).sfc", ArtKind.Cover))
    }
}
