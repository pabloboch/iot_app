package com.example.webservicessencillo

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.webservicessencillo.datos.EstadoCacheStore
import com.example.webservicessencillo.model.EventUiModel
import com.example.webservicessencillo.model.Evento
import com.example.webservicessencillo.ui.HistoryAdapter
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.Query
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Historial de alertas.
 *
 * Lee eventos de la telemetría real (`alarma-casa-01/telemetry`)
 * procesando el nuevo modelo [Evento] con soporte para `uid`, `ocurrio` (segundos)
 * y `timestamp` (milisegundos).
 */
class HistoryActivity : BaseAuthenticatedActivity() {

    override fun currentDestination(): Destination = Destination.HISTORY

    private lateinit var recyclerEvents: RecyclerView
    private lateinit var txtEmpty: TextView
    private lateinit var txtListTitle: TextView
    private lateinit var txtEventCount: TextView
    private lateinit var txtMetricWeek: TextView
    private lateinit var btnFilter: ImageButton
    private lateinit var txtOfflineBanner: TextView

    private val adapter = HistoryAdapter()

    /** Lista completa; el filtro se aplica sobre ella. */
    private val allEvents = mutableListOf<EventUiModel>()

    private var alertsOnly = false

    private var query: Query? = null
    private var listener: ChildEventListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        recyclerEvents = findViewById(R.id.recyclerEvents)
        txtEmpty = findViewById(R.id.txtEmpty)
        txtListTitle = findViewById(R.id.txtListTitle)
        txtEventCount = findViewById(R.id.txtEventCount)
        txtMetricWeek = findViewById(R.id.txtMetricWeek)
        btnFilter = findViewById(R.id.btnFilter)
        txtOfflineBanner = findViewById(R.id.txtOfflineBanner)

        recyclerEvents.layoutManager = LinearLayoutManager(this)
        recyclerEvents.adapter = adapter

        btnFilter.setOnClickListener {
            alertsOnly = !alertsOnly
            aplicarFiltro()
        }

