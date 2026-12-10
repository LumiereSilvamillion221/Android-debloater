package app.lucid.debloat

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** Diagnostic only: what does adbd say when an app talks to it on loopback? Always passes; the log is the point. */
@RunWith(AndroidJUnit4::class)
class AdbLoopbackProbeTest {
    private fun le(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
    private fun leInt(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)

    @Test fun rawHandshake() {
        Evidence.log("adb-raw", "interfaces: " + NetworkInterface.getNetworkInterfaces().toList().joinToString { n -> "${n.name}=${n.inetAddresses.toList().joinToString("/") { it.hostAddress ?: "?" }}" })
        val t0 = SystemClock.elapsedRealtime()
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", 5555), 3000)
                Evidence.log("adb-raw", "TCP connect to 127.0.0.1:5555 ok after ${SystemClock.elapsedRealtime() - t0}ms")
                s.soTimeout = 6000
                val payload = "host::features=shell_v2,cmd\u0000".toByteArray()
                val cnxn = 0x4e584e43
                val sum = payload.sumOf { it.toInt() and 0xff }
                s.getOutputStream().apply {
                    write(le(cnxn) + le(0x01000001) + le(256 * 1024) + le(payload.size) + le(sum) + le(cnxn.inv()) + payload)
                    flush()
                }
                val inp = DataInputStream(s.getInputStream())
                val h = ByteArray(24)
                inp.readFully(h)
                val cmd = leInt(h, 0)
                val ascii = String(byteArrayOf(h[0], h[1], h[2], h[3]))
                val len = leInt(h, 12)
                val body = ByteArray(len.coerceIn(0, 4096)).also { if (it.isNotEmpty()) inp.readFully(it) }
                Evidence.log("adb-raw", "adbd replied: cmd=$ascii (0x${Integer.toHexString(cmd)}) arg0=0x${Integer.toHexString(leInt(h, 4))} arg1=${leInt(h, 8)} len=$len")
                Evidence.log("adb-raw", "banner: ${String(body).replace('\u0000', ' ').take(300)}")
            }
        } catch (e: Exception) {
            Evidence.log("adb-raw", "raw handshake failed after ${SystemClock.elapsedRealtime() - t0}ms: ${e.javaClass.name}: ${e.message}")
        }
    }
}
