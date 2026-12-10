<h3 align="center">
  <img src="Docs/logo.png" width="90" align="middle" alt="Logo">
  &nbsp;&nbsp;Sistema distribuido embebido&nbsp;&nbsp;&emsp;
</h3>

<p align="center">
  <img src="https://img.shields.io/badge/MQTT-660066?style=flat-square&logo=mqtt&logoColor=white" alt="MQTT">
  <img src="https://img.shields.io/badge/Mosquitto-3C5280?style=flat-square&logo=eclipsemosquitto&logoColor=white" alt="Mosquitto">
  <img src="https://img.shields.io/badge/PostgreSQL-4169E1?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL">
  <img src="https://img.shields.io/badge/PostgREST-336791?style=flat-square" alt="PostgREST">
  <img src="https://img.shields.io/badge/ESP32-E7352C?style=flat-square&logo=espressif&logoColor=white" alt="ESP32">
  <img src="https://img.shields.io/badge/Arduino-00878F?style=flat-square&logo=arduino&logoColor=white" alt="Arduino">
  <br>
  <img src="https://img.shields.io/badge/Electron-47848F?style=flat-square&logo=electron&logoColor=white" alt="Electron">
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Python-3776AB?style=flat-square&logo=python&logoColor=white" alt="Python">
  <img src="https://img.shields.io/badge/Linux-CachyOS-1793D1?style=flat-square&logo=archlinux&logoColor=white" alt="Linux CachyOS">
  <img src="https://img.shields.io/badge/Licencia-MIT-yellow?style=flat-square" alt="Licencia MIT">
</p>

---
<details open>
<summary><b>📑 Índice</b></summary>

1. <a href="#arquitectura"><img src="https://img.shields.io/badge/Arquitectura-0f766e?style=flat-square" alt="Arquitectura"></a>
2. <a href="#conexiones"><img src="https://img.shields.io/badge/Conexiones-0f766e?style=flat-square" alt="Conexiones"></a>
3. <a href="#topics-mqtt"><img src="https://img.shields.io/badge/Topics%20MQTT-0f766e?style=flat-square" alt="Topics MQTT"></a>
4. <a href="#requisitos"><img src="https://img.shields.io/badge/Requisitos-0f766e?style=flat-square" alt="Requisitos"></a>
5. <a href="#configuracion"><img src="https://img.shields.io/badge/Configuraci%C3%B3n%20inicial-0f766e?style=flat-square" alt="Configuración inicial"></a>
6. <a href="#firmware"><img src="https://img.shields.io/badge/Cargar%20el%20firmware-0f766e?style=flat-square" alt="Cargar el firmware"></a>
7. <a href="#arrancar"><img src="https://img.shields.io/badge/Arrancar%20el%20sistema-0f766e?style=flat-square" alt="Arrancar el sistema"></a>
8. <a href="#apps"><img src="https://img.shields.io/badge/Las%20tres%20apps-0f766e?style=flat-square" alt="Las tres apps"></a>
9. <a href="#funcionamiento"><img src="https://img.shields.io/badge/Sistema%20en%20funcionamiento-0f766e?style=flat-square" alt="Sistema en funcionamiento"></a>
10. <a href="#decisiones"><img src="https://img.shields.io/badge/Decisiones%20de%20dise%C3%B1o-0f766e?style=flat-square" alt="Decisiones de diseño"></a>
11. <a href="#compatibilidad"><img src="https://img.shields.io/badge/Compatibilidad-0f766e?style=flat-square" alt="Compatibilidad"></a>
12. <a href="#seguridad"><img src="https://img.shields.io/badge/Nota%20de%20seguridad-0f766e?style=flat-square" alt="Nota de seguridad"></a>
13. <a href="#estructura"><img src="https://img.shields.io/badge/Estructura-0f766e?style=flat-square" alt="Estructura"></a>
14. <a href="#licencia"><img src="https://img.shields.io/badge/Licencia-0f766e?style=flat-square" alt="Licencia"></a>

</details>

---
Este proyecto se realizó para la materia **Sistemas Distribuidos**. Se usaron tres placas (UNO R4 WiFi, Nano ESP32 y ESP32-C6). Estas placas leen sensores y publican sus lecturas por **MQTT** a un broker **Mosquitto** que corre en una laptop. La laptop crea un **hotspot WiFi sin internet**.

Tres aplicaciones se suscriben al broker y muestran los datos en vivo:

- **Página web**: MQTT por WebSocket, puerto 9001.
- **App de escritorio** (Electron, AppImage para Linux): MQTT por TCP, puerto 1883.
- **App Android** (Kotlin): MQTT por TCP, puerto 1883.

Además, un script de Python se conecta al broker y guarda las lecturas de los sensores en una base de datos creada con **PostgreSQL**. Con esos datos se arman las gráficas del historial. Para que las aplicaciones puedan consultar ese historial, se usa **PostgREST**, un programa que convierte la base de datos en una **API HTTP** (puerto 3000): las apps le piden los datos de un sensor en un rango de tiempo (15D / 7D / 1D / 1H) y con la respuesta dibujan la gráfica del historial. Ninguna app se conecta directamente a la base de datos.

Todo funciona **sin internet**.

---
<a id="arquitectura"></a>
## 🏗️ Arquitectura

![Arquitectura del sistema](Docs/arquitectura.svg)

Las líneas continuas son MQTT (datos en vivo), las punteadas son HTTP (historial por PostgREST) y las rojas y negras son la alimentación: una batería de 7.4 V pasa por un interruptor y un regulador MP1584 que la baja a 5 V para las tres placas.

