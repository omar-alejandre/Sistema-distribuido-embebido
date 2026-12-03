import json
import os
import time

import psycopg
from psycopg.types.json import Jsonb
import paho.mqtt.client as mqtt
from dotenv import load_dotenv

load_dotenv()  # lee el archivo .env de esta carpeta

# Conexion a PostgreSQL (corre en la misma laptop)
conn = psycopg.connect(
    host="127.0.0.1",
    dbname="sensores",
    user="sensores_app",
    password=os.environ["DB_PASSWORD"],
    autocommit=True,  # cada INSERT se guarda al momento
)

# Topics que vamos a guardar (uno por placa)
TOPICS = [("esp32c6/#", 0),("unor4wifi/radar", 0),("unor4wifi/status", 0),("nanoesp32/status", 0),]


def on_connect(client, userdata, flags, reason_code, properties):
    print("Conectado al broker:", reason_code)
    client.subscribe(TOPICS)  # se suscribe en cada (re)conexion


def on_message(client, userdata, msg):
    if msg.retain:
        return  # mensaje retenido que el broker reenvia al suscribirnos: ya lo guardamos antes
    try:
        payload = json.loads(msg.payload)
    except ValueError:
        print("Ignorado (no es JSON):", msg.topic)
        return
    conn.execute(
        "INSERT INTO lecturas (topic, payload) VALUES (%s, %s)",
        (msg.topic, Jsonb(payload)),
    )
    print(msg.topic, payload)


client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id="guardador_bd")
client.on_connect = on_connect
client.on_message = on_message

conectado = False
while not conectado:  # mientras no se haya conectado, vuelve a intentar
    try:
        client.connect("127.0.0.1", 1883, keepalive=60)
        conectado = True
    except OSError as error:  # ConnectionRefusedError es un tipo de OSError
        print("No se pudo conectar al broker:", error, "- reintentando en 2 s")
        time.sleep(2)  # espera y reintenta

client.loop_forever()