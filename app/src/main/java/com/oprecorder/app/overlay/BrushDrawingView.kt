package com.oprecorder.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View

class BrushDrawingView(context: Context) : View(context) {
    private data class Stroke(val path: Path, val paint: Paint)
    private val strokes = ArrayList<Stroke>()
    private var currentPath: Path? = null
    private var currentPaint: Paint? = null
    private var lastX = 0f
    private var lastY = 0f

    var strokeColor: Int = 0xFFE11D48.toInt()
    var strokeWidthPx: Float = 14f

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        isFocusable = false
    }

    private fun createPaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        strokeWidth = strokeWidthPx
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        isDither = true
    }

    override fun onDraw(canvas: Canvas) {
        for (i in 0 until strokes.size) canvas.drawPath(strokes[i].path, strokes[i].paint)
        val p = currentPath; val paint = currentPaint
        if (p != null && paint != null) canvas.drawPath(p, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x; val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                currentPath = Path().apply { moveTo(x, y) }
                currentPaint = createPaint()
                lastX = x; lastY = y; invalidate(); return true
            }
            MotionEvent.ACTION_MOVE -> {
                currentPath?.quadTo(lastX, lastY, (lastX + x) * 0.5f, (lastY + y) * 0.5f)
                lastX = x; lastY = y; invalidate(); return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val p = currentPath; val paint = currentPaint
                if (p != null && paint != null) { p.lineTo(x, y); strokes.add(Stroke(p, paint)) }
                currentPath = null; currentPaint = null; invalidate(); return true
            }
        }
        return false
    }

    fun undo() { if (strokes.isNotEmpty()) { strokes.removeAt(strokes.lastIndex); invalidate() } }
    fun clearAll() { strokes.clear(); currentPath = null; currentPaint = null; invalidate() }
}
