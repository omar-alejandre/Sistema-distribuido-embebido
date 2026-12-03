// ===================== CONFIGURACION =====================

const BROKER_URL = "ws://10.42.0.1:9001";

// Opciones de la conexion MQTT:
//   keepalive: 5        -> cada 5 s se comprueba que el broker siga vivo. Si en
//                          7.5 s (5 x 1.5) no llega nada, mqtt.js da la conexion
//                          por perdida (sirve cuando se apaga el hotspot).
//   reconnectPeriod     -> reintenta conectar cada 2 s.
//   resubscribe: false  -> mqtt.js NO se vuelve a suscribir solo al reconectar;
//                          lo hacemos nosotros en el evento "connect" (una sola vez).
const OPCIONES_MQTT = { keepalive: 5, reconnectPeriod: 2000, resubscribe: false };

// Valor maximo que entrega el ADC del LDR (12 bits en el ESP32-C6 = 4095).
// Si la dona se ve invertida (mas luz = menos %), cambia INVERTIR_LDR a true.
const LDR_MAX = 4095;
const INVERTIR_LDR = false;

const MAX_PUNTOS = 60;     // puntos que guarda la grafica LIVE

// API de historial (PostgREST en la laptop). Si abres la pagina en la misma
// laptop sin el hotspot encendido, cambia la IP por 127.0.0.1.
const API_URL = "http://10.42.0.1:3000";
const TIEMPO_ESPERA_API_MS = 8000;   // si la API no contesta en 8 s, se da por fallida

// Rangos de los botones de la grafica:
//   horas:  cuanto tiempo hacia atras se pide
//   paso:   intervalo de PostgreSQL para promediar (p_paso de /rpc/historial)
//   pasoMs: el mismo intervalo en milisegundos (para detectar huecos sin datos)
const RANGOS = {
  "1H":  { horas: 1,   paso: "30 seconds", pasoMs: 30 * 1000 },
  "1D":  { horas: 24,  paso: "5 minutes",  pasoMs: 5 * 60 * 1000 },
  "7D":  { horas: 168, paso: "30 minutes", pasoMs: 30 * 60 * 1000 },
  "15D": { horas: 360, paso: "1 hour",     pasoMs: 60 * 60 * 1000 }
};

// Sensores que se pueden ver en la grafica (botones arriba de la grafica).
// Para agregar otro, basta con agregar una entrada aqui; el resto del codigo
// (selector, leyenda, titulo, LIVE e historial) la toma sola.
//   nombre: texto del boton y del titulo ("<nombre> en el tiempo")
//   unidad: se dibuja arriba del eje Y
//   series: una linea por cada una:
//     topic, campo: de donde sale el dato (MQTT en LIVE, /rpc/historial en historial)
//     color, etiqueta: color de la linea y texto de la leyenda
//     min, max (opcionales): en LIVE se ignoran los valores fuera de ese rango
const SENSORES_GRAFICA = {
  temperatura: {
    nombre: "Temperatura", unidad: "°C",
    series: [
      { topic: "esp32c6/dht11",  campo: "temp", color: "#22c1c3", etiqueta: "DHT11" },
      { topic: "esp32c6/bmp180", campo: "temp", color: "#f0b542", etiqueta: "BMP180" }
    ]
  },
  humedad: {
    nombre: "Humedad", unidad: "%",
    series: [
      { topic: "esp32c6/dht11", campo: "hum", color: "#22c1c3", etiqueta: "DHT11", min: 0, max: 100 }
    ]
  },
  presion: {
    nombre: "Presión", unidad: "hPa",
    series: [
      { topic: "esp32c6/bmp180", campo: "presion", color: "#f0b542", etiqueta: "BMP180" }
    ]
  },
  luz: {
    nombre: "Luz", unidad: "ADC (0–4095)",
    series: [
      { topic: "esp32c6/ldr", campo: "luz", color: "#f0b542", etiqueta: "LDR", min: 0, max: LDR_MAX }
    ]
  },
  radarDistancia: {
    nombre: "Radar · distancia", unidad: "cm",
    series: [
      { topic: "unor4wifi/radar", campo: "distancia", color: "#22c1c3", etiqueta: "LD2410C", min: 0 }
    ]
  },
  radarEnergia: {
    nombre: "Radar · energía", unidad: "(0–100)",
    series: [
      { topic: "unor4wifi/radar", campo: "energia", color: "#2ecc71", etiqueta: "LD2410C", min: 0, max: 100 }
    ]
  }
};
const SENSOR_INICIAL = "temperatura";
const MAX_EVENTOS = 50;    // eventos que guarda la bitacora

// El LM393 rebota (cambia varias veces por segundo). La tarjeta se actualiza
// siempre, pero en la bitacora solo se anota "Ruido detectado" si pasaron al
// menos estos milisegundos desde el ultimo evento de ruido.
const ESPERA_RUIDO_MS = 5000;

// Nodos de la red. Cada nodo se muestra con el nombre de su placa.
// El cluster lo definimos aqui (los topics no lo llevan).
const NODOS = {
  unor4wifi: { placa: "UNO R4 WiFi", cluster: "Presencia" },
  nanoesp32: { placa: "Nano ESP32",  cluster: "Presencia" },
  esp32c6:   { placa: "ESP32-C6",    cluster: "Ambiente"  }
};

// Valores validos del campo "tipo" del radar (cualquier otro se muestra como "—")
const TIPOS_RADAR = ["movimiento", "quieto", "ninguno"];

// Tarjetas de presencia de cada nodo (prefijo de los id del HTML).
// Las del ESP32-C6 (ambiente) se manejan aparte en limpiarAmbiente().
const TARJETAS_PRESENCIA = {
  unor4wifi: ["pir", "radar"],
  nanoesp32: ["vibracion", "ruido"]
};

