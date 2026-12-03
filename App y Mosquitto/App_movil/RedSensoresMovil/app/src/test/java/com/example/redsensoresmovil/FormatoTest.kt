package com.example.redsensoresmovil

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

/**
 * Pruebas de Formato.kt (corren en la laptop: ./gradlew :app:testDebugUnitTest).
 * Revisan que los textos salgan igual que en la pagina web.
 */
class FormatoTest {

    private lateinit var zonaOriginal: TimeZone

    // Las horas dependen de la zona horaria: las pruebas usan la del centro de Mexico
    @Before
    fun fijarZona() {
        zonaOriginal = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Mexico_City"))
    }

    @After
    fun restaurarZona() {
        TimeZone.setDefault(zonaOriginal)
    }

    @Test
    fun conUnDecimal_redondea() {
        assertEquals("24.3", conUnDecimal(24.299999))
        assertEquals("1013.2", conUnDecimal(1013.2))
        assertEquals("0.0", conUnDecimal(0.0))
    }

    @Test
    fun conSigno_comoEnLaWeb() {
        assertEquals("+1.3", conSigno(1.34))
        assertEquals("−0.4", conSigno(-0.4))   // signo menos U+2212
        assertEquals("0.0", conSigno(0.02))
        assertEquals("0.0", conSigno(-0.04))   // no "-0.0"
    }

    @Test
    fun numeroComoTexto_sinPuntoCeroSiEsEntero() {
        assertEquals("120", numeroComoTexto(120.0))
        assertEquals("120.5", numeroComoTexto(120.5))
        assertEquals("2048", numeroComoTexto(2048.0))
    }

    @Test
    fun formatoIp_conYSinIp() {
        assertEquals("IP: 10.42.0.x", formatoIp("10.42.0.x"))
        assertEquals("IP: --", formatoIp(null))
        assertEquals("IP: --", formatoIp(""))
    }

    @Test
    fun formatoHora_12Horas() {
        // 2026-12-01 22:46:18 UTC = 4:46:18 p.m. en Ciudad de Mexico (UTC-6)
        assertEquals("4:46:18 p.m.", formatoHora(leerFechaIso("2026-12-01T22:46:18Z")!!))
        assertEquals("10:05:03 a.m.", formatoHora(leerFechaIso("2026-12-01T16:05:03Z")!!))
        assertEquals("12:00:00 a.m.", formatoHora(leerFechaIso("2026-12-01T06:00:00Z")!!))
        assertEquals("12:30:00 p.m.", formatoHora(leerFechaIso("2026-12-01T18:30:00Z")!!))
    }

    @Test
    fun formatoFechaHora_conDia() {
        assertEquals("23 nov, 4:00 p.m.", formatoFechaHora(leerFechaIso("2026-11-23T22:00:00Z")!!))
    }

    @Test
    fun fechaIso_comoToISOString() {
        assertEquals("2026-11-30T06:00:00.000Z", fechaIso(leerFechaIso("2026-11-30T06:00:00Z")!!))
    }

    @Test
    fun leerFechaIso_variantesDePostgres() {
        val base = leerFechaIso("2026-11-30T06:00:00Z")!!
        assertEquals(base, leerFechaIso("2026-11-30T06:00:00+00:00"))
        assertEquals(base, leerFechaIso("2026-11-30T00:00:00-06:00"))
        assertEquals(base, leerFechaIso("2026-11-30T00:00:00-0600"))
        assertEquals(base, leerFechaIso("2026-11-30T00:00:00-06"))
        assertEquals(base + 123, leerFechaIso("2026-11-30T06:00:00.123456+00:00"))
        assertEquals(base + 500, leerFechaIso("2026-11-30T06:00:00.5Z"))
    }

    @Test
    fun leerFechaIso_rechazaTextoInvalido() {
        assertNull(leerFechaIso("ayer"))
        assertNull(leerFechaIso(""))
        assertNull(leerFechaIso("2026-13-45T06:00:00Z"))   // mes 13, dia 45
    }
}
