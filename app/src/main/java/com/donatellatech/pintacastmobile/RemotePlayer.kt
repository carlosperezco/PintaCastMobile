package com.donatellatech.pintacastmobile

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * «Reproductor» que representa al TV para la MediaSession: así Android muestra los controles
 * en la notificación, en la pantalla de bloqueo y en los auriculares o el reloj.
 *
 * No reproduce nada en el teléfono: refleja el estado que llega del núcleo y convierte los
 * botones (pausa, siguiente, anterior, barra de tiempo) en órdenes al TV.
 */
@OptIn(UnstableApi::class)
class RemotePlayer(looper: Looper) : SimpleBasePlayer(looper) {

    private val commands = Player.Commands.Builder()
        .addAll(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_STOP,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA,
        )
        .build()

    /** El estado del núcleo cambió: Android vuelve a leer [getState]. Hilo principal. */
    fun refresh() = invalidateState()

    override fun getState(): SimpleBasePlayer.State {
        val q = SenderEngine.queue
        val s = SenderEngine.status
        val deviceName = SenderEngine.devices.firstOrNull { it.id == s.deviceId }?.name ?: ""
        val builder = SimpleBasePlayer.State.Builder().setAvailableCommands(commands)

        if (q.items.isEmpty() || s.deviceId.isEmpty()) {
            return builder
                .setPlaybackState(Player.STATE_IDLE)
                .setPlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
                .build()
        }

        val playlist = q.items.mapIndexed { i, e ->
            val meta = MediaMetadata.Builder().setTitle(e.title).setArtist(deviceName).build()
            val item = MediaItem.Builder().setMediaId("q$i").setMediaMetadata(meta).build()
            val data = SimpleBasePlayer.MediaItemData.Builder("q$i").setMediaItem(item).setMediaMetadata(meta).setIsSeekable(true)
            if (i == q.current && s.duration > 0) data.setDurationUs((s.duration * 1_000_000).toLong())
            else data.setDurationUs(C.TIME_UNSET)
            data.build()
        }
        val index = q.current.coerceIn(0, playlist.size - 1)
        val (state, playWhenReady) = when (s.state) {
            "PLAYING" -> Player.STATE_READY to true
            "PAUSED_PLAYBACK" -> Player.STATE_READY to false
            "TRANSITIONING" -> Player.STATE_BUFFERING to true
            else -> Player.STATE_IDLE to false
        }
        return builder
            .setPlaylist(playlist)
            .setCurrentMediaItemIndex(index)
            .setContentPositionMs((s.position * 1000).toLong())
            .setPlaybackState(state)
            .setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) SenderNative.play() else SenderNative.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        SenderNative.stopPlayback()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val current = SenderEngine.queue.current
        if (mediaItemIndex >= 0 && mediaItemIndex != current) {
            SenderNative.playIndex(mediaItemIndex)
        } else if (positionMs != C.TIME_UNSET) {
            SenderNative.seek(positionMs / 1000.0)
        }
        return Futures.immediateVoidFuture()
    }
}