<a id="conexiones"></a>
## 🔌 Conexiones

### ESP32-C6
![Conexiones del ESP32-C6](Docs/conexiones-esp32c6.png)

### UNO R4 WiFi
![Conexiones del UNO R4 WiFi](Docs/conexiones-uno-r4.png)

### Nano ESP32
![Conexiones de la Nano ESP32](Docs/conexiones-nano-esp32.png)

<a id="topics-mqtt"></a>
## 📡 Topics MQTT

Formato `placa/sensor`, en minúsculas. Los datos se publican en formato JSON.

| Topic | Campos |
|---|---|
| `esp32c6/ldr` | `luz` |
| `esp32c6/dht11` | `temp`, `hum` |
| `esp32c6/bmp180` | `temp`, `presion` |
| `esp32c6/status` | `estado`, `ip` |
| `unor4wifi/status` | `estado`, `ip` |
| `nanoesp32/status` | `estado`, `ip` |
| `unor4wifi/pir` | `movimiento`, `duracion` |
| `unor4wifi/radar` | `presencia`, `pin`, `tipo`, `distancia`, `energia` |
| `nanoesp32/ky002` | `vibracion` |
| `nanoesp32/lm393` | `ruido` |

Ejemplos:

```text
esp32c6/ldr       {"luz": 2048}
esp32c6/dht11     {"temp": 24.3, "hum": 51.0}
esp32c6/bmp180    {"temp": 25.6, "presion": 1013.2}
esp32c6/status    {"estado": "online", "ip": "10.42.0.x"}
unor4wifi/pir     {"movimiento": true}   /   {"movimiento": false, "duracion": 3.4}
unor4wifi/radar   {"presencia": true, "pin": true, "tipo": "movimiento", "distancia": 120, "energia": 65}
nanoesp32/ky002   {"vibracion": true}
nanoesp32/lm393   {"ruido": false}
```

Comportamiento de los nodos:

- **Estado de la placa (status y LWT)**: al conectarse al broker, cada placa publica `"online"` en su topic `status` junto con su IP. Al mismo tiempo registra en el broker un mensaje de última voluntad (LWT, *Last Will and Testament*) con el valor `"offline"`. Si la placa se apaga o pierde la conexión sin avisar, deja de enviar su señal de vida. El broker lo detecta unos segundos después y publica por la placa el `"offline"`. Así las apps saben que una placa se cayó sin tener que preguntarle a la placa.

- **PIR**: el sketch no publica durante el primer minuto después de encender la placa. El sensor necesita ese tiempo para estabilizarse. El campo `duracion` solo se envía cuando el movimiento termina, e indica cuántos segundos duró.

- **Micrófono (LM393)**: cuando detecta ruido, `ruido` queda en `true` durante 1 s después del último sonido y luego vuelve a `false`. Así un solo golpe no hace parpadear el valor.

---

<a id="requisitos"></a>
## 🧰 Requisitos

### 🔩 Hardware

- **Arduino UNO R4 WiFi**
  - PIR (sensor de movimiento)
  - Radar **HLK-LD2410C**
- **Arduino Nano ESP32**
  - **KY-002** (vibración)
  - **LM393** (micrófono, salida digital)
- **ESP32-C6**
  - **DHT11** (temperatura y humedad)
  - **BMP180** (presión y temperatura, I2C)
  - **LDR** (luz, analógico)

También hace falta:

- Una **laptop** con tarjeta WiFi que pueda crear un hotspot. El proyecto se desarrolló y probó en Linux (Arch / CachyOS). También debería funcionar en Windows, pero requiere algunos ajustes.
- Cables USB para programar cada placa.
- (Opcional) Un **celular Android 7.0 o superior** para la app móvil. Se instala con el APK incluido en `App y Mosquitto/App_movil/APK/`, y el celular debe conectarse al hotspot de la laptop.

<details>
<summary><b>💻 Software (en la laptop)</b></summary>

| Programa | Para qué |
|---|---|
| Mosquitto | broker MQTT |
| PostgreSQL | base de datos del historial |
| PostgREST | API HTTP del historial |
| Python 3 + `psycopg`, `paho-mqtt`, `python-dotenv` | `guardar_lecturas.py` |
| Node.js / npm | app de escritorio |
| Arduino IDE 2 | cargar el firmware |
| Android Studio | compilar la app Android (opcional: el APK ya viene hecho) |

Instalación en Arch / CachyOS:

```bash
sudo pacman -S mosquitto postgresql python python-psycopg python-paho-mqtt python-dotenv nodejs npm
```

Qué instala cada paquete:

- **mosquitto**: el broker MQTT, que recibe lo que publican las placas y se lo reparte a las apps.
- **postgresql**: la base de datos donde se guarda el historial de lecturas.
- **python**: el intérprete para correr `guardar_lecturas.py`.
- **python-psycopg**: la librería que permite a Python conectarse a PostgreSQL y guardar las lecturas.
- **python-paho-mqtt**: la librería que permite a Python suscribirse al broker para recibir las lecturas.
- **python-dotenv**: lee las credenciales de la base de datos desde el archivo `.env`, para que no queden escritas en el código.
- **nodejs** y **npm**: el entorno para ejecutar la app de escritorio (Electron) y descargar sus dependencias.

