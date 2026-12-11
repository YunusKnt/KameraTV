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
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun CameraPlayer(url: String, modifier: Modifier = Modifier, fill: Boolean = false) {
    val ctx = LocalContext.current
    var error by remember(url) { mutableStateOf(false) }
    var loading by remember(url) { mutableStateOf(true) }
    var attempt by remember(url) { mutableIntStateOf(0) }

    val player = remember(url) {
        // Canlı yayın için küçük tampon: gecikme düşük kalır
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1000, 3000, 500, 500)
            .build()
        ExoPlayer.Builder(ctx).setLoadControl(loadControl).build().apply {
            volume = 0f
            // Ses hiç çözülmesin: zayıf TV kutularında işlemciyi rahatlatır
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            setMediaSource(
                RtspMediaSource.Factory()
                    .setForceUseRtpTcp(true) // TCP: kayıp/bozuk görüntüyü azaltır
                    .setTimeoutMs(8000)
                    .createMediaSource(MediaItem.fromUri(url))
            )
            addListener(object : Player.Listener {
                override fun onPlayerError(e: PlaybackException) { error = true; loading = false; attempt++ }
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) { error = false; loading = false }
                    // Yayın kendiliğinden biterse (kamera koptu) yeniden bağlan
                    if (state == Player.STATE_ENDED) { error = true; attempt++ }
                }
            })
            prepare()
            playWhenReady = true
        }
    }

    // Bağlanamazsa 5 sn sonra tekrar dene
    LaunchedEffect(attempt) {
        if (attempt > 0) {
            delay(5000)
            player.stop() // IDLE'a al ki prepare() yeniden bağlansın
            player.prepare()
            player.playWhenReady = true
        }
    }

    // Uygulama arka plana gidince yayını durdur, dönünce devam et
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_STOP) player.pause()
            if (ev == Lifecycle.Event.ON_START) { player.prepare(); player.play() }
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
                }
            },
            update = {
                it.player = player
                it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        )
        val msg = when {
            error -> "Bağlanamadı, tekrar deneniyor…"
            loading -> "Bağlanıyor…"
            else -> null
        }
        if (msg != null) {
            Text(
                msg, color = Color.White,
                modifier = Modifier.align(Alignment.Center).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