// ===================== VALIDACION DE DATOS =====================

// true solo si v es un numero real (descarta undefined, null, texto, NaN e Infinity)
function esNumero(v) {
  return typeof v === "number" && Number.isFinite(v);
}

// true solo si v es exactamente true o false
function esBooleano(v) {
  return typeof v === "boolean";
}

// Muestra un numero con 1 decimal (24.299999 -> "24.3")
function conUnDecimal(v) {
  return v.toFixed(1);
}

// IP con su etiqueta, igual en toda la pagina: "IP: 10.42.0.228" o "IP: --" si aun no hay
function formatoIp(ip) {
  return "IP: " + (ip || "--");
}

// ===================== FORMATO DE HORA =====================

// Hora en formato de 12 horas, ej. "4:46:18 p.m." o "10:05:03 a.m.".
// Se usa en TODA la pagina (bitacora, tarjetas y grafica) para que sea igual.
//   fecha: un Date o un numero de milisegundos (Date.now()); si no se pasa, la hora actual
function formatoHora(fecha) {
  return new Date(fecha ?? Date.now()).toLocaleTimeString("es-MX", { hour12: true });
}

// Dia y hora en 12 horas, ej. "23 nov, 4:00 p.m." (para los rangos de 7 D y 15 D,
// donde la hora sola no dice de que dia es)
function formatoFechaHora(fecha) {
  return new Date(fecha).toLocaleString("es-MX", {
    day: "numeric", month: "short", hour: "numeric", minute: "2-digit", hour12: true
  });
}

// ===================== ESTADO EN MEMORIA =====================

// idNodo -> "online" | "offline" | "desconocido" (sin broker no sabemos) | undefined (sin datos)
const estadoNodo = {};
const ipNodo = {};          // idNodo -> "10.42.0.x"
const ultimoPresencia = {}; // "unor4wifi/pir" -> true/false (para detectar cambios)
const ultimoEvento = {};    // "nanoesp32/lm393" -> hora (ms) del ultimo evento anotado
let nivelConfianza = null;

let brokerConectado = false;   // true mientras hay conexion con el broker
let primeraConexion = true;    // para no anotar "restablecida" la primera vez

let ultimaTempDht = null;   // ultima temperatura valida del DHT11 (null = no hay)
let ultimaTempBmp = null;   // ultima temperatura valida del BMP180 (null = no hay)

// Puntos en vivo de la grafica, uno por cada "topic|campo" de SENSORES_GRAFICA.
// Ej. seriesLive["esp32c6/dht11|temp"] = [{t, v}, ...]. Se llenan siempre,
// aunque en pantalla se este viendo otro sensor u otro rango.
const seriesLive = {};

// ===================== LISTA DE NODOS (se crea una vez) =====================

const listaNodos = document.getElementById("listaNodos");

for (const id in NODOS) {
  const n = NODOS[id];
  const caja = document.createElement("div");
  caja.className = "nodo";
  caja.id = id + "-caja";
  caja.innerHTML = `
    <div>
      <div class="nodo-nombre">${n.placa}</div>
      <div class="nodo-detalle">${n.cluster} · <span id="${id}-ip">${formatoIp()}</span></div>
    </div>
    <div class="estado" id="${id}-estado">Sin datos</div>`;
  listaNodos.appendChild(caja);
}

// Texto que se muestra para cada estado del nodo
const TEXTO_ESTADO = {
  online: "En línea",
  offline: "Caído (LWT)",
  desconocido: "Sin conexión con el broker"
};

function pintarNodo(id) {
  const estado = estadoNodo[id];               // puede ser undefined
  const etiqueta = document.getElementById(id + "-estado");
  // la clase da el color: online = verde, offline = rojo, el resto = gris
  etiqueta.className = "estado " + (estado || "");
  etiqueta.textContent = TEXTO_ESTADO[estado] || "Sin datos";
  document.getElementById(id + "-caja").classList.toggle("caido", estado === "offline");
  document.getElementById(id + "-ip").textContent = formatoIp(ipNodo[id]);
}

// ===================== BITACORA =====================

const bitacora = document.getElementById("bitacora");

// Agrega un evento AL FINAL de la bitacora (lo mas viejo arriba, lo nuevo abajo).
function agregarEvento(clase, titulo, detalle) {
  // ¿El usuario estaba viendo el final? (con 5 px de tolerancia por redondeos)
  // scrollHeight = alto de todo el contenido, clientHeight = alto visible,
  // scrollTop = cuanto se ha bajado.
  const estabaAlFinal =
    bitacora.scrollHeight - bitacora.scrollTop - bitacora.clientHeight < 5;

  const hora = formatoHora();
  const fila = document.createElement("div");
  fila.className = "evento";

  const h = document.createElement("span");
  h.className = "hora";
  h.textContent = hora;
  const t = document.createElement("span");
  t.className = "titulo " + clase;
  t.textContent = titulo;
  const d = document.createElement("span");
  d.className = "detalle";
  d.textContent = detalle;

  fila.append(h, t, d);
  bitacora.append(fila);                        // el mas nuevo al final

  // Si nos pasamos del limite, borrar el mas viejo (el de arriba).
  // Al borrarlo, todo el contenido sube; corregimos scrollTop con lo que se
  // perdio de alto para que, si el usuario esta leyendo algo antiguo, no se le mueva.
  while (bitacora.children.length > MAX_EVENTOS) {
    const altoAntes = bitacora.scrollHeight;
    bitacora.firstElementChild.remove();
    bitacora.scrollTop -= altoAntes - bitacora.scrollHeight;
  }

  // Bajar al final solo si el usuario ya estaba ahi
  if (estabaAlFinal) {
    bitacora.scrollTop = bitacora.scrollHeight;
  }
}

