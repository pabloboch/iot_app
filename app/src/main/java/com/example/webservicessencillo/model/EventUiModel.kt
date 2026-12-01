package com.example.webservicessencillo.model

/**
 * Evento listo para pintar en la pantalla de Historial.
 *
 * Se construye a partir de la telemetría real de Firebase
 * (`alarma-casa-01/telemetry`), no de datos de ejemplo.
 */
data class EventUiModel(
    val isAlert: Boolean,
    val title: String,
    val dateLabel: String,
    val detail: String,
    val timestampMillis: Long,
)
