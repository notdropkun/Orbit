package com.pieceofsheit.watchremote.phone

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.KeyEvent
import com.pieceofsheit.watchremote.shared.NowPlaying
import com.pieceofsheit.watchremote.shared.StepType

object MediaControllerHelper {
    fun activeController(context: Context): MediaController? {
        if (!NotificationAccess.isGranted(context)) return null
        val manager = context.getSystemService(MediaSessionManager::class.java) ?: return null
        val component = ComponentName(context, MediaNotificationListenerService::class.java)
        return try {
            manager.getActiveSessions(component)
                .asSequence()
                .filter { it.playbackState != null }
                .maxByOrNull { it.playbackState?.lastPositionUpdateTime ?: 0L }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun isPlaying(context: Context): Boolean =
        activeController(context)?.playbackState?.state == PlaybackState.STATE_PLAYING

    fun nowPlaying(context: Context): NowPlaying? {
        val controller = activeController(context) ?: return null
        return runCatching {
            val metadata = controller.metadata
            val description = metadata?.description
            val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: description?.title?.toString()
                ?: description?.description?.toString()
                ?: return null
            if (title.isBlank()) return null
            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: description?.subtitle?.toString()
            NowPlaying(
                title = title,
                artist = artist?.takeIf { it.isNotBlank() },
                playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING,
                source = "phone",
                packageName = controller.packageName,
            )
        }.getOrNull()
    }

    /** Returns true when an active media session handled the command. */
    @Suppress("DEPRECATION")
    fun control(context: Context, action: String): Boolean {
        val controller = activeController(context)
        val controls = controller?.transportControls
        if (controls != null) {
            when (action) {
                StepType.MEDIA_PLAY -> controls.play()
                StepType.MEDIA_PAUSE -> controls.pause()
                StepType.MEDIA_PLAY_PAUSE -> {
                    if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
                        controls.pause()
                    } else {
                        controls.play()
                    }
                }
                StepType.MEDIA_NEXT -> controls.skipToNext()
                StepType.MEDIA_PREV -> controls.skipToPrevious()
                StepType.MEDIA_STOP -> controls.stop()
                StepType.MEDIA_FAST_FORWARD -> controls.fastForward()
                StepType.MEDIA_REWIND -> controls.rewind()
                else -> return false
            }
            return true
        }

        // Fallback: send a media key to whichever app currently owns media buttons.
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        val keyCode = when (action) {
            StepType.MEDIA_PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            StepType.MEDIA_PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            StepType.MEDIA_PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            StepType.MEDIA_NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            StepType.MEDIA_PREV -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            StepType.MEDIA_STOP -> KeyEvent.KEYCODE_MEDIA_STOP
            StepType.MEDIA_FAST_FORWARD -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            StepType.MEDIA_REWIND -> KeyEvent.KEYCODE_MEDIA_REWIND
            else -> return false
        }
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return false
    }
}
