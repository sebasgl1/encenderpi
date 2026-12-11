package com.sebas.encenderpi

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Tema {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val ajustes = Ajustes(LocalContext.current)
                    var enAjustes by remember { mutableStateOf(!ajustes.configurado) }
                    if (enAjustes) {
                        PantallaAjustes(
                            puedeVolver = ajustes.configurado,
                            alTerminar = { enAjustes = false },
                        )
                    } else {
                        PantallaPrincipal(alAbrirAjustes = { enAjustes = true })
                    }
                }
            }
        }
    }
}

@Composable
fun Tema(contenido: @Composable () -> Unit) {
    val oscuro = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val colores = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (oscuro) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        oscuro -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colores, content = contenido)
}

fun colorDe(estado: Estado) = when (estado) {
    Estado.ENCENDIDO -> Color(0xFF2E7D32)
    Estado.ENCENDIENDO -> Color(0xFFEF6C00)
    Estado.APAGADO -> Color(0xFF546E7A)
    Estado.DESCONOCIDO -> Color(0xFF9E9E9E)
    else -> Color(0xFFC62828)
}

@Composable
fun PantallaPrincipal(alAbrirAjustes: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var estado by remember { mutableStateOf(Ajustes(ctx).ultimoEstado) }
    var enviando by remember { mutableStateOf(false) }

    // Refresca solo cada 4 s mientras la app está en pantalla.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val nuevo = Pi.consultar(ctx)
                if (nuevo != estado) {
                    estado = nuevo
                    refrescarWidgets(ctx)
                }
                delay(4000)
            }
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = alAbrirAjustes) { Text("Ajustes") }
        }
        Spacer(Modifier.weight(1f))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).background(colorDe(estado), CircleShape))
            Spacer(Modifier.width(10.dp))
            Text("PC: ${estado.texto}", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        when (estado) {
            Estado.SIN_CONEXION -> Ayuda("Revisa que Tailscale esté activo en el celular y que la Pi esté prendida.")
            Estado.TOKEN_MALO -> Ayuda("El token no coincide con el de la Pi. Revísalo en Ajustes.")
            else -> {}
        }

        Spacer(Modifier.height(40.dp))

        Button(
            onClick = {
                enviando = true
                scope.launch {
                    estado = Pi.encender(ctx)
                    refrescarWidgets(ctx)
                    enviando = false
                }
            },
            enabled = !enviando && estado != Estado.ENCENDIDO,
            shape = CircleShape,
            modifier = Modifier.size(220.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
        ) {
            Text(
                when {
                    estado == Estado.ENCENDIDO -> "Ya está\nencendido"
                    enviando -> "Enviando…"
                    else -> "Encender\nPC"
                },
                fontSize = 26.sp,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
        Spacer(Modifier.weight(1.3f))
    }
}

@Composable
private fun Ayuda(texto: String) {
    Text(
        texto,
        modifier = Modifier.padding(top = 8.dp),
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun PantallaAjustes(puedeVolver: Boolean, alTerminar: () -> Unit) {
    val ctx = LocalContext.current
    val ajustes = remember { Ajustes(ctx) }
    var host by remember { mutableStateOf(ajustes.host) }
    var puerto by remember { mutableStateOf(ajustes.puerto.toString()) }
    var token by remember { mutableStateOf(ajustes.token) }

    BackHandler(enabled = puedeVolver) { alTerminar() }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        Text("Ajustes", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = host,
            onValueChange = { host = it },
            label = { Text("Dirección de la Pi") },
            supportingText = { Text("IP de Tailscale (100.91.62.83) o sebasremotepi") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = puerto,
            onValueChange = { puerto = it.filter(Char::isDigit).take(5) },
            label = { Text("Puerto") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("Token") },
            supportingText = { Text("El que mostró install.sh en la Pi") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                ajustes.host = host
                ajustes.puerto = puerto.toIntOrNull() ?: 8765
                ajustes.token = token
                alTerminar()
            },
            enabled = host.isNotBlank() && token.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Guardar") }
    }
}
