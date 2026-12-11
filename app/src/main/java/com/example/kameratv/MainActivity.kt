package com.example.kameratv

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.sqrt

private val Accent = Color(0xFF4FC3F7)
private val Muted = Color(0xFF9E9E9E)
private val Panel = Color(0xFF121821)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Accent)) { App() } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var settings by remember { mutableStateOf(CameraStore.loadSettings(ctx)) }
    var cams by remember { mutableStateOf(CameraStore.load(ctx, settings)) }
    var showSettings by remember { mutableStateOf(!CameraStore.hasSettings(ctx)) }
    var fullId by remember { mutableStateOf<Long?>(null) }
    var lastId by remember { mutableStateOf<Long?>(null) } // tam ekrandan dönünce odak buraya
    var editing by remember { mutableStateOf<Camera?>(null) }
    var adding by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    fun persist(list: List<Camera>) { cams = list; CameraStore.save(ctx, list) }
    fun applySettings(s: Settings) {
        settings = s
        CameraStore.saveSettings(ctx, s)
        persist(CameraStore.sync(cams, s))
    }

    // DVR'ın IP adresi değişirse (modem yeniden başladı vb.) ağda bulup kendiliğinden düzelt
    LaunchedEffect(Unit) {
        while (true) {
            val s = settings
            if (CameraStore.hasSettings(ctx) && s.dvrChannels > 0) {
                val moved = runCatching { Net.findMovedDvr(s) }.getOrNull()
                if (moved != null && moved != s.dvrIp && settings == s) {
                    applySettings(s.copy(dvrIp = moved))
                    notice = "DVR yeni adreste bulundu: $moved"
                }
            }
            delay(5 * 60_000L)
        }
    }
    LaunchedEffect(notice) { if (notice != null) { delay(8000); notice = null } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val full = cams.find { it.id == fullId }
        when {
            showSettings -> SettingsScreen(
                initial = settings,
                first = !CameraStore.hasSettings(ctx),
                onSave = { applySettings(it); showSettings = false },
                onCancel = { showSettings = false }
            )
            full != null -> FullScreen(
                cams, settings, full,
                onChange = { fullId = it.id; lastId = it.id },
                onEdit = { editing = it },
                onBack = { fullId = null }
            )
            else -> Grid(
                cams, settings, focusId = lastId,
                onOpen = { fullId = it.id; lastId = it.id },
                onEdit = { editing = it },
                onAdd = { adding = true },
                onSettings = { showSettings = true }
            )
        }
        notice?.let {
            Text(
                it, color = Color.Black,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
                    .background(Accent).padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }
    }

    if (adding) {
        EditDialog(null, onSave = { persist(cams + it); lastId = it.id; adding = false }, onDelete = null, onDismiss = { adding = false })
    }
    editing?.let { e ->
        EditDialog(
            e,
            onSave = { n -> persist(cams.map { if (it.id == e.id) n else it }); editing = null },
            onDelete = if (e.kind == Kind.CUSTOM) {
                { persist(cams.filter { it.id != e.id }); editing = null; if (fullId == e.id) fullId = null }
            } else null,
            onDismiss = { editing = null }
        )
    }
}

/** Bir kameranın oynatıcısı: aday adresleri dener, çalışanı hatırlar. */
@Composable
fun CamView(cam: Camera, settings: Settings, sub: Boolean, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    CameraPlayer(
        urls = Streams.candidates(cam, settings, sub),
        preferred = CameraStore.workingIndex(ctx, cam.id),
        onWorking = { CameraStore.setWorkingIndex(ctx, cam.id, it) },
        modifier = modifier
    )
}

@Composable
fun Grid(
    cams: List<Camera>, settings: Settings, focusId: Long?,
    onOpen: (Camera) -> Unit, onEdit: (Camera) -> Unit, onAdd: () -> Unit, onSettings: () -> Unit
) {
    val total = cams.size + 1 // son hücre: menü
    val cols = ceil(sqrt(total.toDouble())).toInt()
    val rows = (total + cols - 1) / cols
    val focusIndex = cams.indexOfFirst { it.id == focusId }.let { if (it < 0) 0 else it }
    Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in 0 until rows) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until cols) {
                    val i = r * cols + c
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (i < cams.size) Tile(cams[i], settings, initialFocus = i == focusIndex, onOpen = onOpen, onEdit = onEdit)
                        else if (i == cams.size) MenuTile(initialFocus = cams.isEmpty(), onSettings = onSettings, onAdd = onAdd)
                    }
                }
            }
        }
    }
}

