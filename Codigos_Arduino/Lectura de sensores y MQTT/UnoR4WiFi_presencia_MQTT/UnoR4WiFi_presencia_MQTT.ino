#include <ld2410.h>
#include <WiFiS3.h>   // R4: la libreria del R4 es WiFiS3.h, no WiFi.h
#include <PubSubClient.h>
#include "secrets.h"   // SSID_LOCAL, PASS_LOCAL, SERVIDOR_IP

WiFiClient clienteWiFi;// WiFiClient es la clase que abre una conexión TCP desde la placa hacia un servidor de la red (en este caso la laptop). 
//Se usa después de WiFi.begin(), cuando la placa ya tiene IP. Sirve para usar servicios que funcionan sobre TCP como MQTT o HTTP, creamos un objeto para heredar las funciones de la clase

PubSubClient mqtt(clienteWiFi);// el objeto mqtt sabe armar y leer los paquetes MQTT, pero no sabe por dónde enviarlos, y por eso le pasamos el objeto clienteWiFi   

ld2410 radar;  // objeto de la libreria

#define PIN_ld2410 3  // pin digital
const int PIN_PIR = 2;// pin digital donde esta conectado el sensor

int estadoAnterior = LOW;// incia con un estado
unsigned long inicioMovimiento = 0;// variable para guardar los segundos en el PIR

// variable global para guardar el tiempo de la ultima impresion
unsigned long ultimaImpresion = 0;

// variable global para la ip
String ip = "";

void setup() {
  Serial.begin(9600);

// ========= conectarse a una red ====================
WiFi.begin(SSID_LOCAL, PASS_LOCAL);
  /*
  WiFi.begin guarda el nombre de la red y la contraseña, empieza el proceso de conexión:

1. buscar la red (el router con ese nombre)
2. autenticarse (la contraseña)
3. asociarse al router
4. pedir una IP al DHCP 
  */

while (WiFi.status() != WL_CONNECTED) {// mientras sea diferente de conectado, WiFi.status() nos dice en qué punto está la conexión con el router en ese momento
    delay(500);
    Serial.print(".");
  }
 while (WiFi.localIP() == IPAddress(0, 0, 0, 0)) {// mientras la direccion IP sea 0.0.0.0
    delay(500);
    Serial.print("*");
  }

  // ============== conexion con MQTT =============

  mqtt.setServer(SERVIDOR_IP, 1883);// con esta funcion es le decimos que de este dispositivo o servidor queremos acceder a este pruerto donde esta el servicio MQTT, 
  //para decir a que dispositivo servidor se le pone la ip del dispositivo o servidor
  mqtt.setKeepAlive(5);// si en 5s el cliente ya no responde, el broker lo da por caido o desconectado, de esta forma se entenera el broker que el cliente se desconecto, una vez pase este tiempo manda el mensaje de mensajeOffline

// ====== PIR ======
  pinMode(PIN_PIR, INPUT);
  /*
  Serial.println("PIR: calentando 60 s, no te muevas frente al sensor...");
  delay(60000);
  Serial.println("PIR listo.");
  */

// ===== ld2410 ========
  pinMode(PIN_ld2410, INPUT);// configuramos el pin digital como entrada
  Serial1.begin(256000);  //incializamos la comunicacion serial con el LD2410
  Serial.println("Iniciando radar LD2410...");

  if (radar.begin(Serial1)) {// verifica si el LD2410 responde por serial1, radar.begin siempre ocupa el objeto de los puertos seriales, true si el radar respondió y false si no
    Serial.println("Radar conectado.");
  } else {
    Serial.println("Sin respuesta del radar. Revisa TX/RX, GND y el divisor.");
  }
}

