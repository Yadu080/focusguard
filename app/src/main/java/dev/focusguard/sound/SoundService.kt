package dev.focusguard.sound

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.IBinder
import android.os.Process
import android.util.Log
import dev.focusguard.R
import dev.focusguard.focus.ACTION_FOCUS_CHANGED
import dev.focusguard.focus.FocusStore
import dev.focusguard.ui.MainActivity

/** Plays a soothing scene while the user wants it, including with the screen off. */
class SoundService : Service() {

    private var player: Player? = null
    private var focus: AudioFocusRequest? = null
    private lateinit var audio: AudioManager

    /** Headphones came out: go quiet rather than carry on from the speaker. */
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        registerReceiver(
            unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val scene = Scene.entries.firstOrNull { it.name == intent?.getStringExtra(EXTRA_SCENE) }
        startForeground(NOTIFICATION_ID, notification(scene), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (scene == null || !holdAudioFocus()) {
            stopSelf()
            return START_NOT_STICKY
        }
        player?.quit()
        player = Player(scene).apply { start() }
        FocusStore.savePlaying(this, scene)
        announce()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        player?.quit()
        player = null
        focus?.let { audio.abandonAudioFocusRequest(it) }
        unregisterReceiver(unplugged)
        FocusStore.savePlaying(this, null)
        announce()
        super.onDestroy()
    }

    private fun announce() = sendBroadcast(Intent(ACTION_FOCUS_CHANGED).setPackage(packageName))

    /** Another player or a call takes over: stop. Brief sounds only duck us, which Android does. */
    private fun holdAudioFocus(): Boolean {
        if (focus != null) return true
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes())
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    stopSelf()
                }
            }
            .build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        focus = request
        return true
    }

    private fun notification(scene: Scene?): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_sound), NotificationManager.IMPORTANCE_LOW),
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, SoundService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_nib)
            .setContentTitle(getString(R.string.sound_playing, scene?.title.orEmpty()))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.stop), stop).build())
            .build()
    }

    /** Makes the sound a slice at a time. A deep buffer lets the processor sleep between slices. */
    private class Player(private val scene: Scene) : Thread("sound") {
        @Volatile private var running = true

        fun quit() {
            running = false
        }

        override fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val track = runCatching { track() }
                .onFailure { Log.w("FocusGuard", "no audio track", it) }
                .getOrNull() ?: return
            val synth = Synth(scene, RATE)
            val slice = FloatArray(RATE / 8)
            var volume = 0f
            track.play()
            while (running) {
                synth.fill(slice)
                // Fade in over a second and a half.
                for (i in slice.indices) {
                    volume = minOf(1f, volume + 1f / (RATE * 1.5f))
                    slice[i] *= volume
                }
                if (track.write(slice, 0, slice.size, AudioTrack.WRITE_BLOCKING) < 0) break
            }
            track.pause()
            track.flush()
            track.release()
        }

        private fun track(): AudioTrack {
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val smallest = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            return AudioTrack.Builder()
                .setAudioAttributes(attributes())
                .setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(smallest, RATE * Float.SIZE_BYTES / 2))
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING)
                .build()
        }
    }

    companion object {
        const val EXTRA_SCENE = "scene"
        private const val ACTION_STOP = "dev.focusguard.sound.STOP"
        private const val CHANNEL = "sound"
        private const val NOTIFICATION_ID = 3
        private const val RATE = 32_000

        private fun attributes() = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
}
