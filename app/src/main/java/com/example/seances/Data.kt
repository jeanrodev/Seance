package com.example.seances

import android.content.Context
import android.location.Location
import androidx.glance.appwidget.updateAll
import androidx.work.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder

object Store {
    val data = MutableStateFlow("")
    fun prefs(c: Context) = c.getSharedPreferences("seances", Context.MODE_PRIVATE)
    fun load(c: Context) { data.value = prefs(c).getString("data", "") ?: "" }
    fun save(c: Context, json: String) {
        prefs(c).edit().putString("data", json).apply()
        data.value = json
    }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

private fun get(url: String): JSONObject {
    val con = URL(url).openConnection()
    con.setRequestProperty("User-Agent", "SeancesWidget/1.0")
    con.connectTimeout = 20_000
    con.readTimeout = 30_000
    return JSONObject(con.getInputStream().bufferedReader().use { it.readText() })
}

data class Cinema(val name: String, val city: String, val km: Float)

fun nearbyCinemas(lat: Double, lon: Double): List<Cinema> {
    val query = """[out:json];nwr["amenity"="cinema"](around:20000,$lat,$lon);out center;"""
    val els = get("https://overpass-api.de/api/interpreter?data=${enc(query)}")
        .getJSONArray("elements")
    return (0 until els.length()).mapNotNull { i ->
        val e = els.getJSONObject(i)
        val tags = e.getJSONObject("tags")
        val pos = e.optJSONObject("center") ?: e
        val d = FloatArray(1)
        Location.distanceBetween(lat, lon, pos.getDouble("lat"), pos.getDouble("lon"), d)
        tags.optString("name").takeIf { it.isNotBlank() }
            ?.let { Cinema(it, tags.optString("addr:city"), d[0] / 1000) }
    }.sortedBy { it.km }.take(3)
}

fun showtimes(c: Cinema, key: String): JSONArray {
    val q = enc("${c.name} ${c.city} séances")
    val days = get("https://serpapi.com/search.json?engine=google&hl=fr&gl=fr&q=$q&api_key=${enc(key)}")
        .optJSONArray("showtimes")
    val movies = days?.optJSONObject(0)?.optJSONArray("movies") ?: JSONArray()
    val out = JSONArray()
    for (i in 0 until movies.length()) {
        val m = movies.getJSONObject(i)
        val showing = m.optJSONArray("showing") ?: continue
        val times = (0 until showing.length()).joinToString("  |  ") { j ->
            val s = showing.getJSONObject(j)
            val t = s.optJSONArray("time") ?: JSONArray()
            val list = (0 until t.length()).joinToString(" · ") { t.getString(it) }
            "${s.optString("type")} $list".trim()
        }
        out.put(JSONObject().put("title", m.getString("name")).put("times", times))
    }
    return out
}

class RefreshWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = try {
        val p = Store.prefs(applicationContext)
        val key = p.getString("key", "")!!
        val lat = p.getString("lat", null)?.toDouble()
        val lon = p.getString("lon", null)?.toDouble()
        if (key.isNotBlank() && lat != null && lon != null) {
            val result = JSONArray()
            val cinemas = nearbyCinemas(lat, lon)
            cinemas.forEach {
                runCatching { showtimes(it, key) }.onSuccess { movies ->
                    result.put(JSONObject()
                        .put("name", "%s (%.1f km)".format(it.name, it.km))
                        .put("movies", movies))
                }
            }
            check(cinemas.isEmpty() || result.length() > 0) { "All requests failed" }
            Store.save(applicationContext, result.toString())
            SeancesWidget().updateAll(applicationContext)
        }
        Result.success()
    } catch (e: Exception) {
        if (runAttemptCount < 2) Result.retry() else Result.failure()
    }

    companion object {
        fun now(c: Context) = WorkManager.getInstance(c).enqueueUniqueWork(
            "now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<RefreshWorker>().build())

        // Toutes les 12 h pour économiser le quota
        fun periodic(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork(
            "periodic", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(12, java.util.concurrent.TimeUnit.HOURS).build())
    }
}