// ===================== CONFIANZA DEL CLUSTER DE PRESENCIA =====================

// registrar = false cuando el cambio viene de un mensaje retenido (valor viejo):
// en ese caso se actualiza la tarjeta pero NO se escribe en la bitacora.
function calcularConfianza(registrar) {
  const ids = Object.keys(NODOS).filter(id => NODOS[id].cluster === "Presencia");
  const activos = ids.filter(id => estadoNodo[id] === "online").length;

  let nivel, texto;
  if (activos === ids.length) {
    nivel = "ALTA";
    texto = "Todos los nodos del cluster responden. La presencia se confirma con varias tecnologías.";
  } else if (activos > 0) {
    nivel = "MEDIA";
    texto = activos + " de " + ids.length + " nodos activos. El cluster sigue detectando presencia con una sola tecnología.";
  } else {
    nivel = "NULA";
    texto = "Ningún nodo del cluster responde. No hay detección de presencia.";
  }

  const tarjeta = document.getElementById("tarjetaConfianza");
  tarjeta.className = "tarjeta " + nivel.toLowerCase();
  document.getElementById("confianzaNivel").textContent = nivel;
  document.getElementById("confianzaTexto").textContent = texto;
  document.getElementById("confianzaPie").textContent =
    "Nodos activos: " + activos + " de " + ids.length;

  if (registrar && nivelConfianza !== null && nivelConfianza !== nivel) {
    const clase = nivel === "ALTA" ? "t-ok" : nivel === "MEDIA" ? "t-aviso" : "t-mal";
    agregarEvento(clase, "Confianza de Presencia: " + nivelConfianza + " a " + nivel, texto);
  }
  nivelConfianza = nivel;
}

// Muestra la tarjeta de confianza sin calcularla: se usa cuando no hay broker
// (INDETERMINADA) o cuando acabamos de conectar y aun no llegan los status ("--").
// nivelConfianza vuelve a null para que el siguiente calculo no genere evento.
function mostrarConfianzaFija(nivel, clase, texto) {
  document.getElementById("tarjetaConfianza").className = "tarjeta " + clase;
  document.getElementById("confianzaNivel").textContent = nivel;
  document.getElementById("confianzaTexto").textContent = texto;
  document.getElementById("confianzaPie").textContent = "";
  nivelConfianza = null;
}

// ===================== TARJETAS DE VALORES =====================

function mostrarLuz(valor) {
  let porcentaje = Math.round(valor / LDR_MAX * 100);
  porcentaje = Math.max(0, Math.min(100, porcentaje));   // limitar entre 0 y 100
  if (INVERTIR_LDR) porcentaje = 100 - porcentaje;

  const circunferencia = 314.16;                          // 2 * pi * r (r = 50)
  document.getElementById("donaValor").style.strokeDashoffset =
    circunferencia * (1 - porcentaje / 100);
  document.getElementById("luzTexto").textContent = porcentaje + "%";
  // valor crudo del ADC debajo de la dona, ej. "2048" (el "/ 4095" esta en el HTML)
  document.getElementById("luzCrudo").textContent = valor;
}

// Quita el gris de una tarjeta de ambiente cuando le llega un dato valido
function quitarGris(idTarjeta) {
  document.getElementById(idTarjeta).classList.remove("sin-datos");
}

// Numero con 1 decimal y signo: 1.34 -> "+1.3", -0.4 -> "−0.4", 0.02 -> "0.0".
// Se usa el signo menos tipografico "−" (U+2212), del mismo ancho que el "+".
function conSigno(v) {
  const redondeado = Math.round(v * 10) / 10;     // evita que -0.04 salga "-0.0"
  if (redondeado > 0) return "+" + redondeado.toFixed(1);
  if (redondeado < 0) return "−" + Math.abs(redondeado).toFixed(1);
  return "0.0";
}

// Lineas pequeñas de la tarjeta de Temperatura: la del BMP180 y la diferencia
// BMP180 − DHT11 (positiva si el BMP180 mide mas, negativa si mide menos).
// Si falta la lectura de alguno de los dos, la diferencia queda en "--".
function mostrarTemperaturas() {
  document.getElementById("tempBmp").textContent =
    ultimaTempBmp === null ? "--" : conUnDecimal(ultimaTempBmp);
  document.getElementById("tempDiferencia").textContent =
    ultimaTempDht === null || ultimaTempBmp === null
      ? "--"
      : conSigno(ultimaTempBmp - ultimaTempDht);
}

// Pone las 4 tarjetas de ambiente en gris con "--" (el ESP32-C6 no responde)
function limpiarAmbiente() {
  document.getElementById("tempDht").textContent = "--";
  document.getElementById("humedad").textContent = "--";
  document.getElementById("presion").textContent = "--";
  document.getElementById("luzTexto").textContent = "--";
  document.getElementById("luzCrudo").textContent = "--";
  document.getElementById("donaValor").style.strokeDashoffset = 314.16;   // dona vacia
  // olvidar las ultimas temperaturas para no calcular la diferencia con datos viejos
  ultimaTempDht = null;
  ultimaTempBmp = null;
  mostrarTemperaturas();
  for (const t of ["tarjeta-temp", "tarjeta-hum", "tarjeta-presion", "tarjeta-luz"]) {
    document.getElementById(t).classList.add("sin-datos");
  }
}

// ===================== TARJETAS DE PRESENCIA =====================

