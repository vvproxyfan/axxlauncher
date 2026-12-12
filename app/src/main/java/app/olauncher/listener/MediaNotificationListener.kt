package app.olauncher.listener

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.olauncher.data.NowPlaying

class MediaNotificationListener : NotificationListenerService() {

    private val componentName by lazy { ComponentName(this, MediaNotificationListener::class.java) }
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        updateFrom(controllers)
    }

    private var mediaSessionManager: MediaSessionManager? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        mediaSessionManager = getSystemService(MediaSessionManager::class.java)
        runCatching {
            mediaSessionManager?.addOnActiveSessionsChangedListener(sessionsChanged, componentName)
        }
        refresh()
    }

    override fun onListenerDisconnected() {
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChanged)
        }
        NowPlaying.clear()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        refresh()
    }

    private fun refresh() {
        runCatching {
            updateFrom(mediaSessionManager?.getActiveSessions(componentName))
        }
    }

    private fun updateFrom(controllers: List<MediaController>?) {
        val controller = controllers?.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers?.firstOrNull()

        if (controller == null) {
            NowPlaying.clear()
            return
        }

        val metadata = controller.metadata
        NowPlaying.update(
            title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING,
        )
    }
}
