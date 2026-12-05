package com.jvcremote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

private val Bg = Color(0xFF090B10)
private val Panel = Color(0xFF171B24)
private val Accent = Color(0xFF8DB7FF)
private val Muted = Color(0xFF9AA4B5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { JvcRemoteApp() }
    }
}

private data class PortCheck(val port: Int, val open: Boolean)

private suspend fun checkTvPorts(host: String): List<PortCheck> = withContext(Dispatchers.IO) {
    listOf(6467, 6466).map { port ->
        val open = runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 1800)
                true
            }
        }.getOrDefault(false)
        PortCheck(port, open)
    }
}

@Composable
fun JvcRemoteApp() {
    var status by remember { mutableStateOf("Sin comprobar") }
    var ip by remember { mutableStateOf("192.168.1.31") }
    var showConnect by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf(false) }
    var pinPrompt by remember { mutableStateOf(false) }
    var pinCode by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("Introduce la IP de tu televisor.") }
    val scope = rememberCoroutineScope()
    val appContext = LocalContext.current.applicationContext
    val pairingClient = remember(ip) {
        val identityStore = TvIdentityStore(appContext)
        TvPairingClient(ip.trim(), TvPairingTls(identityStore), identityStore)
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Bg, surface = Panel, primary = Accent,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("JVC REMOTE", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        Text("Control inteligente por Wi-Fi", color = Muted, fontSize = 12.sp)
                    }
                    Surface(shape = RoundedCornerShape(50), color = Panel) {
                        Text("●  $status", modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                            color = if (status == "TV localizada" || status == "Emparejado") Color(0xFF78D6A0) else Muted,
                            fontSize = 11.sp)
                    }
                }

                Spacer(Modifier.height(28.dp))
                Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Panel) {
                    Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = Accent, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Tu televisor JVC", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("IP guardada: $ip", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { showConnect = true }, modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.Wifi, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Configurar conexión")
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Text("NAVEGACIÓN", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                RemotePad()
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("Atrás", Icons.Default.ArrowBack, Modifier.weight(1f))
                    ActionTile("Inicio", Icons.Default.Home, Modifier.weight(1f))
                    ActionTile("Menú", Icons.Default.Menu, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("Volumen −", Icons.Default.VolumeDown, Modifier.weight(1f))
                    ActionTile("Silencio", Icons.Default.VolumeOff, Modifier.weight(1f))
                    ActionTile("Volumen +", Icons.Default.VolumeUp, Modifier.weight(1f))
                }
                Spacer(Modifier.weight(1f))
                Text("JVC Remote · versión 0.3 · emparejamiento", color = Muted, fontSize = 11.sp)
            }
        }
    }

    if (showConnect) {
        AlertDialog(
            onDismissRequest = { if (!checking && !pairing) showConnect = false },
            title = { Text(if (pinPrompt) "Código del televisor" else "Conectar con tu JVC") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!pinPrompt) {
                        Text("Dirección IP del televisor", color = Muted)
                        OutlinedTextField(
                            value = ip,
                            onValueChange = { ip = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            placeholder = { Text("192.168.1.31") }
                        )
                    } else {
                        Text("Escribe los seis caracteres que aparecen en la pantalla del JVC.", color = Muted)
                        OutlinedTextField(
                            value = pinCode,
                            onValueChange = { pinCode = it.uppercase().filter { ch -> ch.isDigit() || ch in 'A'..'F' }.take(6) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            placeholder = { Text("ABC123") }
                        )
                    }
                    Text(result, color = Muted, fontSize = 13.sp)
                    if (checking || pairing) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !checking && !pairing && if (pinPrompt) pinCode.length == 6 else ip.isNotBlank(),
                    onClick = {
                        if (pinPrompt) {
                            pairing = true
                            result = "Enviando código de emparejamiento…"
                            scope.launch {
                                try {
                                    result = withContext(Dispatchers.IO) { pairingClient.submitPin(pinCode) }
                                    status = "Emparejado"
                                    pinPrompt = false
                                } catch (t: Throwable) {
                                    result = t.message ?: "No se pudo completar el emparejamiento."
                                } finally { pairing = false }
                            }
                        } else {
                            pairing = true
                            result = "Solicitando código al televisor…"
                            scope.launch {
                                try {
                                    result = withContext(Dispatchers.IO) { pairingClient.begin() }
                                    pinPrompt = result.contains("código de emparejamiento")
                                } catch (t: Throwable) {
                                    result = t.message ?: "No se pudo iniciar el emparejamiento."
                                    pairingClient.close()
                                } finally { pairing = false }
                            }
                        }
                    }
                ) { Text(if (pinPrompt) "Enviar código" else "Solicitar código") }
            },
            dismissButton = {
                Row {
                    if (pinPrompt) {
                        TextButton(onClick = { pinPrompt = false; pinCode = ""; result = "Puedes volver a solicitar el código." }) {
                            Text("Volver")
                        }
                    }
                    TextButton(onClick = { if (!checking && !pairing) { pairingClient.close(); showConnect = false } }) {
                        Text("Cerrar")
                    }
                }
            }
        )
    }
}

@Composable
private fun RemotePad() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PadButton(Icons.Default.KeyboardArrowUp, "Arriba")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PadButton(Icons.Default.KeyboardArrowLeft, "Izquierda")
            Surface(shape = CircleShape, color = Color(0xFF26364F), modifier = Modifier.size(88.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text("OK", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
            }
            PadButton(Icons.Default.KeyboardArrowRight, "Derecha")
        }
        PadButton(Icons.Default.KeyboardArrowDown, "Abajo")
    }
}

@Composable
private fun PadButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Surface(shape = CircleShape, color = Panel, modifier = Modifier.size(58.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun ActionTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.height(64.dp), shape = RoundedCornerShape(16.dp), color = Panel) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = label, tint = Accent)
            Text(label, color = Color.White, fontSize = 11.sp)
        }
    }
}