/**
 * Kumanda: OK = tam ekran, OK'yi basılı tut (yaklaşık 1 sn) = düzenle, MENU = düzenle.
 * Dokunmatik/fare: tıkla = tam ekran, uzun bas = düzenle.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tile(cam: Camera, settings: Settings, initialFocus: Boolean, onOpen: (Camera) -> Unit, onEdit: (Camera) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val longFired = remember { booleanArrayOf(false) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (initialFocus) runCatching { fr.requestFocus() } }
    Box(
        Modifier.fillMaxSize()
            .border(if (focused) 4.dp else 1.dp, if (focused) Accent else Color(0xFF333333))
            .onPreviewKeyEvent { e -> handleSelectKeys(e, longFired, { onOpen(cam) }, { onEdit(cam) }) }
            .focusRequester(fr)
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .combinedClickable(onClick = { onOpen(cam) }, onLongClick = { onEdit(cam) })
    ) {
        CamView(cam, settings, sub = true, modifier = Modifier.fillMaxSize().padding(if (focused) 4.dp else 1.dp))
        Text(
            cam.name, color = Color.White,
            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

/** OK/Enter tuşunu kısa ve uzun basma olarak ayırır. Olayı tükettiyse true döner. */
fun handleSelectKeys(e: androidx.compose.ui.input.key.KeyEvent, longFired: BooleanArray, onClick: () -> Unit, onLong: () -> Unit): Boolean {
    val n = e.nativeKeyEvent
    return when (n.keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
            if (e.type == KeyEventType.KeyDown) {
                if (n.repeatCount == 0) longFired[0] = false
                else if (!longFired[0] && n.eventTime - n.downTime >= 800) { longFired[0] = true; onLong() }
            } else if (e.type == KeyEventType.KeyUp) {
                if (!longFired[0]) onClick()
                longFired[0] = false
            }
            true
        }
        KeyEvent.KEYCODE_MENU -> { if (e.type == KeyEventType.KeyUp) onLong(); true }
        else -> false
    }
}

/** Kumandada odaklanınca belirgin şekilde renk değiştiren düğme */
@Composable
fun FocusButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var f by remember { mutableStateOf(false) }
    Button(
        onClick = onClick,
        modifier = modifier.onFocusChanged { f = it.isFocused || it.hasFocus },
        colors = ButtonDefaults.buttonColors(
            containerColor = if (f) Accent else Color(0xFF263238),
            contentColor = if (f) Color.Black else Color.White
        )
    ) { Text(text) }
}