void loop() {
  // ============= verificacion de coneccion con MQTT ==========
while (!mqtt.connected()) {// la funcion mqtt.connected() Verifica si la sesión MQTT esta activa y devuelve true si sí y false si no, 
  //Mientras este desconectado vueleve a intentar conectarse, una vez que la condicion if (mqtt.connect("unor4wifi")) de true se vuelve a verificar en el while, 
  //ahora seria true con not cambia a false y se sale del ciclo

    ip = WiFi.localIP().toString();// obtiene la direccion ip y la convierte a string
    Serial.print("Conectando a MQTT... ");
    String mensajeOffline = "{\"estado\":\"offline\",\"ip\":\"" + ip + "\"}";
/*
  la funcion mqtt.connect() es la que conecta a mqtt. Usa la direccion IP del servidor (Laptop)
  y el puerto que se guardaron antes con mqtt.setServer(), y manda un paquete al broker con:
   - el identificador: "unor4wifi", el nombre con el que el broker reconoce a ese cliente
   - la version del protocolo (MQTT 3.1.1)
   - el mensaje de ultima voluntad (LWT): el broker lo publica solo si el nodo se cae sin avisar

  Parametros: ID del cliente, topic del will, QoS (0: mandar solamente una vez el mensaje
  a los que estan suscritos al topic), retain (true: el broker guarda el mensaje y se lo entrega
  a cada suscriptor nuevo en el momento en que se suscribe al topic) y el mensaje.

  devuelve true si el broker acepto, false si no
*/
    if (mqtt.connect("unor4wifi", "unor4wifi/status", 0, true, mensajeOffline.c_str())) { 
      Serial.println("conectado");
      String mensajeOnline  = "{\"estado\":\"online\",\"ip\":\""  + ip + "\"}";// una vez conectado creamos un mensaje y lo publicamos en un topic llamado unor4wifi/status
      mqtt.publish("unor4wifi/status", mensajeOnline.c_str(), true);// el true sirve para que el broker guarde el mensaje y se lo entregue a cada suscriptor nuevo en el momento en que se suscribe al topic
    } else {// si el broker no acepta 
      Serial.print("fallo, codigo ");
      Serial.println(mqtt.state());//La funcion mqtt.state() devuelve en que estado esta el cliente con la coneccion MQTT, puede devolver valores diferentes segun el estado
      delay(2000); // espera y reintenta
    }
  }

  mqtt.loop();// Mantiene el keep-alive mandando pings los cuales se usan para decirle al broker que sigue conectado y para que el broker conteste que sigue escuchando 
//y si fuera suscriptor recibiria y procesaria lo que llegara del broker, si despues de los segundos que se pusieron en mqtt.setKeepAlive(); ya no manda pings el clinete, el broker lo da por caido

// ==== PIR =========
if (millis() >= 60000) { // si han pasado 60 segundos desde que se encio la placa

  int estado = digitalRead(PIN_PIR);//leemos el estado del pin 2

  if (estado != estadoAnterior) { // si estado es diferente del anterior
    if (estado == HIGH) {// si hubo un movimiento el pin se pone en HIGH
      inicioMovimiento = millis();// empieza a contar cuanto tiempo el sensor deja el pin en HIGH, esto depende de como este el potenciometro del sensor 
      Serial.print("[PIR]: MOVIMIENTO detectado |");
      String mensajePir = "{\"movimiento\":true}";
      mqtt.publish("unor4wifi/pir", mensajePir.c_str(), true);

    } else {// si el sensor ya dejo de poner el el pin HIGH entonces esta en LOW
      float duracion = (millis() - inicioMovimiento) / 1000.0;// milesegundos actales menos los milesegundos en que el pin estuvo en HIGH, dividimos el resultado entre 1000.0 para convertilos a segundos 
      Serial.print("[PIR]: Sin movimiento. El pin "+ String(PIN_PIR)+" estuvo en HIGH ");
      Serial.print(duracion, 1);//imprimimos los segundos con un decimal
      Serial.print(" s |");

      String mensajePir = "{\"movimiento\":false,\"duracion\":" + String(duracion, 1) + "}";
      mqtt.publish("unor4wifi/pir", mensajePir.c_str(), true);
    }
    estadoAnterior = estado;// actualizamos el estado
  }
}
// ==== LD2410 =========
  radar.read();// toma el string que llega por serial y saca cada dato del string y los guarda en variables internas para luego acceder a su valor

if (millis() - ultimaImpresion >= 500) {// si el tiempo actual menos el tiempo de la ultima impresion es mayor o igual a 500
  ultimaImpresion = millis();// guardamos el tiempo actual como la hora de esta impresion 

  if (!radar.isConnected()) { // isConnected() dice si el radar sigue mandando datos con regularidad (a diferencia de radar.begin(Serial1), que solo comprueba al arrancar),Si la funcion isConnected() devuelve false, avisamos y no imprimimos valores viejos.
    Serial.println("Radar sin datos...");
    return;
  }
// == variables locales =====
  String tipo = "ninguno";  // JSON: guarda que tipo de objetivo hay (movimiento, quieto o ninguno)
  int distancia = 0;        // JSON: distancia en cm (0 si no hay nadie)
  int energia = 0;          // JSON: intensidad de la señal (0 si no hay nadie)

  bool pinDigital = digitalRead(PIN_ld2410);  // JSON: guardamos el estado del pin para imprimirlo y publicarlo

  String pinTexto = "false";   // se declara con  un valor por defecto

  if (pinDigital) { // si en el pin digital hay un 1 quiere decir que hay presencia serca, si hay un 0 quiere decir que no hay presencia
    Serial.print("[RADAR]: pin digital - Se a detectado a alguien |");
    pinTexto = "true";
  }
  else {
    Serial.print("[RADAR]: pin digital - no hay nadie |");
    pinTexto = "false";
  }

  bool presencia = radar.presenceDetected();  // JSON: guardamos lo que dice el UART
  String presenciaTexto = "false";// variable con valor por defecto

  if (presencia) { // esta funcion hace lo mismo que el pin digital, 1 si hay presencia, 0 si no hay presencia
    Serial.print(" UART - se ha detectado a alguien");
    presenciaTexto = "true";
  } else {
    Serial.print(" UART - no hay nadie");
    presenciaTexto = "false";
  }

  if (radar.movingTargetDetected()) {// devueleve true si esta una persona moviendose, false si no hay una persona moviendose
    tipo = "movimiento";                         // JSON
    distancia = radar.movingTargetDistance();    // JSON
    energia = radar.movingTargetEnergy();        // JSON
    Serial.print(" | MOVIMIENTO ");
    Serial.print(distancia);// a cuántos cm está esa persona
    Serial.print(" cm, intensidad de la señal ");
    Serial.print(energia);// qué tan fuerte regresó la señal o el eco, en una escala de 0 al 100
  }
  else if (radar.stationaryTargetDetected()) {// esta funcion nos devuleve true si hay una persona quieta, ya sea senta o parada o false si no hay una persona quieta
    tipo = "quieto";                             // JSON
    distancia = radar.stationaryTargetDistance();// JSON
    energia = radar.stationaryTargetEnergy();    // JSON
    Serial.print(" | QUIETO ");
    Serial.print(distancia);
    Serial.print(" cm, intensidad de la señal ");
    Serial.print(energia);
  }

  Serial.println();

    //armamos el mensaje con todo lo que guardamos
  String mensajeRadar = "{\"presencia\":" + presenciaTexto +",\"pin\":" + pinTexto +",\"tipo\":\"" + tipo + "\"" +",\"distancia\":" + String(distancia) +",\"energia\":" + String(energia) + "}";
  mqtt.publish("unor4wifi/radar", mensajeRadar.c_str());
}
}