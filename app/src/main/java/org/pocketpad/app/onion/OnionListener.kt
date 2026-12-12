package org.pocketpad.app.onion

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local listener that Tor forwards connections to. It only listens on 127.0.0.1, so nothing but the Tor
 * process on this phone can reach it. Each connection is handed to [handler] on a background thread; at most
 * [MAX_ACTIVE] connections are served at the same time and the others are closed at once.
 */
class OnionListener(private val executor: Executor, private val handler: (Socket) -> Unit) {

    private val server = ServerSocket(0, BACKLOG, InetAddress.getByName("127.0.0.1"))
    private val active = AtomicInteger(0)

    @Volatile
    private var running = true

    val port: Int get() = server.localPort

    fun start() {
        executor.execute { acceptLoop() }
    }

    fun close() {
        running = false
        try {
            server.close()
        } catch (e: IOException) {
            // Already closed.
        }
    }

    private fun acceptLoop() {
        while (running) {
            val socket = try {
                server.accept()
            } catch (e: IOException) {
                return
            }
            if (active.incrementAndGet() > MAX_ACTIVE) {
                active.decrementAndGet()
                closeQuietly(socket)
                continue
            }
            executor.execute {
                try {
                    handler(socket)
                } catch (e: Exception) {
                    // Any error just ends this connection.
                } finally {
                    active.decrementAndGet()
                    closeQuietly(socket)
                }
            }
        }
    }

    private fun closeQuietly(socket: Socket) {
        try {
            socket.close()
        } catch (e: IOException) {
            // Nothing to do.
        }
    }

    private companion object {
        const val BACKLOG = 16
        const val MAX_ACTIVE = 8
    }
}
