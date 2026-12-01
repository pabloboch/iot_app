package com.example.webservicessencillo.model

import com.google.firebase.database.IgnoreExtraProperties

/**
 * Modelo de datos para el nodo `alarma-casa-01/estado`.
 *
 * El ESP32 es la única fuente de verdad y publica este objeto tras
 * actualizar el estado del sistema o ejecutar un comando.
 */
@IgnoreExtraProperties
data class Estado(
    val armada: Boolean? = null,
    val sirena: Boolean? = null,
    val updatedAt: Long? = null,
    val uptime: Long? = null,
    val pendientes: Long? = null,
    val descartados: Long? = null,
)