- **PostgREST**: no se instala con `pacman`. El paquete de los repositorios de Arch es una versión vieja (10.x), así que se usa el binario oficial. `iniciar_servicios.sh` lo busca en `~/herramientas/postgrest/postgrest`, por lo que debe quedar exactamente en esa ruta.

  1. Entra a <https://github.com/PostgREST/postgrest/releases> y descarga el archivo para Linux de 64 bits (x86-64). Con la versión usada en el proyecto se llama `postgrest-v16.6-linux-static-x86-64.tar.xz`.
  2. Crea la carpeta de destino:

     ```bash
     mkdir -p ~/herramientas/postgrest
     ```

  3. Descomprime el archivo en esa carpeta (cambia la ruta si lo descargaste en otro lado). El archivo solo contiene el ejecutable `postgrest`:

     ```bash
     tar -xf ~/Descargas/postgrest-v16.6-linux-static-x86-64.tar.xz -C ~/herramientas/postgrest
     ```

  4. Asegúrate de que sea ejecutable y comprueba que funciona:

     ```bash
     chmod +x ~/herramientas/postgrest/postgrest
     ~/herramientas/postgrest/postgrest --version
     ```

     Debe mostrar la versión, por ejemplo `PostgREST 16.6`.


- **Arduino IDE 2**: instalado como **Flatpak** desde Flathub.

  ```bash
  flatpak install flathub cc.arduino.IDE2
  flatpak run cc.arduino.IDE2
  ```

  Para subir el firmware por USB, tu usuario debe estar en el grupo `uucp` (el que tiene acceso a `/dev/ttyACM*` en Arch). Si `id -nG` no lo muestra: `sudo usermod -aG uucp $USER` y vuelve a iniciar sesión.

- **Android Studio**: instalado desde el **`.tar.gz` oficial** de <https://developer.android.com/studio>, sin paquete del sistema. Se descomprime en una carpeta de tu elección y se abre con `bin/studio`. Desde el propio Android Studio se puede crear el acceso directo del menú (Tools → Create Desktop Entry). El SDK de Android queda en `~/Android/Sdk`.

</details>

<details>
<summary><b>🛠️ Arduino IDE: placas y librerías</b></summary>

Antes de cargar el firmware, el Arduino IDE necesita saber cómo programar cada placa (paquetes de placas) y tener las librerías que usan los sketches.

#### 1. Instalar los paquetes de placas

Un paquete de placas le enseña al IDE a compilar y cargar código para un tipo de microcontrolador. Abre **Herramientas → Placa → Gestor de placas**, busca cada paquete por su nombre y pulsa **Instalar**:

| Paquete de placas | Para qué placa |
|---|---|
| **Arduino UNO R4 Boards** (`arduino:renesas_uno`) | Arduino UNO R4 WiFi |
| **Arduino ESP32 Boards** (`arduino:esp32`) | Arduino Nano ESP32 |
| **esp32** de Espressif Systems (`esp32:esp32`) | ESP32-C6 |

Los dos primeros aparecen directamente en el gestor. El de Espressif no viene en la lista por defecto, así que primero hay que agregar su dirección:

1. Abre **Archivo → Preferencias**.
2. En **URLs adicionales del gestor de placas**, pega esta dirección:

   ```text
   https://espressif.github.io/arduino-esp32/package_esp32_index.json
   ```

3. Acepta, vuelve al Gestor de placas y busca `esp32` (el autor debe ser **Espressif Systems**).

Los paquetes de Arduino y el de Espressif se llaman parecido (`arduino:esp32` y `esp32:esp32`), pero son distintos. El de Arduino es para la Nano ESP32 y el de Espressif es para la ESP32-C6. Hay que instalar los dos.

#### 2. Instalar las librerías

Una librería es código ya hecho que los sketches usan para hablar con un sensor o con MQTT. Abre **Herramientas → Administrar bibliotecas**, busca cada una por su nombre y pulsa **Instalar**. Si el IDE ofrece instalar también dependencias, acepta:

| Librería | Placa que la usa | Para qué sirve |
|---|---|---|
| PubSubClient | las 3 placas | cliente MQTT: conectarse al broker, publicar y suscribirse |
| DHT sensor library | ESP32-C6 | leer el DHT11 (temperatura y humedad) |
| Adafruit Unified Sensor | ESP32-C6 | base común que necesitan las librerías de Adafruit |
| Adafruit BMP085 Unified | ESP32-C6 | leer el BMP180 (presión y temperatura) por I2C |
| ld2410 | UNO R4 WiFi | leer los datos del radar LD2410C por UART |

</details>

<a id="configuracion"></a>
## ⚙️ Configuración inicial

Todos los comandos se ejecutan desde la raíz del repositorio, salvo que se indique otra carpeta.

```bash
git clone https://github.com/omar-alejandre/Sistema-distribuido-embebido.git
cd Sistema-distribuido-embebido
```

<details>
<summary><b>1. 📶 Hotspot WiFi</b></summary>

La laptop crea la red a la que se conectan las placas y el celular. NetworkManager, en modo hotspot ("compartida"), le asigna a la laptop la IP **10.42.0.1** y reparte `10.42.0.x` a los demás.


Mientras el hotspot está encendido, esa tarjeta WiFi no puede conectarse a otra red, así que la laptop se queda sin internet. 

**Firewall:** CachyOS trae `ufw` activo, y `ufw` bloquea por defecto todo lo que **entra** a la laptop. Por eso hay que abrir solo lo que el proyecto necesita, y únicamente en la interfaz del hotspot. Cambia `<tarjeta-wifi>` por el nombre de tu tarjeta (por ejemplo `wlan0`):

