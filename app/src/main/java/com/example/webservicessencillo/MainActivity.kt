package com.example.webservicessencillo

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.webservicessencillo.datos.EstadoCacheStore
import com.example.webservicessencillo.model.Estado
import com.example.webservicessencillo.model.Evento
import com.example.webservicessencillo.widget.SparklineView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.Query
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : BaseAuthenticatedActivity() {

    override fun currentDestination(): Destination = Destination.HOME

    // --- Vistas cabecera ---
    private lateinit var txtConexion: TextView
    private lateinit var chipController: LinearLayout
    private lateinit var dotController: View
    private lateinit var btnNotifications: View

    // --- Estado del sistema ---
    private lateinit var cardSystemStatus: LinearLayout
    private lateinit var iconSystemStatus: ImageView
    private lateinit var txtEstadoAlarma: TextView
    private lateinit var txtEstadoSistemaDesc: TextView
    private lateinit var switchArmed: MaterialSwitch

    // --- Sensores ---
    private lateinit var txtSensoresConectados: TextView
    private lateinit var cardSensor1: LinearLayout
    private lateinit var cardSensor2: LinearLayout
    private lateinit var iconSensor1: ImageView
    private lateinit var iconSensor2: ImageView
    private lateinit var txtSensorPir1: TextView
    private lateinit var txtSensorPir2: TextView
    private lateinit var graphPir1: SparklineView
    private lateinit var graphPir2: SparklineView

    // --- Sirena ---
    private lateinit var cardSiren: LinearLayout
    private lateinit var btnSiren: View
    private lateinit var txtEstadoSirena: TextView
    private lateinit var txtSirenaDesc: TextView

    // --- Log ---
    private lateinit var txtUltimoEvento: TextView
    private lateinit var txtTimestamp: TextView
    private lateinit var txtLogEventos: TextView
    private lateinit var btnLimpiarLog: TextView

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private var telemetryQuery: Query? = null
    private var childListener: ChildEventListener? = null
    private var telemetryRef: DatabaseReference? = null
    private var valueListener: ValueEventListener? = null

    // --- Estado compartido (alarma-casa-01/estado) ---
    private var stateRef: DatabaseReference? = null
    private var stateListener: ValueEventListener? = null

    // --- Conexión y desfase de servidor ---
    private var connectedRef: DatabaseReference? = null
    private var connectedListener: ValueEventListener? = null
    private var offsetRef: DatabaseReference? = null
    private var offsetListener: ValueEventListener? = null

    /** Indica si la app tiene conexión activa con Firebase Realtime Database. */
    private var isFirebaseConnected: Boolean = false

    /** Desfase en milisegundos entre el reloj local y el reloj del servidor de Firebase. */
    private var serverTimeOffset: Long = 0L

    /** Bandera para evitar reenviar comandos al sincronizar la UI programáticamente. */
    private var suppressSwitchCallback = false

    /** Último estado confirmado recibido del ESP32. */
    private var ultimoEstado: Estado? = null

    /** Marca de tiempo (del servidor) en que se envió la última orden pendiente. */
    private var ordenPendienteTs: Long? = null

    /** Handler para controlar el tiempo límite de confirmación de órdenes (~35s). */
    private val confirmationHandler = Handler(Looper.getMainLooper())

    /** Runnable ejecutado cuando una orden no es confirmada por el ESP32 en 35 segundos. */
    private val timeoutConfirmacion = Runnable {
        if (ordenPendienteTs != null) {
            ordenPendienteTs = null
            // Revertir UI al último estado confirmado
            ultimoEstado?.let { aplicarEstado(it) }
            Toast.makeText(
                this,
                getString(R.string.home_command_expired),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    /** Watchdog secundario para la interfaz. */
    private val watchdogHandler = Handler(Looper.getMainLooper())
    private val revisarConexion = object : Runnable {
        override fun run() {
            evaluarEstadoConexionEsp32()
            watchdogHandler.postDelayed(this, WATCHDOG_TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        relacionarVistas()
        configurarInteracciones()
    }

    override fun onStart() {
        super.onStart()
        val currentUser = auth.currentUser
        if (currentUser == null) {
            goToLogin()
            return
        }

        // Pintar desde caché local mientras se conecta a Firebase
        pintarDesdeCache()

        setupSystemListeners()

        watchdogHandler.removeCallbacks(revisarConexion)
        watchdogHandler.post(revisarConexion)
    }

    override fun onStop() {
        super.onStop()
        watchdogHandler.removeCallbacks(revisarConexion)
        removerListeners()
    }

    private fun relacionarVistas() {
        txtConexion = findViewById(R.id.txtConexion)
        chipController = findViewById(R.id.chipController)
        dotController = findViewById(R.id.dotController)
        btnNotifications = findViewById(R.id.btnNotifications)

        cardSystemStatus = findViewById(R.id.cardSystemStatus)
        iconSystemStatus = findViewById(R.id.iconSystemStatus)
        txtEstadoAlarma = findViewById(R.id.txtEstadoAlarma)
        txtEstadoSistemaDesc = findViewById(R.id.txtEstadoSistemaDesc)
        switchArmed = findViewById(R.id.switchArmed)

        txtSensoresConectados = findViewById(R.id.txtSensoresConectados)
        cardSensor1 = findViewById(R.id.cardSensor1)
        cardSensor2 = findViewById(R.id.cardSensor2)
        iconSensor1 = findViewById(R.id.iconSensor1)
        iconSensor2 = findViewById(R.id.iconSensor2)
        txtSensorPir1 = findViewById(R.id.txtSensorPir1)
        txtSensorPir2 = findViewById(R.id.txtSensorPir2)
        graphPir1 = findViewById(R.id.graphPir1)
        graphPir2 = findViewById(R.id.graphPir2)

        cardSiren = findViewById(R.id.cardSiren)
        btnSiren = findViewById(R.id.btnSiren)
        txtEstadoSirena = findViewById(R.id.txtEstadoSirena)
        txtSirenaDesc = findViewById(R.id.txtSirenaDesc)

        txtUltimoEvento = findViewById(R.id.txtUltimoEvento)
        txtTimestamp = findViewById(R.id.txtTimestamp)
        txtLogEventos = findViewById(R.id.txtLogEventos)
        btnLimpiarLog = findViewById(R.id.btnLimpiarLog)

        txtSensoresConectados.text = getString(R.string.home_sensors_connected_format, 2)
        chipController.isClickable = false
    }

    private fun configurarInteracciones() {
        switchArmed.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallback) return@setOnCheckedChangeListener

            val accion = if (isChecked) "armar" else "desarmar"
            enviarOrden(accion) { exito ->
                if (!exito) {
                    suppressSwitchCallback = true
                    switchArmed.isChecked = !isChecked
                    suppressSwitchCallback = false
                }
            }
        }

        btnSiren.setOnClickListener {
            enviarOrden("silenciar") { exito ->
                if (exito) {
                    pintarSirena(active = false)
                }
            }
        }

        btnLimpiarLog.setOnClickListener { txtLogEventos.text = "" }

        btnNotifications.setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        graphPir1.setTone(color(R.color.sh_positive_bright), alertPattern = false)
        graphPir2.setTone(color(R.color.sh_positive_bright), alertPattern = false)
    }

    private fun color(resId: Int) = ContextCompat.getColor(this, resId)

    // =====================================================================
    // Envío de Órdenes a /commands (Nuevo Contrato)
    // =====================================================================

    /**
     * Envia una orden al nodo `/commands` en formato de objeto Map:
     * `{ "accion": accion, "ts": ServerValue.TIMESTAMP, "uid": uid }`.
     *
     * Bloquea el envío si [isFirebaseConnected] es false (prevención de ejecuciones
     * diferidas/caducadas).
     */
    fun enviarOrden(accion: String, alCompletar: (Boolean) -> Unit = {}) {
        if (!isFirebaseConnected) {
            Toast.makeText(
                this,
                getString(R.string.home_offline_command_blocked),
                Toast.LENGTH_LONG,
            ).show()
            alCompletar(false)
            return
        }

        val currentUser = auth.currentUser
        if (currentUser == null) {
            goToLogin()
            alCompletar(false)
            return
        }

        // Mapeo seguro de acciones según nuevo contrato
        val accionValida = when (accion.lowercase(Locale.ROOT)) {
            "armar" -> "armar"
            "desarmar" -> "desarmar"
            "silenciar", "apagar" -> "silenciar"
            else -> accion
        }

        val comandoMap = mapOf<String, Any>(
            "accion" to accionValida,
            "ts" to ServerValue.TIMESTAMP,
            "uid" to currentUser.uid,
        )

        val horaActualServer = System.currentTimeMillis() + serverTimeOffset
        ordenPendienteTs = horaActualServer

        // Iniciar timeout de 35 segundos para la confirmación de la orden
        confirmationHandler.removeCallbacks(timeoutConfirmacion)
        confirmationHandler.postDelayed(timeoutConfirmacion, COMMAND_TIMEOUT_MS)

        val ref = FirebaseDatabase.getInstance().getReference("alarma-casa-01/commands")
        ref.setValue(comandoMap)
            .addOnSuccessListener {
                Toast.makeText(this, getString(R.string.home_command_sent_format, accionValida), Toast.LENGTH_SHORT).show()

                val horaLocal = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                val logPrevio = txtLogEventos.text.toString()
                val logEntrada = "[$horaLocal] Orden enviada: $accionValida (uid: ${currentUser.uid.take(6)})"
                txtLogEventos.text = if (logPrevio.isBlank()) logEntrada else "$logEntrada\n$logPrevio"

                alCompletar(true)
            }
            .addOnFailureListener { e ->
                ordenPendienteTs = null
                confirmationHandler.removeCallbacks(timeoutConfirmacion)
                Toast.makeText(this, "Error al enviar orden: ${e.message}", Toast.LENGTH_SHORT).show()
                alCompletar(false)
            }
    }

    // =====================================================================
    // Lectura de Estado y Eventos del Servidor
    // =====================================================================

    private fun setupSystemListeners() {
        val database = FirebaseDatabase.getInstance()

        // 1. Escuchar .info/connected
        val cRef = database.getReference(".info/connected")
        connectedRef = cRef
        val cListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                isFirebaseConnected = snapshot.getValue(Boolean::class.java) == true
                evaluarEstadoConexionEsp32()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "listener connected cancelado: ${error.message}")
            }
        }
        connectedListener = cListener
        cRef.addValueEventListener(cListener)

        // 2. Escuchar .info/serverTimeOffset
        val oRef = database.getReference(".info/serverTimeOffset")
        offsetRef = oRef
        val oListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                serverTimeOffset = snapshot.getValue(Long::class.java) ?: 0L
                evaluarEstadoConexionEsp32()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "listener serverTimeOffset cancelado: ${error.message}")
            }
        }
        offsetListener = oListener
        oRef.addValueEventListener(oListener)

        // 3. Lectura de /estado (SÓLO LECTURA)
        val sRef = database.getReference("alarma-casa-01/estado")
        sRef.keepSynced(true)
        stateRef = sRef
        val sListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!snapshot.exists()) {
                    mostrarEstadoDesconocido("Nodo /estado inexistente")
                    return
                }

                val estado = snapshot.getValue(Estado::class.java)
                if (estado == null) {
                    mostrarEstadoDesconocido("No se pudo parsear el objeto Estado")
                    return
                }

                ultimoEstado = estado
                procesarConfirmacionOrden(estado)
                aplicarEstado(estado)

                // Guardar en caché local para contingencia
                val armadaBool = estado.armada ?: false
                val sirenaBool = estado.sirena ?: false
                EstadoCacheStore.guardarEstado(this@MainActivity, armada = armadaBool, sirena = sirenaBool)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e(TAG, "error en listener de estado: ${error.message}")
                mostrarEstadoDesconocido(error.message)
            }
        }
        stateListener = sListener
        sRef.addValueEventListener(sListener)

        // 4. Lectura de /telemetry (Log e Historial)
        setupTelemetryListener()
    }

    private fun setupTelemetryListener() {
        val database = FirebaseDatabase.getInstance()
        val ref = database.getReference("alarma-casa-01/telemetry")
        ref.keepSynced(true)
        telemetryRef = ref

        val query = ref.limitToLast(50)
        telemetryQuery = query

        val cListener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val evento = snapshot.getValue(Evento::class.java)
                val nombre = evento?.evento
                    ?: snapshot.child("evento").getValue(String::class.java)
                    ?: getString(R.string.event_unknown)

                val sensor = evento?.sensor
                    ?: snapshot.child("sensor").getValue(String::class.java)
                    ?: ""

                val timeMs = when {
                    evento?.timestamp != null && evento.timestamp > 0L -> evento.timestamp
                    evento?.ocurrio != null && evento.ocurrio > 0L -> evento.ocurrio * 1000L
                    else -> System.currentTimeMillis()
                }

                val horaActual = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timeMs))
                val etiqueta = if (sensor.isNotBlank()) "$nombre ($sensor)" else nombre

                txtUltimoEvento.text = getString(R.string.ultimo_evento_format, etiqueta)
                txtTimestamp.text = getString(R.string.actualizado_format, horaActual)

                EstadoCacheStore.agregarEvento(this@MainActivity, nombre, sensor, timeMs)
                actualizarVisualSensores(nombre, sensor)

                val logPrevio = txtLogEventos.text.toString()
                val logEntrada = "[$horaActual] $etiqueta"
                txtLogEventos.text = if (logPrevio.isBlank()) logEntrada else "$logEntrada\n$logPrevio"
            }

            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onChildRemoved(snapshot: DataSnapshot) {}
            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "telemetry cancelada: ${error.message}")
            }
        }

        childListener = cListener
        query.addChildEventListener(cListener)
    }

    /**
     * Comprueba si el estado recibido del ESP32 confirma la orden enviada.
     */
    private fun procesarConfirmacionOrden(estado: Estado) {
        val enviadoTs = ordenPendienteTs ?: return
        val updatedAt = estado.updatedAt ?: return

        // Si updatedAt es posterior o igual a la fecha de envío, la orden fue procesada.
        if (updatedAt >= enviadoTs) {
            ordenPendienteTs = null
            confirmationHandler.removeCallbacks(timeoutConfirmacion)
            Log.d(TAG, "Orden confirmada por el ESP32 en updatedAt=$updatedAt")
        }
    }

    /**
     * Aplica el modelo de [Estado] a los componentes de la interfaz.
     */
    private fun aplicarEstado(estado: Estado) {
        val armada = estado.armada ?: false
        val sirena = estado.sirena ?: false

        suppressSwitchCallback = true
        switchArmed.isChecked = armada
        suppressSwitchCallback = false
        switchArmed.isEnabled = true

        pintarEstadoSistema(armed = armada, alarm = sirena && armada)
        pintarSirena(active = sirena)

        evaluarEstadoConexionEsp32()
    }

    /**
     * Determina si el ESP32 está en línea calculando la diferencia entre
     * la hora del servidor y `estado.updatedAt` (umbral 90 s).
     */
    private fun evaluarEstadoConexionEsp32() {
        val estado = ultimoEstado
        val updatedAt = estado?.updatedAt

        val ahoraServidor = System.currentTimeMillis() + serverTimeOffset
        val enLinea = updatedAt != null && (ahoraServidor - updatedAt) < ONLINE_THRESHOLD_MS

        if (enLinea) {
            txtConexion.text = getString(
                R.string.home_chip_controller_format,
                getString(R.string.home_controller_online),
            )
            txtConexion.setTextColor(color(R.color.sh_connection_text))
            dotController.setBackgroundResource(R.drawable.bg_dot_online)
            dotController.alpha = 1f
            chipController.setBackgroundResource(R.drawable.bg_chip_online)
        } else {
            txtConexion.text = getString(
                R.string.home_chip_controller_format,
                getString(R.string.home_controller_offline),
            )
            txtConexion.setTextColor(color(R.color.sh_warning))
            dotController.setBackgroundResource(R.drawable.bg_dot_online)
            dotController.alpha = 0.35f
            chipController.setBackgroundResource(R.drawable.bg_chip_online)

            if (updatedAt != null) {
                val transcurridoMs = maxOf(0L, ahoraServidor - updatedAt)
                txtEstadoSistemaDesc.text = getString(
                    R.string.home_offline_desc,
                    antiguedadTexto(transcurridoMs),
                )
            }
        }
    }

    private fun antiguedadTexto(millis: Long): String {
        val segundos = millis / 1000L
        return if (segundos < 120L) {
            getString(R.string.home_stale_seconds_format, segundos.toInt())
        } else {
            getString(R.string.home_stale_minutes_format, (segundos / 60L).toInt())
        }
    }

    private fun pintarDesdeCache() {
        val cache = EstadoCacheStore.leerEstado(this) ?: return
        if (ultimoEstado != null) return

        pintarEstadoSistema(armed = cache.armada, alarm = cache.sirena)
        pintarSirena(active = cache.sirena)

        val antiguedad = System.currentTimeMillis() - cache.guardadoEnMillis
        txtEstadoSistemaDesc.text = getString(
            R.string.home_offline_desc,
            antiguedadTexto(antiguedad),
        )
    }

    private fun actualizarVisualSensores(evento: String, sensor: String) {
        when {
            evento.equals("movimiento", ignoreCase = true) -> {
                if (sensor.contains("1", ignoreCase = true)) {
                    pintarSensor(1, motion = true)
                } else if (sensor.contains("2", ignoreCase = true)) {
                    pintarSensor(2, motion = true)
                } else {
                    pintarSensor(1, motion = true)
                    pintarSensor(2, motion = true)
                }
                pintarSirena(active = true)
            }
            evento.equals("silenciado_manual", ignoreCase = true) ||
                evento.equals("silenciado_remoto", ignoreCase = true) ||
                evento.equals("silenciar", ignoreCase = true) ||
                evento.equals("apagar", ignoreCase = true) -> {
                pintarSensor(1, motion = false)
                pintarSensor(2, motion = false)
                pintarSirena(active = false)
            }
            else -> {
                pintarSensor(1, motion = false)
                pintarSensor(2, motion = false)
            }
        }
    }

    private fun mostrarEstadoDesconocido(motivo: String? = null) {
        txtEstadoAlarma.setText(R.string.home_state_unknown)
        txtEstadoAlarma.setTextColor(color(R.color.sh_text_secondary))
        txtEstadoSistemaDesc.text = getString(R.string.home_state_unknown_desc)
        iconSystemStatus.setColorFilter(color(R.color.sh_text_secondary))
        cardSystemStatus.setBackgroundResource(R.drawable.bg_card_sensor_normal)
        if (!motivo.isNullOrBlank()) Log.w(TAG, "estado desconocido: $motivo")
    }

    private fun pintarEstadoSistema(armed: Boolean, alarm: Boolean) {
        val accent = when {
            alarm -> R.color.sh_danger
            armed -> R.color.sh_positive_bright
            else -> R.color.sh_danger
        }
        val titleRes = when {
            alarm -> R.string.estado_activada
            armed -> R.string.home_state_armed
            else -> R.string.home_state_disarmed
        }
        val descRes = when {
            alarm -> R.string.home_siren_desc_on
            armed -> R.string.home_state_armed_desc
            else -> R.string.home_state_disarmed_desc
        }

        txtEstadoAlarma.setText(titleRes)
        txtEstadoAlarma.setTextColor(color(accent))
        txtEstadoSistemaDesc.setText(descRes)
        iconSystemStatus.setColorFilter(color(accent))

        cardSystemStatus.setBackgroundResource(
            if (armed && !alarm) R.drawable.bg_card_system_armed else R.drawable.bg_card_sensor_alert,
        )
    }

    private fun pintarSensor(index: Int, motion: Boolean) {
        val card = if (index == 1) cardSensor1 else cardSensor2
        val icon = if (index == 1) iconSensor1 else iconSensor2
        val label = if (index == 1) txtSensorPir1 else txtSensorPir2
        val graph = if (index == 1) graphPir1 else graphPir2

        card.setBackgroundResource(
            if (motion) R.drawable.bg_card_sensor_alert else R.drawable.bg_card_sensor_normal,
        )
        icon.setColorFilter(color(if (motion) R.color.sh_danger else R.color.sh_primary_bright))

        label.setText(if (motion) R.string.home_sensor_motion else R.string.home_sensor_no_motion)
        label.setTextColor(color(if (motion) R.color.sh_danger else R.color.sh_positive_bright))

        graph.setTone(
            color(if (motion) R.color.sh_danger else R.color.sh_positive_bright),
            alertPattern = motion,
        )
    }

    private fun pintarSirena(active: Boolean) {
        txtEstadoSirena.setText(if (active) R.string.home_siren_on else R.string.home_siren_off)
        txtEstadoSirena.setTextColor(color(if (active) R.color.sh_danger else R.color.sh_text_primary))
        txtSirenaDesc.setText(if (active) R.string.home_siren_desc_on else R.string.home_siren_desc_off)

        cardSiren.setBackgroundResource(
            if (active) R.drawable.bg_card_sensor_alert else R.drawable.bg_card_sensor_normal,
        )
        btnSiren.setBackgroundResource(
            if (active) R.drawable.bg_siren_button_active else R.drawable.bg_siren_button,
        )
        val sirenIcon = btnSiren as ImageView
        sirenIcon.setColorFilter(
            color(if (active) R.color.sh_text_primary else R.color.sh_text_secondary),
        )
        sirenIcon.setImageResource(if (active) R.drawable.ic_volume_up else R.drawable.ic_volume_off)
    }

    private fun removerListeners() {
        childListener?.let { telemetryQuery?.removeEventListener(it) }
        childListener = null
        valueListener?.let { telemetryRef?.removeEventListener(it) }
        valueListener = null

        stateListener?.let { stateRef?.removeEventListener(it) }
        stateListener = null

        connectedListener?.let { connectedRef?.removeEventListener(it) }
        connectedListener = null

        offsetListener?.let { offsetRef?.removeEventListener(it) }
        offsetListener = null
    }

    override fun onDestroy() {
        super.onDestroy()
        confirmationHandler.removeCallbacks(timeoutConfirmacion)
        watchdogHandler.removeCallbacks(revisarConexion)
        removerListeners()
    }

    companion object {
        private const val TAG = "SafeHome"

        /** Tiempo de espera de confirmación del comando en milisegundos (~35s). */
        private const val COMMAND_TIMEOUT_MS = 35_000L

        /** Umbral para considerar que el ESP32 está en línea (90 segundos). */
        private const val ONLINE_THRESHOLD_MS = 90_000L

        private const val WATCHDOG_TICK_MS = 5_000L
    }
}
