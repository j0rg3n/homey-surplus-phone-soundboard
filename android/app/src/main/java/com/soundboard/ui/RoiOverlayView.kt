package com.soundboard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import com.soundboard.protocol.Roi

/** Draws the region of interest over the preview so the phone can be aimed (SPEC §19.7.2). */
class RoiOverlayView(context: Context) : View(context) {
    var roi: Roi = Roi(0.4, 0.4, 0.2, 0.2)
        set(value) { field = value; postInvalidate() }

    private val paint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.YELLOW
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(roi.x.toFloat() * width, roi.y.toFloat() * height, (roi.x + roi.w).toFloat() * width, (roi.y + roi.h).toFloat() * height, paint)
    }
}
