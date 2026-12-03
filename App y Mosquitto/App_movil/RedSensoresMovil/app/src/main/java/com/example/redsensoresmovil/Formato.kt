package com.example.redsensoresmovil

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// ===================== FUNCIONES DE FORMATO =====================
// Las mismas de Pagina_web/app.js, para que los textos se vean igual.
// Este archivo no usa nada de Android: se puede probar en la laptop
// (app/src/test/.../FormatoTest.kt).

// Numero con 1 decimal: 24.299999 -> "24.3". Locale.US para que el punto
// decimal sea "." y no "," (depende del idioma del celular).
fun conUnDecimal(v: Double): String = String.format(Locale.US, "%.1f", v)

// Numero con 1 decimal y signo: 1.34 -> "+1.3", -0.4 -> "−0.4", 0.02 -> "0.0".
// Se usa el signo menos tipografico "−" (U+2212), del mismo ancho que el "+".
fun conSigno(v: Double): String {
    val redondeado = Math.round(v * 10) / 10.0     // evita que -0.04 salga "-0.0"
    return when {
        redondeado > 0 -> "+" + conUnDecimal(redondeado)
        redondeado < 0 -> "−" + conUnDecimal(-redondeado)
        else -> "0.0"
    }
}

// Numero como lo escribe JavaScript: sin ".0" si es entero.
// 120.0 -> "120", 120.5 -> "120.5" (para distancia, energia y luz cruda)
fun numeroComoTexto(v: Double): String =
    if (v == Math.floor(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()

// IP con su etiqueta: "IP: 10.42.0.x" o "IP: --" si aun no hay
fun formatoIp(ip: String?): String = "IP: " + if (ip.isNullOrEmpty()) "--" else ip

// Hora en formato de 12 horas, ej. "4:46:18 p.m." o "10:05:03 a.m.".
// Se usa en toda la app (bitacora, tarjetas y grafica) para que sea igual.
//   ms: milisegundos desde 1970 (System.currentTimeMillis()); por defecto, ahora
fun formatoHora(ms: Long = System.currentTimeMillis()): String {
    val c = Calendar.getInstance()          // zona horaria del celular
    c.timeInMillis = ms
    val h24 = c.get(Calendar.HOUR_OF_DAY)
    val h12 = if (h24 % 12 == 0) 12 else h24 % 12   // 0 -> 12, 13 -> 1
    val ampm = if (h24 < 12) "a.m." else "p.m."
    return String.format(
        Locale.US, "%d:%02d:%02d %s",
        h12, c.get(Calendar.MINUTE), c.get(Calendar.SECOND), ampm
    )
}

private val MESES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sept", "oct", "nov", "dic")

// Dia y hora en 12 horas, ej. "23 nov, 4:00 p.m." (para los rangos de 7 D y 15 D,
// donde la hora sola no dice de que dia es)
fun formatoFechaHora(ms: Long): String {
    val c = Calendar.getInstance()
    c.timeInMillis = ms
    val h24 = c.get(Calendar.HOUR_OF_DAY)
    val h12 = if (h24 % 12 == 0) 12 else h24 % 12
    val ampm = if (h24 < 12) "a.m." else "p.m."
    return String.format(
        Locale.US, "%d %s, %d:%02d %s",
        c.get(Calendar.DAY_OF_MONTH), MESES[c.get(Calendar.MONTH)], h12, c.get(Calendar.MINUTE), ampm
    )
}

// ===================== FECHAS ISO (para la API) =====================

// Fecha en formato ISO y en UTC, como toISOString() de JavaScript:
// "2026-11-30T06:00:00.000Z". Es el p_desde que se manda a /rpc/historial.
fun fechaIso(ms: Long): String {
    val formato = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
    formato.timeZone = TimeZone.getTimeZone("UTC")
    return formato.format(Date(ms))
}

// Partes de una fecha ISO, ej. "2026-11-30T06:00:00+00:00" o "2026-11-30T06:00:00.5Z":
//   año-mes-dia T hora:min:seg (.fraccion opcional) (zona opcional: Z, +06, +06:00, -0600)
private val PATRON_ISO = Regex(
    """^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?(Z|[+-]\d{2}(?::?\d{2})?)?$"""
)

// Lee una fecha ISO (el campo "instante" de la API) y la convierte a
// milisegundos, como Date.parse() en app.js. Regresa null si el texto no es
// una fecha valida. Sin zona horaria se toma la hora local (igual que JavaScript).
fun leerFechaIso(texto: String): Long? {
    val m = PATRON_ISO.matchEntire(texto.trim()) ?: return null
    val g = m.groupValues      // g[1] = año, g[2] = mes, ... g[8] = zona

    val zona = g[8]
    val c = Calendar.getInstance(if (zona.isEmpty()) TimeZone.getDefault() else TimeZone.getTimeZone("UTC"))
    c.clear()
    c.isLenient = false        // "2026-13-45" es un error, no "febrero del otro año"
    c.set(g[1].toInt(), g[2].toInt() - 1, g[3].toInt(), g[4].toInt(), g[5].toInt(), g[6].toInt())
    // fraccion de segundo: solo los milisegundos (3 primeros digitos)
    c.set(Calendar.MILLISECOND, (g[7] + "000").substring(0, 3).toInt())

    val ms = try {
        c.timeInMillis
    } catch (e: IllegalArgumentException) {
        return null            // fecha imposible (mes 13, hora 25, ...)
    }

    // sin zona (hora local) o "Z" (ya es UTC): no hay que ajustar nada
    if (zona.isEmpty() || zona == "Z") return ms

    // la hora venia en otra zona: "+06:00" quiere decir 6 h ADELANTE de UTC,
    // asi que para llegar a UTC hay que restarlas
    val signo = if (zona[0] == '-') -1 else 1
    val digitos = zona.substring(1).replace(":", "")      // "06", "0600"
    val horas = digitos.substring(0, 2).toInt()
    val minutos = if (digitos.length >= 4) digitos.substring(2, 4).toInt() else 0
    return ms - signo * (horas * 60 + minutos) * 60_000L
}