// Llena una de las 4 tarjetas de presencia.
//   sensor:     "pir", "radar", "vibracion" o "ruido" (prefijo de los id del HTML)
//   activo:     true si el sensor detecta algo
//   textoSi:    texto grande cuando activo es true  (ej. "Detectado")
//   textoNo:    texto grande cuando activo es false (ej. "Libre")
//   detalle:    linea pequeña con datos extra (puede ser "")
//   esRetenido: true si el valor viene guardado del broker (puede ser viejo)
function pintarPresencia(sensor, activo, textoSi, textoNo, detalle, esRetenido) {
  const tarjeta = document.getElementById("tarjeta-" + sensor);
  tarjeta.className = "tarjeta presencia " + (activo ? "detectado" : "libre");

  document.getElementById(sensor + "-valor").textContent = activo ? textoSi : textoNo;
  // "\u00a0" es un espacio que no se colapsa: mantiene la altura de la linea.
  // El radar no tiene linea de detalle (usa su propia lista), por eso el if.
  const lineaDetalle = document.getElementById(sensor + "-detalle");
  if (lineaDetalle) lineaDetalle.textContent = detalle || "\u00a0";

  document.getElementById(sensor + "-hora").textContent =
    esRetenido ? "Valor guardado en el broker (puede ser viejo)" : "Actualizado " + formatoHora();
}

// Escribe el valor crudo que llego, ej. "ruido: true" (solo tarjetas del Nano ESP32)
function mostrarCrudo(sensor, campo, valor) {
  document.getElementById(sensor + "-crudo").textContent = campo + ": " + valor;
}

// Regresa una tarjeta de presencia a gris con "Sin datos"
// (misma clase .sin-datos que usan las tarjetas de ambiente)
function limpiarPresencia(sensor) {
  document.getElementById("tarjeta-" + sensor).className = "tarjeta presencia sin-datos";
  document.getElementById(sensor + "-valor").textContent = "Sin datos";
  document.getElementById(sensor + "-hora").textContent = "\u00a0";
  // estas partes solo existen en algunas tarjetas
  const lineaDetalle = document.getElementById(sensor + "-detalle");
  if (lineaDetalle) lineaDetalle.textContent = "\u00a0";
  const crudo = document.getElementById(sensor + "-crudo");
  if (crudo) crudo.textContent = "\u00a0";
  if (sensor === "radar") limpiarDatosRadar();
}

// Pone en gris todas las tarjetas de sensores de un nodo
function limpiarTarjetasDeNodo(id) {
  if (id === "esp32c6") {
    limpiarAmbiente();
  } else {
    for (const sensor of TARJETAS_PRESENCIA[id]) limpiarPresencia(sensor);
  }
  // olvidar los ultimos valores de presencia de este nodo, para que al volver
  // el primer "true" si cuente como cambio
  for (const clave in ultimoPresencia) {
    if (clave.startsWith(id + "/")) delete ultimoPresencia[clave];
  }
}

// ---- Radar LD2410C: dos indicadores (UART y pin OUT) + distancia, energia y tipo ----

// Pinta una "pastilla" de indicador. valor: true, false o null (dato invalido / sin datos)
function pintarIndicador(id, nombre, valor, textoSi, textoNo) {
  const pastilla = document.getElementById(id);
  pastilla.className = "indicador" + (valor === true ? " on" : "");   // "on" = cian
  let texto = "—";
  if (valor === true) texto = textoSi;
  if (valor === false) texto = textoNo;
  pastilla.textContent = nombre + ": " + texto;
}

// Llena los datos del radar. Cada campo se valida por separado; si uno viene
// mal se muestra "—" y los demas siguen funcionando.
function pintarDatosRadar(d) {
  // presencia ya se valido antes de llamar a esta funcion (es booleano)
  pintarIndicador("radar-uart", "UART", d.presencia, "detecta", "libre");
  pintarIndicador("radar-pin", "Pin OUT", esBooleano(d.pin) ? d.pin : null, "activo", "inactivo");

  const distanciaOk = esNumero(d.distancia) && d.distancia >= 0;
  document.getElementById("radar-distancia").textContent =
    distanciaOk ? d.distancia + " cm" : "—";

  const energiaOk = esNumero(d.energia) && d.energia >= 0 && d.energia <= 100;
  document.getElementById("radar-energia").textContent =
    energiaOk ? d.energia + " / 100" : "—";

  document.getElementById("radar-tipo").textContent =
    TIPOS_RADAR.includes(d.tipo) ? d.tipo : "—";
}

// Regresa los datos del radar a "—" (nodo caido o sin broker)
function limpiarDatosRadar() {
  pintarIndicador("radar-uart", "UART", null);
  pintarIndicador("radar-pin", "Pin OUT", null);
  for (const id of ["radar-distancia", "radar-energia", "radar-tipo"]) {
    document.getElementById(id).textContent = "—";
  }
}

// ===================== GRAFICA (LIVE e historial, canvas) =====================

const canvas = document.getElementById("grafica");
const ctx = canvas.getContext("2d");

// Lo que el usuario eligio arriba de la grafica
let rangoActual = "LIVE";              // "LIVE", "1H", "1D", "7D" o "15D"
let sensorActual = SENSOR_INICIAL;     // una clave de SENSORES_GRAFICA

// Clave de una serie en seriesLive, ej. "esp32c6/dht11|temp"
function claveSerie(serie) {
  return serie.topic + "|" + serie.campo;
}

// true si el valor sirve para la serie: es numero y esta dentro de min/max (si los tiene)
function valorValido(serie, valor) {
  if (!esNumero(valor)) return false;
  if (serie.min !== undefined && valor < serie.min) return false;
  if (serie.max !== undefined && valor > serie.max) return false;
  return true;
}

