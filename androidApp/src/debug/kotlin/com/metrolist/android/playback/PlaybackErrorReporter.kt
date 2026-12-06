package com.metrolist.android.playback

import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.PlaybackErrorContext
import com.metrolist.shared.youtube.playback.PlaybackEventKind
import com.metrolist.shared.youtube.playback.PlaybackEventLog
import com.metrolist.shared.youtube.playback.PlaybackResource

/** Stores playback failures in the local diagnostic log; nothing is uploaded. */
internal object PlaybackErrorReporter {
    fun setActivePlayback(
        song: SongItem,
        resource: PlaybackResource?,
    ) = Unit

    fun clearActivePlayback() = Unit

    fun report(
        error: Throwable,
        context: PlaybackErrorContext,
    ) {
        PlaybackEventLog.error(
            kind = PlaybackEventKind.PLAYER,
            message = "Playback failed during ${context.stage}.",
            videoId = context.videoId ?: context.song?.id,
            clientName = context.clientName,
            profileId = context.profileId,
            details =
                buildMap {
                    context.sourceName?.let { put("source", it) }
                    context.code?.let { put("code", it) }
                    context.recovered?.let { put("recovered", it.toString()) }
                    context.retryCount?.let { put("retry_count", it.toString()) }
                },
            error = error,
        )
    }
}
