package com.example.kameratv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Oynatıcının o anki durumu; ekranda yazı göstermek için */
private class PlayState {
    var current: String = ""
    var worked: String = ""
}

/**
 * Verilen adresleri sırayla dener. Kapalı portları hiç denemeden atlar.
 * Çalışan adresi [onWorking] ile bildirir; koparsa aynı adrese yeniden bağlanır.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun CameraPlayer(
    urls: List<String>,
    preferred: Int,
    onWorking: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val key = urls.joinToString("|")
    val onWorkingNow by rememberUpdatedState(onWorking)
    var status by remember(key) { mutableStateOf<String?>("Bağlanıyor…") }

    // Önce daha önce çalışan adres, sonra diğerleri
    val order = remember(key, preferred) {
        val p = preferred.coerceIn(0, (urls.size - 1).coerceAtLeast(0))
        if (urls.isEmpty()) emptyList() else listOf(p) + urls.indices.filter { it != p }
    }

    val state = remember(key) { PlayState() }
    val failures = remember(key) { Channel<Unit>(Channel.CONFLATED) }

    val player = remember(key) {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1000, 3000, 500, 500) // canlı yayın: düşük gecikme
            .build()
        ExoPlayer.Builder(ctx).setLoadControl(loadControl).build().apply {
            volume = 0f
            // Ses hiç çözülmesin: zayıf TV kutularında işlemciyi rahatlatır
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            addListener(object : Player.Listener {
                override fun onPlayerError(e: PlaybackException) { failures.trySend(Unit) }
                override fun onPlaybackStateChanged(s: Int) {
                    if (s == Player.STATE_READY) {
                        status = null
                        state.worked = state.current
                        val i = urls.indexOf(state.current)
                        if (i >= 0) onWorkingNow(i)
                    }
                    if (s == Player.STATE_ENDED) failures.trySend(Unit)
                }
            })
        }
    }

    LaunchedEffect(player) {
        if (order.isEmpty()) { status = "Adres yok"; return@LaunchedEffect }
        val portCache = mutableMapOf<String, Boolean>()
        var i = 0
        while (isActive) {
            if (i >= order.size) {
                status = "Bağlanamadı, tekrar deneniyor…"
                delay(5000)
                i = 0
                portCache.clear()
            }
            val url = urls[order[i]]
            val hp = Streams.hostPort(url)
            val open = hp == null || portCache.getOrPut("${hp.first}:${hp.second}") { Net.portOpen(hp.first, hp.second) }
            if (!open) { i++; continue }

            if (state.worked.isEmpty()) {
                status = if (order.size > 1) "Bağlanıyor… (${i + 1}/${order.size})" else "Bağlanıyor…"
            }
            while (failures.tryReceive().isSuccess) { /* eski hataları at */ }
            state.current = url
            player.setMediaSource(
                RtspMediaSource.Factory()
                    .setForceUseRtpTcp(true) // TCP: kayıp/bozuk görüntüyü azaltır
                    .setTimeoutMs(8000)
                    .createMediaSource(MediaItem.fromUri(url))
            )
            player.prepare()
            player.playWhenReady = true

            failures.receive() // hata ya da kopma olana kadar bekle

            if (state.worked == url) {
                // Daha önce çalıştı, sadece koptu: aynı adrese tekrar bağlan
                status = "Bağlantı koptu, yeniden bağlanıyor…"
                delay(3000)
            } else {
                i++
            }
        }
    }

    // Uygulama arka plana gidince yayını durdur (TV kapanınca kutu yorulmasın), dönünce devam et
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_STOP) player.stop()
            if (ev == Lifecycle.Event.ON_START && player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                player.prepare(); player.playWhenReady = true
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); player.release() }
    }

    Box(modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                PlayerView(it).apply {
                    useController = false
                    isFocusable = false
                    setKeepContentOnPlayerReset(true)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            update = { it.player = player }
        )
        status?.let {
            Text(
                it, color = Color.White,
                modifier = Modifier.align(Alignment.Center).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
