package com.example.redsensoresmovil

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Pruebas de ClienteMqtt contra un Mosquitto DE PRUEBA (otro puerto, solo en
 * 127.0.0.1). No toca el broker real. Los mensajes se publican con
 * mosquitto_pub, igual que en "Como probar sin las placas" de CLAUDE.md.
 *
 * Si la laptop no tiene mosquitto instalado, estas pruebas se saltan.
 */
class ClienteMqttTest {

    private val puerto = 18832
    private lateinit var carpeta: File
    private var broker: Process? = null
    private var cliente: ClienteMqtt? = null

    // Lo que avisa ClienteMqtt, en orden: "conectado", "desconectado" o
    // "mensaje <topic> <texto> retain=<true/false>"
    private val avisos = LinkedBlockingQueue<String>()

    @Before
    fun preparar() {
        assumeTrue("mosquitto no esta instalado", File("/usr/bin/mosquitto").exists())
        carpeta = Files.createTempDirectory("prueba_mqtt").toFile()
        File(carpeta, "mosquitto.conf").writeText(
            "listener $puerto 127.0.0.1\n" +
                "allow_anonymous true\n" +
                "log_dest file ${File(carpeta, "broker.log").absolutePath}\n" +
                "log_type all\n"
        )
        iniciarBroker()
    }

    @After
    fun limpiar() {
        cliente?.desconectar()
        detenerBroker()
    }

    private fun iniciarBroker() {
        broker = ProcessBuilder("mosquitto", "-c", File(carpeta, "mosquitto.conf").absolutePath).start()
        Thread.sleep(500)    // darle medio segundo para abrir el puerto
    }

    private fun detenerBroker() {
        broker?.destroy()
        broker?.waitFor(5, TimeUnit.SECONDS)
        broker = null
    }

    private fun publicar(topic: String, mensaje: String, retenido: Boolean = false) {
        val comando = mutableListOf("mosquitto_pub", "-h", "127.0.0.1", "-p", "$puerto", "-t", topic, "-m", mensaje)
        if (retenido) comando.add("-r")
        assertEquals(0, ProcessBuilder(comando).start().waitFor())
    }

    // Cuantas veces se ha conectado al broker un cliente con este id (segun el log)
    private fun conexionesDe(id: String): Int =
        File(carpeta, "broker.log").readLines().count { it.contains("New client connected") && it.contains(" as $id ") }

    private fun crearCliente(id: String = "prueba_movil"): ClienteMqtt {
        val c = ClienteMqtt(
            "127.0.0.1", puerto, id,
            listOf("esp32c6/#", "unor4wifi/#", "nanoesp32/#"),
            { it.run() },          // en la laptop no hay hilo principal: se ejecuta ahi mismo
            { avisos.add("conectado") },
            { avisos.add("desconectado") },
            { topic, texto, retenido -> avisos.add("mensaje $topic $texto retain=$retenido") }
        )
        cliente = c
        return c
    }

    // Espera el siguiente aviso (o null si no llega en "segundos")
    private fun siguiente(segundos: Long = 5): String? = avisos.poll(segundos, TimeUnit.SECONDS)

    @Test
    fun recibe_retenidos_y_en_vivo_con_su_flag_retain() {
        publicar("esp32c6/status", """{"estado":"online","ip":"10.42.0.x"}""", retenido = true)
        crearCliente().conectar()

        assertEquals("conectado", siguiente())
        assertEquals("""mensaje esp32c6/status {"estado":"online","ip":"10.42.0.x"} retain=true""", siguiente())

        publicar("esp32c6/dht11", """{"temp":24.3,"hum":51}""")
        assertEquals("""mensaje esp32c6/dht11 {"temp":24.3,"hum":51} retain=false""", siguiente())

        // un topic al que no estamos suscritos no llega
        publicar("otra/cosa", "{}")
        assertNull(siguiente(1))
    }

    @Test
    fun avisa_caida_y_reconecta_sin_duplicar_retenidos() {
        crearCliente().conectar()
        assertEquals("conectado", siguiente())

        detenerBroker()
        assertEquals("desconectado", siguiente())
        avisos.clear()             // cada reintento fallido avisa "desconectado" otra vez

        // el broker vuelve (sin persistence, los retenidos se perdieron: se publican de nuevo)
        iniciarBroker()
        publicar("nanoesp32/lm393", """{"ruido":true}""", retenido = true)

        // se espera "conectado" (puede haber "desconectado" de reintentos antes)
        var aviso = siguiente(10)
        while (aviso == "desconectado") aviso = siguiente(10)
        assertEquals("conectado", aviso)
        // el retenido llega UNA sola vez (nadie repite la suscripcion)
        assertEquals("""mensaje nanoesp32/lm393 {"ruido":true} retain=true""", siguiente())
        assertNull(siguiente(2))
    }

    // Como apagar el hotspot: la conexion no se cierra, simplemente deja de
    // haber respuesta. Se simula congelando el broker (kill -STOP). Solo el
    // keepalive (5 s) puede detectarlo; la web tarda ~7.5 s (5 x 1.5).
    @Test
    fun detecta_broker_congelado_por_keepalive() {
        crearCliente().conectar()
        assertEquals("conectado", siguiente())
        // la ruta de la config es unica (carpeta temporal): solo congela al broker de prueba
        val config = File(carpeta, "mosquitto.conf").absolutePath
        ProcessBuilder("pkill", "-STOP", "-f", config).start().waitFor()
        try {
            val inicio = System.currentTimeMillis()
            assertEquals("desconectado", siguiente(15))
            val segundos = (System.currentTimeMillis() - inicio) / 1000.0
            println("Caida detectada por keepalive en $segundos s")
            assertTrue("tardo $segundos s", segundos in 4.0..12.0)
        } finally {
            ProcessBuilder("pkill", "-CONT", "-f", config).start().waitFor()
        }
    }

    @Test
    fun primer_intento_sin_broker_sigue_reintentando() {
        detenerBroker()
        crearCliente().conectar()
        assertEquals("desconectado", siguiente())
        iniciarBroker()
        var aviso = siguiente(10)
        while (aviso == "desconectado") aviso = siguiente(10)
        assertEquals("conectado", aviso)
    }

    @Test
    fun desconectar_corta_avisos_y_reintentos() {
        val c = crearCliente("prueba_corte")
        c.conectar()
        assertEquals("conectado", siguiente())

        // con el broker caido (reintentando cada 2 s) la app pasa a segundo plano
        detenerBroker()
        assertEquals("desconectado", siguiente())
        c.desconectar()
        avisos.clear()

        // el broker vuelve: el cliente desconectado NO debe volver a entrar
        // (el log se acumula entre reinicios: se compara antes contra despues)
        val antes = conexionesDe("prueba_corte")
        iniciarBroker()
        Thread.sleep(5000)
        assertTrue("no debe haber avisos: $avisos", avisos.isEmpty())
        assertEquals(antes, conexionesDe("prueba_corte"))
    }

    @Test
    fun desconectar_estando_conectado_no_avisa_nada() {
        val c = crearCliente()
        c.conectar()
        assertEquals("conectado", siguiente())
        c.desconectar()
        publicar("esp32c6/dht11", """{"temp":1}""")
        assertNull(siguiente(2))
    }
}
