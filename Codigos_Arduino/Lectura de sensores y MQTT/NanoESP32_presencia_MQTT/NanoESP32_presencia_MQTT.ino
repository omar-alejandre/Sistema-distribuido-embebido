#include <WiFi.h>
#include <PubSubClient.h>
#include "secrets.h"   // SSID_LOCAL, PASS_LOCAL, SERVIDOR_IP 

WiFiClient clienteWiFi;// WiFiClient es la clase que abre una conexión TCP desde la placa hacia un servidor de la red (en este caso la laptop). 
//Se usa después de WiFi.begin(), cuando la placa ya tiene IP. Sirve para usar servicios que funcionan sobre TCP como MQTT o HTTP, creamos un objeto para 

PubSubClient mqtt(clienteWiFi);// el objeto mqtt sabe armar y leer los paquetes MQTT, pero no sabe por dónde enviarlos, y por eso le pasamos el objeto clienteWiFi       

// pin digital del microfono
#define pin_MIC 3

// pin digital del KY-002
#define pin_KY 2

//variable global para guardar el ultimo valor del sensor de vibracion
int valorAnteriorKY = 0;

// variables globales para guardar los milisegundos en donde hubo ruido y guardar el estado del pin
unsigned long ultimoRuido = 0;// para guardar el tiempo donde hubo ruido
int estadoRuido = 0;// para guardar el estado

// variable para guardar el tiempo de la ultima lectura
unsigned long UltimoValorLeido = 0;  

// variable global para la ip
String ip = "";

void setup() {
  Serial.begin(9600);

// ======== conexion a una red ===============
  WiFi.begin(SSID_LOCAL, PASS_LOCAL); // busca la red y luego introduce la contraseña de la red

  while (WiFi.status() != WL_CONNECTED) {// si es diferente de conectado, WiFi.status() nos dice en qué punto está la conexión con el router en ese momento
    delay(500);
    Serial.print(".");
  }

// ======== conexion a MQTT ================
  mqtt.setServer(SERVIDOR_IP, 1883);// con esta funcion es le decimos que de este dispositivo o servidor queremos acceder a este pruerto donde esta el servicio MQTT, 
  //para decir a que dispositivo servidor se le pone la ip del dispositivo o servidor
  mqtt.setKeepAlive(5);// si en 5s el cliente ya no responde, el broker lo da por caido o desconectado, de esta forma se entenera el broker que el cliente se desconecto, una vez pase este tiempo manda el mensaje de mensajeOffline

  //configuracion del pin del microfono
  pinMode(pin_MIC, INPUT);

  //configuracion del pin del KY-002
  pinMode(pin_KY, INPUT);
}