1. **DHCP (puerto 67/UDP).** Cuando un dispositivo se conecta al hotspot, pide una IP por DHCP. Sin esta regla el firewall descarta esa petición y el dispositivo se conecta a la red pero nunca recibe IP.

   ```bash
   sudo ufw allow in on <tarjeta-wifi> to any port 67 proto udp
   ```

2. **MQTT (puerto 1883/TCP).** Permite que las placas y las apps de escritorio y Android lleguen al broker Mosquitto.

   ```bash
   sudo ufw allow in on <tarjeta-wifi> from 10.42.0.0/24 to any port 1883 proto tcp
   ```

3. **MQTT sobre WebSocket (puerto 9001/TCP).** Es lo que entiende un navegador, así que lo necesita la app web para llegar a Mosquitto.

   ```bash
   sudo ufw allow in on <tarjeta-wifi> from 10.42.0.0/24 to any port 9001 proto tcp
   ```

4. **API del historial (puerto 3000/TCP).** Permite que las apps consulten el historial a PostgREST.

   ```bash
   sudo ufw allow in on <tarjeta-wifi> from 10.42.0.0/24 to any port 3000 proto tcp
   ```

Para comprobar que las reglas quedaron:

```bash
sudo ufw status numbered
```

Las reglas de `ufw` se conservan al reiniciar, así que solo hay que hacerlo una vez.

</details>

<details>
<summary><b>2. 📨 Mosquitto</b></summary>

La configuración del broker ya está en `App y Mosquitto/mosquitto.conf`:

```text
listener 1883
protocol mqtt

listener 9001
protocol websockets

allow_anonymous true
```

Qué hace cada línea:

- **`listener 1883`**: abre un puerto en el que el broker escucha conexiones. El 1883 es el puerto estándar de MQTT.
- **`protocol mqtt`**: indica que ese puerto habla MQTT sobre TCP, el protocolo normal. Lo usan las tres placas, la app de escritorio y la app Android. Cada `protocol` se aplica al `listener` que está justo arriba.
- **`listener 9001`**: abre un segundo puerto, independiente del primero.
- **`protocol websockets`**: ese segundo puerto habla MQTT dentro de WebSocket. Es necesario porque un navegador no puede abrir conexiones TCP crudas, solo HTTP y WebSocket. Por eso la app web usa el 9001 y las demás el 1883. Es el mismo broker y los mismos mensajes, con otra puerta de entrada.
- **`allow_anonymous true`**: permite conectarse sin usuario ni contraseña. Desde la versión 2.0, Mosquitto rechaza por defecto a los clientes anónimos, así que sin esta línea ninguna placa ni app podría conectarse.

> **Nota de seguridad:** con `allow_anonymous true`, cualquier dispositivo que llegue a esos puertos puede leer y publicar mensajes. Es aceptable aquí porque el broker solo está accesible desde el hotspot privado de la laptop (el firewall solo abre los puertos para `10.42.0.0/24`). Si se usara en una red abierta o con internet, habría que activar usuarios y contraseñas (`password_file`) y, si es posible, TLS.

No hay que editar nada. `iniciar_servicios.sh` arranca Mosquitto con ese archivo. **No** habilites el servicio `mosquitto` del sistema: ocuparía el puerto 1883.
<br>
Para probarlo a mano:

```bash
cd "App y Mosquitto"
mosquitto -c mosquitto.conf -v
```

</details>

<details>
<summary><b>3. 🐘 PostgreSQL</b></summary>

Inicializa el clúster y arranca el servicio (solo la primera vez en Arch):

```bash
sudo -iu postgres initdb -D /var/lib/postgres/data
sudo systemctl enable --now postgresql
```

Crea el usuario de la aplicación con **tu propia contraseña**:

```bash
sudo -u postgres psql -c "CREATE USER sensores_app WITH PASSWORD '<contraseña>';"
```

Crea la base, la tabla y la API. Los archivos se pasan por la entrada estándar porque el usuario `postgres` normalmente no puede leer tu carpeta personal:

```bash
# base sensores + tabla lecturas (schema.sql hace \c sensores por su cuenta)
sudo -u postgres psql < Bases_de_datos/schema.sql

# rol lector_web + función historial() que usa PostgREST
sudo -u postgres psql -d sensores < Bases_de_datos/api.sql
```

Comprueba:

```bash
psql -h 127.0.0.1 -U sensores_app -d sensores -c '\d lecturas'
```

</details>

<details>
<summary><b>4. 🔑 <code>.env</code> para <code>guardar_lecturas.py</code></b></summary>

`guardar_lecturas.py` es el script que se suscribe al broker, recibe las lecturas de los sensores y las guarda en PostgreSQL. Para conectarse a la base de datos usa el usuario `sensores_app` y necesita su contraseña, que lee de un archivo llamado `.env` dentro de `Bases_de_datos/`. Un archivo `.env` es un archivo de texto con una variable por línea, en el formato `NOMBRE=valor`. En este caso solo tiene una: `DB_PASSWORD`.

1. Crea tu `.env` copiando la plantilla `.env.example`, que trae la variable vacía:

   ```bash
   cp Bases_de_datos/.env.example Bases_de_datos/.env
   ```

2. Abre `Bases_de_datos/.env` con cualquier editor de texto y escribe la contraseña de `sensores_app` justo después del signo igual:

   ```text
   DB_PASSWORD=<contraseña>
   ```

   Debe ser la misma contraseña que le asignaste a ese usuario al crear la base de datos en el paso anterior. Escríbela justo después de `=` y sin comillas.

