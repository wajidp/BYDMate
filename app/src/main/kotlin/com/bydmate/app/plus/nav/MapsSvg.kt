package com.bydmate.app.plus.nav

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.toPath

/** Draws the plain SVG files of Google Maps' turns: filled paths and boxes, some half transparent. */
internal object MapsSvg {
    private val VIEW_BOX_RE = Regex("""viewBox="0 0 ([\d.]+) ([\d.]+)"""")
    private val SHAPE_RE = Regex("""<(path|rect)\b[^>]*>""")

    /** Fills [canvas]; throws when the file is not of that kind. */
    fun draw(svg: String, canvas: Canvas) {
        val (width, height) = requireNotNull(VIEW_BOX_RE.find(svg)).destructured
        canvas.scale(canvas.width / width.toFloat(), canvas.height / height.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (shape in SHAPE_RE.findAll(svg)) {
            fun attribute(name: String) = Regex("""\s$name="([^"]+)"""").find(shape.value)?.groupValues?.get(1)
            paint.alpha = ((attribute("opacity")?.toFloat() ?: 1f) * 255).toInt()
            if (shape.groupValues[1] == "rect") {
                fun number(name: String) = attribute(name)?.toFloat() ?: 0f
                val (x, y) = number("x") to number("y")
                canvas.drawRect(x, y, x + number("width"), y + number("height"), paint)
            } else {
                val nodes = PathParser().parsePathString(requireNotNull(attribute("d"))).toNodes()
                canvas.drawPath(nodes.toPath().asAndroidPath(), paint)
            }
        }
    }
}
