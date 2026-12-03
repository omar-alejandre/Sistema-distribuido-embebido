package com.example.redsensoresmovil

import org.json.JSONObject

// ===================== VALIDACION DE CAMPOS =====================
// Igual que esNumero() / esBooleano() de app.js: cada campo del JSON se
// revisa antes de usarlo. Si un campo viene mal, la funcion regresa null y
// ese campo se ignora sin romper el resto del mensaje.

// El campo como numero real, o null si falta, es texto, es null, NaN o infinito.
// (JSON "24.3" entre comillas es texto, NO numero: se rechaza)
fun numero(d: JSONObject, campo: String): Double? {
    val v = d.opt(campo)                 // opt = null si el campo no existe
    if (v !is Number) return null
    val n = v.toDouble()
    return if (n.isFinite()) n else null
}

// El campo como booleano (true / false exactos), o null si no lo es
fun booleano(d: JSONObject, campo: String): Boolean? = d.opt(campo) as? Boolean

// El campo como texto, o null si no es texto
fun texto(d: JSONObject, campo: String): String? = d.opt(campo) as? String