3. Guarda el archivo. El script lo busca por su nombre, así que debe llamarse exactamente `.env` (con el punto al inicio) y estar en la carpeta `Bases_de_datos/`.

Si la contraseña no coincide con la del usuario en PostgreSQL, el script mostrará un error de autenticación al intentar conectarse a la base de datos.


</details>

<details>
<summary><b>5. 🌐 <code>postgrest.conf</code></b></summary>

PostgREST es el programa que convierte la base de datos en una API HTTP, y todo lo que necesita saber está en este archivo. Crea el tuyo a partir de la plantilla:

```bash
cp Bases_de_datos/postgrest.conf.example Bases_de_datos/postgrest.conf
```

Edita `Bases_de_datos/postgrest.conf` y cambia `<contrasena>` por la contraseña de `sensores_app`. El resto ya coincide con `schema.sql` y `api.sql`:

```text
db-uri = "postgres://sensores_app:<contrasena>@127.0.0.1:5432/sensores"
db-schemas = "public"
db-anon-role = "lector_web"
server-port = 3000
```

Qué hace cada línea:

- **`db-uri`**: la dirección de conexión a PostgreSQL. Se lee de izquierda a derecha: `sensores_app` es el usuario, `<contrasena>` su contraseña, `127.0.0.1` indica que la base de datos está en la misma laptop, `5432` es el puerto estándar de PostgreSQL y `sensores` es el nombre de la base de datos.
- **`db-schemas`**: el esquema de la base de datos que PostgREST expone como API. `public` es donde están la tabla `lecturas` y la función `historial()`, así que solo se publica lo que hay ahí.
- **`db-anon-role`**: el rol de PostgreSQL con el que se ejecuta cada petición HTTP que llega sin credenciales, que es el caso de las tres apps. `lector_web` lo crea `api.sql` con permiso de solo lectura, así que quien consulte la API puede ver el historial pero no modificar nada.
- **`server-port`**: el puerto HTTP en el que escucha PostgREST. Las apps consultan el historial en `http://10.42.0.1:3000`.

</details>

<details>
<summary><b>6. 🔐 <code>secrets.h</code> de cada sketch</b></summary>

Cada sketch que se conecta al WiFi incluye un archivo `secrets.h` (`#include "secrets.h"`) con el nombre y la contraseña del hotspot y la IP del broker. Ese archivo debe estar en la misma carpeta que el sketch, o el IDE marcará error al compilar. En cada carpeta hay una plantilla llamada `secrets.example.h`.

**Cómo crearlo, en cada una de estas tres carpetas** (dentro de `Codigos_Arduino/Lectura de sensores y MQTT`):

- `ESP32C6_ambiente_MQTT`
- `NanoESP32_presencia_MQTT`
- `UnoR4WiFi_presencia_MQTT`

1. Haz una copia de `secrets.example.h` en esa misma carpeta.
2. Renombra la copia a `secrets.h`. El nombre debe ser exactamente ese.
3. Abre `secrets.h` y cambia el nombre y la contraseña por los de tu hotspot.

Los tres valores son macros de texto: un `#define` con el valor entre comillas.

```cpp
#define SSID_LOCAL "nombre-de-tu-red"
#define PASS_LOCAL "contraseña-de-tu-red"
#define SERVIDOR_IP "10.42.0.1"   // IP del broker (la laptop): no cambia
```

- `SSID_LOCAL`: el nombre del hotspot de la laptop.
- `PASS_LOCAL`: la contraseña del hotspot.
- `SERVIDOR_IP`: la IP de la laptop, donde corre Mosquitto. Es la que le asigna el hotspot, así que no se modifica.

Los sketches de prueba (dentro de `Codigos_de_prueba`) también traen su `secrets.example.h`, que se prepara igual. Cada uno usa solo las macros que necesita:

- `Prueba_de_MQTT`: `SSID_LOCAL`, `PASS_LOCAL` y `SERVIDOR_IP`.
- `Prueba_WiFi_IP`: `SSID_LOCAL` y `PASS_LOCAL`.
- `Prueba_WiFi_IP_R4`: `WIFI_SSID` y `WIFI_PASS` (aquí las macros se llaman distinto).

</details>

---

<a id="firmware"></a>
## 🔧 Cargar el firmware a cada placa

Los sketches finales están en `Codigos_Arduino/Lectura de sensores y MQTT/`:

| Sketch | Placa en el Arduino IDE | Client ID MQTT |
|---|---|---|
| `ESP32C6_ambiente_MQTT/ESP32C6_ambiente_MQTT.ino` | **ESP32C6 Dev Module**| `esp32c6` |
| `NanoESP32_presencia_MQTT/NanoESP32_presencia_MQTT.ino` | **Arduino Nano ESP32** | `nanoesp32` |
| `UnoR4WiFi_presencia_MQTT/UnoR4WiFi_presencia_MQTT.ino` | **Arduino UNO R4 WiFi** | `unor4wifi` |

Para cada placa:

1. Conéctala por USB.
2. Abre el `.ino` en el Arduino IDE (el `secrets.h` de la carpeta aparece como pestaña).
3. Elige la placa y el puerto en **Herramientas**.
4. Pulsa **Subir**.
5. Abre el **Monitor serie a 9600 baudios**. Con el hotspot y el broker encendidos debe aparecer `Conectando a MQTT... conectado`, seguido de las lecturas.

Si el broker todavía no está corriendo, la placa reintenta cada 2 s, así que el orden no es crítico.

**Sketches auxiliares:**

