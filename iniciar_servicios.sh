#!/usr/bin/env bash
# Arranca los servicios del proyecto y los detiene todos juntos con Ctrl+C

RAIZ="$(cd "$(dirname "$0")" && pwd)"        # carpeta donde esta este script
POSTGREST="$HOME/herramientas/postgrest/postgrest"

# al salir (Ctrl+C), mata todos los procesos que lanzamos
trap 'echo "Deteniendo servicios..."; kill $(jobs -p) 2>/dev/null' EXIT

# 0) hotspot (descomenta si quieres que tambien lo encienda; revisa el nombre con: nmcli connection show)
# nmcli connection up omar-hotspot

# 1) PostgreSQL (servicio del sistema)
systemctl is-active --quiet postgresql || sudo systemctl start postgresql

# 2) broker MQTT
(cd "$RAIZ/App y Mosquitto" && mosquitto -c mosquitto.conf -v) &
sleep 1                                      # darle un segundo al broker antes de seguir

# 3) API del historial
"$POSTGREST" "$RAIZ/Bases_de_datos/postgrest.conf" &

# 4) guardador de lecturas (lee su .env desde su carpeta)
(cd "$RAIZ/Bases_de_datos" && python guardar_lecturas.py) &

echo "Servicios corriendo. Ctrl+C para detener todo."
wait                                         # se queda esperando hasta Ctrl+C