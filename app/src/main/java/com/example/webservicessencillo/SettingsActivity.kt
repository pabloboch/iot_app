package com.example.webservicessencillo

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import com.example.webservicessencillo.datos.EstadoCacheStore
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth

/**
 * Ajustes: perfil, configuración del hogar, controlador y cierre de sesión.
 *
 * El diseño usa un perfil de ejemplo ("Alex Martínez"). Aquí se muestran los
 * datos reales disponibles: el email de la sesión de Firebase y las iniciales
 * derivadas de ese email.
 */
class SettingsActivity : BaseAuthenticatedActivity() {

    override fun currentDestination(): Destination = Destination.SETTINGS

    private lateinit var txtAvatar: TextView
    private lateinit var txtProfileName: TextView
    private lateinit var txtProfileEmail: TextView
    private lateinit var txtVersion: TextView
    private lateinit var btnCerrarSesion: MaterialButton
    private lateinit var btnNotifications: View

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        relacionarVistas()
        configurarFilas()
        cargarPerfil()

        btnCerrarSesion.setOnClickListener {
            Toast.makeText(this, getString(R.string.settings_session_closed), Toast.LENGTH_SHORT).show()
            // Contingencia F5: no dejar datos del estado en disco entre cuentas.
            EstadoCacheStore.limpiar(this)
            cerrarSesion()
        }

        btnNotifications.setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
    }

    private fun relacionarVistas() {
        txtAvatar = findViewById(R.id.txtAvatar)
        txtProfileName = findViewById(R.id.txtProfileName)
        txtProfileEmail = findViewById(R.id.txtProfileEmail)
        txtVersion = findViewById(R.id.txtVersion)
        btnCerrarSesion = findViewById(R.id.btnCerrarSesion)
        btnNotifications = findViewById(R.id.btnNotifications)

        txtVersion.text = getString(R.string.settings_version_format, BuildConfig.VERSION_NAME)
    }

    private fun configurarFilas() {
        val rowHome = findViewById<View>(R.id.rowHome)
        val rowNotifications = findViewById<View>(R.id.rowNotifications)
        val rowSecurity = findViewById<View>(R.id.rowSecurity)

        configurarFila(
            rowHome,
            R.drawable.ic_home,
            getString(R.string.settings_option_home),
            getString(R.string.settings_option_home_subtitle, SENSOR_COUNT),
        )
        configurarFila(
            rowNotifications,
            R.drawable.ic_notifications,
            getString(R.string.settings_option_notifications),
            getString(R.string.settings_option_notifications_subtitle),
        )
        configurarFila(
            rowSecurity,
            R.drawable.ic_security,
            getString(R.string.settings_option_security),
            getString(R.string.settings_option_security_subtitle),
        )

        // El diseño no define destino para estas filas: quedan como informativas.
        rowHome.isClickable = false
        rowNotifications.isClickable = false
        rowSecurity.isClickable = false
    }

    private fun configurarFila(
        row: View,
        iconRes: Int,
        title: String,
        subtitle: String,
    ) {
        row.findViewById<android.widget.ImageView>(R.id.iconRow).setImageResource(iconRes)
        row.findViewById<TextView>(R.id.txtRowTitle).text = title
        row.findViewById<TextView>(R.id.txtRowSubtitle).text = subtitle
    }

    private fun cargarPerfil() {
        val user = auth.currentUser
        val email = user?.email ?: "-"

        txtProfileEmail.text = email
        txtProfileName.text = email.substringBefore('@').replaceFirstChar { it.uppercase() }
        txtAvatar.text = inicialesDe(email)
    }

    /** Deriva las iniciales del correo (parte local antes de la @). */
    private fun inicialesDe(email: String): String {
        val local = email.substringBefore('@')
        val partes = local.split('.', '_', '-').filter { it.isNotBlank() }
        val iniciales = if (partes.size >= 2) {
            "${partes[0].first()}${partes[1].first()}"
        } else {
            local.take(2)
        }
        return iniciales.uppercase()
    }

    companion object {
        /** Sensores definidos en el diseño (PIR 1 y PIR 2). */
        private const val SENSOR_COUNT = 2
    }
}
