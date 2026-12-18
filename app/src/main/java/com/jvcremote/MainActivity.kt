package com.jvcremote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
    val appContext = LocalContext.current.applicationContext
    val prefs = remember(appContext) { appContext.getSharedPreferences("jvc_remote_settings", android.content.Context.MODE_PRIVATE) }
    val deviceStore = remember(appContext) { TvDeviceStore(appContext) }
    var savedDevices by remember { mutableStateOf(deviceStore.all()) }
    var discoveredDevices by remember { mutableStateOf(listOf<DiscoveredTv>()) }
    var scanningDevices by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var selectedTvName by remember { mutableStateOf("") }
    val tvDiscovery = remember(appContext) { TvDiscovery(appContext) }
    var ip by remember(appContext) { mutableStateOf(deviceStore.all().firstOrNull { it.isDefault }?.host ?: (prefs.getString("tv_ip", "192.168.1.31") ?: "192.168.1.31")) }
    fun saveCurrentDevice() {
        val host = ip.trim()
        if (host.isNotBlank()) {
            val existing = deviceStore.all().firstOrNull { it.host == host }
            deviceStore.save(existing ?: SavedTvDevice(host, selectedTvName.ifBlank { "JVC Android TV" }, deviceStore.all().isEmpty()))
            savedDevices = deviceStore.all()
        }
    }
    var pairedIp by remember(appContext) { mutableStateOf(prefs.getString("paired_tv_ip", "") ?: "") }
    val isPaired = pairedIp == ip.trim() && ip.isNotBlank()
    var wasConnected by remember { mutableStateOf(false) }
    var reconnecting by remember { mutableStateOf(false) }
    var showConnect by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf(false) }
    var pinPrompt by remember { mutableStateOf(false) }
    var pinCode by remember { mutableStateOf("") }
    var touchText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("Introduce la IP de tu televisor.") }
    val scope = rememberCoroutineScope()
    val identityStore = remember(appContext) { TvIdentityStore(appContext) }
    val tls = remember(identityStore) { TvPairingTls(identityStore) }
    val pairingClient = remember(ip, tls, identityStore) {
        TvPairingClient(ip.trim(), tls, identityStore)
    }
    val remoteSession = remember(ip, tls) { TvRemoteSession(ip.trim(), tls) }

    DisposableEffect(tvDiscovery) {
        onDispose { tvDiscovery.stop() }
    }

    LaunchedEffect(ip) { prefs.edit().putString("tv_ip", ip.trim()).apply() }

    LaunchedEffect(ip) {
        if (ip.isNotBlank() && !remoteSession.isConnected()) {
            pairing = true
            result = if (isPaired) "Televisor recordado. Conectando automáticamente…" else "Comprobando si el televisor ya está emparejado…"
            try {
                withContext(Dispatchers.IO) { remoteSession.connect() }
                prefs.edit().putString("paired_tv_ip", ip.trim()).apply()
                pairedIp = ip.trim()
                saveCurrentDevice()
                status = "Control activo"
                wasConnected = true
                result = "Conexión automática correcta. Emparejamiento recordado."
            } catch (t: Throwable) {
                status = "Sin control"
                result = t.message ?: "No se pudo conectar. Si es la primera vez, empareja el televisor."
            } finally {
                pairing = false
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, remoteSession, wasConnected) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && wasConnected && !remoteSession.isConnected() && !reconnecting) {
                reconnecting = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { remoteSession.connect() }
                        status = "Control activo"
                        result = "Conexión recuperada automáticamente."
                    } catch (t: Throwable) {
                        status = "Sin control"
                        result = t.message ?: "No se pudo recuperar la conexión. Pulsa Conectar control remoto."
                    } finally { reconnecting = false }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun sendRemoteKey(code: Int) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { remoteSession.sendKey(code) }
            } catch (t: Throwable) {
                status = "Sin control"
                result = t.message ?: "No se pudo enviar la orden."
            }
        }
    }

    fun connectRemote() {
        pairing = true
        result = "Conectando al servicio de control del televisor…"
        scope.launch {
            try {
                withContext(Dispatchers.IO) { remoteSession.connect() }
                prefs.edit().putString("paired_tv_ip", ip.trim()).apply()
                pairedIp = ip.trim()
                status = "Control activo"
                wasConnected = true
                result = "Control remoto conectado. Emparejamiento guardado para próximos inicios."
            } catch (t: Throwable) {
                status = "Sin control"
                result = t.message ?: "No se pudo iniciar el control remoto. Empareja el televisor primero."
            } finally {
                pairing = false
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Bg, surface = Panel, primary = Accent,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
            Column(
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("JVC REMOTE", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        Text("Control inteligente por Wi-Fi", color = Muted, fontSize = 12.sp)
                    }
                    Surface(shape = RoundedCornerShape(50), color = Panel) {
                        Text("●  $status", modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                            color = if (status == "TV localizada" || status == "Emparejado" || status == "Control activo") Color(0xFF78D6A0) else Muted,
                            fontSize = 11.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFB3261E),
                        modifier = Modifier.size(46.dp).clickable {
                            if (remoteSession.isConnected()) sendRemoteKey(26)
                            else {
                                status = "Sin control"
                                result = "Conecta primero el control remoto para apagar el televisor."
                            }
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("⏻", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))
                Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Panel) {
                    Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = Accent, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Tu televisor JVC", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("IP guardada: $ip", color = Muted, fontSize = 12.sp)
                        Text(if (isPaired) "Televisor emparejado · se recordará" else "Pendiente de emparejamiento", color = if (isPaired) Color(0xFF78D6A0) else Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { connectRemote() }, modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.Wifi, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Conectar control remoto")
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { showConnect = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Emparejar / configurar TV")
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { showDevices = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Devices, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Mis televisores · Buscar en Wi-Fi")
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Text("NAVEGACIÓN", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                RemotePad(
                    onUp = { sendRemoteKey(19) },
                    onDown = { sendRemoteKey(20) },
                    onLeft = { sendRemoteKey(21) },
                    onRight = { sendRemoteKey(22) },
                    onOk = { sendRemoteKey(23) }
                )
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("Atrás", Icons.Default.ArrowBack, Modifier.weight(1f)) { sendRemoteKey(4) }
                    ActionTile("Inicio", Icons.Default.Home, Modifier.weight(1f)) { sendRemoteKey(3) }
                    ActionTile("Menú", Icons.Default.Menu, Modifier.weight(1f)) { sendRemoteKey(82) }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("Volumen −", Icons.Default.VolumeDown, Modifier.weight(1f)) { sendRemoteKey(25) }
                    ActionTile("Silencio", Icons.Default.VolumeOff, Modifier.weight(1f)) { sendRemoteKey(164) }
                    ActionTile("Volumen +", Icons.Default.VolumeUp, Modifier.weight(1f)) { sendRemoteKey(24) }
                }
                Spacer(Modifier.height(18.dp))
                Text("PANEL TÁCTIL", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                TouchPad(
                    onUp = { sendRemoteKey(19) },
                    onDown = { sendRemoteKey(20) },
                    onLeft = { sendRemoteKey(21) },
                    onRight = { sendRemoteKey(22) },
                    onTap = { sendRemoteKey(23) }
                )
                Spacer(Modifier.height(16.dp))
                Text("TECLADO DEL TV", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = touchText,
                    onValueChange = { newValue ->
                        val oldValue = touchText
                        touchText = newValue
                        var prefix = 0
                        while (prefix < oldValue.length && prefix < newValue.length && oldValue[prefix] == newValue[prefix]) prefix++
                        var suffix = 0
                        while (suffix < oldValue.length - prefix && suffix < newValue.length - prefix &&
                            oldValue[oldValue.length - 1 - suffix] == newValue[newValue.length - 1 - suffix]) suffix++
                        val deleteCount = oldValue.length - prefix - suffix
                        val inserted = newValue.substring(prefix, newValue.length - suffix)
                        if (deleteCount > 0 || inserted.isNotEmpty()) {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        remoteSession.sendText(inserted, deleteCount)
                                    }
                                } catch (t: Throwable) {
                                    status = "Sin control"
                                    result = t.message ?: "No se pudo enviar la escritura al televisor."
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Toca aquí y escribe en el TV…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { sendRemoteKey(66) }),
                    trailingIcon = {
                        IconButton(onClick = { sendRemoteKey(66) }) {
                            Icon(Icons.Default.Send, contentDescription = "Enviar / aceptar", tint = Accent)
                        }
                    }
                )
                Text("Escribe y cada cambio se enviará al televisor. Usa ✓ para aceptar.", color = Muted, fontSize = 10.sp)
                Spacer(Modifier.height(12.dp))
                Text("JVC Remote · versión 0.6.0", color = Muted, fontSize = 11.sp)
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
                                    prefs.edit().putString("paired_tv_ip", ip.trim()).apply()
                                    pairedIp = ip.trim()
                                    saveCurrentDevice()
                                    pinPrompt = false
                                    result = "Emparejamiento guardado. Iniciando el control remoto…"
                                    withContext(Dispatchers.IO) { remoteSession.connect() }
                                    status = "Control activo"
                                    wasConnected = true
                                    result = "¡Control remoto conectado! Prueba los botones."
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
                                    pinPrompt = true
                                    pinCode = ""
                                    result = "Código solicitado. Revisa la pantalla de tu televisor JVC e introduce los seis caracteres."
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

    if (showDevices) {
        TvDevicesDialog(
            saved = savedDevices,
            discovered = discoveredDevices,
            scanning = scanningDevices,
            onScan = {
                discoveredDevices = emptyList()
                scanningDevices = true
                tvDiscovery.start(
                    onFound = { tv -> discoveredDevices = (discoveredDevices.filterNot { it.host == tv.host } + tv) },
                    onError = { scanningDevices = false }
                )
            },
            onStopScan = { tvDiscovery.stop(); scanningDevices = false },
            onSelectSaved = { device ->
                ip = device.host
                selectedTvName = device.name
                showDevices = false
                status = "Conectando"
                result = "Conectando con ${device.name}…"
            },
            onSelectFound = { tv ->
                ip = tv.host
                selectedTvName = tv.serviceName
                showDevices = false
                showConnect = true
                result = "Televisor detectado en ${tv.host}. Solicita el código para emparejarlo."
            },
            onRename = { device, name ->
                deviceStore.rename(device.host, name)
                savedDevices = deviceStore.all()
            },
            onDefault = { device ->
                deviceStore.setDefault(device.host)
                savedDevices = deviceStore.all()
                ip = device.host
                selectedTvName = device.name
            },
            onRemove = { device ->
                deviceStore.remove(device.host)
                savedDevices = deviceStore.all()
            },
            onDismiss = {
                tvDiscovery.stop()
                scanningDevices = false
                showDevices = false
            }
        )
    }
}

@Composable
private fun TvDevicesDialog(
    saved: List<SavedTvDevice>,
    discovered: List<DiscoveredTv>,
    scanning: Boolean,
    onScan: () -> Unit,
    onStopScan: () -> Unit,
    onSelectSaved: (SavedTvDevice) -> Unit,
    onSelectFound: (DiscoveredTv) -> Unit,
    onRename: (SavedTvDevice, String) -> Unit,
    onDefault: (SavedTvDevice) -> Unit,
    onRemove: (SavedTvDevice) -> Unit,
    onDismiss: () -> Unit
) {
    var renaming by remember { mutableStateOf<SavedTvDevice?>(null) }
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mis televisores") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("GUARDADOS", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (saved.isEmpty()) Text("Todavía no hay televisores guardados.", color = Muted, fontSize = 13.sp)
                saved.forEach { device ->
                    Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Tv, tint = Accent, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(device.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text(device.host, color = Muted, fontSize = 11.sp)
                                }
                                if (device.isDefault) Text("★", color = Accent, fontSize = 18.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { onSelectSaved(device) }) { Text("Conectar") }
                                TextButton(onClick = { renaming = device; newName = device.name }) { Text("Renombrar") }
                                TextButton(onClick = { onDefault(device) }) { Text("Predeterminar") }
                                TextButton(onClick = { onRemove(device) }) { Text("Quitar") }
                            }
                        }
                    }
                }
                Divider(color = Muted.copy(alpha = 0.25f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("EN TU RED WI-FI", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = if (scanning) onStopScan else onScan) { Text(if (scanning) "Detener" else "Buscar") }
                }
                if (discovered.isEmpty()) Text(if (scanning) "Buscando televisores compatibles…" else "Pulsa Buscar para detectar Android TV compatibles.", color = Muted, fontSize = 13.sp)
                discovered.forEach { tv ->
                    Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().clickable { onSelectFound(tv) }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Tv, tint = Accent, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(tv.serviceName, color = Color.White)
                                Text(tv.host, color = Muted, fontSize = 11.sp)
                            }
                            Icon(Icons.Default.AddCircleOutline, tint = Accent, contentDescription = "Emparejar")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
    if (renaming != null) {
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Cambiar nombre") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true, label = { Text("Nombre del televisor") }) },
            confirmButton = { TextButton(onClick = { renaming?.let { onRename(it, newName) }; renaming = null }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun TouchPad(onUp: () -> Unit, onDown: () -> Unit, onLeft: () -> Unit, onRight: () -> Unit, onTap: () -> Unit) {
    var moved by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    Surface(
        modifier = Modifier.fillMaxWidth().height(150.dp).pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { moved = false; dragX = 0f; dragY = 0f },
                onDragEnd = { if (!moved) onTap() },
                onDrag = { change, amount ->
                    change.consume()
                    moved = true
                    dragX += amount.x
                    dragY += amount.y
                    val threshold = 42f
                    if (kotlin.math.abs(dragX) >= threshold) { if (dragX > 0) onRight() else onLeft(); dragX = 0f }
                    if (kotlin.math.abs(dragY) >= threshold) { if (dragY > 0) onDown() else onUp(); dragY = 0f }
                }
            )
        },
        shape = RoundedCornerShape(20.dp), color = Panel
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.TouchApp, contentDescription = null, tint = Accent, modifier = Modifier.size(30.dp))
                Text("Desliza para mover · toca para seleccionar", color = Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun RemotePad(
    onUp: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PadButton(Icons.Default.KeyboardArrowUp, "Arriba", onUp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PadButton(Icons.Default.KeyboardArrowLeft, "Izquierda", onLeft)
            Surface(shape = CircleShape, color = Color(0xFF26364F), modifier = Modifier.size(88.dp)) {
                Box(modifier = Modifier.fillMaxSize().clickable(onClick = onOk), contentAlignment = Alignment.Center) {
                    Text("OK", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
            }
            PadButton(Icons.Default.KeyboardArrowRight, "Derecha", onRight)
        }
        PadButton(Icons.Default.KeyboardArrowDown, "Abajo", onDown)
    }
}

@Composable
private fun PadButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(shape = CircleShape, color = Panel, modifier = Modifier.size(58.dp).clickable(onClick = onClick)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun ActionTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(modifier = modifier.height(64.dp).clickable(onClick = onClick), shape = RoundedCornerShape(16.dp), color = Panel) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = label, tint = Accent)
            Text(label, color = Color.White, fontSize = 11.sp)
        }
    }
}
