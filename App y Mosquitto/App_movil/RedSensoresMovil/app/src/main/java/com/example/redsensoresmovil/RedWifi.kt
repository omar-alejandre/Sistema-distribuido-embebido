package com.example.redsensoresmovil

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/**
 * Hace que TODA la conexion de la app (MQTT y HTTP) salga por el WiFi.
 *
 * ¿Por que hace falta? El hotspot de la laptop no tiene internet. Cuando el
 * celular tambien tiene datos moviles, Android prefiere los datos moviles
 * (porque esos si tienen internet) y manda por ahi las conexiones de las
 * apps. Entonces 10.42.0.1 nunca se alcanza: esa direccion solo existe en el
 * WiFi del hotspot.
 *
 * Con bindProcessToNetwork le decimos a Android: "las conexiones de esta app
 * van por esta red (el WiFi)", tenga o no internet. Para saber cual es la red
 * WiFi se usa ConnectivityManager (por eso el permiso ACCESS_NETWORK_STATE).
 *
 * Se llama empezar() al abrir la app y terminar() al cerrarla o pasarla a
 * segundo plano.
 */
class RedWifi(contexto: Context) {

    private val conectividad =
        contexto.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    // Android llama a estas funciones cuando aparece o desaparece un WiFi
    private val avisos = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(red: Network) {
            conectividad.bindProcessToNetwork(red)      // usar este WiFi
        }

        override fun onLost(red: Network) {
            // si se fue el WiFi que estabamos usando, volver a la red normal
            if (conectividad.boundNetworkForProcess == red) {
                conectividad.bindProcessToNetwork(null)
            }
        }
    }

    fun empezar() {
        val pedido = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            // por defecto Android pide redes "con internet"; el hotspot no tiene
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        conectividad.registerNetworkCallback(pedido, avisos)
    }

    fun terminar() {
        conectividad.unregisterNetworkCallback(avisos)
        conectividad.bindProcessToNetwork(null)
    }
}
