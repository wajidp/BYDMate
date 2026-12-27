package com.bydmate.app.plus.nav

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/** Maps' own turn picture as the glass takes one (f8): the size and colour of HudIconLoader's. */
internal object GlassPicture {
    private const val WIDTH = 38
    private const val HEIGHT = 41
    private const val BLUE = 0x4BB6FE

    fun of(picture: Bitmap): ByteArray? {
        val shape = GoogleManeuvers.shape(picture.argb(), picture.width, picture.height, WIDTH) ?: return null
        val out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val blue = IntArray(shape.cells.size) { shape.cells[it] shl 24 or BLUE }
        out.setPixels(blue, 0, WIDTH, 0, (HEIGHT - WIDTH) / 2, WIDTH, WIDTH)
        return out.png()
    }
}

internal fun Bitmap.argb() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

internal fun Bitmap.png(): ByteArray =
    ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
