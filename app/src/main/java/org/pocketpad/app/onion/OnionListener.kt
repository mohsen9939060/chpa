package org.pocketpad.app.onion

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local listener that Tor forwards connections to. It only listens on 127.0.0.1, so nothing but the
 * Tor process on this phone can reach it. In step 3b it only answers the PING test; it never reads more
 * than one short line, times out quickly and handles a few connections at a time.
 */
class OnionListener(private val executor: Executor) {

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
                    handle(socket)
                } finally {
                    active.decrementAndGet()
                    closeQuietly(socket)
                }
            }
        }
    }

    private fun handle(socket: Socket) {
        try {
            socket.soTimeout = READ_TIMEOUT_MS
            val line = BoundedLineReader.readLine(socket.getInputStream(), SelfTestProtocol.MAX_LINE) ?: return
            val reply = SelfTestProtocol.replyFor(line) ?: return
            socket.getOutputStream().apply {
                write(reply.toByteArray(Charsets.UTF_8))
                flush()
            }
        } catch (e: IOException) {
            // A broken or slow connection: just drop it.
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
        const val READ_TIMEOUT_MS = 5_000
    }
}
