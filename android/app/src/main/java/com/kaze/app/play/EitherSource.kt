package com.kaze.app.play

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.Allocator
import com.kaze.app.engine.Film
import java.util.concurrent.Executors

/**
 * Whether a video is live is known only once YouTube has answered, so [make] builds the real source then.
 * It gets null when there was no answer; the plain source asks again and reports what is wrong.
 */
@OptIn(UnstableApi::class)
internal class EitherSource(private val item: MediaItem, private val id: String, private val make: (Film?) -> MediaSource) : CompositeMediaSource<Unit>() {
    private var chosen: MediaSource? = null
    private var turn = 0

    override fun getMediaItem(): MediaItem = item

    override fun prepareSourceInternal(listener: TransferListener?) {
        super.prepareSourceInternal(listener)
        val handler: Handler = Util.createHandlerForCurrentLooper()
        val mine = ++turn
        finders.execute {
            val film = runCatching { Reels.film(id) }.getOrNull()
            handler.post { if (mine == turn) make(film).let { chosen = it; prepareChildSource(Unit, it) } }
        }
    }

    override fun onChildSourceInfoRefreshed(child: Unit, source: MediaSource, timeline: Timeline) = refreshSourceInfo(timeline)
    override fun createPeriod(at: MediaSource.MediaPeriodId, allocator: Allocator, startUs: Long): MediaPeriod = checkNotNull(chosen).createPeriod(at, allocator, startUs)
    override fun releasePeriod(period: MediaPeriod) { chosen?.releasePeriod(period) }
    override fun releaseSourceInternal() { turn++; super.releaseSourceInternal(); chosen = null }

    private companion object { val finders = Executors.newCachedThreadPool() }
}
