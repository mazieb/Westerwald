package io.github.mazieb.westerwald.world

/** Die wenigen Zeichenbefehle, die die Landschaft braucht. So läuft derselbe Code auf Android und in Tests am Rechner. */
interface Ink {
    /** Gefülltes Vieleck aus x0,y0,x1,y1,… */
    fun poly(color: Int, vararg xy: Float)
    fun line(xy: FloatArray, color: Int, width: Float)
    fun oval(cx: Float, cy: Float, rx: Float, ry: Float, color: Int)
    /** Weicher Fleck: in der Mitte [color], am Rand durchsichtig. */
    fun glow(cx: Float, cy: Float, rx: Float, ry: Float, color: Int)
    /** Pixelbild, auf die ganze Fläche [width] × [height] gestreckt. */
    fun image(pixels: IntArray, w: Int, h: Int, width: Float, height: Float)
}

object Hue {
    fun mix(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        fun ch(s: Int) = (((a ushr s) and 255) * (1 - u) + ((b ushr s) and 255) * u + 0.5f).toInt() shl s
        return ch(24) or ch(16) or ch(8) or ch(0)
    }

    /** Heller (> 1) oder dunkler (< 1). */
    fun shade(c: Int, f: Float): Int {
        fun ch(s: Int) = (((c ushr s) and 255) * f).toInt().coerceIn(0, 255) shl s
        return (c and 0xFF000000.toInt()) or ch(16) or ch(8) or ch(0)
    }

    fun alpha(c: Int, a: Float): Int = (c and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)

    fun gray(c: Int): Int {
        val v = (((c ushr 16) and 255) * 0.3f + ((c ushr 8) and 255) * 0.55f + (c and 255) * 0.15f).toInt()
        return (c and 0xFF000000.toInt()) or (v shl 16) or (v shl 8) or v
    }
}