// Guarda en memoria los puntos en vivo de TODAS las series que salen de este topic
// (no solo las del sensor que se esta viendo) y redibuja si hace falta.
//   topic: ej. "esp32c6/dht11"     d: el JSON ya convertido a objeto
function guardarEnVivo(topic, d) {
  // la misma serie (topic|campo) puede aparecer en dos sensores de la tabla;
  // aqui se anotan las ya guardadas para no meter el mismo punto dos veces
  const yaGuardadas = new Set();

  for (const clave in SENSORES_GRAFICA) {
    for (const serie of SENSORES_GRAFICA[clave].series) {
      const k = claveSerie(serie);
      if (serie.topic !== topic || yaGuardadas.has(k)) continue;
      if (!valorValido(serie, d[serie.campo])) continue;

      if (!seriesLive[k]) seriesLive[k] = [];          // primera vez: lista vacia
      seriesLive[k].push({ t: Date.now(), v: d[serie.campo] });
      if (seriesLive[k].length > MAX_PUNTOS) seriesLive[k].shift();
      yaGuardadas.add(k);
    }
  }
  if (yaGuardadas.size > 0) redibujarLive();
}

// Redibuja la grafica en vivo, pero solo si el usuario esta viendo LIVE.
// Como los puntos se guardan siempre, al volver a LIVE (o cambiar de sensor)
// la grafica ya trae lo que llego mientras se veia otra cosa.
function redibujarLive() {
  if (rangoActual !== "LIVE") return;
  const sensor = SENSORES_GRAFICA[sensorActual];
  const lineas = sensor.series.map(serie => ({
    puntos: seriesLive[claveSerie(serie)] || [],
    color: serie.color
  }));
  dibujarGrafica(lineas, "Esperando datos...", 0, false, sensor.unidad);
}

// Dibuja una o varias lineas en el canvas.
//   lineas:   lista de { puntos: [{t, v}, ...], color: "#22c1c3" }
//   mensaje:  texto que se muestra si no hay al menos 2 puntos en total
//   pasoMs:   separacion normal entre puntos del historial. Si dos puntos seguidos
//             estan a mas de 2.5 pasos, la linea se corta (hubo un hueco sin datos
//             porque el nodo estaba apagado). En LIVE se pasa 0 = nunca cortar.
//   conFecha: true para que las etiquetas lleven el dia (7 D y 15 D)
//   unidad:   texto que se escribe arriba del eje Y (ej. "°C")
function dibujarGrafica(lineas, mensaje, pasoMs, conFecha, unidad) {
  const W = canvas.width, H = canvas.height;
  const margenInf = 28, margenSup = 24, margenDer = 10;
  ctx.clearRect(0, 0, W, H);

  // todos los puntos juntos, para calcular los limites de los ejes
  const todos = [];
  for (const l of lineas) todos.push(...l.puntos);
  if (todos.length < 2) {
    ctx.fillStyle = "#8a96a1";
    ctx.font = "16px system-ui";
    ctx.fillText(mensaje, 44, H / 2);
    return;
  }

  // rango del eje Y con un poco de aire arriba y abajo (8 % del rango, minimo 0.5)
  const valores = todos.map(p => p.v);
  const minDato = Math.min(...valores), maxDato = Math.max(...valores);
  const aire = Math.max(0.5, (maxDato - minDato) * 0.08);
  const minV = minDato - aire, maxV = maxDato + aire;
  const minT = Math.min(...todos.map(p => p.t));
  const maxT = Math.max(...todos.map(p => p.t));

  // etiquetas del eje Y: con 1 decimal si el rango es chico (24.3 °C),
  // sin decimales si es grande (1013 hPa, 4095 de luz)
  ctx.font = "12px monospace";
  const decimales = maxV - minV < 10 ? 1 : 0;
  const etiquetasY = [0, 1, 2, 3].map(i => (minV + (maxV - minV) * i / 3).toFixed(decimales));
  // el margen izquierdo se ajusta a la etiqueta mas ancha (asi "4095" cabe)
  const margenIzq = Math.max(...etiquetasY.map(e => ctx.measureText(e).width)) + 12;

  const x = t => margenIzq + (t - minT) / (maxT - minT || 1) * (W - margenIzq - margenDer);
  const y = v => margenSup + (1 - (v - minV) / (maxV - minV)) * (H - margenSup - margenInf);

  // lineas guia y etiquetas del eje Y
  ctx.strokeStyle = "#1f2a33";
  ctx.fillStyle = "#8a96a1";
  ctx.lineWidth = 1;
  etiquetasY.forEach((texto, i) => {
    const v = minV + (maxV - minV) * i / 3;
    ctx.beginPath();
    ctx.moveTo(margenIzq, y(v));
    ctx.lineTo(W - margenDer, y(v));
    ctx.stroke();
    ctx.fillText(texto, 4, y(v) + 4);
  });

  // unidad arriba del eje Y
  ctx.fillText(unidad, 4, 12);

  // etiquetas de hora (inicio a la izquierda, fin pegado a la derecha), en 12 horas.
  // La de la derecha se mide con measureText porque "10:05:03 a.m." es mas
  // larga que "9:05:03 a.m."; asi nunca se sale del canvas.
  const formato = conFecha ? formatoFechaHora : formatoHora;
  const horaInicio = formato(minT);
  const horaFin = formato(maxT);
  ctx.fillText(horaInicio, margenIzq, H - 8);
  ctx.fillText(horaFin, W - margenDer - ctx.measureText(horaFin).width, H - 8);

  // una linea por serie
  for (const l of lineas) {
    if (l.puntos.length < 2) continue;
    ctx.strokeStyle = l.color;
    ctx.lineWidth = 3;
    ctx.beginPath();
    l.puntos.forEach((p, i) => {
      // ¿hay un hueco grande desde el punto anterior? entonces no se une
      const hueco = i > 0 && pasoMs > 0 && p.t - l.puntos[i - 1].t > pasoMs * 2.5;
      if (i === 0 || hueco) ctx.moveTo(x(p.t), y(p.v));   // empezar tramo nuevo
      else ctx.lineTo(x(p.t), y(p.v));                     // seguir la linea
    });
    ctx.stroke();
  }
}

