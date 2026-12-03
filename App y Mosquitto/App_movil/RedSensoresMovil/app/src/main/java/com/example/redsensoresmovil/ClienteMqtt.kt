package com.example.redsensoresmovil

import com.hivemq.client.mqtt.MqttClient
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Conexion MQTT por TCP con el cliente HiveMQ (MQTT 3.1.1, como los nodos).
 *
 * Hace lo mismo que mqtt.connect(...) en Pagina_web/app.js:
 *   - keepalive de 5 s y reconexion automatica cada 2 s
 *   - se suscribe a "<placa>/#" en cada conexion (evento "connect")
 *   - avisa conexion, desconexion y cada mensaje (topic, texto, retain)
 *
 * La reconexion la hace esta clase con un temporizador ("reintentos") y no la
 * de HiveMQ: asi desconectar() puede cancelar un reintento pendiente. Con la
 * de HiveMQ, un reintento que ya estaba programado volvia a entrar al broker
 * despues de desconectar() y, como el clientId es fijo ("app_movil"), sacaba
 * del broker a la conexion nueva.
 *
 * HiveMQ trabaja en sus propios hilos de red (nunca en el hilo principal).
 * Sus avisos llegan en esos hilos, asi que esta clase los pasa por
 * "enHiloPrincipal" antes de llamar a los callbacks: la Activity solo toca la
 * pantalla desde el hilo principal. (En las pruebas de la laptop se pasa una
 * funcion que los ejecuta ahi mismo.)
 *
 * Un objeto ClienteMqtt sirve para UNA sesion de uso: conectar() una vez y
 * desconectar() una vez. Para volver a conectar se crea otro.
 */
class ClienteMqtt(
    host: String,
    puerto: Int,
    clientId: String,
    private val topics: List<String>,
    private val enHiloPrincipal: (Runnable) -> Unit,
    private val alConectar: () -> Unit,
    private val alDesconectar: () -> Unit,
    private val alMensaje: (topic: String, texto: String, retenido: Boolean) -> Unit
) {
    // false despues de desconectar(): a partir de ahi se ignora cualquier aviso
    // y no se reintenta. @Volatile porque lo leen los hilos de HiveMQ y del
    // temporizador, y lo escribe el hilo principal.
    @Volatile
    private var activo = true

    // Temporizador de los reintentos (un hilo de fondo que espera 2 s)
    private val reintentos: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()

    private val cliente: Mqtt3AsyncClient = MqttClient.builder()
        .useMqttVersion3()
        .identifier(clientId)
        // a donde conectarse, y cuanto esperar como maximo en cada intento
        // (por defecto HiveMQ espera 10 s para abrir el socket y 60 s la
        // respuesta del broker; con 5 s se reintenta antes si el intento se
        // fue por la red equivocada, ver RedWifi.kt)
        .transportConfig()
            .serverHost(host)
            .serverPort(puerto)
            .socketConnectTimeout(5, TimeUnit.SECONDS)
            .mqttConnectTimeout(5, TimeUnit.SECONDS)
            .applyTransportConfig()
        .addConnectedListener {
            if (!activo) {
                // un intento que ya iba en camino cuando pedimos desconectar:
                // se cierra y no se avisa nada
                cliente.disconnect()
                return@addConnectedListener
            }
            suscribirse()
            avisar { alConectar() }
        }
        // HiveMQ llama esto cuando se pierde la conexion (por ejemplo, el
        // keepalive no tuvo respuesta) y tambien cuando falla un intento
        .addDisconnectedListener {
            if (!activo) return@addDisconnectedListener   // nos fuimos a proposito
            avisar { alDesconectar() }
            programarReintento()
        }
        .buildAsync()

    // Empieza a conectarse. No espera: el resultado llega por alConectar /
    // alDesconectar. Si el broker no esta, se sigue reintentando cada 2 s.
    fun conectar() {
        if (!activo) return
        cliente.connectWith()
            .keepAlive(KEEPALIVE_S)
            .cleanSession(true)   // cada conexion empieza de cero (nos suscribimos otra vez)
            .send()
    }

    // Cierra la conexion y cancela los reintentos. Despues ya no llega ningun aviso.
    fun desconectar() {
        activo = false
        reintentos.shutdownNow()   // cancela el reintento que estuviera esperando
        // Si estaba conectado, se cierra. Si no habia conexion, HiveMQ responde
        // con un error que no importa (por eso no se revisa el resultado).
        cliente.disconnect()
    }

    // Vuelve a llamar a conectar() dentro de 2 s
    private fun programarReintento() {
        try {
            reintentos.schedule({ conectar() }, RECONEXION_S, TimeUnit.SECONDS)
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            // desconectar() ya detuvo el temporizador: no hay que reintentar
        }
    }

    // Una suscripcion por placa, con QoS 0 (igual que la pagina web).
    // Cada suscripcion lleva su "callback": la funcion que recibe sus mensajes.
    // Como cleanSession = true, al reconectar HiveMQ olvida las suscripciones
    // viejas (y sus callbacks) y aqui se crean otra vez: no hay duplicados.
    private fun suscribirse() {
        for (topic in topics) {
            cliente.subscribeWith()
                .topicFilter(topic)
                .qos(MqttQos.AT_MOST_ONCE)
                .callback { publicacion -> recibir(publicacion) }
                .send()
        }
    }

    // El payload llega como bytes: se convierte a texto (UTF-8).
    // isRetain = true si es un valor guardado por el broker (viejo).
    private fun recibir(publicacion: Mqtt3Publish) {
        val topic = publicacion.topic.toString()
        val texto = String(publicacion.payloadAsBytes, Charsets.UTF_8)
        val retenido = publicacion.isRetain
        avisar { alMensaje(topic, texto, retenido) }
    }

    // Pasa un aviso al hilo principal, solo si seguimos activos.
    // Se revisa dos veces: aqui (hilo de HiveMQ) y otra vez ya en el hilo
    // principal, por si desconectar() ocurrio mientras el aviso esperaba turno.
    private fun avisar(accion: () -> Unit) {
        if (!activo) return
        enHiloPrincipal(Runnable { if (activo) accion() })
    }
}
