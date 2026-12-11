package com.sebas.encenderpi

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.delay

private val KEY_ESTADO = stringPreferencesKey("estado")

class EncenderWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Contenido() }
    }

    @Composable
    private fun Contenido() {
        val estado = runCatching {
            Estado.valueOf(currentState<Preferences>()[KEY_ESTADO] ?: "")
        }.getOrDefault(Estado.DESCONOCIDO)

        val fondo = when (estado) {
            Estado.ENCENDIDO -> Color(0xFF1B5E20)
            Estado.ENCENDIENDO -> Color(0xFFE65100)
            Estado.APAGADO -> Color(0xFF37474F)
            else -> Color(0xFF6D1B1B)
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(fondo)
                .cornerRadius(20.dp)
                .padding(10.dp)
                .clickable(actionRunCallback<RefrescarAccion>()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "PC",
                style = TextStyle(color = ColorProvider(Color.White), fontSize = 14.sp),
            )
            Text(
                estado.texto,
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(GlanceModifier.height(8.dp))
            if (estado != Estado.ENCENDIDO) {
                Button(
                    text = "Encender",
                    onClick = actionRunCallback<EncenderAccion>(),
                    colors = ButtonDefaults.buttonColors(
                        backgroundColor = ColorProvider(Color.White),
                        contentColor = ColorProvider(Color.Black),
                    ),
                )
            }
        }
    }
}

class EncenderWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = EncenderWidget()

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        super.onUpdate(context, manager, ids)
        ConsultaWorker.lanzar(context, encender = false)
    }
}

/** Toque en el botón del widget: muestra "Encendiendo…" y deja el trabajo a un Worker. */
class EncenderAccion : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val a = Ajustes(context)
        if (a.configurado) {
            a.encendidoEn = System.currentTimeMillis()
            a.ultimoEstado = Estado.ENCENDIENDO
        } else {
            a.ultimoEstado = Estado.SIN_AJUSTES
        }
        refrescarWidgets(context)
        if (a.configurado) ConsultaWorker.lanzar(context, encender = true)
    }
}

/** Toque en el resto del widget: vuelve a consultar el estado. */
class RefrescarAccion : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        ConsultaWorker.lanzar(context, encender = false)
    }
}

/** Pasa el último estado guardado a todos los widgets. */
suspend fun refrescarWidgets(context: Context) {
    val estado = Ajustes(context).ultimoEstado
    val ids = GlanceAppWidgetManager(context).getGlanceIds(EncenderWidget::class.java)
    for (id in ids) {
        updateAppWidgetState(context, id) { it[KEY_ESTADO] = estado.name }
        EncenderWidget().update(context, id)
    }
}

/** Hace las llamadas de red del widget (y sigue consultando mientras el PC arranca). */
class ConsultaWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        var estado = if (inputData.getBoolean("encender", false)) {
            Pi.encender(ctx)
        } else {
            Pi.consultar(ctx)
        }
        refrescarWidgets(ctx)
        // Mientras arranca, revisar cada 5 s hasta que prenda (máx. ~2 min).
        while (estado == Estado.ENCENDIENDO && Ajustes(ctx).encendiendo) {
            delay(5000)
            estado = Pi.consultar(ctx)
            refrescarWidgets(ctx)
        }
        return Result.success()
    }

    companion object {
        fun lanzar(context: Context, encender: Boolean) {
            val req = OneTimeWorkRequestBuilder<ConsultaWorker>()
                .setInputData(workDataOf("encender" to encender))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "consulta",
                if (encender) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                req,
            )
        }
    }
}