- `Codigos_Arduino/Lectura de sensores/`: lectura de cada sensor por separado y un `Codigo_integrado` por placa, sin WiFi ni MQTT. Estos me ayudaron a ir probando los sensores y ir integrando los sensores en un solo codigo.
- `Codigos_Arduino/Lectura de sensores y MQTT/Codigos_de_prueba/`:
  - `Escanner_wifi`: lista las redes WiFi visibles.
  - `Prueba_WiFi_IP` y `Prueba_WiFi_IP_R4`: se conectan al hotspot y muestran la IP.
  - `Prueba_de_MQTT`: publica al broker de forma simple.

---

<a id="arrancar"></a>
## ▶️ Arrancar el sistema

`iniciar_servicios.sh` enciende en una sola terminal todos los programas que necesita el sistema en la laptop. Los inicia en este orden, porque cada uno depende del anterior:

1. **PostgreSQL**: la base de datos. Si no está activa, el script la inicia con `systemctl start postgresql`, y por eso **pide tu contraseña de sudo**. Debe ir primero, porque PostgREST y `guardar_lecturas.py` se conectan a ella.
2. **Mosquitto**: el broker MQTT, con la configuración de `App y Mosquitto/mosquitto.conf`. Se inicia en modo `-v` (detallado), así que en la terminal ves cada conexión y cada mensaje: sirve para comprobar que las placas y las apps se conectan.
3. **PostgREST**: la API HTTP del historial, con la configuración de `Bases_de_datos/postgrest.conf`. Escucha en el puerto 3000.
4. **`guardar_lecturas.py`**: se suscribe al broker y guarda las lecturas de los sensores en PostgreSQL. Lee la contraseña de la base de datos de `Bases_de_datos/.env`.

Con **Ctrl+C** se detiene todo lo que el script lanzó.

Antes de ejecutarlo debes tener hecho lo siguiente:

- El hotspot activo.
- Los archivos `Bases_de_datos/.env` y `Bases_de_datos/postgrest.conf` creados, con la contraseña de la base de datos.
- PostgREST en `~/herramientas/postgrest/postgrest`.
- Permiso de ejecución en el script. Si al correrlo sale "Permission denied", ejecuta `chmod +x iniciar_servicios.sh` una vez.

<table>
  <tr>
    <td width="50%"><img src="Docs/Capturas/servicios.png" alt="Servicios en ejecución" width="100%"></td>
    <td width="50%"><img src="Docs/Capturas/mosquitto-log.png" alt="Log de Mosquitto al caer las placas" width="100%"></td>
  </tr>
</table>

<a id="apps"></a>
## 📱 Las tres apps

Las tres apps (web, escritorio y Android) usan la misma lógica y muestran lo mismo:

- Tarjetas de **Ambiente** y de **Presencia**.
- Gráfica **en vivo** que compara el DHT11 y el BMP180.
- **Historial** de las lecturas, con rangos de 15 días, 7 días, 1 día y 1 hora.
- **Estado de cada nodo**, con el nombre de su placa.
- **Confianza de presencia**.
- **Bitácora de eventos**.

### 🌐 Página web

- **Archivos**: `index.html` (estructura), `estilo.css` (apariencia), `app.js` (lógica) y `mqtt.min.js` (la librería mqtt.js, guardada dentro del proyecto en lugar de descargarla de internet, para que funcione sin conexión).
- **Cómo se conecta**: recibe los datos en vivo del broker por WebSocket (`ws://10.42.0.1:9001`) y pide el historial a la API de PostgREST (`http://10.42.0.1:3000`). Los navegadores no pueden usar el puerto MQTT normal (1883), por eso esta app usa el 9001.
- **Cómo usarla**: con los servicios encendidos, abre `App y Mosquitto/Pagina_web/index.html` en un navegador de la laptop. No hay que instalar nada.
- **Estado de la conexión**: el indicador de conexión de la página dice **"WebSocket 9001"** cuando está conectada al broker.

Las direcciones están al inicio de `app.js` (`BROKER_URL`, `API_URL`).

![Página web](Docs/Capturas/web.png)


### 🖥️ App de escritorio

Es la misma interfaz de la página web, empaquetada como programa de escritorio con **Electron**. La diferencia está en cómo recibe los datos:

- La página web usa WebSocket (puerto 9001), porque un navegador no puede abrir conexiones MQTT normales.
- La app de escritorio sí puede. Su proceso principal (`main.js`) se conecta al broker por **TCP** (`mqtt://10.42.0.1:1883`), el mismo puerto que usan las placas, y le entrega los datos a la interfaz por IPC, que es la comunicación interna de Electron (`preload.js` es el archivo que la hace posible).
- El indicador de conexión de la app dice **"TCP 1883"**.

#### Descargar la app ya compilada

