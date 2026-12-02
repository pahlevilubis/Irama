package com.irama.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.irama.player.audio.AudioFx
import com.irama.player.audio.SleepTimer
import com.irama.player.data.PlayStats

/**
 * Service pemutar musik. Tetap jalan di background, menampilkan kontrol di
 * notifikasi & layar kunci, dan merespons tombol headset Bluetooth.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        AudioFx.init(this)

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true) // auto pause saat earphone dicabut
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // Pasang equalizer & efek ke sesi audio pemutar + catat lagu yang diputar
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFx.attach(audioSessionId)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                startPlayTracking(mediaItem)
            }
        })
        AudioFx.attach(player.audioSessionId)

        SleepTimer.onFire = { player.pause() }

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(object : MediaSession.Callback {
                // Item dari controller datang tanpa URI; pasang lagi dari mediaId
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>
                ): ListenableFuture<MutableList<MediaItem>> {
                    val resolved = mediaItems.map { item ->
                        if (item.localConfiguration != null) item
                        else item.buildUpon().setUri(item.mediaId).build()
                    }.toMutableList()
                    return Futures.immediateFuture(resolved)
                }
            })
            .build()
    }

    // ---------- Pencatat jumlah putar (untuk urutan "Jarang Diputar") ----------

    private val handler = Handler(Looper.getMainLooper())
    private var trackingId: Long? = null
    private var counted = false

    private val playChecker = object : Runnable {
        override fun run() {
            val p = mediaSession?.player ?: return
            val id = p.currentMediaItem?.mediaId?.let { songIdOf(it) }
            if (id == null || id != trackingId || counted) return
            if (p.currentPosition >= 20_000) {
                counted = true
                PlayStats.record(id)
            } else {
                handler.postDelayed(this, 5_000)
            }
        }
    }

    private fun startPlayTracking(item: MediaItem?) {
        handler.removeCallbacks(playChecker)
        trackingId = item?.mediaId?.let { songIdOf(it) }
        counted = false
        if (trackingId != null) handler.postDelayed(playChecker, 5_000)
    }

    /** ID MediaStore dari URI lagu, misalnya content://media/external/audio/media/123 → 123. */
    private fun songIdOf(mediaId: String): Long? =
        if (mediaId.startsWith("content://media/")) mediaId.substringAfterLast('/').toLongOrNull() else null

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Aplikasi di-swipe dari recent apps: berhenti hanya kalau sedang tidak memutar
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(playChecker)
        SleepTimer.cancel()
        SleepTimer.onFire = null
        AudioFx.release()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
