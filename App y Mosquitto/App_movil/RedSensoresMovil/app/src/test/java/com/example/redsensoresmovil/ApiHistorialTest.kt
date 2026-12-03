package com.example.redsensoresmovil

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Pruebas de ApiHistorial contra un servidor HTTP falso que corre en la
 * laptop (imita a PostgREST). No necesita PostgreSQL ni PostgREST.
 */
class ApiHistorialTest {

    private lateinit var servidor: HttpServer
    private var ultimaConsulta = ""          // lo que pidio la app (despues del "?")
    private var respuesta = "[]"             // lo que contesta el servidor falso
    private var codigo = 200
    private var esperaAntesMs = 0L           // para simular una API lenta

    @Before
    fun levantarServidor() {
        servidor = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)   // puerto 0 = uno libre
        servidor.createContext("/rpc/historial") { intercambio ->
            ultimaConsulta = intercambio.requestURI.rawQuery
            Thread.sleep(esperaAntesMs)
            val bytes = respuesta.toByteArray()
            intercambio.sendResponseHeaders(codigo, bytes.size.toLong())
            intercambio.responseBody.use { it.write(bytes) }
        }
        servidor.executor = null
        servidor.start()
    }

    @After
    fun bajarServidor() {
        servidor.stop(0)
    }

    private fun api(esperaMs: Int = 2000) =
        ApiHistorial("http://127.0.0.1:${servidor.address.port}", esperaMs) { it.run() }

    @Test
    fun manda_los_mismos_parametros_que_app_js() {
        api().pedirSerie("esp32c6/dht11", "temp", "2026-11-30T06:00:00.000Z", "30 seconds")
        assertEquals(
            "p_topic=esp32c6%2Fdht11&p_campo=temp&p_desde=2026-11-30T06%3A00%3A00.000Z&p_paso=30%20seconds",
            ultimaConsulta
        )
    }

    @Test
    fun convierte_filas_y_salta_las_invalidas() {
        respuesta = """[
            {"instante": "2026-11-30T06:00:00+00:00", "valor": 24.3},
            {"instante": "2026-11-30T06:00:30+00:00", "valor": "24.5"},
            {"instante": "no es fecha", "valor": 24.6},
            {"instante": "2026-11-30T06:01:30+00:00", "valor": null},
            5,
            {"instante": "2026-11-30T06:02:00+00:00", "valor": 25}
        ]"""
        val puntos = api().pedirSerie("esp32c6/dht11", "temp", "x", "30 seconds")
        assertEquals(2, puntos.size)
        assertEquals(24.3, puntos[0].v, 0.0)
        assertEquals(25.0, puntos[1].v, 0.0)
        assertEquals(leerFechaIso("2026-11-30T06:02:00Z"), puntos[1].t)
    }

    @Test
    fun respuesta_que_no_es_lista_da_vacio() {
        respuesta = """{"message": "error"}"""
        assertTrue(api().pedirSerie("a/b", "c", "x", "1 hour").isEmpty())
    }

    @Test
    fun error_http_da_vacio() {
        codigo = 404
        respuesta = """{"message": "not found"}"""
        assertTrue(api().pedirSerie("a/b", "c", "x", "1 hour").isEmpty())
    }

    @Test
    fun api_lenta_da_vacio() {
        esperaAntesMs = 1500
        assertTrue(api(esperaMs = 300).pedirSerie("a/b", "c", "x", "1 hour").isEmpty())
    }

    @Test
    fun api_apagada_da_vacio() {
        val puerto = servidor.address.port
        servidor.stop(0)
        val apagada = ApiHistorial("http://127.0.0.1:$puerto", 1000) { it.run() }
        assertTrue(apagada.pedirSerie("a/b", "c", "x", "1 hour").isEmpty())
        levantarServidor()   // para que @After tenga algo que detener
    }

    @Test
    fun pedirSeries_regresa_una_lista_por_serie_en_orden() {
        respuesta = """[{"instante": "2026-11-30T06:00:00Z", "valor": 1}, {"instante": "2026-11-30T06:00:30Z", "valor": 2}]"""
        val listo = CountDownLatch(1)
        var resultado: List<List<Punto>> = emptyList()
        api().pedirSeries(listOf("esp32c6/dht11" to "temp", "esp32c6/bmp180" to "temp"), "x", "30 seconds") {
            resultado = it
            listo.countDown()
        }
        assertTrue(listo.await(5, TimeUnit.SECONDS))
        assertEquals(2, resultado.size)
        assertEquals(2, resultado[0].size)
        assertEquals(2, resultado[1].size)
    }
}
