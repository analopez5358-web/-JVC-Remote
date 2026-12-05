package com.jvcremote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

@Composable
fun JvcRemoteApp() {
    var status by remember { mutableStateOf("Sin conectar") }
    var showPair by remember { mutableStateOf(false) }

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
                            color = if (status == "Conectado") Color(0xFF78D6A0) else Muted, fontSize = 11.sp)
                    }
                }

                Spacer(Modifier.height(28.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = Panel
                ) {
                    Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = Accent, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Tu televisor JVC", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("Conéctate a la misma red Wi-Fi", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { showPair = true }, modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.CastConnected, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Conectar televisor")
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
                Text("JVC Remote · versión inicial", color = Muted, fontSize = 11.sp)
            }
        }
    }

    if (showPair) {
        AlertDialog(
            onDismissRequest = { showPair = false },
            title = { Text("Conectar televisor") },
            text = { Text("La interfaz está lista. En la siguiente etapa añadiremos el descubrimiento del televisor y el emparejamiento seguro mediante el código que aparece en la pantalla.") },
            confirmButton = { TextButton(onClick = { showPair = false }) { Text("Entendido") } }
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
