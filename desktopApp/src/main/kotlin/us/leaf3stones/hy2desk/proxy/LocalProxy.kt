package us.leaf3stones.hy2desk.proxy

import us.leaf3stones.hy2desk.quiet
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * The loopback proxy users and system settings point at.
 *
 * It is a plain byte-counting TCP relay in front of the core's internal HTTP
 * and SOCKS5 listeners: HTTP proxies (including CONNECT) and SOCKS5 are both
 * unchanged by raw TCP forwarding, and the relay gets exact upload/download
 * byte counters for the live-traffic display. SOCKS5 UDP associate bypasses
 * this relay (the core answers with its own address), so UDP is not counted.
 */
class LocalProxy {
    private val tx = AtomicLong()
    private val rx = AtomicLong()

    @Volatile
    private var httpServer: ServerSocket? = null

    @Volatile
    private var socksServer: ServerSocket? = null

    private val clients: MutableSet<Socket> = Collections.synchronizedSet(HashSet())
    private var pool: java.util.concurrent.ExecutorService = newPool()

    private fun newPool() = Executors.newCachedThreadPool { r ->
        Thread(r, "hy2desk-relay").apply { isDaemon = true }
    }

    var httpPort: Int = 0
        private set
    var socksPort: Int = 0
        private set

    val isRunning: Boolean get() = httpServer?.isClosed == false

    /**
     * Bind the public ports and start relaying to the core's internal listeners.
     * Ports prefer the given values, then the next free ones.
     */
    fun start(
        preferredHttp: Int,
        preferredSocks: Int,
        coreHttpPort: Int,
        coreSocksPort: Int,
    ): Boolean {
        stop()
        val h = bindPreferred(preferredHttp) ?: return false
        val s = try {
            bindPreferred(preferredSocks)
        } catch (_: Exception) {
            quiet { h.close() }
            return false
        } ?: run {
            quiet { h.close() }
            return false
        }
        pool = newPool()
        httpServer = h
        socksServer = s
        httpPort = h.localPort
        socksPort = s.localPort
        tx.set(0)
        rx.set(0)
        acceptLoop(h, coreHttpPort, "http")
        acceptLoop(s, coreSocksPort, "socks")
        return true
    }

    private fun bindPreferred(preferred: Int): ServerSocket? {
        for (port in preferred until preferred + 25) {
            try {
                val socket = ServerSocket()
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(LOOPBACK, port))
                return socket
            } catch (_: IOException) {
            }
        }
        return try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(LOOPBACK, 0))
            socket
        } catch (_: IOException) {
            null
        }
    }

    private fun acceptLoop(server: ServerSocket, corePort: Int, label: String) {
        pool.execute {
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                clients += client
                pool.execute {
                    try {
                        relay(client, corePort)
                    } catch (_: Exception) {
                        // A dead client or core connection just ends this one relay.
                    } finally {
                        clients -= client
                        quiet { client.close() }
                    }
                }
            }
        }
    }

    private fun relay(client: Socket, corePort: Int) {
        val upstream = Socket()
        upstream.tcpNoDelay = true
        client.tcpNoDelay = true
        upstream.connect(InetSocketAddress(LOOPBACK, corePort), 5_000)
        clients += upstream
        try {
            val up = pool.submit { pump(client.getInputStream(), upstream.getOutputStream(), true) }
            val down = pool.submit { pump(upstream.getInputStream(), client.getOutputStream(), false) }
            // When either direction finishes, tear both sockets down so the
            // other pump unblocks; half-close would leak threads on a dead peer.
            pool.execute {
                try {
                    up.get()
                } catch (_: Exception) {
                }
                quiet { client.close() }
                quiet { upstream.close() }
            }
            try {
                down.get()
            } catch (_: Exception) {
            } finally {
                quiet { client.close() }
                quiet { upstream.close() }
            }
        } finally {
            clients -= upstream
            quiet { upstream.close() }
        }
    }

    private fun pump(input: InputStream, output: OutputStream, upload: Boolean) {
        val buffer = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                output.write(buffer, 0, n)
                output.flush()
                if (upload) tx.addAndGet(n.toLong()) else rx.addAndGet(n.toLong())
            }
        } catch (_: Exception) {
        }
    }

    /** Totals since the current session started. */
    fun totals(): Pair<Long, Long> = tx.get() to rx.get()

    fun stop() {
        httpServer?.let { server -> quiet { server.close() } }
        socksServer?.let { server -> quiet { server.close() } }
        httpServer = null
        socksServer = null
        synchronized(clients) {
            clients.forEach { socket -> quiet { socket.close() } }
            clients.clear()
        }
        pool.shutdownNow()
        try {
            pool.awaitTermination(500, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
    }

    companion object {
        private const val LOOPBACK = "127.0.0.1"
    }
}
