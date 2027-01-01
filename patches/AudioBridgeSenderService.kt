package app.tether.client.ui

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

class AudioBridgeSenderService : Service() {
    private val running = AtomicBoolean(false)
    private var projection: MediaProjection? = null
    private var record: AudioRecord? = null
    private var socket: DatagramSocket? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = "phonelink_audio_bridge"
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(channel, "Audio Bridge", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, channel).setContentTitle("PhoneLink Audio Bridge").setContentText("Đang gửi âm thanh qua Wi-Fi").setSmallIcon(android.R.drawable.ic_media_play).build()
        else Notification.Builder(this).setContentTitle("PhoneLink Audio Bridge").setContentText("Đang gửi âm thanh qua Wi-Fi").setSmallIcon(android.R.drawable.ic_media_play).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(8128, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(8128, notification)
        try {
            val code = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
            val data = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra("data", Intent::class.java) else @Suppress("DEPRECATION") (intent?.getParcelableExtra("data") as? Intent)
            val host = intent?.getStringExtra("host") ?: "192.168.43.1"
            if (data == null || code != Activity.RESULT_OK) { stopSelf(); return START_NOT_STICKY }
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = mgr.getMediaProjection(code, data)
            val config = AudioPlaybackCaptureConfiguration.Builder(projection!!)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).build()
            val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
            val min = AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val input = AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(maxOf(min, 9600)).setAudioPlaybackCaptureConfig(config).build()
            if (input.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("AudioRecord không khởi tạo được")
            record = input
            socket = DatagramSocket()
            val address = InetAddress.getByName(host)
            running.set(true)
            input.startRecording()
            Thread {
                val bytes = ByteArray(1920)
                try {
                    while (running.get()) {
                        val n = input.read(bytes, 0, bytes.size)
                        if (n > 0) socket?.send(DatagramPacket(bytes, n, address, 39000))
                    }
                } catch (_: Exception) { }
                stopSelf()
            }.start()
        } catch (_: Exception) { stopSelf() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running.set(false)
        try { record?.stop() } catch (_: Exception) {}
        record?.release(); record = null
        socket?.close(); socket = null
        projection?.stop(); projection = null
        super.onDestroy()
    }
}