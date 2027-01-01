package app.tether.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.*
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

class AudioBridgeActivity : Activity() {
    private var projection: MediaProjection? = null
    private var capture: AudioRecord? = null
    private var socket: DatagramSocket? = null
    private val active = AtomicBoolean(false)
    private lateinit var status: TextView
    private lateinit var ip: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 28, 28, 28) }
        root.addView(TextView(this).apply { text = "Audio Bridge – Vivo nhận nhạc"; textSize = 22f })
        root.addView(TextView(this).apply { text = "Giữ Vivo làm điểm phát Wi-Fi. Realme kết nối vào Wi-Fi này." })
        status = TextView(this).apply { text = "Trạng thái: đã dừng"; textSize = 16f }
        root.addView(status)
        root.addView(Button(this).apply { text = "BẮT ĐẦU NHẬN NHẠC"; setOnClickListener { startReceiver() } })
        root.addView(Button(this).apply { text = "DỪNG"; setOnClickListener { stopBridge() } })
        setContentView(root)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun startReceiver() {
        if (!active.compareAndSet(false, true)) return
        Thread {
            try {
                val s = DatagramSocket(39000)
                socket = s
                val min = AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(maxOf(min, 9600))
                    .setTransferMode(AudioTrack.MODE_STREAM).build()
                track.play()
                runOnUiThread { status.text = "Đang nhận nhạc tại cổng UDP 39000" }
                val data = ByteArray(4096)
                while (active.get()) {
                    val packet = DatagramPacket(data, data.size)
                    s.receive(packet)
                    val mode = (getSystemService(Context.AUDIO_SERVICE) as AudioManager).mode
                    if (mode == AudioManager.MODE_NORMAL) track.write(packet.data, packet.offset, packet.length)
                }
                track.stop(); track.release()
            } catch (e: Exception) {
                if (active.get()) runOnUiThread { status.text = "Lỗi nhận: ${e.message}" }
            } finally { active.set(false); socket?.close(); socket = null }
        }.start()
    }

    private fun stopBridge() {
        active.set(false); socket?.close(); socket = null
        runOnUiThread { status.text = "Đã dừng nhận nhạc" }
    }

    override fun onDestroy() { stopBridge(); super.onDestroy() }
}