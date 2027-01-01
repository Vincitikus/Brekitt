package com.vincitikus.brekitt.ui.console

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * A picture of a real cartridge that stands in for all of its console: a game's own art covers its label.
 * It is not part of the app but downloaded from the LaunchBox Games Database, as the pictures of single games are.
 * All measures are in hundredths of the picture's longer side.
 */
internal class RealCartridge(
    file: String,
    private val width: Int, private val height: Int,
    left: Float, top: Float, right: Float, bottom: Float,
    corner: Float,
    hole: Float = 0f,
    /** The label's shape as an SVG path, where it is not a rectangle with round corners. */
    private val labelShape: String? = null,
    /** The shape of the whole thing, for a picture with something else around it. */
    private val outline: String? = null,
) {
    val url = "https://images.launchbox-app.com/$file"
    val aspect = width.toFloat() / height
    private val across = 100f * width / maxOf(width, height)
    private val down = 100f * height / maxOf(width, height)

    /** The label, in parts of the picture's width and height. */
    val label = Rect(left / across, top / down, minOf(right / across, 1f), minOf(bottom / down, 1f))
    /** In parts of the picture's width, as [Cartridge.corner]. */
    val corner = corner / across
    /** In parts of the label's width, as [Cartridge.hole]. */
    val hole = hole / (right - left)

    fun labelOutline(): Shape? = labelShape?.let { Drawn(it, Rect(label.left * across, label.top * down, label.right * across, label.bottom * down)) }
    fun outline(): Shape? = outline?.let { Drawn(it, Rect(0f, 0f, across, down)) }

    /** An SVG path, of which [part] fills the whole place. */
    private class Drawn(path: String, private val part: Rect) : Shape {
        private val path = PathParser().parsePathString(path).toPath()
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Generic(
            Path().apply {
                addPath(path)
                fillType = PathFillType.EvenOdd
                transform(Matrix().apply { scale(size.width / part.width, size.height / part.height); translate(-part.left, -part.top) })
            },
        )
    }
}

