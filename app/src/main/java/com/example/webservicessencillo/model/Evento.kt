package com.example.webservicessencillo.model

import com.google.firebase.database.IgnoreExtraProperties

/**
 * Modelo de datos para el nodo `alarma-casa-01/telemetry`.
 *
 * Incluye el identificador del usuario [uid] que originó la acción si aplica,
 * el timestamp de la hora del servidor en milisegundos [timestamp] y la hora del
 * dispositivo en segundos [ocurrio].
 */
@IgnoreExtraProperties
data class Evento(
    val evento: String? = null,
    val sensor: String? = null,
    val uid: String? = null,
    val ocurrio: Long? = null,
    val timestamp: Long? = null,
)
