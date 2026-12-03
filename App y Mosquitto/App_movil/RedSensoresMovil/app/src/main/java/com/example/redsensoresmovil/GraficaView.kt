package com.example.redsensoresmovil

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Grafica de lineas dibujada a mano en un Canvas (sin librerias), igual que
 * dibujarGrafica() en Pagina_web/app.js.
 *
 * MainActivity llama a dibujar(...) con los datos; esta vista los guarda y
 * Android llama a onDraw cuando toca pintar (tambien al girar la pantalla).
 */
class GraficaView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    // Una linea de la grafica: sus puntos y su color
    class Linea(val puntos: List<Punto>, val color: Int)

    // Lo que se esta mostrando (lo cambia dibujar)
    private var lineas: List<Linea> = emptyList()
    private var mensaje = "Esperando datos..."
    private var pasoMs = 0L
    private var conFecha = false
    private var unidad = ""

    private val colorSuave = ContextCompat.getColor(context, R.color.suave)
    private val colorBorde = ContextCompat.getColor(context, R.color.borde)

    // dp y sp a pixeles (asi se ve del mismo tamaño en cualquier celular)
    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun sp(v: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private val pincelEtiqueta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorSuave
        typeface = Typeface.MONOSPACE
        textSize = sp(10f)
    }
    private val pincelMensaje = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorSuave
        textSize = sp(14f)
    }
    private val pincelGuia = Paint().apply {
        color = colorBorde
        strokeWidth = dp(1f)
    }
    private val pincelLinea = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        strokeJoin = Paint.Join.ROUND
    }
    private val camino = Path()

    // Cambia lo que muestra la grafica.
    //   lineas:   una o varias lineas con sus puntos y color
    //   mensaje:  texto que se muestra si no hay al menos 2 puntos en total
    //   pasoMs:   separacion normal entre puntos del historial. Si dos puntos
    //             seguidos estan a mas de 2.5 pasos, la linea se corta (hubo un
    //             hueco sin datos). En LIVE se pasa 0 = nunca cortar.
    //   conFecha: true para que las etiquetas lleven el dia (7 D y 15 D)
    //   unidad:   texto que se escribe arriba del eje Y (ej. "°C")
    fun dibujar(lineas: List<Linea>, mensaje: String, pasoMs: Long, conFecha: Boolean, unidad: String) {
        this.lineas = lineas
        this.mensaje = mensaje
        this.pasoMs = pasoMs
        this.conFecha = conFecha
        this.unidad = unidad
        invalidate()   // pide a Android que llame a onDraw otra vez
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val ancho = width.toFloat()
        val alto = height.toFloat()
        val margenInf = dp(22f)
        val margenSup = dp(20f)
        val margenDer = dp(6f)

        // todos los puntos juntos, para calcular los limites de los ejes
        val todos = lineas.flatMap { it.puntos }
        if (todos.size < 2) {
            canvas.drawText(mensaje, dp(36f), alto / 2, pincelMensaje)
            return
        }

        // rango del eje Y con un poco de aire arriba y abajo (8 % del rango, minimo 0.5)
        val minDato = todos.minOf { it.v }
        val maxDato = todos.maxOf { it.v }
        val aire = maxOf(0.5, (maxDato - minDato) * 0.08)
        val minV = minDato - aire
        val maxV = maxDato + aire
        val minT = todos.minOf { it.t }
        val maxT = todos.maxOf { it.t }

        // etiquetas del eje Y: con 1 decimal si el rango es chico (24.3 °C),
        // sin decimales si es grande (1013 hPa, 4095 de luz)
        val decimales = if (maxV - minV < 10) 1 else 0
        val valoresY = (0..3).map { i -> minV + (maxV - minV) * i / 3 }
        val etiquetasY = valoresY.map { String.format(Locale.US, "%.${decimales}f", it) }
        // el margen izquierdo se ajusta a la etiqueta mas ancha (asi "4095" cabe)
        val margenIzq = etiquetasY.maxOf { pincelEtiqueta.measureText(it) } + dp(8f)

        // de tiempo/valor a pixeles
        val duracion = if (maxT == minT) 1L else maxT - minT
        fun x(t: Long) = (margenIzq + (t - minT).toDouble() / duracion * (ancho - margenIzq - margenDer)).toFloat()
        fun y(v: Double) = (margenSup + (1 - (v - minV) / (maxV - minV)) * (alto - margenSup - margenInf)).toFloat()

        // lineas guia y etiquetas del eje Y
        for (i in 0..3) {
            val yy = y(valoresY[i])
            canvas.drawLine(margenIzq, yy, ancho - margenDer, yy, pincelGuia)
            canvas.drawText(etiquetasY[i], dp(2f), yy + dp(4f), pincelEtiqueta)
        }

        // unidad arriba del eje Y
        canvas.drawText(unidad, dp(2f), dp(11f), pincelEtiqueta)

        // etiquetas de hora (inicio a la izquierda, fin pegado a la derecha), en 12 horas.
        // La de la derecha se mide con measureText para que nunca se salga.
        val horaInicio = if (conFecha) formatoFechaHora(minT) else formatoHora(minT)
        val horaFin = if (conFecha) formatoFechaHora(maxT) else formatoHora(maxT)
        canvas.drawText(horaInicio, margenIzq, alto - dp(6f), pincelEtiqueta)
        canvas.drawText(horaFin, ancho - margenDer - pincelEtiqueta.measureText(horaFin), alto - dp(6f), pincelEtiqueta)

        // una linea por serie
        for (l in lineas) {
            if (l.puntos.size < 2) continue
            pincelLinea.color = l.color
            camino.reset()
            l.puntos.forEachIndexed { i, p ->
                // ¿hay un hueco grande desde el punto anterior? entonces no se une
                val hueco = i > 0 && pasoMs > 0 && p.t - l.puntos[i - 1].t > pasoMs * 2.5
                if (i == 0 || hueco) camino.moveTo(x(p.t), y(p.v))   // empezar tramo nuevo
                else camino.lineTo(x(p.t), y(p.v))                    // seguir la linea
            }
            canvas.drawPath(camino, pincelLinea)
        }
    }
}