El AppImage se publica en [GitHub Releases](https://github.com/omar-alejandre/Sistema-distribuido-embebido/releases). Un AppImage es un solo archivo ejecutable para Linux: no necesita instalarse. Descárgalo, dale permiso de ejecución y ábrelo:

```bash
chmod +x red-de-sensores-1.0.0-x86_64.AppImage # se le da permisos 
./red-de-sensores-1.0.0-x86_64.AppImage # se abre la app
```

<details>
<summary><b>Compilarla desde el código</b></summary>

1. Entra a la carpeta de la app e instala sus dependencias:

   ```bash
   cd "App y Mosquitto/App_escritorio"
   npm install
   ```

2. Descarga el binario de Electron. Se hace una sola vez y requiere internet; después ya se puede usar sin conexión:

   ```bash
   node node_modules/electron/install.js
   ```

3. Para probarla sin empaquetar (carga la página directamente desde `../Pagina_web`):

   ```bash
   npm start
   ```

4. Para generar el AppImage:

   ```bash
   npm run dist
   ```

   El resultado queda en `dist/red-de-sensores-1.0.0-x86_64.AppImage`.

El AppImage incluye `main.js`, `preload.js`, `package.json`, el icono, la librería `mqtt` y una copia de la página (`index.html`, `estilo.css`, `app.js`, `mqtt.min.js` y `logo.svg`).

</details>

<details>
<summary><b>Notas</b></summary>

- **Error de FUSE** (`libfuse.so.2`): un AppImage normalmente se monta como un sistema de archivos virtual con FUSE 2 y se ejecuta desde ahí. Si tu sistema no lo tiene, el montaje falla con este error. Puedes evitarlo ejecutando el AppImage sin montarlo:

  ```bash
  ./red-de-sensores-1.0.0-x86_64.AppImage --appimage-extract-and-run
  ```

  Este comando extrae el contenido del AppImage a una carpeta temporal, abre la app desde ahí y borra esa carpeta al cerrarla. Arranca un poco más lento, pero no necesita FUSE.

  o instalar FUSE 2 de forma permanente con `sudo pacman -S fuse2`.
- **Nota**: la app se identifica ante el broker con un `clientId` fijo, y MQTT no permite dos clientes con el mismo. Si abres dos copias, el broker desconecta a la primera al conectarse la segunda.

</details>

![App de escritorio](Docs/Capturas/escritorio.png)

### 🤖 App Android

- **Proyecto:** `App y Mosquitto/App_movil/RedSensoresMovil/` (Kotlin + vistas XML, cliente MQTT HiveMQ por TCP 1883).
- **APK listo:** `App y Mosquitto/App_movil/APK/red-de-sensores-1.0.apk`.

**Instalar el APK:**

1. Copia el APK al celular.
2. Ábrelo desde el administrador de archivos. Android pedirá permitir **instalar apps de orígenes desconocidos** para esa app (el administrador de archivos o el navegador): actívalo y vuelve a abrir el APK.
3. Requiere **Android 7.0 (API 24)** o superior.

**Conectar el celular al hotspot:**

- Conéctalo a `<nombre-del-hotspot>`. Android mostrará **"Sin internet"** o **"Conectado, sin internet"**: es normal, porque el hotspot no tiene salida a internet.
- Si Android pregunta si quieres mantener la conexión, elige **mantenerla** (o desactiva el cambio automático a datos móviles), para que no se salga solo de la red.
- El emulador de Android Studio **no** alcanza `10.42.0.1`: prueba siempre en un celular real conectado al hotspot.

<details>
<summary><b>Generar el APK</b></summary>

1. En Android Studio, abre la carpeta `App y Mosquitto/App_movil/RedSensoresMovil/` con **File → Open** y espera a que Gradle termine de sincronizar (la primera vez necesita internet).
2. Ve a **Build → Generate App Bundles or APKs → Build APK(s)**.

El APK ya compilado está en `App y Mosquitto/App_movil/APK/red-de-sensores-1.0.apk`.

</details>

<div align="center">

<table>
  <tr>
    <td align="center"><img src="Docs/Capturas/android-1.jpg" alt="App Android: broker conectado y lecturas en vivo" width="260"></td>
    <td align="center"><img src="Docs/Capturas/android-2.jpg" alt="App Android: gráfica, estado de los nodos y confianza" width="260"></td>
  </tr>
</table>

</div>

<a id="funcionamiento"></a>
## 📸 Sistema en funcionamiento

Montaje real del proyecto: las tres placas con sus sensores, alimentadas por la batería a través del interruptor y el regulador, y la laptop con la página web mostrando los datos en vivo.

<table>
  <tr>
    <td width="50%"><img src="Docs/Capturas/Funcionando1.jpg" alt="Montaje del sistema funcionando" width="100%"></td>
    <td width="50%"><img src="Docs/Capturas/Funcionando2.jpg" alt="Bitácora de eventos de la app" width="100%"></td>
  </tr>
</table>

<a id="decisiones"></a>
## 🧠 Decisiones de diseño

**Sistema distribuido.** No hay un programa central que pregunte a las placas por sus datos:

- **Nodos independientes:** cada placa es un nodo que lee sus propios sensores y decide cuándo publicar. Si una placa se apaga o falla, las otras siguen funcionando.
- **El broker como punto de intercambio:** El broker solo reparte mensajes. Los nodos publican en sus topics sin saber quién los lee, y los clientes se suscriben sin saber qué placa está detrás.
- **Clientes con su propio socket:** la página web (WebSocket), la app de escritorio (TCP), la app Android (TCP) y `guardar_lecturas.py` (TCP) abren **cada uno su propia conexión** al broker y reciben los mensajes en paralelo, sin depender entre sí.
- **Detección de fallos:** cada nodo usa keepalive de 5 s y un mensaje de última voluntad (LWT) retenido. Así las apps se enteran de que un nodo se cayó sin preguntarle. Las apps también detectan la caída del broker y marcan el estado como desconocido.
- **Confianza de presencia:** las apps agrupan los sensores de presencia (PIR, radar, vibración y micrófono) y muestran qué tan confiable es la detección según cuántas de las dos placas que los llevan están en línea: ALTA con las dos, MEDIA con una y NULA con ninguna.
  
**Historial:**

- Las lecturas de **medición continua** (DHT11, BMP180, LDR y radar, además de los mensajes de `status`) se guardan en **una sola base PostgreSQL centralizada**, en la laptop.
  - Todas van en una tabla `lecturas (id, ts, topic, payload jsonb)`, identificadas por su **topic**.
  - `guardar_lecturas.py` es un cliente MQTT más. Ignora los mensajes retenidos para no guardar dos veces la misma lectura.
- Los sensores de **evento** (PIR, vibración y ruido) **solo se muestran en vivo** y no se guardan.
- **PostgREST** expone la función `historial()`, que agrupa las lecturas por intervalos (`date_bin`) y devuelve el promedio de un campo. Así las apps reciben pocos puntos aunque haya miles de filas. Con el rol `lector_web`, la API solo puede leer.

**Sin internet y sin dependencias remotas.** Las apps llevan todas sus librerías: `mqtt.min.js` en la página, `node_modules` dentro del AppImage y HiveMQ dentro del APK. El sistema funciona solo en la red del hotspot.

<a id="compatibilidad"></a>
## 💻 Compatibilidad con sistemas operativos

El sistema se desarrolló y probó en **CachyOS (Linux)**. Si descargas el repositorio en **Windows** (o macOS), algunas partes no funcionarán tal cual y habrá que modificarlas:

- **`iniciar_servicios.sh`**: es un script de Bash que usa `systemctl` y rutas de Linux (como `~/herramientas/postgrest/postgrest`). En Windows habría que iniciar cada servicio a mano o escribir un script equivalente.
- **Hotspot**: Linux tiene su punto de acceso y Windows tiene su propia función de zona con cobertura inalámbrica móvil, y la IP que asigna a la laptop puede ser distinta de `10.42.0.1`. Si cambia, hay que actualizarla en los `secrets.h` de las placas y en las apps.
- **Firewall**: las reglas están escritas para `ufw`. En Windows habría que abrir los puertos 1883, 9001 y 3000 en el Firewall de Windows.
- **Instalación de paquetes**: el comando con `pacman` es de Arch Linux. En otros sistemas hay que instalar Mosquitto, PostgreSQL, PostgREST, Python y Node.js con su propio instalador.
- **App de escritorio**: el AppImage es un formato solo para Linux. Para Windows habría que compilarla con otro destino de `electron-builder`.

Las partes que no dependen del sistema operativo son el firmware de las placas, la página web (se abre en cualquier navegador) y la app Android (el APK).

<a id="seguridad"></a>
## 🔒 Nota de seguridad

El broker está pensado para una **red local cerrada**: el hotspot de la laptop, sin internet, con una contraseña WPA que solo tienen los integrantes del proyecto. Por eso `mosquitto.conf` usa `allow_anonymous true`, sin usuario ni contraseña ni TLS, y la API del historial tampoco pide autenticación (aunque solo permite leer).

Si se usa en una **red compartida** (escuela, oficina, WiFi público):

- Configura **usuario y contraseña** en Mosquitto (`password_file` y `allow_anonymous false`) y, si es posible, TLS.
- **No expongas** los puertos 1883, 9001 y 3000 fuera de la red local (ni en el router ni en el firewall).

---

<a id="estructura"></a>
## 🗂️ Estructura del repositorio

```text
.
├── README.md
├── LICENSE                      licencia MIT
├── iniciar_servicios.sh         arranca PostgreSQL, Mosquitto, PostgREST y guardar_lecturas.py (Ctrl+C detiene todo)
├── Docs/                        banner, logos, diagramas y capturas del proyecto
├── App y Mosquitto/
│   ├── mosquitto.conf           broker: 1883 (MQTT) y 9001 (WebSocket), sin autenticación
│   ├── Pagina_web/              dashboard web: index.html, estilo.css, app.js, mqtt.min.js, logo.svg
│   ├── App_escritorio/          app Electron: package.json, main.js, preload.js, build/icon.png
│   │                            (npm run dist genera dist/*.AppImage, no se sube al repo)
│   └── App_movil/
│       ├── RedSensoresMovil/    proyecto Android Studio / Gradle (Kotlin + vistas XML)
│       └── APK/                 red-de-sensores-1.0.apk listo para instalar
├── Bases_de_datos/
│   ├── guardar_lecturas.py      se suscribe al broker y guarda las lecturas en PostgreSQL
│   ├── schema.sql               base sensores y tabla lecturas
│   ├── api.sql                  rol lector_web y función historial() para PostgREST
│   ├── .env.example             plantilla de .env (DB_PASSWORD)
│   └── postgrest.conf.example   plantilla de postgrest.conf
└── Codigos_Arduino/
    ├── Lectura de sensores/             cada sensor por separado y Codigo_integrado por placa (sin red)
    └── Lectura de sensores y MQTT/      sketches finales (publican al broker)
        ├── ESP32C6_ambiente_MQTT/       + secrets.example.h
        ├── NanoESP32_presencia_MQTT/    + secrets.example.h
        ├── UnoR4WiFi_presencia_MQTT/    + secrets.example.h
        └── Codigos_de_prueba/           escáner WiFi, prueba de IP y prueba de MQTT
```

<a id="licencia"></a>

## 📄 Licencia

Este proyecto está bajo la licencia **MIT**. Consulta el archivo [LICENSE](LICENSE) para más detalles.

Copyright © 2026 Omar Alejandre

---

*Desarrollado con fines educativos — Proyecto de Sistemas Distribuidos 2026*
