package com.example.circlesearch

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

class CircleSelectionView(
    context: Context,
    private val screenshot: Bitmap,
    private val onSelection: (RectF) -> Unit,
    private val onCancel: () -> Unit
) : View(context) {
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 }
    private val path = Path()
    private val bounds = RectF()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = dp(4f)
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        setShadowLayer(dp(8f), 0f, 0f, 0xFF00D7FF.toInt())
    }
    private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val closeRect = RectF()
    private var drawing = false
    private var lastX = 0f
    private var lastY = 0f
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.BLACK)
        if (width <= 0 || height <= 0) return
        scale = max(width.toFloat() / screenshot.width, height.toFloat() / screenshot.height)
        val dw = screenshot.width * scale
        val dh = screenshot.height * scale
        offsetX = (width - dw) / 2f
        offsetY = (height - dh) / 2f
        canvas.drawBitmap(screenshot, null, RectF(offsetX, offsetY, offsetX + dw, offsetY + dh), imagePaint)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
        if (!path.isEmpty) {
            path.computeBounds(bounds, true)
            // Redraw the frozen screenshot clipped to the lasso. This avoids
            // clearing the overlay and accidentally revealing the live app below it.
            val checkpoint = canvas.save()
            canvas.clipPath(path)
            canvas.drawBitmap(
                screenshot, null,
                RectF(offsetX, offsetY, offsetX + screenshot.width * scale,
                    offsetY + screenshot.height * scale),
                imagePaint
            )
            canvas.restoreToCount(checkpoint)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1800D7FF }
            canvas.drawRect(bounds, fill)
            canvas.drawPath(path, stroke)
        }
        closeRect.set(width - dp(58f), dp(12f), width - dp(12f), dp(58f))
        val button = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xDD111820.toInt() }
        canvas.drawRoundRect(closeRect, dp(24f), dp(24f), button)
        val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; strokeWidth = dp(2.5f); strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(closeRect.centerX()-dp(7f), closeRect.centerY()-dp(7f),
            closeRect.centerX()+dp(7f), closeRect.centerY()+dp(7f), cross)
        canvas.drawLine(closeRect.centerX()+dp(7f), closeRect.centerY()-dp(7f),
            closeRect.centerX()-dp(7f), closeRect.centerY()+dp(7f), cross)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (closeRect.contains(event.x, event.y)) { onCancel(); return true }
                path.reset(); path.moveTo(event.x, event.y)
                lastX = event.x; lastY = event.y; drawing = true
                invalidate(); return true
            }
            MotionEvent.ACTION_MOVE -> if (drawing) {
                path.quadTo((lastX + event.x)/2f, (lastY + event.y)/2f, event.x, event.y)
                lastX = event.x; lastY = event.y
                invalidate(); return true
            }
            MotionEvent.ACTION_CANCEL -> {
                drawing = false
                path.reset()
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!drawing) return true
                drawing = false
                path.lineTo(event.x, event.y)
                path.computeBounds(bounds, true)
                if (bounds.width() < dp(40f) || bounds.height() < dp(40f)) {
                    path.reset(); invalidate(); return true
                }
                val l = ((bounds.left-offsetX)/scale).coerceIn(0f, screenshot.width.toFloat())
                val t = ((bounds.top-offsetY)/scale).coerceIn(0f, screenshot.height.toFloat())
                val r = ((bounds.right-offsetX)/scale).coerceIn(0f, screenshot.width.toFloat())
                val b = ((bounds.bottom-offsetY)/scale).coerceIn(0f, screenshot.height.toFloat())
                val pad = dp(8f)/scale
                val crop = RectF(max(0f,l-pad), max(0f,t-pad),
                    min(screenshot.width.toFloat(),r+pad), min(screenshot.height.toFloat(),b+pad))
                if (crop.width() >= 1f && crop.height() >= 1f) onSelection(crop)
                return true
            }
        }
        return true
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
}
