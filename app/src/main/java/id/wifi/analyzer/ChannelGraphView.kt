package id.wifi.analyzer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.pow

class ChannelGraphView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var networks: List<WifiNetworkItem> = emptyList()
    private var selectedBand: WifiBand = WifiBand.GHZ_24

    private val palette = intArrayOf(
        Color.parseColor("#22D3EE"),
        Color.parseColor("#34D399"),
        Color.parseColor("#FBBF24"),
        Color.parseColor("#A78BFA"),
        Color.parseColor("#FB7185"),
        Color.parseColor("#38BDF8"),
        Color.parseColor("#FB923C"),
        Color.parseColor("#4ADE80")
    )

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#25344E")
        strokeWidth = 2f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
    }

    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B4F70")
        strokeWidth = 2.5f
        style = Paint.Style.STROKE
    }

    private val axisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        textSize = 24f
    }

    private val curveStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }

    private val curveFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val peakLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 23f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = 30f
        textAlign = Paint.Align.CENTER
    }

    private val curvePath = Path()

    fun setData(items: List<WifiNetworkItem>, band: WifiBand) {
        selectedBand = band
        networks = items.filter { it.band == band && it.channel > 0 }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padLeft = 82f
        val padRight = 24f
        val padTop = 38f
        val padBottom = 52f
        val chartW = (w - padLeft - padRight).coerceAtLeast(1f)
        val chartH = (h - padTop - padBottom).coerceAtLeast(1f)
        val baselineY = padTop + chartH

        // Y-axis grid (-30 to -100 dBm)
        val yLevels = listOf(-30, -50, -70, -90, -100)
        for (dbm in yLevels) {
            val y = padTop + ((-30 - dbm) / 70f) * chartH
            canvas.drawLine(padLeft, y, w - padRight, y, if (dbm == -100) axisPaint else gridPaint)
            canvas.drawText("$dbm", 8f, y + 8f, axisTextPaint)
        }

        // X-axis range (frequency in MHz)
        val (minFreq, maxFreq, tickChannels) = when (selectedBand) {
            WifiBand.GHZ_24 -> Triple(2400f, 2495f, listOf(1, 3, 6, 9, 11, 13))
            WifiBand.GHZ_5 -> Triple(5160f, 5865f, listOf(36, 48, 64, 100, 120, 140, 149, 165))
            WifiBand.GHZ_6 -> Triple(5940f, 7125f, listOf(1, 33, 65, 97, 129, 161, 193, 225))
            WifiBand.UNKNOWN -> Triple(2400f, 2495f, listOf(1, 6, 11))
        }

        axisTextPaint.textAlign = Paint.Align.CENTER
        for (ch in tickChannels) {
            val freq = channelToFreq(ch, selectedBand)
            val x = padLeft + ((freq - minFreq) / (maxFreq - minFreq)) * chartW
            if (x in padLeft..(w - padRight)) {
                canvas.drawLine(x, baselineY, x, baselineY + 8f, axisPaint)
                canvas.drawText("$ch", x, baselineY + 34f, axisTextPaint)
            }
        }
        axisTextPaint.textAlign = Paint.Align.LEFT

        if (networks.isEmpty()) {
            canvas.drawText(
                "Tidak ada jaringan ${selectedBand.label} terdeteksi",
                padLeft + chartW / 2f,
                padTop + chartH / 2f,
                emptyPaint
            )
            return
        }

        val drawnNetworks = networks.sortedBy { it.rssiDbm }.takeLast(16)
        drawnNetworks.forEachIndexed { idx, ap ->
            val color = palette[idx % palette.size]
            val centerFreq = if (ap.centerFreq0Mhz in minFreq.toInt()..maxFreq.toInt()) {
                ap.centerFreq0Mhz.toFloat()
            } else {
                ap.frequencyMhz.toFloat()
            }
            val halfWidthMhz = (ap.channelWidthMhz.coerceAtLeast(20) / 2f)
            val leftFreq = centerFreq - halfWidthMhz
            val rightFreq = centerFreq + halfWidthMhz

            val peakRssi = ap.rssiDbm.coerceIn(-98, -30)
            val peakY = padTop + ((-30 - peakRssi) / 70f) * chartH
            val peakHeight = (baselineY - peakY).coerceAtLeast(8f)

            curvePath.reset()
            val segments = 32
            for (s in 0..segments) {
                val t = s.toFloat() / segments
                val f = leftFreq + t * (rightFreq - leftFreq)
                val x = (padLeft + ((f - minFreq) / (maxFreq - minFreq)) * chartW)
                    .coerceIn(padLeft, w - padRight)
                // Smooth raised-cosine-like bell shape
                val norm = (t - 0.5f) * 2f // -1..1
                val shape = (1f - norm.pow(2)).coerceAtLeast(0f).pow(1.4f)
                val y = baselineY - shape * peakHeight
                if (s == 0) {
                    curvePath.moveTo(x, baselineY)
                    curvePath.lineTo(x, y)
                } else {
                    curvePath.lineTo(x, y)
                }
            }
            val rightX = (padLeft + ((rightFreq - minFreq) / (maxFreq - minFreq)) * chartW)
                .coerceIn(padLeft, w - padRight)
            curvePath.lineTo(rightX, baselineY)
            curvePath.close()

            curveFillPaint.color = Color.argb(38, Color.red(color), Color.green(color), Color.blue(color))
            curveStrokePaint.color = color
            canvas.drawPath(curvePath, curveFillPaint)
            canvas.drawPath(curvePath, curveStrokePaint)

            val centerX = (padLeft + ((centerFreq - minFreq) / (maxFreq - minFreq)) * chartW)
                .coerceIn(padLeft + 40f, w - padRight - 40f)
            val shortName = if (ap.ssid.length > 10) ap.ssid.take(9) + "…" else ap.ssid
            peakLabelPaint.color = color
            canvas.drawText(shortName, centerX, (peakY - 10f).coerceAtLeast(24f), peakLabelPaint)
        }
    }

    private fun channelToFreq(channel: Int, band: WifiBand): Float {
        return when (band) {
            WifiBand.GHZ_24 -> if (channel == 14) 2484f else 2407f + channel * 5f
            WifiBand.GHZ_5 -> 5000f + channel * 5f
            WifiBand.GHZ_6 -> if (channel == 2) 5935f else 5950f + channel * 5f
            WifiBand.UNKNOWN -> 2412f
        }
    }
}
