package com.example.webservicessencillo

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.FirebaseAuth

class LoginActivity : AppCompatActivity() {

    private lateinit var etEmail: TextInputEditText
    private lateinit var etPassword: TextInputEditText
    private lateinit var tilEmail: TextInputLayout
    private lateinit var tilPassword: TextInputLayout
    private lateinit var btnIniciarSesion: MaterialButton
    private lateinit var btnForgotPassword: TextView
    private lateinit var progressBar: CircularProgressIndicator

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        relacionarVistas()
        configurarEventos()
    }

    private fun relacionarVistas() {
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        tilEmail = etEmail.parent?.parent as TextInputLayout
        tilPassword = etPassword.parent?.parent as TextInputLayout
        btnIniciarSesion = findViewById(R.id.btnIniciarSesion)
        btnForgotPassword = findViewById(R.id.btnForgotPassword)
        progressBar = findViewById(R.id.progressBar)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun configurarEventos() {
        // El halo cian lo gestiona Material a través de boxStrokeColor (@color/sh_field_stroke_selector).
        // Aquí solo limpiamos el error al empezar a escribir.
        etEmail.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) tilEmail.error = null
        }
        etPassword.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) tilPassword.error = null
        }

        btnIniciarSesion.setOnClickListener { intentarLogin() }
        btnForgotPassword.setOnClickListener { enviarRecuperacion() }
    }

    private fun intentarLogin() {
        val email = etEmail.text.toString().trim()
        val pass = etPassword.text.toString()

        if (validarCampos(email, pass)) {
            iniciarSesion(email, pass)
        }
    }

    private fun validarCampos(email: String, pass: String): Boolean {
        if (email.isEmpty()) {
            tilEmail.error = getString(R.string.login_error_email_empty)
            etEmail.requestFocus()
            return false
        }
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.error = getString(R.string.login_error_email_invalid)
            etEmail.requestFocus()
            return false
        }
        if (pass.length < 6) {
            tilPassword.error = getString(R.string.login_error_password_short)
            etPassword.requestFocus()
            return false
        }
        return true
    }

    private fun iniciarSesion(email: String, pass: String) {
        setLoading(isLoading = true)
        tilEmail.error = null
        tilPassword.error = null

        auth.signInWithEmailAndPassword(email, pass)
            .addOnCompleteListener(this) { task ->
                setLoading(isLoading = false)
                if (task.isSuccessful) {
                    Toast.makeText(this, getString(R.string.login_welcome), Toast.LENGTH_SHORT).show()
                    irAPantallaPrincipal()
                } else {
                    val error = task.exception?.localizedMessage ?: getString(R.string.login_error_generic)
                    // El diseño no define pantalla de error; se muestra en el campo y en un toast.
                    tilPassword.error = getString(R.string.login_error_generic)
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show()
                }
            }
    }

    private fun enviarRecuperacion() {
        val email = etEmail.text.toString().trim()
        if (email.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.error = getString(R.string.login_error_email_invalid)
            etEmail.requestFocus()
            return
        }
        auth.sendPasswordResetEmail(email)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    Toast.makeText(this, getString(R.string.login_reset_sent), Toast.LENGTH_LONG).show()
                } else {
                    val error = task.exception?.localizedMessage ?: getString(R.string.login_error_generic)
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show()
                }
            }
    }

    private fun setLoading(isLoading: Boolean) {
        progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        btnIniciarSesion.isEnabled = !isLoading
        btnForgotPassword.isEnabled = !isLoading
        etEmail.isEnabled = !isLoading
        etPassword.isEnabled = !isLoading
    }

    private fun irAPantallaPrincipal() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
