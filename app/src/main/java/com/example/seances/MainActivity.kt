package com.example.seances

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var keyField: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keyField = EditText(this).apply {
            hint = "Clé SerpApi"
            setText(Store.prefs(context).getString("key", ""))
        }
        val button = Button(this).apply {
            text = "Enregistrer et actualiser"
            setOnClickListener { save() }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(48, 48, 48, 48)
            addView(keyField)
            addView(button)
        })
    }

    private fun save() {
        Store.prefs(this).edit().putString("key", keyField.text.toString().trim()).apply()
        val permission = Manifest.permission.ACCESS_COARSE_LOCATION
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(permission), 1)
            return
        }
        val manager = getSystemService(LocationManager::class.java)
        manager.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, mainExecutor) { loc ->
            if (loc == null) {
                toast("Position introuvable, activez la localisation")
            } else {
                Store.prefs(this).edit()
                    .putString("lat", loc.latitude.toString())
                    .putString("lon", loc.longitude.toString())
                    .apply()
                RefreshWorker.now(this)
                RefreshWorker.periodic(this)
                toast("Actualisation lancée")
            }
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) save()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
