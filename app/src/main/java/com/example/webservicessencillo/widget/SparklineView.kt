package com.example.webservicessencillo.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * Mini-gráfica de línea para las tarjetas de sensor.
 *
 * Sustituye el "trazado predeterminado" del diseño por una serie de muestras
 * dibujada con [Paint]. No es una gráfica temporal real: se alimenta de una
 * serie de valores (o de un patrón por defecto según el estado).
 */
class SparklineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    /** Serie de muestras normalizadas 0f..1f. */
    private var samples: List<Float> = FLAT_SAMPLES

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#69D76D")
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1A69D76D")
    }

    private val path = Path()
    private val fillPath = Path()

    /** Actualiza la serie y repinta. */
    fun setSamples(newSamples: List<Float>, color: Int) {
        samples = if (newSamples.size < 2) FLAT_SAMPLES else newSamples
        linePaint.color = color
        fillPaint.color = color and 0x00FFFFFF or 0x22000000
        invalidate()
    }

    /** Cambia solo el color (modo normal / alerta) conservando el patrón. */
    fun setTone(color: Int, alertPattern: Boolean) {
        samples = if (alertPattern) ALERT_SAMPLES else FLAT_SAMPLES
        linePaint.color = color
        fillPaint.color = color and 0x00FFFFFF or 0x22000000
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padding = linePaint.strokeWidth
        val usableW = w - padding * 2
        val usableH = h - padding * 2
        val stepX = usableW / (samples.size - 1)

        path.reset()
        fillPath.reset()

        samples.forEachIndexed { index, raw ->
            val value = raw.coerceIn(0f, 1f)
            val x = padding + index * stepX
            val y = padding + usableH * (1f - value)
            if (index == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(padding + usableW, h)
        fillPath.close()

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(path, linePaint)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredHeight = (32 * resources.displayMetrics.density).toInt()
        val h = max(desiredHeight, suggestedMinimumHeight)
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(h, heightMeasureSpec),
        )
    }

    companion object {
        /** Patrón de baja variación (sin movimiento). */
        private val FLAT_SAMPLES = listOf(
            0.25f, 0.30f, 0.24f, 0.28f, 0.32f, 0.26f, 0.30f, 0.27f,
            0.31f, 0.25f, 0.29f, 0.28f, 0.26f, 0.30f, 0.27f, 0.29f,
        )

        /** Patrón con picos (movimiento detectado). */
        private val ALERT_SAMPLES = listOf(
            0.20f, 0.35f, 0.22f, 0.95f, 0.40f, 0.18f, 0.75f, 0.30f,
            0.25f, 0.88f, 0.45f, 0.20f, 0.65f, 0.28f, 0.22f, 0.30f,
        )
    }
}
