package app.tether.client.ui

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
    private val requestCode = 8127

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 28, 28, 28) }
        root.addView(TextView(this).apply { text = "Audio Bridge – Realme gửi nhạc"; textSize = 22f })
        root.addView(TextView(this).apply { text = "Nhập IP điểm phát Wi-Fi của Vivo (thường là 192.168.43.1 hoặc 192.168.1.1)." })
        ip = EditText(this).apply { setSingleLine(true); setText("192.168.43.1"); hint = "IP của Vivo" }
        root.addView(ip)
        status = TextView(this).apply { text = "Trạng thái: đã dừng"; textSize = 16f }
        root.addView(status)
        root.addView(Button(this).apply { text = "CHỌN CHIA SẺ ÂM THANH"; setOnClickListener {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(mgr.createScreenCaptureIntent(), requestCode)
        } })
        root.addView(Button(this).apply { text = "DỪNG"; setOnClickListener { stopBridge() } })
        setContentView(root)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != this.requestCode || resultCode != RESULT_OK || data == null) return
        try {
            val service = Intent(this, AudioBridgeSenderService::class.java).apply {
                putExtra("resultCode", resultCode)
                putExtra("data", data)
                putExtra("host", ip.text.toString().trim())
            }
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(service) else startService(service)
            status.text = "Đã yêu cầu chia sẻ âm thanh. Giữ ứng dụng mở."
        } catch (e: Exception) { status.text = "Không cấp được quyền: ${e.message}" }
    }

    private fun startSender() {
        val host = ip.text.toString().trim()
        if (host.isBlank()) { status.text = "Hãy nhập IP Vivo"; return }
        try {
            val config = AudioPlaybackCaptureConfiguration.Builder(projection!!)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME).build()
            val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
            val min = AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val record = AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(maxOf(min, 9600))
                .setAudioPlaybackCaptureConfig(config).build()
            if (record.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("AudioRecord chưa khởi tạo")
            capture = record
            socket = DatagramSocket()
            val address = InetAddress.getByName(host)
            active.set(true)
            record.startRecording()
            status.text = "Đang gửi âm thanh đến $host:39000"
            Thread {
                val buffer = ByteArray(1920)
                try {
                    while (active.get()) {
                        val n = record.read(buffer, 0, buffer.size)
                        if (n > 0) socket?.send(DatagramPacket(buffer, n, address, 39000))
                    }
                } catch (e: Exception) { if (active.get()) runOnUiThread { status.text = "Lỗi gửi: ${e.message}" } }
            }.start()
        } catch (e: Exception) { status.text = "Không thể bắt âm thanh: ${e.message}"; stopBridge() }
    }

    private fun stopBridge() {
        active.set(false)
        stopService(Intent(this, AudioBridgeSenderService::class.java))
        status.text = "Đã gửi lệnh dừng"
    }

    override fun onDestroy() { stopBridge(); super.onDestroy() }
}