@Composable
fun MenuTile(initialFocus: Boolean, onSettings: () -> Unit, onAdd: () -> Unit) {
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (initialFocus) runCatching { fr.requestFocus() } }
    Box(
        Modifier.fillMaxSize().border(1.dp, Color(0xFF333333)).background(Panel),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FocusButton("Ayarlar / Şifreler", onSettings, Modifier.focusRequester(fr))
            FocusButton("+  Kamera ekle", onAdd)
            Text(
                "OK: tam ekran  •  OK basılı tut: düzenle",
                color = Muted, style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
fun FullScreen(
    cams: List<Camera>, settings: Settings, current: Camera,
    onChange: (Camera) -> Unit, onEdit: (Camera) -> Unit, onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    val idx = cams.indexOf(current).coerceAtLeast(0)
    val longFired = remember { booleanArrayOf(false) }
    var auto by remember { mutableStateOf(false) } // otomatik geçiş
    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(5000); hint = false }
    LaunchedEffect(auto, current.id) {
        if (auto && cams.size > 1) { delay(10_000); onChange(cams[(idx + 1) % cams.size]) }
    }
    fun next() = onChange(cams[(idx + 1) % cams.size])
    fun prev() = onChange(cams[(idx - 1 + cams.size) % cams.size])

    Box(
        Modifier.fillMaxSize()
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) {
                    when (e.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_DPAD_DOWN ->
                            return@onKeyEvent run { next(); true }
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DPAD_UP ->
                            return@onKeyEvent run { prev(); true }
                    }
                }
                // OK kısa: otomatik geçişi aç/kapat; uzun ya da MENU: düzenle
                handleSelectKeys(e, longFired, { auto = !auto; hint = true }, { onEdit(current) })
            }
            .focusRequester(fr)
            .focusable()
    ) {
        CamView(current, settings, sub = false, modifier = Modifier.fillMaxSize()) // tam ekranda ana akış
        Text(
            "${current.name}  (${idx + 1}/${cams.size})", color = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 4.dp)
        )
        if (auto) {
            Text(
                "▶ Otomatik geçiş (10 sn)", color = Color.Black,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).background(Accent).padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        if (hint) {
            Text(
                "◀ ▶ kamera değiştir  •  OK: otomatik geçiş ${if (auto) "kapat" else "aç"}  •  Geri: tüm kameralar",
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).background(Color(0xCC000000)).padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
fun Field(
    label: String, value: String, onChange: (String) -> Unit,
    modifier: Modifier = Modifier, type: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Next),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun SettingsScreen(initial: Settings, first: Boolean, onSave: (Settings) -> Unit, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    var dvrIp by remember { mutableStateOf(initial.dvrIp) }
    var dvrPort by remember { mutableStateOf(initial.dvrPort.toString()) }
    var dvrUser by remember { mutableStateOf(initial.dvrUser) }
    var dvrPass by remember { mutableStateOf(initial.dvrPass) }
    var dvrCh by remember { mutableStateOf(initial.dvrChannels.toString()) }
    var okamOn by remember { mutableStateOf(initial.okamEnabled) }
    var okamIp by remember { mutableStateOf(initial.okamIp) }
    var okamUser by remember { mutableStateOf(initial.okamUser) }
    var okamPass by remember { mutableStateOf(initial.okamPass) }
    var scanning by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Net.Found>?>(null) }
    val scope = rememberCoroutineScope()
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }

    fun build() = Settings(
        dvrIp = dvrIp.trim(),
        dvrPort = dvrPort.trim().toIntOrNull() ?: 554,
        dvrUser = dvrUser.trim(),
        dvrPass = dvrPass,
        dvrChannels = (dvrCh.trim().toIntOrNull() ?: 4).coerceIn(0, 32),
        okamEnabled = okamOn,
        okamIp = okamIp.trim(),
        okamUser = okamUser.trim(),
        okamPass = okamPass
    )

    Column(
        Modifier.fillMaxSize().background(Panel).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (first) "Kamera TV — İlk kurulum" else "Ayarlar",
            color = Color.White, style = MaterialTheme.typography.headlineSmall
        )
        Text(
            "Kullanıcı adı ve şifreleri bir kez girin, kameralar kendiliğinden eklenir. Şifreler yalnızca bu TV'de saklanır.",
            color = Muted
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kayıt cihazı (DVR)", color = Accent, style = MaterialTheme.typography.titleMedium)
                Field("IP adresi", dvrIp, { dvrIp = it }, Modifier.focusRequester(fr), KeyboardType.Uri)
                Field("Kullanıcı adı", dvrUser, { dvrUser = it })
                Field("Şifre", dvrPass, { dvrPass = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("Kanal sayısı", dvrCh, { dvrCh = it }, Modifier.weight(1f), KeyboardType.Number)
                    Field("RTSP port", dvrPort, { dvrPort = it }, Modifier.weight(1f), KeyboardType.Number)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Okam Wi-Fi kamera", color = Accent, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    Switch(checked = okamOn, onCheckedChange = { okamOn = it })
                }
                if (okamOn) {
                    Field("IP adresi", okamIp, { okamIp = it }, type = KeyboardType.Uri)
                    Field("Kullanıcı adı", okamUser, { okamUser = it })
                    Field("Şifre", okamPass, { okamPass = it })
                    Text("Doğru bağlantı adresi uygulama tarafından otomatik bulunur.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FocusButton("Kaydet", { onSave(build()) })
            FocusButton(if (scanning) "Aranıyor…" else "Ağda kamera ara", {
                if (!scanning) scope.launch {
                    scanning = true
                    found = runCatching { Net.scan() }.getOrDefault(emptyList())
                    scanning = false
                }
            })
            FocusButton("İptal", onCancel)
        }
        found?.let { list ->
            if (list.isEmpty()) {
                Text("Ağda kamera bulunamadı. TV ile kameralar aynı modeme bağlı mı?", color = Color.White)
            }
            list.forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "${f.ip}   port: ${f.ports.joinToString()}${if (f.looksLikeDvr) "   (DVR olabilir)" else ""}",
                        color = Color.White, modifier = Modifier.widthIn(min = 360.dp)
                    )
                    FocusButton("DVR bu", { dvrIp = f.ip })
                    FocusButton("Okam bu", { okamIp = f.ip; okamOn = true })
                }
            }
        }
    }
}

@Composable
fun EditDialog(initial: Camera?, onSave: (Camera) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val custom = initial == null || initial.kind == Kind.CUSTOM
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var main by remember { mutableStateOf(initial?.mainUrl?.ifBlank { null } ?: "rtsp://") }
    var sub by remember { mutableStateOf(initial?.subUrl ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Kamera ekle" else "Kamerayı düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Ad", name, { name = it })
                if (custom) {
                    Field("Ana akış (tam ekran) rtsp://…", main, { main = it }, type = KeyboardType.Uri)
                    Field("Alt akış (ızgara) — boş bırakılabilir", sub, { sub = it }, type = KeyboardType.Uri)
                } else {
                    Text(
                        if (initial != null && initial.kind == Kind.DVR) "DVR kanal ${initial.channel}. Adres ve şifre Ayarlar'dan gelir."
                        else "Okam kamera. Adres ve şifre Ayarlar'dan gelir.",
                        color = Muted
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = main.trim()
                val result = if (initial == null) {
                    Camera(System.currentTimeMillis(), name.ifBlank { "Kamera" }, Kind.CUSTOM, mainUrl = m, subUrl = sub.trim().ifBlank { m })
                } else if (custom) {
                    initial.copy(name = name.ifBlank { initial.name }, mainUrl = m, subUrl = sub.trim().ifBlank { m })
                } else {
                    initial.copy(name = name.ifBlank { initial.name })
                }
                onSave(result)
            }) { Text("Kaydet") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Sil") }
                TextButton(onClick = onDismiss) { Text("İptal") }
            }
        }
    )
}
