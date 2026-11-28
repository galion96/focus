package com.fokus.os

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Lokalni "VPN" koji hvata samo DNS upite (ništa drugo ne prolazi kroz njega).
 * Zabranjene domene dobiju NXDOMAIN, ostalo se prosljeđuje na 1.1.1.1 / 9.9.9.9.
 */
class DnsVpnService : VpnService() {
    companion object {
        const val ACTION_STOP = "com.fokus.os.STOP_VPN"
        private const val TAG = "FokusDns"
        private const val FAKE_DNS = "10.111.222.2"
        private val UPSTREAM = listOf("1.1.1.1", "9.9.9.9")
        private val UPSTREAM_FAMILY = listOf("1.1.1.3", "1.0.0.3")
    }

    private var iface: ParcelFileDescriptor? = null
    private var out: FileOutputStream? = null
    private var worker: Thread? = null
    private var pool: ExecutorService? = null

    // nove instalirane aplikacije odmah sakrij (ako nisu na listi)
    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { Thread { Policy.apply(applicationContext) }.start() }
    }

    override fun onCreate() {
        super.onCreate()
        val f = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        registerReceiver(pkgReceiver, f)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Store.get(this).dnsFilter) {
            shutdown(); stopSelf(); return START_NOT_STICKY
        }
        if (iface == null) start()
        return START_STICKY
    }

    private fun start() {
        val pfd = try {
            Builder()
                .setSession("Focus filter")
                .addAddress("10.111.222.1", 32)
                .addDnsServer(FAKE_DNS)
                .addRoute(FAKE_DNS, 32)
                .setBlocking(true)
                .establish()
        } catch (e: Exception) { Log.w(TAG, "establish", e); null } ?: return
        iface = pfd
        out = FileOutputStream(pfd.fileDescriptor)
        pool = Executors.newFixedThreadPool(4)
        worker = Thread({ loop(pfd) }, "fokus-dns").also { it.start() }
    }

    private fun loop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val buf = ByteArray(32767)
        while (!Thread.currentThread().isInterrupted) {
            val n = try { input.read(buf) } catch (e: Exception) { break }
            if (n > 0) try { handle(buf.copyOf(n)) } catch (e: Exception) { Log.w(TAG, "pkt", e) }
        }
    }

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xff) shl 8) or (b[i + 1].toInt() and 0xff)

    private fun handle(p: ByteArray) {
        if (p.size < 28 || (p[0].toInt() shr 4) != 4 || p[9].toInt() != 17) return
        val ihl = (p[0].toInt() and 0xF) * 4
        if (p.size < ihl + 8 || u16(p, ihl + 2) != 53) return
        val srcPort = u16(p, ihl)
        val end = minOf(p.size, ihl + u16(p, ihl + 4))
        val start = ihl + 8
        if (end <= start + 12) return
        val query = p.copyOfRange(start, end)
        val client = p.copyOfRange(12, 16)
        val server = p.copyOfRange(16, 20)

        val name = qname(query)
        if (name != null && Rules.dnsBlocked(Store.get(this), name)) {
            Log.i(TAG, "blokirano: $name")
            reply(server, client, srcPort, nxdomain(query))
            return
        }
        pool?.execute { forward(query)?.let { reply(server, client, srcPort, it) } }
    }

    private fun qname(q: ByteArray): String? {
        var i = 12
        val sb = StringBuilder()
        while (i < q.size) {
            val len = q[i].toInt() and 0xff
            if (len == 0) break
            if (len and 0xC0 != 0) return null
            i++
            if (i + len > q.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(q, i, len, Charsets.US_ASCII))
            i += len
        }
        return sb.toString().lowercase()
    }

    private fun nxdomain(q: ByteArray): ByteArray {
        val r = q.copyOf()
        r[2] = (r[2].toInt() or 0x80).toByte()   // QR = odgovor
        r[3] = 0x83.toByte()                      // RA + NXDOMAIN
        for (k in 6..9) r[k] = 0                  // ANCOUNT, NSCOUNT = 0
        return r
    }

    private fun forward(q: ByteArray): ByteArray? {
        for (up in if (Rules.familyDns(Store.get(this))) UPSTREAM_FAMILY else UPSTREAM) {
            try {
                DatagramSocket().use { s ->
                    protect(s)
                    s.soTimeout = 4000
                    s.send(DatagramPacket(q, q.size, InetAddress.getByName(up), 53))
                    val r = ByteArray(4096)
                    val dp = DatagramPacket(r, r.size)
                    s.receive(dp)
                    return r.copyOf(dp.length)
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun reply(src: ByteArray, dst: ByteArray, dstPort: Int, payload: ByteArray) {
        val total = 28 + payload.size
        val pk = ByteArray(total)
        pk[0] = 0x45
        pk[2] = (total shr 8).toByte(); pk[3] = total.toByte()
        pk[8] = 64; pk[9] = 17
        System.arraycopy(src, 0, pk, 12, 4)
        System.arraycopy(dst, 0, pk, 16, 4)
        var sum = 0
        for (i in 0 until 20 step 2) sum += u16(pk, i)
        while (sum shr 16 != 0) sum = (sum and 0xffff) + (sum shr 16)
        val cs = sum.inv() and 0xffff
        pk[10] = (cs shr 8).toByte(); pk[11] = cs.toByte()
        pk[20] = 0; pk[21] = 53
        pk[22] = (dstPort shr 8).toByte(); pk[23] = dstPort.toByte()
        val ulen = 8 + payload.size
        pk[24] = (ulen shr 8).toByte(); pk[25] = ulen.toByte()
        System.arraycopy(payload, 0, pk, 28, payload.size)
        synchronized(this) { try { out?.write(pk) } catch (_: Exception) {} }
    }

    private fun shutdown() {
        worker?.interrupt(); worker = null
        pool?.shutdownNow(); pool = null
        try { iface?.close() } catch (_: Exception) {}
        iface = null; out = null
    }

    override fun onRevoke() { shutdown(); super.onRevoke() }

    override fun onDestroy() {
        try { unregisterReceiver(pkgReceiver) } catch (_: Exception) {}
        shutdown(); super.onDestroy()
    }
}
