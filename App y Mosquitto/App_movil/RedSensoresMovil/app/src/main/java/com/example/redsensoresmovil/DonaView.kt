package com.example.redsensoresmovil

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

/**
 * Dona de la tarjeta de Luz (el <svg class="dona"> de la pagina web):
 * un aro gris de fondo, encima un arco cian con el porcentaje y el % al centro.
 * Las medidas son proporcionales a la vista (en la web el SVG mide 120 x 120,
 * el radio es 50 y el grosor 12).
 */
class DonaView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private var porcentaje: Int? = null   // null = sin datos: aro vacio y "--"
    private var gris = true               // true = tarjeta sin datos (todo en gris)

    private val colorFondo = ContextCompat.getColor(context, R.color.dona_fondo)
    private val colorCian = ContextCompat.getColor(context, R.color.cian)
    private val colorTexto = ContextCompat.getColor(context, R.color.texto)
    private val colorSuave = ContextCompat.getColor(context, R.color.suave)

    // "Pinceles": como se dibuja cada parte
    private val pincelAro = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pincelTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val caja = RectF()   // cuadro donde se dibuja el arco

    // Cambia lo que muestra la dona y la vuelve a dibujar.
    //   porcentaje: 0-100, o null para "--"
    //   gris:       true si la tarjeta esta sin datos
    fun mostrar(porcentaje: Int?, gris: Boolean) {
        this.porcentaje = porcentaje
        this.gris = gris
        invalidate()   // pide a Android que llame a onDraw otra vez
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val lado = minOf(width, height).toFloat()
        val escala = lado / 120f                 // 1 unidad del SVG en pixeles
        val grosor = 12f * escala
        val radio = 50f * escala
        val cx = width / 2f
        val cy = height / 2f

        // aro de fondo completo
        pincelAro.strokeWidth = grosor
        pincelAro.strokeCap = Paint.Cap.BUTT
        pincelAro.color = colorFondo
        canvas.drawCircle(cx, cy, radio, pincelAro)

        // arco del valor: empieza arriba (-90°) y avanza en sentido del reloj
        val p = porcentaje
        if (p != null && p > 0) {
            pincelAro.strokeCap = Paint.Cap.ROUND
            pincelAro.color = if (gris) colorSuave else colorCian
            caja.set(cx - radio, cy - radio, cx + radio, cy + radio)
            canvas.drawArc(caja, -90f, 360f * p / 100f, false, pincelAro)
        }

        // texto del centro: "48%" o "--"
        pincelTexto.textSize = 26f * escala
        pincelTexto.color = if (gris) colorSuave else colorTexto
        // drawText usa la linea base: se baja la mitad del alto del texto para centrarlo
        val centroTexto = cy - (pincelTexto.descent() + pincelTexto.ascent()) / 2f
        canvas.drawText(if (p == null) "--" else "$p%", cx, centroTexto, pincelTexto)
    }
}
