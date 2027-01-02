package com.kaze.app.play

import com.kaze.app.R
import androidx.media3.session.DefaultMediaNotificationProvider
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.kaze.app.MainActivity
import com.kaze.app.data.Side
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Owns the player, so sound goes on with the app closed or the screen off. */
@OptIn(UnstableApi::class)
class PlayerService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_stat_play) })
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? =
                super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)?.let { ListeningSink(it) }
        }.setMediaCodecSelector { mime, secure, tunnel ->
            // The emulator's own decoder draws at a wrong scale once a live stream changes size. Phones do not have it.
            MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunnel).let { all -> all.filter { "goldfish" !in it.name }.ifEmpty { all } }
        }
        val player = ExoPlayer.Builder(this, renderers, Sources())
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 45_000, 500, 1_800).setTargetBufferBytes(24 shl 20).build())
            .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000)
            .build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { Sound.playing = isPlaying }
            // Shorts play only while the app is seen, also when the notification or headphones ask for more.
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { if (playWhenReady && !Play.inSight && player.currentMediaItem?.mediaMetadata?.extras?.getBoolean("short") == true) player.pause() }
            // Paused for longer than a live stream can be wound back: go on with what is on now.
            override fun onPlayerError(error: PlaybackException) { if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { player.seekToDefaultPosition(); player.prepare() } }
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(Rebuild).build()
    }

    override fun onGetSession(info: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    /** Addresses do not travel between the app and the session, so they are made again from the id. */
    private object Rebuild : MediaSession.Callback {
        override fun onAddMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(items.map { it.buildUpon().setUri(Uri.parse("bt://" + it.mediaId.replace(':', '/'))).build() }.toMutableList())
    }

    private class Sources : MediaSource.Factory {
        private val inner = ProgressiveMediaSource.Factory(Pipe.Factory())
        private val files = ProgressiveMediaSource.Factory(FileDataSource.Factory())
        override fun getSupportedTypes(): IntArray = inner.supportedTypes
        override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = this
        override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory { inner.setLoadErrorHandlingPolicy(policy); return this }
        override fun createMediaSource(item: MediaItem): MediaSource {
            val id = item.mediaId.substringAfter(':')
            fun of(kind: String) = inner.createMediaSource(item.buildUpon().setUri(Uri.parse("bt://$kind/$id")).build())
            val side = if (item.mediaId.startsWith("video:")) Side.Tube else Side.Music
            // Downloads play from the phone, also without a connection.
            Saves.ready(side, id)?.let { s ->
                fun kept(part: String) = files.createMediaSource(item.buildUpon().setUri(Uri.fromFile(Saves.file(s, part))).build())
                return if (side == Side.Tube) MergingMediaSource(kept("picture"), kept("heard")) else kept("sound")
            }
            if (side == Side.Music) return of("sound")
            return EitherSource(item, id) { film ->
                if (film?.ended == true) HlsMediaSource.Factory(Pieces.Factory(id, film)).createMediaSource(item.buildUpon().setUri(Pieces.start(id)).setMimeType(MimeTypes.APPLICATION_M3U8).build())
                else if (film == null || film.live.isEmpty()) MergingMediaSource(of("picture"), of("heard"))
                else HlsMediaSource.Factory(DefaultHttpDataSource.Factory().setUserAgent(film.picture.userAgent)).createMediaSource(item.buildUpon().setUri(film.live).setMimeType(MimeTypes.APPLICATION_M3U8).build())
            }
        }
    }
}
