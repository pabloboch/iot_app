package com.example.webservicessencillo

import android.app.Application
import com.google.firebase.database.FirebaseDatabase

/**
 * Clase Application principal.
 *
 * Habilita la persistencia sin conexión (offline) de Firebase Realtime Database
 * cumpliendo con la rúbrica del proyecto (3.1.2.22).
 */
class AlarmaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseDatabase.getInstance().setPersistenceEnabled(true)
    }
}
