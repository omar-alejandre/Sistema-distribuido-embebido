package com.example.redsensoresmovil

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.ceil

/**
 * Pantalla principal: hace lo mismo que Pagina_web/app.js.
 * Las secciones de este archivo siguen el mismo orden que app.js, con los
 * mismos nombres de funcion, para que sea facil compararlos.
 *
 * Hilos:
 *   - MQTT (ClienteMqtt) y HTTP (ApiHistorial) trabajan en hilos de fondo.
 *   - Todo lo que hay aqui corre en el hilo principal: esas clases nos
 *     entregan sus avisos con hiloPrincipal.post(...).
 *
 * Ciclo de vida:
 *   - onStart (la app se ve en pantalla): se conecta al broker.
 *   - onStop (se cierra o pasa a segundo plano): se desconecta.
 */
class MainActivity : AppCompatActivity() {

    // ===================== ESTADO EN MEMORIA =====================

    // idNodo -> "online" | "offline" | "desconocido" (sin broker no sabemos); sin clave = sin datos
    private val estadoNodo = HashMap<String, String>()
    private val ipNodo = HashMap<String, String>()          // idNodo -> "10.42.0.x"
    private val ultimoPresencia = HashMap<String, Boolean>() // "unor4wifi/pir" -> true/false (para detectar cambios)
    private val ultimoEvento = HashMap<String, Long>()      // "nanoesp32/lm393" -> hora (ms) del ultimo evento anotado
    private var nivelConfianza: String? = null

    private var brokerConectado = false   // true mientras hay conexion con el broker
    private var primeraConexion = true    // para no anotar "restablecida" la primera vez

    private var ultimaTempDht: Double? = null   // ultima temperatura valida del DHT11 (null = no hay)
    private var ultimaTempBmp: Double? = null   // ultima temperatura valida del BMP180 (null = no hay)

    // Puntos en vivo de la grafica, uno por cada "topic|campo" de SENSORES_GRAFICA.
    // Se llenan siempre, aunque en pantalla se este viendo otro sensor u otro rango.
    private val seriesLive = HashMap<String, ArrayList<Punto>>()

    // Lo que el usuario eligio arriba de la grafica
    private var rangoActual = "LIVE"             // "LIVE", "1H", "1D", "7D" o "15D"
    private var sensorActual = SENSOR_INICIAL    // una clave de SENSORES_GRAFICA

    // ===================== CONEXIONES =====================

    // Handler del hilo principal: hiloPrincipal.post { ... } ejecuta ese codigo en el hilo principal
    private val hiloPrincipal = Handler(Looper.getMainLooper())
    private var mqtt: ClienteMqtt? = null        // existe solo mientras la app esta en pantalla
    private lateinit var api: ApiHistorial
    private lateinit var redWifi: RedWifi

    // ===================== VISTAS =====================

    private lateinit var pildora: View
    private lateinit var pildoraPunto: View
    private lateinit var textoBroker: TextView

    private lateinit var tempDht: TextView
    private lateinit var tempBmp: TextView
    private lateinit var tempDiferencia: TextView
    private lateinit var humedad: TextView
    private lateinit var presion: TextView
    private lateinit var luzCrudo: TextView
    private lateinit var dona: DonaView

    // Una tarjeta de ambiente: su aviso "Sin datos" y el valor que pasa a gris.
    // (equivale a la clase .sin-datos de estilo.css)
    private inner class TarjetaAmbiente(val aviso: View, val valor: TextView?) {
        var gris = true
        fun ponerGris(si: Boolean) {
            gris = si
            aviso.visibility = if (si) View.VISIBLE else View.GONE
            valor?.setTextColor(color(if (si) R.color.suave else R.color.texto))
        }
    }
    // claves: "temp", "hum", "presion", "luz"
    private val ambiente = HashMap<String, TarjetaAmbiente>()

    // Una tarjeta de presencia (layout tarjeta_presencia.xml)
    private inner class TarjetaPresencia(val raiz: View) {
        val valor: TextView = raiz.findViewById(R.id.valor)
        val detalle: TextView = raiz.findViewById(R.id.detalle)
        val crudo: TextView = raiz.findViewById(R.id.crudo)
        val hora: TextView = raiz.findViewById(R.id.hora)
    }
    // claves: "pir", "radar", "vibracion", "ruido"
    private val presencia = HashMap<String, TarjetaPresencia>()

    private lateinit var radarUart: TextView
    private lateinit var radarPin: TextView
    private lateinit var radarDistancia: TextView
    private lateinit var radarEnergia: TextView
    private lateinit var radarTipo: TextView

    // Una fila de "Estado de los nodos" (layout item_nodo.xml)
    private class VistaNodo(val caja: View, val detalle: TextView, val punto: View, val estado: TextView)
    private val vistasNodo = HashMap<String, VistaNodo>()

    private lateinit var tarjetaConfianza: View
    private lateinit var confianzaNivel: TextView
    private lateinit var confianzaTexto: TextView
    private lateinit var confianzaPie: TextView

    private lateinit var bitacoraScroll: NestedScrollView
    private lateinit var bitacora: LinearLayout

    private lateinit var grafica: GraficaView
    private lateinit var tituloGrafica: TextView
    private lateinit var leyenda: LinearLayout
    private val botonesRango = LinkedHashMap<String, TextView>()
    private val botonesSensor = LinkedHashMap<String, TextView>()

