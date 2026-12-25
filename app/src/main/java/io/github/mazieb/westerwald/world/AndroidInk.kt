package io.github.mazieb.westerwald.world

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

class AndroidInk(private val canvas: Canvas) : Ink {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val matrix = Matrix()

    private fun trace(xy: FloatArray) {
        path.rewind()
        path.moveTo(xy[0], xy[1])
        var i = 2
        while (i + 1 < xy.size) { path.lineTo(xy[i], xy[i + 1]); i += 2 }
    }

    override fun poly(color: Int, vararg xy: Float) {
        trace(xy)
        path.close()
        fill.color = color
        canvas.drawPath(path, fill)
    }

    override fun line(xy: FloatArray, color: Int, width: Float) {
        trace(xy)
        stroke.color = color
        stroke.strokeWidth = width
        canvas.drawPath(path, stroke)
    }

    override fun oval(cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
        fill.color = color
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, fill)
    }

    override fun glow(cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
        if (rx <= 0f || ry <= 0f) return
        matrix.setScale(rx, ry)
        matrix.postTranslate(cx, cy)
        soft.shader = RadialGradient(0f, 0f, 1f, color, color and 0xFFFFFF, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, soft)
    }

    override fun image(pixels: IntArray, w: Int, h: Int, width: Float, height: Float) {
        val b = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        canvas.drawBitmap(b, null, RectF(0f, 0f, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
        b.recycle()
    }
}
