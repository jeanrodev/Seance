package com.example.seances

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import org.json.JSONArray

class SeancesWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.load(context)
        provideContent {
            val json by Store.data.collectAsState()
            val lines = mutableListOf<String>()
            val cinemas = JSONArray(json.ifBlank { "[]" })
            for (i in 0 until cinemas.length()) {
                val c = cinemas.getJSONObject(i)
                lines.add("🎬 " + c.getString("name"))
                val movies = c.getJSONArray("movies")
                for (j in 0 until movies.length()) {
                    val m = movies.getJSONObject(j)
                    lines.add(m.getString("title") + "\n" + m.getString("times"))
                }
            }
            if (lines.isEmpty()) lines.add("Touchez pour configurer")

            val open = actionStartActivity(Intent(context, MainActivity::class.java))
            GlanceTheme {
                LazyColumn(
                    modifier = GlanceModifier.fillMaxSize()
                        .background(GlanceTheme.colors.widgetBackground)
                        .padding(12.dp)
                ) {
                    items(lines.size) { i ->
                        Text(
                            text = lines[i],
                            style = TextStyle(color = GlanceTheme.colors.onSurface),
                            modifier = GlanceModifier.padding(vertical = 4.dp).clickable(open)
                        )
                    }
                }
            }
        }
    }
}

class SeancesReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SeancesWidget()
}