    // ===================== INICIO =====================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // La app se dibuja detras de la barra de estado; iconos claros (fondo oscuro)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContentView(R.layout.activity_main)
        // relleno para que nada quede debajo de la barra de estado o de navegacion
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val barras = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(barras.left, barras.top, barras.right, barras.bottom)
            insets
        }

        api = ApiHistorial(API_URL, TIEMPO_ESPERA_API_MS) { hiloPrincipal.post(it) }
        redWifi = RedWifi(this)

        // ---- cabecera ----
        pildora = findViewById(R.id.pildora)
        pildoraPunto = findViewById(R.id.pildoraPunto)
        textoBroker = findViewById(R.id.textoBroker)

        // ---- ambiente ----
        tempDht = findViewById(R.id.tempDht)
        tempBmp = findViewById(R.id.tempBmp)
        tempDiferencia = findViewById(R.id.tempDiferencia)
        humedad = findViewById(R.id.humedad)
        presion = findViewById(R.id.presion)
        luzCrudo = findViewById(R.id.luzCrudo)
        dona = findViewById(R.id.dona)
        ambiente["temp"] = TarjetaAmbiente(findViewById(R.id.avisoTemp), tempDht)
        ambiente["hum"] = TarjetaAmbiente(findViewById(R.id.avisoHum), humedad)
        ambiente["presion"] = TarjetaAmbiente(findViewById(R.id.avisoPresion), presion)
        ambiente["luz"] = TarjetaAmbiente(findViewById(R.id.avisoLuz), null)   // la dona se pinta aparte

        // ---- presencia: las 4 tarjetas usan el mismo layout ----
        prepararPresencia("pir", R.id.tarjetaPir, "PIR · UNO R4 WiFi", "unor4wifi/pir", conCrudo = false, esRadar = false)
        prepararPresencia("radar", R.id.tarjetaRadar, "Radar LD2410C · UNO R4 WiFi", "unor4wifi/radar", conCrudo = false, esRadar = true)
        prepararPresencia("vibracion", R.id.tarjetaVibracion, "Vibración KY-002 · Nano ESP32", "nanoesp32/ky002", conCrudo = true, esRadar = false)
        prepararPresencia("ruido", R.id.tarjetaRuido, "Micrófono LM393 · Nano ESP32", "nanoesp32/lm393", conCrudo = true, esRadar = false)
        val raizRadar = findViewById<View>(R.id.tarjetaRadar)
        radarUart = raizRadar.findViewById(R.id.radarUart)
        radarPin = raizRadar.findViewById(R.id.radarPin)
        radarDistancia = raizRadar.findViewById(R.id.radarDistancia)
        radarEnergia = raizRadar.findViewById(R.id.radarEnergia)
        radarTipo = raizRadar.findViewById(R.id.radarTipo)

        // ---- lista de nodos (se crea una vez) ----
        val listaNodos = findViewById<LinearLayout>(R.id.listaNodos)
        for ((id, nodo) in NODOS) {
            val fila = layoutInflater.inflate(R.layout.item_nodo, listaNodos, false)
            fila.findViewById<TextView>(R.id.nombre).text = nodo.placa
            listaNodos.addView(fila)
            vistasNodo[id] = VistaNodo(
                fila, fila.findViewById(R.id.detalle),
                fila.findViewById(R.id.estadoPunto), fila.findViewById(R.id.estadoTexto)
            )
            pintarNodo(id)
        }

        // ---- confianza y bitacora ----
        tarjetaConfianza = findViewById(R.id.tarjetaConfianza)
        confianzaNivel = findViewById(R.id.confianzaNivel)
        confianzaTexto = findViewById(R.id.confianzaTexto)
        confianzaPie = findViewById(R.id.confianzaPie)
        bitacoraScroll = findViewById(R.id.bitacoraScroll)
        bitacora = findViewById(R.id.bitacora)

        // ---- grafica: botones de rango y selector de sensor ----
        grafica = findViewById(R.id.grafica)
        tituloGrafica = findViewById(R.id.tituloGrafica)
        leyenda = findViewById(R.id.leyenda)
        crearBotonesRango()
        crearSelectorSensor()

        // estado inicial de la grafica: sensor por defecto (crea titulo y leyenda) en LIVE
        pintarBotonesRango()
        elegirSensor(SENSOR_INICIAL)
    }

    // La app aparece en pantalla (al abrirla o al volver de segundo plano): conectar
    override fun onStart() {
        super.onStart()
        redWifi.empezar()      // usar el WiFi del hotspot aunque no tenga internet
        prepararConexion()
        mqtt = ClienteMqtt(
            BROKER_HOST, BROKER_PUERTO, CLIENT_ID,
            NODOS.keys.map { "$it/#" },             // esp32c6/#, unor4wifi/#, nanoesp32/#
            { hiloPrincipal.post(it) },             // los avisos llegan al hilo principal
            ::alConectar, ::perderConexion, ::procesarMensaje
        )
        mqtt?.conectar()
    }

    // La app se cierra o pasa a segundo plano: desconectar
    override fun onStop() {
        mqtt?.desconectar()    // cierra la conexion y deja de reintentar
        mqtt = null
        redWifi.terminar()
        super.onStop()
    }

    override fun onDestroy() {
        api.cerrar()           // detiene los hilos del historial
        super.onDestroy()
    }

    // ===================== UTILIDADES DE PANTALLA =====================

    private fun color(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    // Cambia el fondo de una vista sin perder su relleno (padding)
    private fun cambiarFondo(vista: View, fondo: Drawable?) {
        val izq = vista.paddingLeft
        val arr = vista.paddingTop
        val der = vista.paddingRight
        val aba = vista.paddingBottom
        vista.background = fondo
        vista.setPadding(izq, arr, der, aba)
    }

    private fun cambiarFondo(vista: View, idFondo: Int) =
        cambiarFondo(vista, ContextCompat.getDrawable(this, idFondo))

    // Texto con una parte de otro color, ej. "BMP180: " (gris) + "24.3" (normal) + " °C" (gris).
    // Equivale a ".extras span { color: var(--texto) }". Si gris = true, todo queda gris.
    private fun lineaConValor(antes: String, valor: String, despues: String, gris: Boolean): CharSequence {
        val s = SpannableStringBuilder(antes)
        val inicio = s.length
        s.append(valor)
        s.setSpan(
            ForegroundColorSpan(color(if (gris) R.color.suave else R.color.texto)),
            inicio, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        s.append(despues)
        return s
    }

    // ===================== ESTADO DEL BROKER (pastilla) =====================

    // estado: "inicial" (gris, Conectando...), "ok" (verde) o "aviso" (ambar, Reconectando…)
    private fun pintarPildora(estado: String, texto: String) {
        cambiarFondo(pildora, if (estado == "aviso") R.drawable.pildora_aviso else R.drawable.pildora)
        val colorPunto = when (estado) {
            "ok" -> color(R.color.verde)
            "aviso" -> color(R.color.ambar)
            else -> color(R.color.gris_punto)
        }
        pildoraPunto.backgroundTintList = ColorStateList.valueOf(colorPunto)
        textoBroker.setTextColor(color(if (estado == "aviso") R.color.ambar else R.color.texto))
        textoBroker.text = texto
    }

    // ===================== LISTA DE NODOS =====================

    // Texto que se muestra para cada estado del nodo
    private val textoEstado = mapOf(
        "online" to "En línea",
        "offline" to "Caído (LWT)",
        "desconocido" to "Sin conexión con el broker"
    )

    private fun pintarNodo(id: String) {
        val v = vistasNodo[id] ?: return
        val estado = estadoNodo[id]                 // puede ser null (sin datos)
        // el color: online = verde, offline = rojo, el resto = gris
        val colorTexto = when (estado) {
            "online" -> color(R.color.verde)
            "offline" -> color(R.color.rojo)
            else -> color(R.color.suave)
        }
        val colorPunto = when (estado) {
            "online" -> color(R.color.verde)
            "offline" -> color(R.color.rojo)
            else -> color(R.color.gris_punto)
        }
        v.estado.text = textoEstado[estado] ?: "Sin datos"
        v.estado.setTextColor(colorTexto)
        v.punto.backgroundTintList = ColorStateList.valueOf(colorPunto)
        cambiarFondo(v.caja, if (estado == "offline") R.drawable.nodo_caido else R.drawable.nodo)
        v.detalle.text = NODOS.getValue(id).cluster + " · " + formatoIp(ipNodo[id])
    }

    // ===================== BITACORA =====================

    // Agrega un evento AL FINAL de la bitacora (lo mas viejo arriba, lo nuevo abajo).
    //   colorTitulo: R.color.verde (t-ok), rojo (t-mal), ambar (t-aviso) o cian (t-info)
    private fun agregarEvento(colorTitulo: Int, titulo: String, detalle: String) {
        // ¿El usuario estaba viendo el final? canScrollVertically(1) = "todavia se puede bajar"
        val estabaAlFinal = !bitacoraScroll.canScrollVertically(1)

        val fila = layoutInflater.inflate(R.layout.item_evento, bitacora, false)
        val hora = fila.findViewById<TextView>(R.id.hora)
        hora.text = formatoHora()
        // columna de hora de ancho fijo: lo que mide "10:05:03 a.m." (13 caracteres,
        // letra monoespaciada). Asi los ":" quedan en la misma columna.
        hora.minWidth = ceil(hora.paint.measureText("10:05:03 a.m.")).toInt()
        val textoTitulo = fila.findViewById<TextView>(R.id.titulo)
        textoTitulo.text = titulo
        textoTitulo.setTextColor(color(colorTitulo))
        fila.findViewById<TextView>(R.id.detalle).text = detalle
        bitacora.addView(fila)                       // el mas nuevo al final

        // Si nos pasamos del limite, borrar el mas viejo (el de arriba). Si el
        // usuario esta leyendo algo antiguo, se sube el scroll lo mismo que medía
        // la fila borrada, para que lo que esta leyendo no se le mueva.
        while (bitacora.childCount > MAX_EVENTOS) {
            val primera = bitacora.getChildAt(0)
            val alto = primera.height + (primera.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
            bitacora.removeViewAt(0)
            if (!estabaAlFinal) bitacoraScroll.scrollBy(0, -alto)
        }

        // Bajar al final solo si el usuario ya estaba ahi. Se hace con post para
        // que Android acomode primero la fila nueva (si no, aun no tiene altura).
        if (estabaAlFinal) {
            bitacoraScroll.post { bitacoraScroll.scrollTo(0, bitacora.height) }
        }
    }

    // ===================== CONFIANZA DEL CLUSTER DE PRESENCIA =====================

    // Fondo de la tarjeta de confianza: como .tarjeta, pero con una franja de
    // color de 4 dp arriba (border-top de #tarjetaConfianza en estilo.css).
    // Son dos capas: abajo un rectangulo del color de la franja y encima la
    // tarjeta, recorrida 4 dp hacia abajo para que se vea la franja.
    private fun fondoConfianza(colorFranja: Int): Drawable {
        val radio = dp(16f).toFloat()
        val franja = GradientDrawable()
        franja.cornerRadius = radio
        franja.setColor(colorFranja)
        val tarjeta = GradientDrawable()
        tarjeta.cornerRadius = radio
        tarjeta.setColor(color(R.color.tarjeta))
        tarjeta.setStroke(dp(1f), color(R.color.borde))
        val capas = LayerDrawable(arrayOf<Drawable>(franja, tarjeta))
        capas.setLayerInset(1, 0, dp(4f), 0, 0)
        return capas
    }

    // Pinta la tarjeta de confianza.
    //   chica: true para INDETERMINADA (la palabra es larga, la letra va mas chica)
    private fun pintarConfianza(nivel: String, texto: String, pie: String, colorFranja: Int, colorNivel: Int, chica: Boolean) {
        cambiarFondo(tarjetaConfianza, fondoConfianza(colorFranja))
        confianzaNivel.text = nivel
        confianzaNivel.setTextColor(colorNivel)
        confianzaNivel.textSize = if (chica) 26f else 40f
        confianzaTexto.text = texto
        confianzaPie.text = pie
    }

    // registrar = false cuando el cambio viene de un mensaje retenido (valor viejo):
    // en ese caso se actualiza la tarjeta pero NO se escribe en la bitacora.
    private fun calcularConfianza(registrar: Boolean) {
        val ids = NODOS.filter { it.value.cluster == "Presencia" }.keys
        val activos = ids.count { estadoNodo[it] == "online" }

        val nivel: String
        val texto: String
        val colorNivel: Int
        if (activos == ids.size) {
            nivel = "ALTA"
            texto = "Todos los nodos del cluster responden. La presencia se confirma con varias tecnologías."
            colorNivel = color(R.color.verde)
        } else if (activos > 0) {
            nivel = "MEDIA"
            texto = "$activos de ${ids.size} nodos activos. El cluster sigue detectando presencia con una sola tecnología."
            colorNivel = color(R.color.ambar)
        } else {
            nivel = "NULA"
            texto = "Ningún nodo del cluster responde. No hay detección de presencia."
            colorNivel = color(R.color.rojo)
        }
        pintarConfianza(nivel, texto, "Nodos activos: $activos de ${ids.size}", colorNivel, colorNivel, chica = false)

        val anterior = nivelConfianza
        if (registrar && anterior != null && anterior != nivel) {
            val colorEvento = when (nivel) {
                "ALTA" -> R.color.verde
                "MEDIA" -> R.color.ambar
                else -> R.color.rojo
            }
            agregarEvento(colorEvento, "Confianza de Presencia: $anterior a $nivel", texto)
        }
        nivelConfianza = nivel
    }

    // Muestra la tarjeta de confianza sin calcularla: se usa cuando no hay broker
    // (INDETERMINADA) o cuando acabamos de conectar y aun no llegan los status ("--").
    // nivelConfianza vuelve a null para que el siguiente calculo no genere evento.
    private fun mostrarConfianzaFija(nivel: String, colorFranja: Int, texto: String) {
        pintarConfianza(nivel, texto, "", colorFranja, color(R.color.suave), chica = nivel.length > 6)
        nivelConfianza = null
    }

    // ===================== TARJETAS DE AMBIENTE =====================

    private fun mostrarLuz(valor: Double) {
        var porcentaje = Math.round(valor / LDR_MAX * 100).toInt()
        porcentaje = porcentaje.coerceIn(0, 100)              // limitar entre 0 y 100
        if (INVERTIR_LDR) porcentaje = 100 - porcentaje
        dona.mostrar(porcentaje, gris = false)
        // valor crudo del ADC debajo de la dona, ej. "2048 / 4095"
        luzCrudo.text = lineaConValor("", numeroComoTexto(valor), " / 4095", gris = false)
    }

    // Quita el gris de una tarjeta de ambiente cuando le llega un dato valido
    private fun quitarGris(clave: String) {
        ambiente[clave]?.ponerGris(false)
    }

    // Lineas pequeñas de la tarjeta de Temperatura: la del BMP180 y la diferencia
    // BMP180 − DHT11 (positiva si el BMP180 mide mas, negativa si mide menos).
    // Si falta la lectura de alguno de los dos, la diferencia queda en "--".
    private fun mostrarTemperaturas() {
        val gris = ambiente.getValue("temp").gris
        val dht = ultimaTempDht
        val bmp = ultimaTempBmp
        tempBmp.text = lineaConValor("BMP180: ", if (bmp == null) "--" else conUnDecimal(bmp), " °C", gris)
        val diferencia = if (dht == null || bmp == null) "--" else conSigno(bmp - dht)
        tempDiferencia.text = lineaConValor("Diferencia (BMP180 − DHT11): ", diferencia, " °C", gris)
    }

    // Pone las 4 tarjetas de ambiente en gris con "--" (el ESP32-C6 no responde)
    private fun limpiarAmbiente() {
        tempDht.text = "--"
        humedad.text = "--"
        presion.text = "--"
        dona.mostrar(null, gris = true)                   // dona vacia con "--"
        luzCrudo.text = lineaConValor("", "--", " / 4095", gris = true)
        // olvidar las ultimas temperaturas para no calcular la diferencia con datos viejos
        ultimaTempDht = null
        ultimaTempBmp = null
        for (tarjeta in ambiente.values) tarjeta.ponerGris(true)
        mostrarTemperaturas()
    }

    // ===================== TARJETAS DE PRESENCIA =====================

    // Prepara una de las 4 tarjetas de presencia (todas usan tarjeta_presencia.xml)
    private fun prepararPresencia(clave: String, idTarjeta: Int, titulo: String, topic: String, conCrudo: Boolean, esRadar: Boolean) {
        val raiz = findViewById<View>(idTarjeta)
        raiz.findViewById<TextView>(R.id.titulo).text = titulo
        raiz.findViewById<TextView>(R.id.topic).text = topic
        val tarjeta = TarjetaPresencia(raiz)
        if (conCrudo) {
            // valor crudo y hora en letra monoespaciada (tarjetas del Nano ESP32)
            tarjeta.crudo.visibility = View.VISIBLE
            tarjeta.hora.typeface = Typeface.MONOSPACE
        }
        if (esRadar) {
            // el radar no tiene linea de detalle: usa sus pastillas y su tabla
            tarjeta.detalle.visibility = View.GONE
            raiz.findViewById<View>(R.id.radarExtra).visibility = View.VISIBLE
        }
        presencia[clave] = tarjeta
    }

    // Llena una de las 4 tarjetas de presencia.
    //   sensor:     "pir", "radar", "vibracion" o "ruido"
    //   activo:     true si el sensor detecta algo
    //   textoSi:    texto grande cuando activo es true  (ej. "Detectado")
    //   textoNo:    texto grande cuando activo es false (ej. "Libre")
    //   detalle:    linea pequeña con datos extra (puede ser "")
    //   esRetenido: true si el valor viene guardado del broker (puede ser viejo)
    private fun pintarPresencia(sensor: String, activo: Boolean, textoSi: String, textoNo: String, detalle: String, esRetenido: Boolean) {
        val t = presencia[sensor] ?: return
        // detectado = borde y texto cian; libre = texto normal
        cambiarFondo(t.raiz, if (activo) R.drawable.tarjeta_detectado else R.drawable.tarjeta)
        t.valor.text = if (activo) textoSi else textoNo
        t.valor.setTextColor(color(if (activo) R.color.cian else R.color.texto))
        // " " es un espacio que mantiene la altura de la linea aunque este vacia
        t.detalle.text = detalle.ifEmpty { " " }
        t.hora.text = if (esRetenido) "Valor guardado en el broker (puede ser viejo)" else "Actualizado " + formatoHora()
    }

    // Escribe el valor crudo que llego, ej. "ruido: true" (solo tarjetas del Nano ESP32)
    private fun mostrarCrudo(sensor: String, campo: String, valor: Boolean) {
        presencia[sensor]?.crudo?.text = "$campo: $valor"
    }

    // Regresa una tarjeta de presencia a gris con "Sin datos"
    private fun limpiarPresencia(sensor: String) {
        val t = presencia[sensor] ?: return
        cambiarFondo(t.raiz, R.drawable.tarjeta)
        t.valor.text = "Sin datos"
        t.valor.setTextColor(color(R.color.suave))
        t.detalle.text = " "
        t.crudo.text = " "
        t.hora.text = " "
        if (sensor == "radar") limpiarDatosRadar()
    }

    // Pone en gris todas las tarjetas de sensores de un nodo
    private fun limpiarTarjetasDeNodo(id: String) {
        if (id == "esp32c6") {
            limpiarAmbiente()
        } else {
            for (sensor in TARJETAS_PRESENCIA[id].orEmpty()) limpiarPresencia(sensor)
        }
        // olvidar los ultimos valores de presencia de este nodo, para que al volver
        // el primer "true" si cuente como cambio
        ultimoPresencia.keys.removeAll { it.startsWith("$id/") }
    }

    // ---- Radar LD2410C: dos indicadores (UART y pin OUT) + distancia, energia y tipo ----

    // Pinta una "pastilla" de indicador. valor: true, false o null (dato invalido / sin datos)
    private fun pintarIndicador(vista: TextView, nombre: String, valor: Boolean?, textoSi: String, textoNo: String) {
        cambiarFondo(vista, if (valor == true) R.drawable.chip_activo else R.drawable.chip)  // activo = cian
        vista.setTextColor(color(if (valor == true) R.color.cian else R.color.suave))
        val texto = when (valor) {
            true -> textoSi
            false -> textoNo
            null -> "—"
        }
        vista.text = "$nombre: $texto"
    }

    // Llena los datos del radar. Cada campo se valida por separado; si uno viene
    // mal se muestra "—" y los demas siguen funcionando.
    //   presenciaUart: el campo "presencia", ya validado antes (es booleano)
    private fun pintarDatosRadar(d: JSONObject, presenciaUart: Boolean) {
        pintarIndicador(radarUart, "UART", presenciaUart, "detecta", "libre")
        pintarIndicador(radarPin, "Pin OUT", booleano(d, "pin"), "activo", "inactivo")

        val distancia = numero(d, "distancia")
        radarDistancia.text = if (distancia != null && distancia >= 0) numeroComoTexto(distancia) + " cm" else "—"

        val energia = numero(d, "energia")
        radarEnergia.text = if (energia != null && energia >= 0 && energia <= 100) numeroComoTexto(energia) + " / 100" else "—"

        val tipo = texto(d, "tipo")
        radarTipo.text = if (tipo != null && tipo in TIPOS_RADAR) tipo else "—"

        for (v in listOf(radarDistancia, radarEnergia, radarTipo)) v.setTextColor(color(R.color.texto))
    }

    // Regresa los datos del radar a "—" (nodo caido o sin broker)
    private fun limpiarDatosRadar() {
        pintarIndicador(radarUart, "UART", null, "", "")
        pintarIndicador(radarPin, "Pin OUT", null, "", "")
        for (v in listOf(radarDistancia, radarEnergia, radarTipo)) {
            v.text = "—"
            v.setTextColor(color(R.color.suave))
        }
    }

    // ===================== GRAFICA (LIVE e historial) =====================

    // Clave de una serie en seriesLive, ej. "esp32c6/dht11|temp"
    private fun claveSerie(serie: Serie) = serie.topic + "|" + serie.campo

    // true si el valor esta dentro de min/max de la serie (si los tiene)
    private fun dentroDeRango(serie: Serie, valor: Double): Boolean {
        val min = serie.min
        val max = serie.max
        if (min != null && valor < min) return false
        if (max != null && valor > max) return false
        return true
    }

    // Guarda en memoria los puntos en vivo de TODAS las series que salen de este topic
    // (no solo las del sensor que se esta viendo) y redibuja si hace falta.
    private fun guardarEnVivo(topic: String, d: JSONObject) {
        // la misma serie (topic|campo) puede aparecer en dos sensores de la tabla;
        // aqui se anotan las ya guardadas para no meter el mismo punto dos veces
        val yaGuardadas = HashSet<String>()

        for (sensor in SENSORES_GRAFICA.values) {
            for (serie in sensor.series) {
                val k = claveSerie(serie)
                if (serie.topic != topic || k in yaGuardadas) continue
                val v = numero(d, serie.campo) ?: continue
                if (!dentroDeRango(serie, v)) continue

                val lista = seriesLive.getOrPut(k) { ArrayList() }   // primera vez: lista vacia
                lista.add(Punto(System.currentTimeMillis(), v))
                if (lista.size > MAX_PUNTOS) lista.removeAt(0)
                yaGuardadas.add(k)
            }
        }
        if (yaGuardadas.isNotEmpty()) redibujarLive()
    }

    // Redibuja la grafica en vivo, pero solo si el usuario esta viendo LIVE.
    private fun redibujarLive() {
        if (rangoActual != "LIVE") return
        val sensor = SENSORES_GRAFICA.getValue(sensorActual)
        val lineas = sensor.series.map { serie ->
            // toList() = copia: la lista original sigue cambiando con cada mensaje
            GraficaView.Linea(seriesLive[claveSerie(serie)]?.toList() ?: emptyList(), serie.color)
        }
        grafica.dibujar(lineas, "Esperando datos...", 0, false, sensor.unidad)
    }

    // Pide el historial de todas las series del sensor elegido para un rango y lo dibuja.
    private fun mostrarHistorial(clave: String) {
        val rango = RANGOS.getValue(clave)
        val sensorPedido = sensorActual          // para saber si cambio mientras esperamos
        val sensor = SENSORES_GRAFICA.getValue(sensorPedido)
        grafica.dibujar(emptyList(), "Cargando historial...", 0, false, sensor.unidad)

        // desde = ahora menos las horas del rango, en formato ISO
        val desde = fechaIso(System.currentTimeMillis() - rango.horas * 60 * 60 * 1000L)

        // las peticiones van en hilos de fondo; "resultados" llega en el hilo principal
        api.pedirSeries(sensor.series.map { it.topic to it.campo }, desde, rango.paso) { resultados ->
            // Mientras esperabamos, el usuario pudo cambiar de rango, de sensor o
            // volver a LIVE: en ese caso esta respuesta ya no sirve y no se dibuja.
            if (rangoActual != clave || sensorActual != sensorPedido) return@pedirSeries

            val lineas = sensor.series.mapIndexed { i, serie -> GraficaView.Linea(resultados[i], serie.color) }
            grafica.dibujar(lineas, "Sin historial para este rango", rango.pasoMs, rango.horas > 24, sensor.unidad)
        }
    }

    // Dibuja lo que toque: LIVE o el historial del rango elegido
    private fun actualizarGrafica() {
        if (rangoActual == "LIVE") redibujarLive() else mostrarHistorial(rangoActual)
    }

    // ---- Botones de rango: 15 D / 7 D / 1 D / 1 H / LIVE ----
    private fun crearBotonesRango() {
        val fila = findViewById<LinearLayout>(R.id.rangos)
        for ((clave, etiqueta) in BOTONES_RANGO) {
            val boton = TextView(this)
            boton.text = etiqueta
            boton.textSize = 13f
            boton.gravity = Gravity.CENTER
            boton.setPadding(0, dp(8f), 0, dp(8f))
            // los 5 botones se reparten el ancho por igual (weight = 1)
            boton.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            boton.setOnClickListener { elegirRango(clave) }
            fila.addView(boton)
            botonesRango[clave] = boton
        }
    }

    // El boton del rango actual en cian; los demas en gris
    private fun pintarBotonesRango() {
        for ((clave, boton) in botonesRango) {
            val activo = clave == rangoActual
            cambiarFondo(boton, if (activo) ContextCompat.getDrawable(this, R.drawable.rango_activo) else null)
            boton.setTextColor(color(if (activo) R.color.texto_rango_activo else R.color.suave))
            boton.setTypeface(null, if (activo) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun elegirRango(clave: String) {
        rangoActual = clave
        pintarBotonesRango()
        actualizarGrafica()   // si se pulsa otra vez el mismo rango, recarga el historial
    }

    // ---- Selector de sensor (los botones se crean desde SENSORES_GRAFICA) ----
    private fun crearSelectorSensor() {
        val fila = findViewById<LinearLayout>(R.id.selectorSensor)
        for ((clave, sensor) in SENSORES_GRAFICA) {
            val boton = TextView(this)
            boton.text = sensor.nombre
            boton.textSize = 12f
            boton.setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.marginEnd = dp(6f)
            boton.layoutParams = params
            boton.setOnClickListener { elegirSensor(clave) }
            fila.addView(boton)
            botonesSensor[clave] = boton
        }
    }

    // Cambia el sensor de la grafica: boton activo, titulo, leyenda y grafica
    private fun elegirSensor(clave: String) {
        sensorActual = clave
        val sensor = SENSORES_GRAFICA.getValue(clave)

        for ((k, boton) in botonesSensor) {
            val activo = k == clave
            cambiarFondo(boton, if (activo) R.drawable.chip_activo else R.drawable.chip)
            boton.setTextColor(color(if (activo) R.color.cian else R.color.suave))
            boton.setTypeface(null, if (activo) Typeface.BOLD else Typeface.NORMAL)
        }
        tituloGrafica.text = sensor.nombre + " en el tiempo"

        // leyenda: un circulito del color de cada serie y su etiqueta
        leyenda.removeAllViews()
        for (serie in sensor.series) {
            val circulo = GradientDrawable()
            circulo.shape = GradientDrawable.OVAL
            circulo.setColor(serie.color)
            circulo.setSize(dp(10f), dp(10f))
            val item = TextView(this)
            item.text = serie.etiqueta
            item.textSize = 13f
            item.setTextColor(color(R.color.suave))
            item.compoundDrawablePadding = dp(6f)
            item.setCompoundDrawablesWithIntrinsicBounds(circulo, null, null, null)
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.marginEnd = dp(18f)
            item.layoutParams = params
            leyenda.addView(item)
        }

        actualizarGrafica()
    }

    // ===================== MQTT =====================

    // Estado de "recien abierta": "Conectando...", nodos sin datos, tarjetas en
    // gris y confianza "--". Se usa en onStart: tambien al volver de segundo
    // plano, porque mientras la app estuvo desconectada no supimos nada de los
    // nodos. No se anota nada en la bitacora.
    private fun prepararConexion() {
        pintarPildora("inicial", "Conectando...")
        brokerConectado = false
        primeraConexion = true
        for (id in NODOS.keys) {
            estadoNodo.remove(id)
            pintarNodo(id)
            limpiarTarjetasDeNodo(id)
        }
        mostrarConfianzaFija("--", color(R.color.gris_punto), "Esperando datos de los nodos...")
    }

    // Se llama cada vez que hay conexion con el broker (la primera y al reconectar).
    private fun alConectar() {
        pintarPildora("ok", "Broker conectado · $TIPO_CONEXION")

        if (!primeraConexion) {
            agregarEvento(R.color.verde, "Conexión con el broker restablecida", DIRECCION_BROKER)
        }
        primeraConexion = false
        brokerConectado = true

        // Los nodos pasan de "desconocido" a "Sin datos": sus status retenidos
        // llegan en cuanto nos suscribimos y los actualizan (sin eventos).
        for (id in NODOS.keys) {
            estadoNodo.remove(id)
            pintarNodo(id)
        }
        mostrarConfianzaFija("--", color(R.color.gris_punto), "Esperando datos de los nodos...")
        // la suscripcion la hace ClienteMqtt al conectar
    }

    // Se llama al perder la conexion y en cada reintento fallido. Puede llamarse
    // varias veces seguidas; el evento de la bitacora sale solo una vez.
    private fun perderConexion() {
        pintarPildora("aviso", "Reconectando…")

        // Sin broker no sabemos si los nodos estan vivos: estado "desconocido".
        // NO se anotan eventos de "nodo caído" por esto.
        for (id in NODOS.keys) {
            estadoNodo[id] = "desconocido"
            pintarNodo(id)
            limpiarTarjetasDeNodo(id)
        }
        mostrarConfianzaFija(
            "INDETERMINADA", color(R.color.suave),
            "Sin conexión con el broker: no se sabe si los nodos del cluster están activos."
        )

        if (brokerConectado) {           // solo la primera vez de cada perdida
            brokerConectado = false
            agregarEvento(R.color.rojo, "Conexión con el broker perdida", "Reintentando cada 2 s · $DIRECCION_BROKER")
        }
    }

    // Anota un evento en la bitacora cuando un sensor de presencia pasa a true.
    // No anota nada si:
    //   - el mensaje es retenido (valor viejo al reconectar),
    //   - el valor es false, o ya era true antes (no hubo cambio),
    //   - no han pasado "esperaMs" desde el ultimo evento de ese sensor (rebote).
    private fun revisarPresencia(clave: String, valor: Boolean, titulo: String, detalle: String, esRetenido: Boolean, esperaMs: Long) {
        val anterior = ultimoPresencia[clave]
        ultimoPresencia[clave] = valor
        if (esRetenido || !valor || anterior == true) return

        val ahora = System.currentTimeMillis()
        val ultimo = ultimoEvento[clave] ?: 0L          // 0 = nunca se ha anotado
        if (ahora - ultimo < esperaMs) return          // muy pronto: es rebote
        ultimoEvento[clave] = ahora

        agregarEvento(R.color.cian, titulo, detalle)
    }

    // Procesa UN mensaje MQTT.
    //   topic:    ej. "esp32c6/dht11"
    //   payload:  el contenido del mensaje como texto (JSON)
    //   retenido: true si es un valor guardado (viejo) que manda el broker, por
    //             ejemplo al conectar. Se muestra en pantalla pero NO genera eventos.
    private fun procesarMensaje(topic: String, payload: String, retenido: Boolean) {
        val partes = topic.split("/")
        val id = partes[0]
        val sensor = partes.getOrNull(1)
        val nodo = NODOS[id] ?: return

        // JSONObject solo acepta objetos {...}: "5", "null" o texto que no es
        // JSON lanzan JSONException y el mensaje se ignora
        val d = try {
            JSONObject(payload)
        } catch (e: JSONException) {
            return
        }

        val placa = nodo.placa

        // ---- status del nodo (online/offline + ip) ----
        if (sensor == "status") {
            val estado = texto(d, "estado")
            if (estado != "online" && estado != "offline") return   // estado invalido

            val anterior = estadoNodo[id]
            estadoNodo[id] = estado
            // la ip es opcional (el LWT "offline" puede no traerla); si no viene, se deja la anterior
            val ip = texto(d, "ip")
            if (!ip.isNullOrEmpty()) ipNodo[id] = ip
            pintarNodo(id)
            if (estado == "offline") limpiarTarjetasDeNodo(id)      // sus tarjetas a gris

            if (!retenido && anterior != estado) {
                if (estado == "offline") {
                    agregarEvento(R.color.rojo, "$placa caído", "LWT recibido en $topic")
                } else {
                    agregarEvento(R.color.verde, "$placa en línea", "Conexión MQTT establecida · " + formatoIp(ipNodo[id]))
                }
            }
            calcularConfianza(!retenido)
            return
        }

        // ---- lecturas de sensores ----
        // Si el nodo esta caido ignoramos sus lecturas: un valor retenido viejo
        // (por ejemplo del PIR) no debe pintar como vivo a un nodo muerto.
        if (estadoNodo[id] == "offline") return

        // puntos en vivo de la grafica (todas las series de SENSORES_GRAFICA con este topic)
        guardarEnVivo(topic, d)

        // Cada valor se revisa antes de usarlo; si no es valido simplemente se ignora.
        when (topic) {
            "esp32c6/dht11" -> {
                val temp = numero(d, "temp")
                if (temp != null) {
                    tempDht.text = conUnDecimal(temp)
                    quitarGris("temp")
                    ultimaTempDht = temp
                    mostrarTemperaturas()          // actualiza la diferencia con el BMP180
                }
                val hum = numero(d, "hum")
                if (hum != null) {
                    // la humedad se muestra como entero (51.4 -> 51)
                    humedad.text = Math.round(hum).toString()
                    quitarGris("hum")
                }
            }

            "esp32c6/bmp180" -> {
                val pres = numero(d, "presion")
                if (pres != null) {
                    presion.text = conUnDecimal(pres)
                    quitarGris("presion")
                }
                val temp = numero(d, "temp")
                if (temp != null) {
                    ultimaTempBmp = temp
                    mostrarTemperaturas()          // linea "BMP180: x °C" y la diferencia
                }
            }

            "esp32c6/ldr" -> {
                // el ADC del ESP32-C6 es de 12 bits: solo se aceptan valores de 0 a 4095
                val luz = numero(d, "luz")
                if (luz != null && luz >= 0 && luz <= LDR_MAX) {
                    quitarGris("luz")
                    mostrarLuz(luz)
                }
            }

            "unor4wifi/pir" -> {
                val movimiento = booleano(d, "movimiento") ?: return
                // al terminar un movimiento el UNO R4 manda cuanto duro (segundos, 1 decimal)
                val duracion = numero(d, "duracion")
                val detalle = when {
                    movimiento -> "Movimiento en curso"
                    duracion != null -> "El último movimiento duró " + conUnDecimal(duracion) + " s"
                    else -> ""
                }
                pintarPresencia("pir", movimiento, "Detectado", "Libre", detalle, retenido)
                revisarPresencia(topic, movimiento, "Presencia detectada", "$placa · PIR", retenido, 0)
            }

            "unor4wifi/radar" -> {
                val presenciaUart = booleano(d, "presencia") ?: return
                // el valor grande es "presencia" (UART); abajo van los dos indicadores
                pintarPresencia("radar", presenciaUart, "Detectado", "Libre", "", retenido)
                pintarDatosRadar(d, presenciaUart)
                revisarPresencia(topic, presenciaUart, "Presencia detectada", "$placa · radar LD2410C", retenido, 0)
            }

            "nanoesp32/ky002" -> {
                val vibracion = booleano(d, "vibracion") ?: return
                pintarPresencia("vibracion", vibracion, "Detectada", "Sin vibración", "", retenido)
                mostrarCrudo("vibracion", "vibracion", vibracion)
                revisarPresencia(topic, vibracion, "Vibración detectada", "$placa · KY-002", retenido, 0)
            }

            "nanoesp32/lm393" -> {
                val ruido = booleano(d, "ruido") ?: return
                pintarPresencia("ruido", ruido, "Ruido", "Silencio", "", retenido)
                mostrarCrudo("ruido", "ruido", ruido)
                // aqui si va la espera, para que el rebote no llene la bitacora
                revisarPresencia(topic, ruido, "Ruido detectado", "$placa · LM393", retenido, ESPERA_RUIDO_MS)
            }
        }
    }
}
