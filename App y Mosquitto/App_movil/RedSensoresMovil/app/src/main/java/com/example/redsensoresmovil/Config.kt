package com.example.redsensoresmovil

// ===================== CONFIGURACION =====================
// Los mismos valores y tablas que Pagina_web/app.js. Si cambias algo alla
// (un sensor de la grafica, un rango, un nodo), cambialo tambien aqui.

// ---- Broker MQTT (TCP puro, sin WebSocket) ----
const val BROKER_HOST = "10.42.0.1"
const val BROKER_PUERTO = 1883
const val CLIENT_ID = "app_movil"
const val KEEPALIVE_S = 5         // cada 5 s se comprueba que el broker siga vivo
const val RECONEXION_S = 2L       // si se cae, se reintenta cada 2 s

// Solo es texto para la pastilla y la bitacora
const val DIRECCION_BROKER = "mqtt://$BROKER_HOST:$BROKER_PUERTO"
const val TIPO_CONEXION = "TCP 1883"

// ---- API de historial (PostgREST en la laptop) ----
const val API_URL = "http://10.42.0.1:3000"
const val TIEMPO_ESPERA_API_MS = 8000   // si la API no contesta en 8 s, se da por fallida

// ---- Sensores ----
// Valor maximo del ADC del LDR (12 bits en el ESP32-C6 = 4095).
// Si la dona se ve invertida (mas luz = menos %), cambia INVERTIR_LDR a true.
const val LDR_MAX = 4095.0
const val INVERTIR_LDR = false

const val MAX_PUNTOS = 60       // puntos que guarda la grafica LIVE
const val MAX_EVENTOS = 50      // eventos que guarda la bitacora

// El LM393 rebota: en la bitacora solo se anota "Ruido detectado" si pasaron
// al menos estos milisegundos desde el ultimo evento de ruido.
const val ESPERA_RUIDO_MS = 5000L

// ---- Rangos de los botones de la grafica ----
//   horas:  cuanto tiempo hacia atras se pide
//   paso:   intervalo de PostgreSQL para promediar (p_paso de /rpc/historial)
//   pasoMs: el mismo intervalo en milisegundos (para detectar huecos sin datos)
class Rango(val horas: Int, val paso: String, val pasoMs: Long)

// linkedMapOf conserva el orden: asi salen los botones de izquierda a derecha
val RANGOS = linkedMapOf(
    "15D" to Rango(360, "1 hour", 60 * 60 * 1000L),
    "7D" to Rango(168, "30 minutes", 30 * 60 * 1000L),
    "1D" to Rango(24, "5 minutes", 5 * 60 * 1000L),
    "1H" to Rango(1, "30 seconds", 30 * 1000L)
)
// texto de cada boton ("LIVE" no esta en RANGOS: son los datos en vivo por MQTT)
val BOTONES_RANGO = listOf("15D" to "15 D", "7D" to "7 D", "1D" to "1 D", "1H" to "1 H", "LIVE" to "LIVE")

// ---- Sensores que se pueden ver en la grafica ----
//   topic, campo: de donde sale el dato (MQTT en LIVE, /rpc/historial en historial)
//   color, etiqueta: color de la linea y texto de la leyenda
//   min, max (opcionales): en LIVE se ignoran los valores fuera de ese rango
// Los colores se escriben como 0xAARRGGBB (AA = FF, opaco); son los de estilo.css.
class Serie(
    val topic: String,
    val campo: String,
    val color: Int,
    val etiqueta: String,
    val min: Double? = null,
    val max: Double? = null
)

class SensorGrafica(val nombre: String, val unidad: String, val series: List<Serie>)

private const val CIAN = 0xFF22C1C3.toInt()
private const val AMBAR = 0xFFF0B542.toInt()
private const val VERDE = 0xFF2ECC71.toInt()

val SENSORES_GRAFICA = linkedMapOf(
    "temperatura" to SensorGrafica(
        "Temperatura", "°C", listOf(
            Serie("esp32c6/dht11", "temp", CIAN, "DHT11"),
            Serie("esp32c6/bmp180", "temp", AMBAR, "BMP180")
        )
    ),
    "humedad" to SensorGrafica(
        "Humedad", "%", listOf(
            Serie("esp32c6/dht11", "hum", CIAN, "DHT11", min = 0.0, max = 100.0)
        )
    ),
    "presion" to SensorGrafica(
        "Presión", "hPa", listOf(
            Serie("esp32c6/bmp180", "presion", AMBAR, "BMP180")
        )
    ),
    "luz" to SensorGrafica(
        "Luz", "ADC (0–4095)", listOf(
            Serie("esp32c6/ldr", "luz", AMBAR, "LDR", min = 0.0, max = LDR_MAX)
        )
    ),
    "radarDistancia" to SensorGrafica(
        "Radar · distancia", "cm", listOf(
            Serie("unor4wifi/radar", "distancia", CIAN, "LD2410C", min = 0.0)
        )
    ),
    "radarEnergia" to SensorGrafica(
        "Radar · energía", "(0–100)", listOf(
            Serie("unor4wifi/radar", "energia", VERDE, "LD2410C", min = 0.0, max = 100.0)
        )
    )
)
const val SENSOR_INICIAL = "temperatura"

// ---- Nodos de la red ----
// Cada nodo se muestra con el nombre de su placa. El cluster lo definimos
// aqui (los topics no lo llevan).
class Nodo(val placa: String, val cluster: String)

val NODOS = linkedMapOf(
    "unor4wifi" to Nodo("UNO R4 WiFi", "Presencia"),
    "nanoesp32" to Nodo("Nano ESP32", "Presencia"),
    "esp32c6" to Nodo("ESP32-C6", "Ambiente")
)

// Valores validos del campo "tipo" del radar (cualquier otro se muestra como "—")
val TIPOS_RADAR = listOf("movimiento", "quieto", "ninguno")

// Tarjetas de presencia de cada nodo. Las del ESP32-C6 (ambiente) se manejan
// aparte en limpiarAmbiente().
val TARJETAS_PRESENCIA = mapOf(
    "unor4wifi" to listOf("pir", "radar"),
    "nanoesp32" to listOf("vibracion", "ruido")
)
