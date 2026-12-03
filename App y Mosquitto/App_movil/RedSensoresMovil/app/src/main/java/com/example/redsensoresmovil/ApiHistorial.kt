package com.example.redsensoresmovil

import android.util.Log
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// Un punto de la grafica: t = milisegundos desde 1970, v = valor
data class Punto(val t: Long, val v: Double)

/**
 * Pide el historial a PostgREST (GET /rpc/historial), igual que pedirSerie()
 * y mostrarHistorial() de Pagina_web/app.js.
 *
 * Las peticiones HTTP NO pueden ir en el hilo principal (Android lo prohibe
 * y la pantalla se congelaria). Por eso corren en "hilos", un grupo de hilos
 * de fondo, y el resultado se entrega con "enHiloPrincipal".
 */
class ApiHistorial(
    private val urlBase: String,
    private val esperaMs: Int,
    private val enHiloPrincipal: (Runnable) -> Unit
) {
    // grupo de hilos de fondo: crea los que hagan falta y reusa los libres
    private val hilos: ExecutorService = Executors.newCachedThreadPool()

    // Pide varias series a la vez (como Promise.all en app.js) y, cuando
    // terminan TODAS, llama a "listo" en el hilo principal con una lista de
    // puntos por serie, en el mismo orden que "pedidos".
    //   pedidos:  lista de (topic, campo), ej. ("esp32c6/dht11", "temp")
    //   desdeIso: fecha de inicio, ej. "2026-11-30T06:00:00.000Z"
    //   paso:     intervalo para promediar, ej. "30 seconds"
    fun pedirSeries(
        pedidos: List<Pair<String, String>>,
        desdeIso: String,
        paso: String,
        listo: (List<List<Punto>>) -> Unit
    ) {
        hilos.execute {
            // cada serie en su propio hilo, todas al mismo tiempo
            val futuros = pedidos.map { (topic, campo) ->
                hilos.submit(Callable { pedirSerie(topic, campo, desdeIso, paso) })
            }
            val resultados = futuros.map { it.get() }   // espera a que terminen todas
            enHiloPrincipal(Runnable { listo(resultados) })
        }
    }

    // Pide UNA serie y la convierte a puntos. Bloquea el hilo mientras espera,
    // por eso solo se llama desde los hilos de fondo.
    // NUNCA lanza error: si la API no responde, tarda demasiado o manda algo
    // raro, lo anota en el Logcat y regresa una lista vacia para que la
    // grafica no se rompa.
    fun pedirSerie(topic: String, campo: String, desdeIso: String, paso: String): List<Punto> {
        val url = urlBase + "/rpc/historial" +
            "?p_topic=" + codificar(topic) +
            "&p_campo=" + codificar(campo) +
            "&p_desde=" + codificar(desdeIso) +
            "&p_paso=" + codificar(paso)

        var conexion: HttpURLConnection? = null
        try {
            conexion = URL(url).openConnection() as HttpURLConnection
            // tiempo maximo para conectar y para esperar la respuesta
            conexion.connectTimeout = esperaMs
            conexion.readTimeout = esperaMs

            val codigo = conexion.responseCode
            if (codigo != 200) throw IOException("HTTP $codigo")
            val cuerpo = conexion.inputStream.bufferedReader().use { it.readText() }

            // [{ "instante": "...", "valor": 24.3 }, ...]
            // Si no es una lista, JSONArray lanza un error (lo atrapa el catch)
            val filas = JSONArray(cuerpo)
            val puntos = ArrayList<Punto>()
            for (i in 0 until filas.length()) {
                val fila = filas.optJSONObject(i) ?: continue           // no era {...}
                val instante = texto(fila, "instante") ?: continue      // no es texto
                val t = leerFechaIso(instante) ?: continue              // no es fecha
                val v = numero(fila, "valor") ?: continue               // no es numero
                puntos.add(Punto(t, v))
            }
            return puntos
        } catch (e: Exception) {
            Log.w("ApiHistorial", "Historial de $topic ($campo): ${e.message}")
            return emptyList()
        } finally {
            conexion?.disconnect()
        }
    }

    // Detiene los hilos de fondo (al cerrar la app)
    fun cerrar() {
        hilos.shutdownNow()
    }

    // Igual que encodeURIComponent: URLEncoder cambia el espacio por "+",
    // y aqui lo dejamos como "%20" ("30 seconds" -> "30%20seconds")
    private fun codificar(valor: String): String =
        URLEncoder.encode(valor, "UTF-8").replace("+", "%20")
}
