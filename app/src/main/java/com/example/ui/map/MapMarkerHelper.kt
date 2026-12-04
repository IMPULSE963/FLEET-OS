package com.example.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.example.util.TrafficSeverity

object MapMarkerHelper {

    private const val PICKUP_COLOR = 0xFFE86A17.toInt()     // Safety Orange
    private const val DROPOFF_COLOR = 0xFF0E8A5F.toInt()    // Route Emerald
    private const val TRANSIT_NAVY = 0xFF102A43.toInt()     // Fleet Navy
    private const val TRAFFIC_CLEAR = 0xFF0E8A5F.toInt()    // Emerald
    private const val TRAFFIC_MODERATE = 0xFFD97706.toInt() // Amber
    private const val TRAFFIC_HEAVY = 0xFFDC2626.toInt()    // Crimson

    fun createNumberedPinDrawable(
        context: Context,
        sequenceNumber: Int,
        isDropoff: Boolean
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val widthPx = (44f * density).toInt().coerceAtLeast(64)
        val heightPx = (56f * density).toInt().coerceAtLeast(80)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = widthPx / 2f
        val headRadius = widthPx * 0.40f
        val headCy = headRadius + (3f * density)
        val tipY = heightPx - (2f * density)

        val fillColor = if (isDropoff) DROPOFF_COLOR else PICKUP_COLOR

        val pinPath = Path().apply {
            addCircle(cx, headCy, headRadius, Path.Direction.CW)
            moveTo(cx - headRadius * 0.82f, headCy + headRadius * 0.50f)
            lineTo(cx, tipY)
            lineTo(cx + headRadius * 0.82f, headCy + headRadius * 0.50f)
            close()
        }

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(72, 0, 0, 0)
            style = Paint.Style.FILL
        }
        canvas.save()
        canvas.translate(0f, 2f * density)
        canvas.drawPath(pinPath, shadowPaint)
        canvas.restore()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            style = Paint.Style.FILL
        }
        canvas.drawPath(pinPath, fillPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.4f * density
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(pinPath, strokePaint)

        val label = if (isDropoff) "${sequenceNumber}D" else sequenceNumber.toString()
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (label.length >= 2) 13.5f * density else 16.5f * density
        }
        val fontMetrics = textPaint.fontMetrics
        val textY = headCy - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText(label, cx, textY, textPaint)

        return BitmapDrawable(context.resources, bitmap)
    }

    fun polylineColorFor(isJobLeg: Boolean, severity: TrafficSeverity): Int {
        if (!isJobLeg) return TRANSIT_NAVY
        return when (severity) {
            TrafficSeverity.FREE_FLOW -> TRAFFIC_CLEAR
            TrafficSeverity.MODERATE -> TRAFFIC_MODERATE
            TrafficSeverity.HEAVY -> TRAFFIC_HEAVY
            TrafficSeverity.UNKNOWN -> PICKUP_COLOR
        }
    }

    fun createDirectionArrowDrawable(
        context: Context,
        isJobLeg: Boolean,
        severity: TrafficSeverity = TrafficSeverity.UNKNOWN
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val sizePx = (24f * density).toInt().coerceAtLeast(36)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val radius = sizePx * 0.42f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = polylineColorFor(isJobLeg, severity)
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
        }
        canvas.drawCircle(cx, cy, radius, bgPaint)
        canvas.drawCircle(cx, cy, radius, borderPaint)

        val arrowPath = Path().apply {
            moveTo(cx, cy - radius * 0.56f)
            lineTo(cx + radius * 0.48f, cy + radius * 0.36f)
            lineTo(cx, cy + radius * 0.14f)
            lineTo(cx - radius * 0.48f, cy + radius * 0.36f)
            close()
        }
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawPath(arrowPath, arrowPaint)

        return BitmapDrawable(context.resources, bitmap)
    }
}
