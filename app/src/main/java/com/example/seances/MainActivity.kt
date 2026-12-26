package com.example.seances

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var keyField: EditText
    private lateinit var refreshButton: Button
    private lateinit var statusView: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private var locationCancellation: CancellationSignal? = null
    private var locationTimeout: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keyField = EditText(this).apply {
            hint = "Clé SerpApi"
            setText(Store.prefs(context).getString("key", ""))
        }
        refreshButton = Button(this).apply {
            text = "Enregistrer et actualiser"
            setOnClickListener { save() }
        }
        statusView = TextView(this)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(48, 48, 48, 48)
            addView(keyField)
            addView(refreshButton)
            addView(statusView)
        })
    }

    private fun save() {
        val key = keyField.text.toString().trim()
        if (key.isBlank()) {
            showStatus("Saisissez votre clé SerpApi.")
            return
        }
        Store.prefs(this).edit().putString("key", key).apply()
        val permission = Manifest.permission.ACCESS_COARSE_LOCATION
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            showStatus("Autorisez la localisation approximative pour continuer.")
            requestPermissions(arrayOf(permission), 1)
            return
        }

        val manager = getSystemService(LocationManager::class.java)
        try {
            if (!manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                showStatus("Activez la localisation de l’appareil, puis réessayez.")
                return
            }
            requestLocation(manager)
        } catch (e: SecurityException) {
            showStatus("Autorisez la localisation pour Seances dans les paramètres Android.")
        } catch (e: IllegalArgumentException) {
            showStatus("Le fournisseur de localisation réseau n’est pas disponible sur cet appareil.")
        }
    }

    private fun requestLocation(manager: LocationManager) {
        showStatus("Recherche de votre position…")
        refreshButton.isEnabled = false
        val cancellation = CancellationSignal()
        locationCancellation = cancellation
        val timeout = Runnable {
            if (locationCancellation === cancellation) {
                locationCancellation = null
                locationTimeout = null
                cancellation.cancel()
                refreshButton.isEnabled = true
                showStatus("La recherche de position a expiré. Vérifiez la localisation et réessayez.")
            }
        }
        locationTimeout = timeout
        mainHandler.postDelayed(timeout, 30_000)

        try {
            manager.getCurrentLocation(LocationManager.NETWORK_PROVIDER, cancellation, mainExecutor) { location ->
                if (locationCancellation !== cancellation) return@getCurrentLocation
                locationCancellation = null
                locationTimeout?.let(mainHandler::removeCallbacks)
                locationTimeout = null
                refreshButton.isEnabled = true
                handleLocation(location)
            }
        } catch (e: SecurityException) {
            finishLocationRequest("Autorisez la localisation pour Seances dans les paramètres Android.")
        } catch (e: IllegalArgumentException) {
            finishLocationRequest("Le fournisseur de localisation réseau n’est pas disponible sur cet appareil.")
        }
    }

    private fun handleLocation(location: Location?) {
        if (location == null) {
            showStatus("Position introuvable. Activez la localisation et réessayez.")
            return
        }
        Store.prefs(this).edit()
            .putString("lat", location.latitude.toString())
            .putString("lon", location.longitude.toString())
            .apply()
        RefreshWorker.now(this)
        RefreshWorker.periodic(this)
        showStatus("Position enregistrée. Actualisation des séances lancée.")
    }

    private fun finishLocationRequest(message: String) {
        locationCancellation = null
        locationTimeout?.let(mainHandler::removeCallbacks)
        locationTimeout = null
        refreshButton.isEnabled = true
        showStatus(message)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code != 1) return
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            save()
        } else {
            showStatus("Localisation refusée. Autorisez-la dans les paramètres Android pour continuer.")
        }
    }

    override fun onDestroy() {
        locationTimeout?.let(mainHandler::removeCallbacks)
        locationCancellation?.cancel()
        locationCancellation = null
        super.onDestroy()
    }

    private fun showStatus(message: String) {
        statusView.text = message
        toast(message)
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
