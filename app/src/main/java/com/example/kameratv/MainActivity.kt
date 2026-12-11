package com.example.kameratv

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { App() } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var cams by remember { mutableStateOf(CameraStore.load(ctx)) }
    var fullId by remember { mutableStateOf<Long?>(null) }
    var lastId by remember { mutableStateOf<Long?>(null) } // tam ekrandan dönünce odak buraya
    var editing by remember { mutableStateOf<Camera?>(null) }
    var adding by remember { mutableStateOf(false) }

    fun persist(list: List<Camera>) { cams = list; CameraStore.save(ctx, list) }

    Surface(Modifier.fillMaxSize(), color = Color.Black) {
        val full = cams.find { it.id == fullId }
        if (full != null) {
            FullScreen(
                cams, full,
                onChange = { fullId = it.id; lastId = it.id },
                onEdit = { editing = it },
                onBack = { fullId = null }
            )
        } else {
            Grid(
                cams, focusId = lastId,
                onOpen = { fullId = it.id; lastId = it.id },
                onEdit = { editing = it },
                onAdd = { adding = true }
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
            onDelete = { persist(cams.filter { it.id != e.id }); editing = null; if (fullId == e.id) fullId = null },
            onDismiss = { editing = null }
        )
    }
}

@Composable
fun Grid(cams: List<Camera>, focusId: Long?, onOpen: (Camera) -> Unit, onEdit: (Camera) -> Unit, onAdd: () -> Unit) {
    val total = cams.size + 1 // son hücre: "+ Kamera ekle"
    val cols = ceil(sqrt(total.toDouble())).toInt()
    val rows = (total + cols - 1) / cols
    val focusIndex = cams.indexOfFirst { it.id == focusId }.let { if (it < 0) 0 else it }
    Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in 0 until rows) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until cols) {
                    val i = r * cols + c
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (i < cams.size) Tile(cams[i], initialFocus = i == focusIndex, onOpen = onOpen, onEdit = onEdit)
                        else if (i == cams.size) AddTile(initialFocus = cams.isEmpty(), onAdd = onAdd)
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
fun Tile(cam: Camera, initialFocus: Boolean, onOpen: (Camera) -> Unit, onEdit: (Camera) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val longFired = remember { booleanArrayOf(false) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (initialFocus) runCatching { fr.requestFocus() } }
    Box(
        Modifier.fillMaxSize()
            .border(if (focused) 4.dp else 1.dp, if (focused) Color(0xFF4FC3F7) else Color(0xFF333333))
            .onPreviewKeyEvent { e -> handleSelectKeys(e, longFired, { onOpen(cam) }, { onEdit(cam) }) }
            .focusRequester(fr)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = { onOpen(cam) }, onLongClick = { onEdit(cam) })
    ) {
        CameraPlayer(cam.subUrl, Modifier.fillMaxSize().padding(if (focused) 4.dp else 1.dp)) // ızgarada alt akış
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

@Composable
fun AddTile(initialFocus: Boolean, onAdd: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (initialFocus) runCatching { fr.requestFocus() } }
    Box(
        Modifier.fillMaxSize()
            .border(if (focused) 4.dp else 1.dp, if (focused) Color(0xFF4FC3F7) else Color(0xFF333333))
            .focusRequester(fr)
            .onFocusChanged { focused = it.isFocused }
            .clickable { onAdd() },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("+ Kamera ekle", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "OK: tam ekran\nOK basılı tut: düzenle\nTam ekranda ◀ ▶: kamera değiştir",
                color = Color(0xFF9E9E9E), style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
fun FullScreen(cams: List<Camera>, current: Camera, onChange: (Camera) -> Unit, onEdit: (Camera) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    val idx = cams.indexOf(current)
    val longFired = remember { booleanArrayOf(false) }
    Box(
        Modifier.fillMaxSize()
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) {
                    when (e.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_DPAD_DOWN ->
                            return@onKeyEvent run { onChange(cams[(idx + 1) % cams.size]); true }
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DPAD_UP ->
                            return@onKeyEvent run { onChange(cams[(idx - 1 + cams.size) % cams.size]); true }
                    }
                }
                // OK kısa: bir şey yapma, uzun / MENU: düzenle
                handleSelectKeys(e, longFired, {}, { onEdit(current) })
            }
            .focusRequester(fr)
            .focusable()
    ) {
        CameraPlayer(current.mainUrl, Modifier.fillMaxSize()) // tam ekranda ana akış
        Text(
            "${current.name}  (${idx + 1}/${cams.size})", color = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun EditDialog(initial: Camera?, onSave: (Camera) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var main by remember { mutableStateOf(initial?.mainUrl ?: "rtsp://") }
    var sub by remember { mutableStateOf(initial?.subUrl ?: "rtsp://") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Kamera ekle" else "Kamerayı düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Ad") }, singleLine = true)
                OutlinedTextField(main, { main = it }, label = { Text("Ana akış (tam ekran)") }, singleLine = true)
                OutlinedTextField(sub, { sub = it }, label = { Text("Alt akış (ızgara)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = main.trim()
                onSave(Camera(initial?.id ?: System.currentTimeMillis(), name.ifBlank { "Kamera" }, m, sub.trim().ifBlank { m }))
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