        aplicarFiltro()
    }

    override fun onAuthenticatedStart() {
        cargarEventos()
    }

    private fun cargarEventos() {
        if (listener != null) return

        val ref = FirebaseDatabase.getInstance().getReference("alarma-casa-01/telemetry")
        ref.keepSynced(true)
        val limitQuery = ref.limitToLast(100)
        query = limitQuery

        val childListener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val evento = snapshot.getValue(Evento::class.java)
                val nombre = evento?.evento
                    ?: snapshot.child("evento").getValue(String::class.java)
                    ?: getString(R.string.event_unknown)
                val sensor = evento?.sensor ?: snapshot.child("sensor").getValue(String::class.java) ?: ""

                val uid = evento?.uid ?: snapshot.child("uid").getValue(String::class.java)

                val timeMillis = when {
                    evento?.timestamp != null && evento.timestamp > 0L -> evento.timestamp
                    evento?.ocurrio != null && evento.ocurrio > 0L -> evento.ocurrio * 1000L
                    else -> {
                        val rawTime = snapshot.child("timestamp").getValue(Long::class.java) ?: 0L
                        if (rawTime in 1L..9_999_999_999L) rawTime * 1000L else if (rawTime > 0L) rawTime else System.currentTimeMillis()
                    }
                }

                allEvents.add(mapear(nombre, sensor, timeMillis, uid))
                actualizarMetricas()
                aplicarFiltro()
            }

            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onChildRemoved(snapshot: DataSnapshot) {}
            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "telemetría cancelada: ${error.code} ${error.message}")
                runOnUiThread { cargarDesdeCache() }
            }
        }

        listener = childListener
        limitQuery.addChildEventListener(childListener)
    }

    private fun cargarDesdeCache() {
        val cacheados = EstadoCacheStore.leerHistorial(this)
        if (cacheados.isEmpty()) {
            mostrarBannerOffline(cacheadosVacio = true)
            return
        }

        var agregados = 0
        cacheados.forEach { c ->
            val existe = allEvents.any {
                it.timestampMillis == c.timestampMillis && it.title.isNotBlank()
            }
            if (!existe) {
                allEvents.add(mapear(c.evento, c.sensor, c.timestampMillis, uid = null))
                agregados++
            }
        }

        if (agregados > 0) {
            allEvents.sortByDescending { it.timestampMillis }
            actualizarMetricas()
            aplicarFiltro()
        }
        mostrarBannerOffline(cacheadosVacio = false)
    }

    private fun mostrarBannerOffline(cacheadosVacio: Boolean) {
        txtOfflineBanner.visibility = if (cacheadosVacio) View.GONE else View.VISIBLE
        txtEmpty.visibility = if (allEvents.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun mapear(evento: String, sensor: String, timeMillis: Long, uid: String?): EventUiModel {
        val isAlert = evento.equals("movimiento", ignoreCase = true)
        val sensorSuffix = when {
            sensor.contains("1") -> " · Sensor 1"
            sensor.contains("2") -> " · Sensor 2"
            else -> ""
        }

        val title = when {
            isAlert -> getString(R.string.event_motion) + sensorSuffix
            evento.equals("armado_remoto", true) || evento.equals("armar", true) ->
                getString(R.string.event_armed)
            evento.equals("desarmado_remoto", true) || evento.equals("desarmar", true) ->
                getString(R.string.event_disarmed)
            evento.equals("silenciado_manual", true) || evento.equals("silenciado_remoto", true) ||
                evento.equals("silenciar", true) || evento.equals("apagar", true) -> getString(R.string.event_manual_mute)
            else -> evento
        }

        val detailBase = if (isAlert) {
            getString(R.string.event_detail_notified)
        } else if (evento.contains("desarm", ignoreCase = true)) {
            getString(R.string.event_detail_app_off)
        } else {
            getString(R.string.event_detail_app)
        }

        val detail = if (!uid.isNullOrBlank()) {
            "$detailBase (UID: ${uid.take(6)})"
        } else {
            detailBase
        }

        return EventUiModel(
            isAlert = isAlert,
            title = title,
            dateLabel = formatearFecha(timeMillis),
            detail = detail,
            timestampMillis = timeMillis,
        )
    }

    private fun formatearFecha(timeMillis: Long): String {
        val locale = Locale.getDefault()
        val hora = SimpleDateFormat("HH:mm", locale).format(Date(timeMillis))

        val hoy = Calendar.getInstance()
        val ayer = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val dia = Calendar.getInstance().apply { timeInMillis = timeMillis }

        fun mismoDia(a: Calendar, b: Calendar) =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
                a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

        return when {
            mismoDia(dia, hoy) -> getString(R.string.date_today_format, hora)
            mismoDia(dia, ayer) -> getString(R.string.date_yesterday_format, hora)
            else -> SimpleDateFormat("EEEE, HH:mm", locale).format(Date(timeMillis)) + " hrs"
        }
    }

    private fun actualizarMetricas() {
        val ahora = System.currentTimeMillis()
        val hace7Dias = ahora - 7L * 24 * 60 * 60 * 1000
        val semanal = allEvents.count { it.timestampMillis in hace7Dias..ahora }
        txtMetricWeek.text = semanal.toString()
    }

    private fun aplicarFiltro() {
        val visibles = if (alertsOnly) allEvents.filter { it.isAlert } else allEvents.toList()

        adapter.submitList(visibles)
        txtEventCount.text = getString(R.string.history_count_format, visibles.size)
        txtListTitle.setText(
            if (alertsOnly) R.string.history_filter_alerts else R.string.history_filter_all,
        )

        btnFilter.setBackgroundResource(
            if (alertsOnly) R.drawable.bg_filter_button_active else R.drawable.bg_filter_button,
        )
        btnFilter.setColorFilter(
            ContextCompat.getColor(
                this,
                if (alertsOnly) R.color.sh_primary_bright else R.color.sh_text_tertiary,
            ),
        )

        txtEmpty.visibility = if (visibles.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onDestroy() {
        super.onDestroy()
        listener?.let { query?.removeEventListener(it) }
        listener = null
    }

    companion object {
        private const val TAG = "SafeHomeHistory"
    }
}