// ===================== HISTORIAL (API PostgREST) =====================

// Pide a /rpc/historial la serie de un campo y la convierte a puntos {t, v}.
// NUNCA lanza error: si la API no responde, tarda demasiado o manda algo raro,
// avisa en la consola (F12) y regresa [] para que la grafica no se rompa.
async function pedirSerie(topic, campo, desdeIso, paso) {
  const url = API_URL + "/rpc/historial"
    + "?p_topic=" + encodeURIComponent(topic)
    + "&p_campo=" + encodeURIComponent(campo)
    + "&p_desde=" + encodeURIComponent(desdeIso)
    + "&p_paso=" + encodeURIComponent(paso);

  // AbortController cancela el fetch si pasa TIEMPO_ESPERA_API_MS sin respuesta
  const control = new AbortController();
  const temporizador = setTimeout(() => control.abort(), TIEMPO_ESPERA_API_MS);

  try {
    const respuesta = await fetch(url, { signal: control.signal });
    if (!respuesta.ok) throw new Error("HTTP " + respuesta.status);
    const filas = await respuesta.json();     // [{ instante: "...", valor: 24.3 }, ...]
    if (!Array.isArray(filas)) throw new Error("la respuesta no es una lista");

    const puntos = [];
    for (const fila of filas) {
      const t = Date.parse(fila.instante);    // texto ISO -> milisegundos
      if (Number.isFinite(t) && esNumero(fila.valor)) puntos.push({ t, v: fila.valor });
    }
    return puntos;
  } catch (error) {
    console.warn("Historial de " + topic + " (" + campo + "):", error.message);
    return [];
  } finally {
    clearTimeout(temporizador);
  }
}

// Pide el historial de todas las series del sensor elegido para un rango y lo dibuja.
async function mostrarHistorial(clave) {
  const rango = RANGOS[clave];
  const sensorPedido = sensorActual;          // para saber si cambio mientras esperamos
  const sensor = SENSORES_GRAFICA[sensorPedido];
  dibujarGrafica([], "Cargando historial...", 0, false, sensor.unidad);

  // desde = ahora menos las horas del rango, en formato ISO (ej. "2026-11-30T06:00:00.000Z")
  const desde = new Date(Date.now() - rango.horas * 60 * 60 * 1000).toISOString();

  // todas las peticiones salen al mismo tiempo; await espera a que terminen todas
  const resultados = await Promise.all(
    sensor.series.map(serie => pedirSerie(serie.topic, serie.campo, desde, rango.paso))
  );

  // Mientras esperabamos, el usuario pudo cambiar de rango, de sensor o volver
  // a LIVE: en ese caso esta respuesta ya no sirve y no se dibuja.
  if (rangoActual !== clave || sensorActual !== sensorPedido) return;

  const lineas = sensor.series.map((serie, i) => ({ puntos: resultados[i], color: serie.color }));
  dibujarGrafica(lineas, "Sin historial para este rango", rango.pasoMs, rango.horas > 24, sensor.unidad);
}

// Dibuja lo que toque: LIVE o el historial del rango elegido
function actualizarGrafica() {
  if (rangoActual === "LIVE") redibujarLive();
  else mostrarHistorial(rangoActual);
}

// ---- Botones de rango: LIVE / 1 H / 1 D / 7 D / 15 D (cada uno trae su rango en data-rango) ----
const botonesRango = document.querySelectorAll(".rangos button");

function elegirRango(clave) {
  rangoActual = clave;
  for (const boton of botonesRango) {
    boton.classList.toggle("activo", boton.dataset.rango === clave);
  }
  actualizarGrafica();   // si se pulsa otra vez el mismo rango, recarga el historial
}

for (const boton of botonesRango) {
  boton.addEventListener("click", () => elegirRango(boton.dataset.rango));
}

// ---- Selector de sensor (los botones se crean desde SENSORES_GRAFICA) ----
const selectorSensor = document.getElementById("selectorSensor");

for (const clave in SENSORES_GRAFICA) {
  const boton = document.createElement("button");
  boton.textContent = SENSORES_GRAFICA[clave].nombre;
  boton.dataset.sensor = clave;
  boton.addEventListener("click", () => elegirSensor(clave));
  selectorSensor.appendChild(boton);
}

// Cambia el sensor de la grafica: boton activo, titulo, leyenda y grafica
function elegirSensor(clave) {
  sensorActual = clave;
  const sensor = SENSORES_GRAFICA[clave];

  for (const boton of selectorSensor.children) {
    boton.classList.toggle("activo", boton.dataset.sensor === clave);
  }
  document.getElementById("tituloGrafica").textContent = sensor.nombre + " en el tiempo";

  // leyenda: un circulito del color de cada serie y su etiqueta
  const leyenda = document.getElementById("leyendaGrafica");
  leyenda.textContent = "";                    // borrar la leyenda anterior
  for (const serie of sensor.series) {
    const item = document.createElement("span");
    const circulo = document.createElement("i");
    circulo.style.background = serie.color;
    item.append(circulo, serie.etiqueta);
    leyenda.appendChild(item);
  }

  actualizarGrafica();
}

