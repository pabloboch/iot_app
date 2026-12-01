package com.example.webservicessencillo

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.auth.FirebaseAuth

/**
 * Activity base de las pantallas autenticadas (Inicio, Historial, Ajustes).
 *
 * Cablea la navegación inferior compartida y centraliza el cierre de sesión.
 * La subclase solo tiene que declarar [currentDestination] y, opcionalmente,
 * sobreescribir [onAuthenticatedStart] para cargar sus datos.
 */
abstract class BaseAuthenticatedActivity : AppCompatActivity() {

    enum class Destination { HOME, HISTORY, SETTINGS }

    /** Destino que representa esta pantalla. */
    protected abstract fun currentDestination(): Destination

    /** Se llama en onStart cuando hay sesión válida. */
    protected open fun onAuthenticatedStart() = Unit

    private fun destinationOf(itemId: Int): Destination = when (itemId) {
        R.id.nav_home -> Destination.HOME
        R.id.nav_history -> Destination.HISTORY
        R.id.nav_settings -> Destination.SETTINGS
        else -> Destination.HOME
    }

    private fun itemIdOf(destination: Destination): Int = when (destination) {
        Destination.HOME -> R.id.nav_home
        Destination.HISTORY -> R.id.nav_history
        Destination.SETTINGS -> R.id.nav_settings
    }

    private fun activityOf(destination: Destination): Class<out BaseAuthenticatedActivity> =
        when (destination) {
            Destination.HOME -> MainActivity::class.java
            Destination.HISTORY -> HistoryActivity::class.java
            Destination.SETTINGS -> SettingsActivity::class.java
        }

    /** Debe llamarse después de setContentView(). */
    protected fun setupBottomNavigation() {
        val nav: BottomNavigationView = findViewById(R.id.bottomNav) ?: return

        nav.selectedItemId = itemIdOf(currentDestination())
        nav.setOnItemSelectedListener { item ->
            val target = destinationOf(item.itemId)
            if (target != currentDestination()) {
                val intent = Intent(this, activityOf(target))
                // Reutiliza la instancia existente en lugar de apilar Activities.
                intent.flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                startActivity(intent)
            }
            true
        }
    }

    override fun onStart() {
        super.onStart()
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            goToLogin()
            return
        }
        setupBottomNavigation()
        onAuthenticatedStart()
    }

    /** Cierra la sesión de Firebase y vuelve al Login limpiando el back stack. */
    protected fun cerrarSesion() {
        FirebaseAuth.getInstance().signOut()
        goToLogin()
    }

    protected fun goToLogin() {
        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
