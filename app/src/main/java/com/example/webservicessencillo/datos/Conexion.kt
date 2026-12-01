package com.example.webservicessencillo.datos

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object Conexion {
    const val URL_WEB_SERVICES: String = "http://10.201.76.236/test1/"
}

/** Un evento tal y como se guarda en la caché local (contingencia sin red). */
data class EventoCache(
    val evento: String,
    val sensor: String,
    val timestampMillis: Long,
)

/** Último estado conocido del sistema, tal y como lo confirmó el ESP32. */
data class EstadoCache(
    val armada: Boolean,
    val sirena: Boolean,
    val guardadoEnMillis: Long,
)

/**
 * Caché local de contingencia.
 *
 * Cumple el punto F5 del plan de contingencia ([docs/CONTINGENCIA.md]):
 * cuando la app pierde la conexión con Firebase, sigue mostrando el último
 * estado y el último historial conocidos en lugar de una pantalla vacía.
 *
 * Se usa [SharedPreferences] porque el volumen de datos es mínimo (un estado
 * y un histórico corto) y así evitamos añadir Room por un requisito que no
 * lo justifica.
 */
object EstadoCacheStore {

    private const val PREFS = "safehome_cache"
    private const val KEY_ARMADA = "estado_armada"
    private const val KEY_SIRENA = "estado_sirena"
    private const val KEY_TS = "estado_ts"
    private const val KEY_HISTORIAL = "historial"

    /** Máximo de eventos guardados en local: suficiente para la pantalla de historial. */
    private const val MAX_HISTORIAL = 100

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- estado

    /** Guarda el último estado confirmado por el ESP32. */
    fun guardarEstado(context: Context, armada: Boolean, sirena: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_ARMADA, armada)
            .putBoolean(KEY_SIRENA, sirena)
            .putLong(KEY_TS, System.currentTimeMillis())
            .apply()
    }

    /** Devuelve el último estado conocido, o null si nunca se guardó uno. */
    fun leerEstado(context: Context): EstadoCache? {
        val p = prefs(context)
        if (!p.contains(KEY_ARMADA)) return null
        return EstadoCache(
            armada = p.getBoolean(KEY_ARMADA, true),
            sirena = p.getBoolean(KEY_SIRENA, false),
            guardadoEnMillis = p.getLong(KEY_TS, 0L),
        )
    }

    // ------------------------------------------------------------- historial

    /**
     * Añade un evento al histórico local.
     *
     * Se deduplica por (evento, sensor, timestamp) porque el listener de
     * telemetría puede entregar el mismo snapshot más de una vez.
     */
    fun agregarEvento(context: Context, evento: String, sensor: String, timestampMillis: Long) {
        if (evento.isBlank()) return
        val actuales = leerHistorial(context).toMutableList()

        val duplicado = actuales.any {
            it.evento == evento && it.sensor == sensor && it.timestampMillis == timestampMillis
        }
        if (duplicado) return

        actuales.add(0, EventoCache(evento, sensor, timestampMillis))
        val recortado = actuales.take(MAX_HISTORIAL)
        prefs(context).edit().putString(KEY_HISTORIAL, serializar(recortado)).apply()
    }

    /** Historial cacheado, del más reciente al más antiguo. */
    fun leerHistorial(context: Context): List<EventoCache> {
        val crudo = prefs(context).getString(KEY_HISTORIAL, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(crudo)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        EventoCache(
                            evento = obj.getString("e"),
                            sensor = obj.optString("s", ""),
                            timestampMillis = obj.optLong("t", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /** Borra toda la caché (usado al cerrar sesión para no filtrar datos entre cuentas). */
    fun limpiar(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun serializar(eventos: List<EventoCache>): String {
        val array = JSONArray()
        eventos.forEach { e ->
            array.put(
                JSONObject().apply {
                    put("e", e.evento)
                    put("s", e.sensor)
                    put("t", e.timestampMillis)
                },
            )
        }
        return array.toString()
    }
}