// ===================== MQTT =====================

const pildora = document.getElementById("estadoBroker");
const textoBroker = document.getElementById("textoBroker");

// ¿De donde vienen los datos MQTT?
//   - En la app de escritorio (Electron), preload.js crea window.puenteMqtt:
//     main.js se conecta por TCP (1883) y nos pasa los eventos por ese puente.
//   - En un navegador normal no existe: nos conectamos nosotros por WebSocket (9001).
const puente = window.puenteMqtt;
const usarPuente = typeof puente === "object" && puente !== null;

// Solo son textos para la pastilla y la bitacora (la conexion TCP la hace main.js)
const DIRECCION_BROKER = usarPuente ? "mqtt://10.42.0.1:1883" : BROKER_URL;
const TIPO_CONEXION = usarPuente ? "TCP 1883" : "WebSocket 9001";

// Se llama cada vez que hay conexion con el broker (la primera y al reconectar).
function alConectar() {
  pildora.className = "pildora ok";
  textoBroker.textContent = "Broker conectado · " + TIPO_CONEXION;

  if (!primeraConexion) {
    agregarEvento("t-ok", "Conexión con el broker restablecida", DIRECCION_BROKER);
  }
  primeraConexion = false;
  brokerConectado = true;

  // Los nodos pasan de "desconocido" a "Sin datos": sus status retenidos
  // llegan en cuanto nos suscribimos y los actualizan (sin eventos).
  for (const id in NODOS) {
    delete estadoNodo[id];
    pintarNodo(id);
  }
  mostrarConfianzaFija("--", "", "Esperando datos de los nodos...");
  // la suscripcion la hace quien maneja la conexion (ver el final del archivo)
}

// Se llama con "close", "offline" y "reconnect". Puede llamarse varias veces
// seguidas (una por cada reintento); el evento de la bitacora sale solo una vez.
function perderConexion() {
  pildora.className = "pildora aviso";
  textoBroker.textContent = "Reconectando…";

  // Sin broker no sabemos si los nodos estan vivos: estado "desconocido".
  // NO se anotan eventos de "nodo caído" por esto.
  for (const id in NODOS) {
    estadoNodo[id] = "desconocido";
    pintarNodo(id);
    limpiarTarjetasDeNodo(id);
  }
  mostrarConfianzaFija("INDETERMINADA", "indeterminada",
    "Sin conexión con el broker: no se sabe si los nodos del cluster están activos.");

  if (brokerConectado) {           // solo la primera vez de cada perdida
    brokerConectado = false;
    agregarEvento("t-mal", "Conexión con el broker perdida", "Reintentando cada 2 s · " + DIRECCION_BROKER);
  }
}

// Anota un evento en la bitacora cuando un sensor de presencia pasa a true.
// No anota nada si:
//   - el mensaje es retenido (valor viejo al recargar),
//   - el valor es false, o ya era true antes (no hubo cambio),
//   - no han pasado "esperaMs" desde el ultimo evento de ese sensor (rebote).
//   clave:   el topic, sirve para recordar el valor anterior de cada sensor
//   titulo:  texto del evento (ej. "Presencia detectada")
//   detalle: texto pequeño del evento (ej. "UNO R4 WiFi · PIR")
function revisarPresencia(clave, valor, titulo, detalle, esRetenido, esperaMs) {
  const anterior = ultimoPresencia[clave];
  ultimoPresencia[clave] = valor;
  if (esRetenido || valor !== true || anterior === true) return;

  const ahora = Date.now();
  const ultimo = ultimoEvento[clave] || 0;       // 0 = nunca se ha anotado
  if (ahora - ultimo < esperaMs) return;         // muy pronto: es rebote
  ultimoEvento[clave] = ahora;

  agregarEvento("t-info", titulo, detalle);
}