void loop() {
// ============= verificacion de coneccion con MQTT ==========
while (!mqtt.connected()) {// la funcion mqtt.connected() Verifica si la sesión MQTT esta activa y devuelve true si sí y false si no, 
  //Mientras este desconectado vueleve a intentar conectarse, una vez que la condicion if (mqtt.connect("nanoesp32")) de true se vuelve a verificar en el while, 
  //ahora seria true con not cambia a false y se sale del ciclo

    ip = WiFi.localIP().toString();// obtiene la direccion ip y la convierte a string
    Serial.print("Conectando a MQTT... ");
    String mensajeOffline = "{\"estado\":\"offline\",\"ip\":\"" + ip + "\"}";
/*
  la funcion mqtt.connect() es la que conecta a mqtt. Usa la direccion IP del servidor (Laptop)
  y el puerto que se guardaron antes con mqtt.setServer(), y manda un paquete al broker con:
   - el identificador: "nanoesp32", el nombre con el que el broker reconoce a ese cliente
   - la version del protocolo (MQTT 3.1.1)
   - el mensaje de ultima voluntad (LWT): el broker lo publica solo si el nodo se cae sin avisar

  Parametros: ID del cliente, topic del will, QoS (0: mandar solamente una vez el mensaje
  a los que estan suscritos al topic), retain (true: el broker guarda el mensaje y se lo entrega
  a cada suscriptor nuevo en el momento en que se suscribe al topic) y el mensaje.

  devuelve true si el broker acepto, false si no
*/
    if (mqtt.connect("nanoesp32", "nanoesp32/status", 0, true, mensajeOffline.c_str())) { 
      Serial.println("conectado");
      String mensajeOnline  = "{\"estado\":\"online\",\"ip\":\""  + ip + "\"}";// una vez conectado creamos un mensaje y lo publicamos en un topic llamado nanoesp32/status
      mqtt.publish("nanoesp32/status", mensajeOnline.c_str(), true);// el true sirve para que el broker guarde el mensaje y se lo entregue a cada suscriptor nuevo en el momento en que se suscribe al topic
    } else {// si el broker no acepta 
      Serial.print("fallo, codigo ");
      Serial.println(mqtt.state());//La funcion mqtt.state() devuelve en que estado esta el cliente con la coneccion MQTT, puede devolver valores diferentes segun el estado
      delay(2000); // espera y reintenta
    }
  }

mqtt.loop();// Mantiene el keep-alive mandando pings los cuales se usan para decirle al broker que sigue conectado y para que el broker conteste que sigue escuchando 
//y si fuera suscriptor recibiria y procesaria lo que llegara del broker, si despues de los segundos que se pusieron en mqtt.setKeepAlive(); ya no manda pings el clinete, el broker lo da por caido

  // ====================== sesnor de vibracion ===================
if(millis() - UltimoValorLeido >= 50){ // si el tiempo actual menos el tiempo transcurrido del ultimo valor leido es mayor o igual a 50
  UltimoValorLeido = millis();// guarda el tiempo transcurrido de este valor leido

  int valor = digitalRead(pin_KY);

  if (valor != valorAnteriorKY) {// si valor es diferente del ultimo valor guardado
    valorAnteriorKY = valor;// actualizamos el valor anterior con el nuevo valor
    if (valor == 1) {// si valor es 1
      Serial.println("[KY-002]: Hubo vibracion: " + String(valor)+" ");
      String mensajeKy = "{\"vibracion\":true}";
      mqtt.publish("nanoesp32/ky002", mensajeKy.c_str(), true);// el true sirve para que el broker guarde el mensaje y se lo entregue a cada suscriptor nuevo en el momento en que se suscribe al topic
    }
    else {
      Serial.println("[KY-002]: No hubo vibracion: " + String(valor)+" ");
      String mensajeKy = "{\"vibracion\":false}";
      mqtt.publish("nanoesp32/ky002", mensajeKy.c_str(), true);
    }
  }
}

// ====== microfono ===============
  int valor = digitalRead(pin_MIC);

    if (valor == 1 && estadoRuido == 0) {   // si el valor es 1 y estadoRuido es 0, quiere decir que hubo un cambio real de silencio a ruido 
      ultimoRuido = millis();// cuando alla ruido guardamos el tiempo
      estadoRuido = 1;// actualizamos el esatdo del pin
      Serial.println("[LM393]: Ruido detectado: " + String(estadoRuido));
      String mensajeMic = "{\"ruido\":true}";
      mqtt.publish("nanoesp32/lm393", mensajeMic.c_str(), true);
    }
    if (estadoRuido == 1 && millis() - ultimoRuido >= 1000){//si estadoRuido es 1 y si el tiempo actual menos el timpo del ultimo ruido es mayor o igual a 1000, quiere decir que ya paso 1 segundo sin ruido, entonces es silencio
      estadoRuido = 0;// actualizamos el estado del pin
      Serial.println("[LM393]: Silencio: " + String(estadoRuido));
      String mensajeMic = "{\"ruido\":false}";
      mqtt.publish("nanoesp32/lm393", mensajeMic.c_str(), true);
    }
}