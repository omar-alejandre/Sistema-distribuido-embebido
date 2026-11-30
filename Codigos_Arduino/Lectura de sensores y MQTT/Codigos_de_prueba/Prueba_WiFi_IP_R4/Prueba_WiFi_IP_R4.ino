#include <WiFiS3.h>   // R4: la libreria del R4 es WiFiS3.h, no WiFi.h
#include "secrets.h"// copia y pega todo lo que contiene secrets.h a este codigo

void setup() {
  Serial.begin(9600);
  while (!Serial);   // R4: USB nativo, espera a que abras el monitor serial (quitar si lo vas a usar sin computadora)

  WiFi.begin(WIFI_SSID, WIFI_PASS);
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

/*
  podemos comparar a WiFi.status() con diferentes valores:

+--------------------+--------------------------------------------------------------------+
| Valor              | Significado                                                        |
+--------------------+--------------------------------------------------------------------+
| WL_IDLE_STATUS     | está en proceso, todavía no termina                                |
+--------------------+--------------------------------------------------------------------+
| WL_NO_SSID_AVAIL   | no encuentra la red (nombre mal escrito, fuera de alcance o 5 GHz) |
+--------------------+--------------------------------------------------------------------+
| WL_CONNECT_FAILED  | falló al conectar (por ejemplo, contraseña incorrecta)             |
+--------------------+--------------------------------------------------------------------+
| WL_CONNECTED       | conectado al router (en el R4 puede estar sin sin IP todavía)      |
+--------------------+--------------------------------------------------------------------+
| WL_DISCONNECTED    | no está conectado                                                  |
+--------------------+--------------------------------------------------------------------+
| WL_CONNECTION_LOST | estaba conectado y se perdió                                       |
+--------------------+--------------------------------------------------------------------+
*/
  while (WiFi.localIP() == IPAddress(0, 0, 0, 0)) {// mientras la direccion IP sea 0.0.0.0
    delay(500);
    Serial.print("*");
  }
/*
  En esta placa el while "while (WiFi.localIP() == IPAddress(0, 0, 0, 0))" espera a que el DHCP le dé una IP valida,
  ya que esta placa cuando se conecta o se asocia con el router contesta que ya esta conectado (WL_CONNECTED) sin esperar a la IP,
  y por eso en ese momento WiFi.localIP() todavia vale 0.0.0.0, no es como la C6, que cuando dice que ya se conecto tambien ya tiene la direccion IP.

  podemos quitar el "(WiFi.status() != WL_CONNECTED)" pero no sabriamos si la conexion o asociacion con el router fallo 
*/

  Serial.println();
  Serial.print("IP: ");
  Serial.println(WiFi.localIP());// la funcion WiFi.localIP() es como ipconfig en windows o ip addr en Linux, nos devuelve la dirección IP que el router le dio al Arduino R4.
}

void loop() {
}