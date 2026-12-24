package id.wifi.analyzer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

class SignalHistoryView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val maxPoints = 60
    private val history = ArrayList<Int>(maxPoints)

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#25344E")
        strokeWidth = 2f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = 26f
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22D3EE")
        strokeWidth = 5f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#34D399")
        style = Paint.Style.FILL
    }

    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = 32f
        textAlign = Paint.Align.CENTER
    }

    private val linePath = Path()
    private val fillPath = Path()

    fun addReading(rssiDbm: Int) {
        if (history.size >= maxPoints) {
            history.removeAt(0)
        }
        history.add(rssiDbm.coerceIn(-100, -30))
        invalidate()
    }

    fun clearHistory() {
        history.clear()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padLeft = 86f
        val padRight = 24f
        val padTop = 24f
        val padBottom = 26f
        val chartW = (w - padLeft - padRight).coerceAtLeast(1f)
        val chartH = (h - padTop - padBottom).coerceAtLeast(1f)

        val dbmLevels = listOf(-30, -50, -70, -90)
        for (dbm in dbmLevels) {
            val ratio = (-30 - dbm) / 70f
            val y = padTop + ratio * chartH
            canvas.drawLine(padLeft, y, w - padRight, y, gridPaint)
            canvas.drawText("$dbm", 10f, y + 9f, labelPaint)
        }

        if (history.size < 2) {
            canvas.drawText(
                "Menunggu data sinyal...",
                padLeft + chartW / 2f,
                padTop + chartH / 2f,
                emptyPaint
            )
            return
        }

        linePath.reset()
        fillPath.reset()

        val stepX = chartW / (maxPoints - 1).coerceAtLeast(1)
        val startOffset = (maxPoints - history.size) * stepX
        var lastX = padLeft
        var lastY = padTop

        history.forEachIndexed { index, rssi ->
            val x = padLeft + startOffset + index * stepX
            val ratio = (-30 - rssi) / 70f
            val y = padTop + ratio.coerceIn(0f, 1f) * chartH
            if (index == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, padTop + chartH)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            lastX = x
            lastY = y
        }

        fillPath.lineTo(lastX, padTop + chartH)
        fillPath.close()

        fillPaint.shader = LinearGradient(
            0f, padTop, 0f, padTop + chartH,
            Color.parseColor("#5522D3EE"),
            Color.parseColor("#0022D3EE"),
            Shader.TileMode.CLAMP
        )

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, linePaint)

        val latest = history.last()
        dotPaint.color = when {
            latest >= -50 -> Color.parseColor("#34D399")
            latest >= -60 -> Color.parseColor("#22D3EE")
            latest >= -70 -> Color.parseColor("#FBBF24")
            latest >= -80 -> Color.parseColor("#FB923C")
            else -> Color.parseColor("#F87171")
        }
        canvas.drawCircle(lastX, lastY, 10f, dotPaint)
    }
}