/** One real cartridge, card, disc, disk or tape for each of the drawings, picked by eye among thousands for being whole, clean and straight. */
private val Real = mapOf(
    Cartridge.Famicom to RealCartridge("cd06bde2-e513-48a0-91d5-670231fa9645.png", 800, 524, 6.5f, 5.8f, 93.4f, 48.6f, 0.8f),
    Cartridge.SuperFamicom to RealCartridge("5e65183e-8e31-41e0-b7c0-612d42af3bc4.png", 512, 359, 9.9f, 4.3f, 90f, 33.4f, 3f),
    Cartridge.N64 to RealCartridge("2c372b56-97c6-427f-9640-d6da20c85b78.png", 400, 268, 25.2f, 5.4f, 74.8f, 60.9f, 3f,
        labelShape = "M25.2,10Q25.2,7.1,28.2,6.8Q50,4,71.8,6.8Q74.8,7.1,74.8,10V57.9Q74.8,60.9,71.8,60.9H28.2Q25.2,60.9,25.2,57.9Z"),
    Cartridge.VirtualBoy to RealCartridge("84ef79da-d1e3-4a72-afa4-e5791817b957.png", 328, 320, 16.2f, 10f, 83.8f, 65f, 0.6f),
    Cartridge.GameBoyAdvance to RealCartridge("r2_cfe72df0-509e-48f7-9db0-7f7e47ea5a5f.png", 1000, 574, 13f, 12.7f, 87f, 50.5f, 1.8f),
    Cartridge.Ds to RealCartridge("r2_72e2e088-bf27-4c64-9b64-708459db9a73.png", 517, 564, 7.6f, 4.3f, 83.5f, 87.9f, 2f,
        labelShape = "M7.6,6.3Q7.6,4.3,9.6,4.3H81.5Q83.5,4.3,83.5,6.3V85.9Q83.5,87.9,81.5,87.9H13.8L7.6,82Z"),
    Cartridge.ThreeDs to RealCartridge("bae7c9ad-51a3-4c08-8b83-bb6b27e26c54.png", 500, 500, 8.5f, 8.3f, 86f, 91.5f, 2f,
        labelShape = "M8.5,10.3Q8.5,8.3,10.5,8.3H84Q86,8.3,86,10.3V89.5Q86,91.5,84,91.5H15.5L8.5,85Z"),
    Cartridge.MegaDrive to RealCartridge("4f0d60c1-8ac3-484e-88f5-f92a4fbca136.png", 800, 518, 14.4f, 0.3f, 85.9f, 57.6f, 1.2f),
    Cartridge.Sega32X to RealCartridge("18cee021-8660-43bf-b120-7576c1df48a0.png", 850, 549, 16.7f, 6.7f, 83.4f, 46.2f, 2.6f),
    Cartridge.GameGear to RealCartridge("5362d344-dce9-4b25-88c4-b8d819f9d80d.png", 832, 847, 8.2f, 19f, 90.2f, 77f, 3f),
    Cartridge.Atari5200 to RealCartridge("8c8962cb-4f50-4ce6-a878-346e14aebcc6.png", 793, 737, 12.2f, 8.4f, 88.2f, 70f, 1.4f),
    Cartridge.Lynx to RealCartridge("818e45c5-1fa8-461d-a224-f7d62107c088.png", 439, 448, 4.6f, 25.4f, 93.2f, 84f, 1.8f),
    Cartridge.NeoGeo to RealCartridge("b5a59a89-0723-4734-bd2c-9d2a6dbd8d57.png", 464, 351, 28.6f, 1.9f, 71.2f, 33f, 2f),
    Cartridge.Arcadia2001 to RealCartridge("067be716-a3b6-4a4b-a108-d565e1b9b991.png", 368, 581, 4f, 3.6f, 59.2f, 95.6f, 0.6f),
    Cartridge.CreatiVision to RealCartridge("r2_e7655b41-0c65-40c7-b306-20bde84b886a.png", 587, 726, 8.2f, 71.6f, 72f, 97.6f, 0.6f),
    Cartridge.MegaDuck to RealCartridge("2de798d1-ecea-43c8-860d-312f1bb8d83a.png", 604, 711, 7.6f, 15.3f, 76.9f, 82.3f, 2.4f),
    Cartridge.GameCom to RealCartridge("d70364a5-e19b-49bc-8ad2-ec58e37a63c5.png", 735, 709, 7f, 14.8f, 92.8f, 59.5f, 1.4f),
    Cartridge.WonderSwan to RealCartridge("r2_6cc5aad6-0d10-4bbe-8fad-e71de851f2ab.png", 1030, 631, 2.9f, 9f, 97.1f, 44.9f, 1.4f),
    Cartridge.WonderSwanColor to RealCartridge("4404d82f-f1b7-4a1b-bfbf-1af978d8549a.png", 531, 342, 7.8f, 11.3f, 92.2f, 43.4f, 1.4f),
    Cartridge.Nes to RealCartridge("999c0719-9977-468a-a203-736019895ccb.png", 974, 1086, 36f, 0f, 77.6f, 68.3f, 0.8f),
    Cartridge.Snes to RealCartridge("54cbdeb6-8580-46c2-9d53-a0519d94b5c5.png", 811, 518, 19.4f, 0.6f, 80.7f, 28.2f, 1.6f),
    Cartridge.GameBoy to RealCartridge("137fee0f-b2fb-4fa5-af86-06b1a80e773f.png", 800, 917, 11.5f, 28.9f, 75f, 85.2f, 2f),
    Cartridge.GameBoyColor to RealCartridge("r2_56d4e6fd-3e0b-4c75-97a8-adc35244cf1e.png", 1000, 1132, 11.5f, 32.8f, 76.7f, 90.2f, 2f),
    Cartridge.PokemonMini to RealCartridge("51b46a53-d58f-4c94-bab3-18074f0e0a13.png", 400, 380, 7.8f, 33.9f, 92.3f, 77.8f, 2f,
        labelShape = "M7.8,35.9Q7.8,33.9,9.8,33.9H90.3Q92.3,33.9,92.3,35.9V66Q92.3,70,88.5,71.4Q69,77.8,50,77.8Q31,77.8,11.6,71.4Q7.8,70,7.8,66Z"),
    Cartridge.Switch to RealCartridge("r2_186e23a5-4f11-49e5-9da5-1e2067124a58.png", 556, 812, 5f, 7.5f, 64f, 83.8f, 1.4f),
    Cartridge.Switch2 to RealCartridge("r2_d2c62cd9-572b-4e0e-b305-88e7bb30cbf0.png", 513, 736, 6f, 9.1f, 63.2f, 86.8f, 1.8f),
    Cartridge.FamicomDisk to RealCartridge("02299734-09e2-471f-9f20-c11bd5d06b6c.png", 800, 940, 13f, 62.3f, 72f, 86.5f, 1f),
    Cartridge.Pico to RealCartridge("a2704fc2-ad34-47d9-8df6-490ce465725c.png", 504, 600, 0f, 10.3f, 82.2f, 89.5f, 0f),
    Cartridge.NeoGeoPocket to RealCartridge("6dd4b95f-783f-43c4-bc82-499e0561207c.png", 1288, 1088, 10f, 18.5f, 90f, 61.5f, 2.6f),
    Cartridge.NeoGeoPocketColor to RealCartridge("371e4fff-68e7-4bdb-8c69-bb43d56ada15.png", 1288, 1088, 10f, 18.5f, 90f, 61.5f, 2.6f),
    Cartridge.HuCard to RealCartridge("84feaee0-4b5e-4b0e-a695-d0987790d835.png", 800, 1263, 3.1f, 41f, 60.7f, 90.6f, 0f),
    Cartridge.Jaguar to RealCartridge("f1cf23ec-8b14-4d55-90e6-97af517cbe83.png", 800, 649, 7.2f, 21.3f, 92.8f, 61.2f, 1.6f),
    Cartridge.Vectrex to RealCartridge("068cf176-3b02-4d67-aa30-cedfda4059aa.png", 770, 755, 2.9f, 42.9f, 96.4f, 93.6f, 0.4f),
    Cartridge.SuperACan to RealCartridge("cfb53012-7740-4b70-9d45-4329c7a918b1.png", 825, 578, 10.4f, 9.2f, 89.9f, 38.2f, 2.4f),
    Cartridge.Gx4000 to RealCartridge("e4d05402-a987-4f70-8773-746c375cdd3e.png", 583, 599, 15.1f, 2.4f, 81.9f, 58.5f, 1f),
    Cartridge.Supervision to RealCartridge("0aa63677-9ef9-419a-a660-3952416159b4.png", 678, 696, 5.8f, 23.9f, 91f, 78.9f, 4f),
    Cartridge.NGage to RealCartridge("13e8c152-b415-4714-a9e9-b4e3fc882969.png", 559, 744, 3.9f, 13.2f, 70.4f, 92.9f, 2f),
    Cartridge.Umd to RealCartridge("46c305d1-be11-4282-82d1-ca7fb79ca2c7.png", 764, 779, 4.6f, 4.3f, 93.5f, 93.3f, 0f, hole = 20.8f),
    Cartridge.Tape to RealCartridge("115e456d-fee9-4e5c-bbdd-f392778b2343.png", 929, 592, 5.6f, 4.9f, 94.4f, 46.3f, 0f,
        labelShape = "M9.8,4.9H90.2L94.4,9.2V46.3H5.6V9.2ZM28.5,20.8A7.9,7.9,0,0,0,28.5,36.6H71.5A7.9,7.9,0,0,0,71.5,20.8Z"),
    Cartridge.Floppy to RealCartridge("r2_2ea1a6fd-8c69-4720-966c-ee6ef632c78f.png", 448, 475, 11f, 42.3f, 84.7f, 96.2f, 1f),
    Cartridge.Atari2600 to RealCartridge("a9836658-233d-4738-9857-2fdc48233c28.png", 654, 793, 6.1f, 7f, 76.2f, 92.8f, 1.6f),
    Cartridge.Atari7800 to RealCartridge("20909102-e120-4a05-bc43-cc9b472365e4.png", 654, 793, 6.1f, 7f, 76.2f, 92.8f, 1.6f),
    Cartridge.ColecoVision to RealCartridge("f2ce7cae-cfa4-4537-b801-09a06f178a78.png", 1130, 1330, 6.2f, 2.6f, 79.2f, 79.6f, 1f),
    Cartridge.Atari8Bit to RealCartridge("e4106a91-3454-45d3-98b0-f2403c0e5223.png", 888, 1076, 6.7f, 7.2f, 76.1f, 73.7f, 1f),
    Cartridge.ChannelF to RealCartridge("bcad0584-acae-4378-98f6-8716db92dcc1.png", 403, 543, 7.2f, 10.5f, 67.6f, 79.5f, 1.6f),
    Cartridge.Sg1000 to RealCartridge("76c8e906-2788-436c-88c0-41c557097250.jpg", 1918, 2479, 5.7f, 0f, 72.4f, 59.6f, 0.4f),
    Cartridge.Odyssey2 to RealCartridge("f4a8a5b7-cf99-47a2-a26b-0871e05a7c03.jpg", 936, 1505, 3.9f, 29.5f, 58.3f, 84.8f, 2f,
        outline = "M4.5,0H57.5Q60.3,0,60.8,4L61.7,24V100H0.3V24L1.4,4Q1.8,0,4.5,0ZM10.9,10.1Q10.9,8.7,12.3,8.7H49.8Q51.2,8.7,51.2,10.1L51.6,24.3Q51.6,25.7,50.2,25.7H12.1Q10.7,25.7,10.7,24.3Z"),
    Cartridge.Vc4000 to RealCartridge("b31e1c77-a813-40ee-b39f-9c831203c2c3.png", 512, 399, 5f, 5.4f, 95.2f, 50f, 1f),
    Cartridge.SuperCassetteVision to RealCartridge("052f3a9d-eb21-406c-9c55-2eadfd224a46.jpg", 828, 788, 7.2f, 0f, 92.6f, 48.5f, 4f,
        labelShape = "M7.2,0H92.6V44.5Q92.6,48.5,88.6,48.5H11.2Q7.2,48.5,7.2,44.5Z",
        outline = "M0,0H100V88.5L98.8,95.2H1.2L0,88.5Z"),
    Cartridge.Msx to RealCartridge("bd1d342e-bc47-4b7c-9f2a-873898e2df42.jpg", 800, 509, 13.7f, 0f, 86.9f, 49.2f, 1f,
        outline = "M3,0H97Q100,0,100,3V63.6H0V3Q0,0,3,0Z"),
    Cartridge.Vic20 to RealCartridge("c2b688b8-6a16-4247-b52e-035df277f6f6.png", 1075, 599, 3.3f, 3.1f, 96.7f, 48.7f, 0.4f),
    Cartridge.Commodore64 to RealCartridge("908bdc12-94e4-4a3e-bc31-31b1e8125ecb.png", 657, 838, 7.6f, 17.9f, 71.2f, 33.7f, 2f),
    Cartridge.Intellivision to RealCartridge("r2_ec3f2409-fb48-4353-93a7-c38fa5c3cf9e.png", 786, 1042, 5.4f, 85.2f, 68.3f, 95.6f, 0.3f),
    Cartridge.MasterSystem to RealCartridge("dd9e24a3-1dc3-4491-baf3-4839ebc5a657.jpg", 800, 513, 1.8f, 0f, 98f, 14.5f, 1f),
    Cartridge.Floppy525 to RealCartridge("ad783d74-4c1c-4777-b06d-4c9e7f5fb6a9.png", 800, 804, 1.6f, 1.8f, 54.4f, 27.8f, 1f),
    Cartridge.Vita to RealCartridge("31f44c91-6b56-420b-bad5-7f1712308aae.png", 486, 682, 7.5f, 9f, 63.3f, 84.4f, 1f,
        labelShape = "M7.5,14.3Q7.5,13.5,8.3,13.1Q20,9,35.4,9Q51,9,62.5,13.1Q63.3,13.5,63.3,14.3V83.4Q63.3,84.4,62.3,84.4H8.5Q7.5,84.4,7.5,83.4Z"),
    Cartridge.Disc to RealCartridge("7fa6b225-dd6a-420d-8778-3abe5a030664.png", 1400, 1400, 0.6f, 0.6f, 99.4f, 99.4f, 0f, hole = 9.5f),
)

/** The real thing that is shown instead of the drawing, once it is on the device. */
internal val Cartridge.real: RealCartridge? get() = Real[this]