// Procesa UN mensaje MQTT, venga de WebSocket o del puente de Electron.
//   topic:    texto, ej. "esp32c6/dht11"
//   texto:    el payload ya convertido a texto (JSON)
//   retenido: true si es un valor guardado (viejo) que manda el broker, por
//             ejemplo al recargar la pagina. Se muestra en pantalla pero NO
//             genera eventos.
function procesarMensaje(topic, texto, retenido) {
  if (typeof topic !== "string" || typeof texto !== "string") return;
  const [id, sensor] = topic.split("/");
  if (!(id in NODOS)) return;

  let d;
  try {
    d = JSON.parse(texto);
  } catch (error) {
    return;   // no era JSON
  }
  // JSON.parse tambien acepta "5" o "null"; nosotros solo usamos objetos {...}
  if (typeof d !== "object" || d === null) return;

  const placa = NODOS[id].placa;

  // ---- status del nodo (online/offline + ip) ----
  if (sensor === "status") {
    if (d.estado !== "online" && d.estado !== "offline") return;   // estado invalido

    const anterior = estadoNodo[id];
    estadoNodo[id] = d.estado;
    // la ip es opcional (el LWT "offline" puede no traerla); si no viene, se deja la anterior
    if (typeof d.ip === "string" && d.ip !== "") ipNodo[id] = d.ip;
    pintarNodo(id);
    if (d.estado === "offline") limpiarTarjetasDeNodo(id);   // sus tarjetas a gris

    if (!retenido && anterior !== d.estado) {
      if (d.estado === "offline") {
        agregarEvento("t-mal", placa + " caído", "LWT recibido en " + topic);
      } else {
        // ipNodo[id] ya esta validada arriba (si el mensaje no traia ip, es la ultima conocida)
        agregarEvento("t-ok", placa + " en línea", "Conexión MQTT establecida · " + formatoIp(ipNodo[id]));
      }
    }
    calcularConfianza(!retenido);
    return;
  }

  // ---- lecturas de sensores ----
  // Si el nodo esta caido ignoramos sus lecturas: un valor retenido viejo
  // (por ejemplo del PIR) no debe pintar como vivo a un nodo muerto.
  if (estadoNodo[id] === "offline") return;

  // puntos en vivo de la grafica (todas las series de SENSORES_GRAFICA con este topic)
  guardarEnVivo(topic, d);

  // Cada valor se revisa antes de usarlo; si no es valido simplemente se ignora.
  if (topic === "esp32c6/dht11") {
    if (esNumero(d.temp)) {
      document.getElementById("tempDht").textContent = conUnDecimal(d.temp);
      quitarGris("tarjeta-temp");
      ultimaTempDht = d.temp;
      mostrarTemperaturas();          // actualiza la diferencia con el BMP180
    }
    if (esNumero(d.hum)) {
      // la humedad se muestra como entero (51.4 -> 51)
      document.getElementById("humedad").textContent = Math.round(d.hum);
      quitarGris("tarjeta-hum");
    }
  } else if (topic === "esp32c6/bmp180") {
    if (esNumero(d.presion)) {
      document.getElementById("presion").textContent = conUnDecimal(d.presion);
      quitarGris("tarjeta-presion");
    }
    if (esNumero(d.temp)) {
      ultimaTempBmp = d.temp;
      mostrarTemperaturas();          // linea "BMP180: x °C" y la diferencia
    }
  } else if (topic === "esp32c6/ldr") {
    // el ADC del ESP32-C6 es de 12 bits: solo se aceptan valores de 0 a 4095
    if (esNumero(d.luz) && d.luz >= 0 && d.luz <= LDR_MAX) {
      mostrarLuz(d.luz);
      quitarGris("tarjeta-luz");
    }
  } else if (topic === "unor4wifi/pir") {
    if (!esBooleano(d.movimiento)) return;
    // al terminar un movimiento el UNO R4 manda cuanto duro (segundos, 1 decimal)
    let detalle = "";
    if (d.movimiento) detalle = "Movimiento en curso";
    else if (esNumero(d.duracion)) detalle = "El último movimiento duró " + conUnDecimal(d.duracion) + " s";
    pintarPresencia("pir", d.movimiento, "Detectado", "Libre", detalle, retenido);
    revisarPresencia(topic, d.movimiento, "Presencia detectada", placa + " · PIR", retenido, 0);

  } else if (topic === "unor4wifi/radar") {
    if (!esBooleano(d.presencia)) return;
    // el valor grande sigue siendo "presencia" (UART); abajo van los dos indicadores
    pintarPresencia("radar", d.presencia, "Detectado", "Libre", "", retenido);
    pintarDatosRadar(d);
    revisarPresencia(topic, d.presencia, "Presencia detectada", placa + " · radar LD2410C", retenido, 0);

  } else if (topic === "nanoesp32/ky002") {
    if (!esBooleano(d.vibracion)) return;
    pintarPresencia("vibracion", d.vibracion, "Detectada", "Sin vibración", "", retenido);
    mostrarCrudo("vibracion", "vibracion", d.vibracion);
    revisarPresencia(topic, d.vibracion, "Vibración detectada", placa + " · KY-002", retenido, 0);

  } else if (topic === "nanoesp32/lm393") {
    if (!esBooleano(d.ruido)) return;
    pintarPresencia("ruido", d.ruido, "Ruido", "Silencio", "", retenido);
    mostrarCrudo("ruido", "ruido", d.ruido);
    // aqui si va la espera, para que el rebote no llene la bitacora
    revisarPresencia(topic, d.ruido, "Ruido detectado", placa + " · LM393", retenido, ESPERA_RUIDO_MS);
  }
}

// ---- Conectar: por el puente de Electron (TCP) o por WebSocket ----
// En los dos casos entran a las mismas funciones: alConectar, perderConexion
// y procesarMensaje. Solo cambia de donde vienen los eventos.
if (usarPuente) {
  // App de escritorio: main.js ya se suscribe a <placa>/# al conectar.
  puente.on("connect", alConectar);
  puente.on("desconexion", perderConexion);
  // m = { topic, texto, retain }; retain se valida como booleano (=== true)
  puente.on("message", (m) => procesarMensaje(m.topic, m.texto, m.retain === true));
  puente.listo();   // ya escuchamos: main.js puede conectarse al broker

} else {
  // Navegador: conexion por WebSocket con mqtt.min.js (igual que antes)
  const cliente = mqtt.connect(BROKER_URL, OPCIONES_MQTT);

  cliente.on("connect", () => {
    alConectar();
    // unica suscripcion (con resubscribe: false, mqtt.js no repite la suya)
    for (const id in NODOS) cliente.subscribe(id + "/#");
  });

  cliente.on("close", perderConexion);
  cliente.on("offline", perderConexion);
  cliente.on("reconnect", perderConexion);

  // mqtt.js emite "error" (por ejemplo "Keepalive timeout"). Si nadie lo escucha
  // queda como error sin atrapar; aqui solo lo mostramos en la consola (F12).
  cliente.on("error", (error) => {
    console.warn("MQTT:", error.message);
  });

  // mensaje llega como bytes: se pasa como texto; paquete.retain dice si es retenido
  cliente.on("message", (topic, mensaje, paquete) => {
    procesarMensaje(topic, mensaje.toString(), paquete.retain);
  });
}

// estado inicial de la grafica: sensor por defecto (crea titulo y leyenda) en LIVE
elegirSensor(SENSOR_INICIAL);
