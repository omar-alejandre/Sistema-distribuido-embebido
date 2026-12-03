// Preload: corre antes que la pagina y es el UNICO puente entre la pagina
// (que no tiene acceso a Node) y el proceso principal (main.js, que tiene
// la conexion MQTT por TCP).
//
// contextBridge.exposeInMainWorld crea window.puenteMqtt en la pagina.
// La pagina solo ve lo que ponemos aqui; no puede usar ipcRenderer directo.

const { contextBridge, ipcRenderer } = require("electron");

// Nombre del evento que usa la pagina -> canal IPC por el que lo manda main.js
const CANALES = {
  connect: "mqtt-conectado",         // se conecto (o reconecto) al broker
  desconexion: "mqtt-desconectado",  // se perdio la conexion ("close" u "offline")
  message: "mqtt-mensaje"            // llego un mensaje: { topic, texto, retain }
};

contextBridge.exposeInMainWorld("puenteMqtt", {
  // Registra una funcion para un evento. Ejemplo:
  //   puenteMqtt.on("message", (m) => console.log(m.topic, m.texto, m.retain));
  on(evento, callback) {
    const canal = CANALES[evento];
    if (!canal || typeof callback !== "function") return;   // evento desconocido: se ignora
    // ipcRenderer pasa primero un objeto del evento IPC que no necesitamos (_e);
    // a la pagina solo le pasamos los datos.
    ipcRenderer.on(canal, (_e, datos) => callback(datos));
  },

  // La pagina lo llama cuando YA registro sus callbacks. Hasta entonces main.js
  // no se conecta, para que no se pierdan el "connect" ni los mensajes retenidos.
  listo() {
    ipcRenderer.send("mqtt-listo");
  }
});
