package com.sebas.encenderpi

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Ajustes guardados en el teléfono (los comparten la app y el widget). */
class Ajustes(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("encenderpi", Context.MODE_PRIVATE)

    var host: String
        get() = prefs.getString("host", "100.91.62.83")!!
        set(v) = prefs.edit().putString("host", v.trim()).apply()

    var puerto: Int
        get() = prefs.getInt("puerto", 8765)
        set(v) = prefs.edit().putInt("puerto", v).apply()

    var token: String
        get() = prefs.getString("token", "")!!
        set(v) = prefs.edit().putString("token", v.trim()).apply()

    /** Momento en que se mandó el último "encender" (0 = ninguno). */
    var encendidoEn: Long
        get() = prefs.getLong("encendidoEn", 0L)
        set(v) = prefs.edit().putLong("encendidoEn", v).apply()

    var ultimoEstado: Estado
        get() = runCatching { Estado.valueOf(prefs.getString("estado", "")!!) }
            .getOrDefault(Estado.DESCONOCIDO)
        set(v) = prefs.edit().putString("estado", v.name).apply()

    val configurado get() = host.isNotBlank() && token.isNotBlank()

    /** Durante 2 minutos después de mandar "encender" mostramos "Encendiendo…". */
    val encendiendo get() = System.currentTimeMillis() - encendidoEn < 120_000

    fun url(ruta: String): String {
        val h = host.removePrefix("http://").removePrefix("https://").trimEnd('/')
        return "http://$h:$puerto$ruta"
    }
}

enum class Estado(val texto: String) {
    ENCENDIDO("Encendido"),
    APAGADO("Apagado"),
    ENCENDIENDO("Encendiendo…"),
    SIN_CONEXION("Sin conexión con la Pi"),
    TOKEN_MALO("Token incorrecto"),
    SIN_AJUSTES("Falta configurar"),
    DESCONOCIDO("…"),
}

class TokenMaloException : Exception("Token incorrecto")

object Pi {
    private suspend fun pedir(ajustes: Ajustes, metodo: String, ruta: String): JSONObject =
        withContext(Dispatchers.IO) {
            val con = URL(ajustes.url(ruta)).openConnection() as HttpURLConnection
            try {
                con.requestMethod = metodo
                con.connectTimeout = 4000
                con.readTimeout = 6000
                con.setRequestProperty("X-Token", ajustes.token)
                if (metodo == "POST") {
                    con.doOutput = true
                    con.setFixedLengthStreamingMode(0)
                    con.outputStream.close()
                }
                val code = con.responseCode
                if (code == 401) throw TokenMaloException()
                if (code !in 200..299) throw Exception("La Pi respondió $code")
                JSONObject(con.inputStream.bufferedReader().readText())
            } finally {
                con.disconnect()
            }
        }

    /** Pregunta a la Pi cómo está el PC y guarda el resultado. */
    suspend fun consultar(context: Context): Estado {
        val a = Ajustes(context)
        val estado = if (!a.configurado) {
            Estado.SIN_AJUSTES
        } else try {
            val on = pedir(a, "GET", "/status").optString("pc") == "on"
            when {
                on -> { a.encendidoEn = 0; Estado.ENCENDIDO }
                a.encendiendo -> Estado.ENCENDIENDO
                else -> Estado.APAGADO
            }
        } catch (e: TokenMaloException) {
            Estado.TOKEN_MALO
        } catch (e: Exception) {
            Estado.SIN_CONEXION
        }
        a.ultimoEstado = estado
        return estado
    }

    /** Manda el "encender". Devuelve el estado resultante. */
    suspend fun encender(context: Context): Estado {
        val a = Ajustes(context)
        if (!a.configurado) return Estado.SIN_AJUSTES.also { a.ultimoEstado = it }
        val estado = try {
            pedir(a, "POST", "/wake")
            a.encendidoEn = System.currentTimeMillis()
            Estado.ENCENDIENDO
        } catch (e: TokenMaloException) {
            Estado.TOKEN_MALO
        } catch (e: Exception) {
            Estado.SIN_CONEXION
        }
        a.ultimoEstado = estado
        return estado
    }
}
