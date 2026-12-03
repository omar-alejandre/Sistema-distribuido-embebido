// App de escritorio: abre una ventana de Electron y carga la misma pagina web
// del dashboard (../Pagina_web/index.html). No se copia ningun archivo, asi que
// cualquier cambio en Pagina_web aparece tambien aqui.
//
// Diferencia con el navegador: aqui la conexion MQTT NO es por WebSocket.
// Este archivo (proceso principal, con Node) se conecta al broker por TCP
// (puerto 1883) y le pasa los eventos a la pagina por IPC, a traves de
// preload.js, que crea window.puenteMqtt en la pagina.

// app: controla el ciclo de vida del programa
// BrowserWindow: crea ventanas (cada una es como una pestaña de Chrome)
// ipcMain: recibe mensajes que manda la pagina (via preload.js)
const { app, BrowserWindow, ipcMain } = require("electron");
const path = require("path");
const mqtt = require("mqtt");   // paquete npm "mqtt" (instalado en node_modules)

// ===================== CONFIGURACION MQTT =====================

const BROKER_URL = "mqtt://10.42.0.1:1883";   // TCP puro, sin WebSocket

// Mismas ideas que en app.js:
//   keepalive: 5       -> si en ~7.5 s no responde el broker, se da por perdido
//   reconnectPeriod    -> reintenta cada 2 s
//   clientId           -> nombre fijo de este cliente en el broker
const OPCIONES_MQTT = { keepalive: 5, reconnectPeriod: 2000, clientId: "app_escritorio" };

// Un topic por placa (todas sus lecturas y su status)
const TOPICS = ["esp32c6/#", "unor4wifi/#", "nanoesp32/#"];

let ventana = null;   // la ventana principal
let cliente = null;   // el cliente MQTT (se crea cuando la pagina esta lista)

// ===================== VENTANA =====================

// Donde esta la pagina web (index.html):
//   - Con "npm start" (app.isPackaged = false): se usa la original, que esta
//     junto a esta carpeta: __dirname es App_escritorio, subimos un nivel y
//     entramos a Pagina_web.
//   - En el AppImage (app.isPackaged = true): electron-builder copio la pagina
//     a la carpeta "resources" del paquete (ver "extraResources" en
//     package.json); process.resourcesPath apunta a esa carpeta.
// path.join arma la ruta correcta en cualquier sistema.
function rutaPagina() {
  if (app.isPackaged) {
    return path.join(process.resourcesPath, "Pagina_web", "index.html");
  }
  return path.join(__dirname, "..", "Pagina_web", "index.html");
}

function crearVentana() {
  ventana = new BrowserWindow({
    width: 1280,
    height: 800,
    title: "Red de sensores",
    backgroundColor: "#0b0f13",   // mismo fondo oscuro de la pagina: evita el destello blanco al abrir
    autoHideMenuBar: true,         // oculta la barra de menu (Archivo, Editar, ...)
    // icono de la ventana (barra de tareas). build/icon.png esta junto a este
    // archivo y tambien se mete en el AppImage ("files" en package.json),
    // asi que la misma ruta sirve con npm start y empaquetada.
    icon: path.join(__dirname, "build", "icon.png"),
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),   // crea window.puenteMqtt
      contextIsolation: true,      // la pagina y el preload no comparten variables
      nodeIntegration: false       // la pagina NO puede usar require ni Node
    }
  });

  // Quita el menu por completo (con autoHideMenuBar todavia saldria al presionar Alt)
  ventana.removeMenu();

  ventana.loadFile(rutaPagina());

  ventana.on("closed", () => { ventana = null; });
}

// ===================== MQTT POR TCP =====================

// Manda un evento a la pagina, solo si la ventana sigue abierta.
function enviarAPagina(canal, datos) {
  if (ventana && !ventana.isDestroyed()) {
    ventana.webContents.send(canal, datos);
  }
}

// Se conecta al broker y reenvia sus eventos a la pagina.
function conectarBroker() {
  // Si ya habia un cliente (la pagina se recargo), se cierra y se crea otro:
  // asi el broker vuelve a mandar los retenidos y la pagina se llena de nuevo.
  if (cliente) cliente.end(true);

  cliente = mqtt.connect(BROKER_URL, OPCIONES_MQTT);

  cliente.on("connect", () => {
    // Suscripcion en cada (re)conexion: la sesion nueva del broker no la recuerda
    cliente.subscribe(TOPICS);
    enviarAPagina("mqtt-conectado");
  });

  // "close" sale cada vez que se cae la conexion o falla un reintento;
  // "offline" cuando el cliente se queda sin conexion. Para la pagina son lo mismo.
  cliente.on("close", () => enviarAPagina("mqtt-desconectado"));
  cliente.on("offline", () => enviarAPagina("mqtt-desconectado"));

  // payload llega como Buffer (bytes): se manda como texto.
  // packet.retain = true si es un valor guardado por el broker (viejo).
  cliente.on("message", (topic, payload, packet) => {
    enviarAPagina("mqtt-mensaje", {
      topic: topic,
      texto: payload.toString(),
      retain: packet.retain
    });
  });

  // Sin este manejador, un error (ej. "connect ECONNREFUSED") cerraria el programa.
  cliente.on("error", (error) => {
    console.warn("MQTT:", error.message);
  });
}

// La pagina avisa que ya registro sus callbacks (puenteMqtt.listo()): conectamos.
ipcMain.on("mqtt-listo", conectarBroker);

// ===================== CICLO DE VIDA =====================

// Electron avisa cuando ya esta listo para crear ventanas
app.whenReady().then(crearVentana);

// Al cerrar la ultima ventana se cierra la conexion MQTT y se termina el programa
app.on("window-all-closed", () => {
  if (cliente) cliente.end(true);
  app.quit();
});
