package dev.gpsmock.watch

import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * A tiny HTTP server on the phone's loopback. The Zepp app on the same phone runs the watch app's
 * side-service, which fetches `/state` and `/map` from here and passes them to the watch over Bluetooth.
 * Only this phone can reach it.
 */
object WatchServer {
    const val PORT = 8765
    private const val TAG = "WatchServer"
    private var server: ServerSocket? = null

    /** Number of requests answered, shown in the app so the connection can be checked. */
    @Volatile var served = 0
        private set
    @Volatile var lastRequestAt = 0L
        private set

    @Synchronized
    fun start() {
        if (server != null) return
        val socket = try {
            ServerSocket(PORT, 8, InetAddress.getByName("127.0.0.1"))
        } catch (e: Exception) {
            Log.e(TAG, "Cannot listen on $PORT", e)
            return
        }
        server = socket
        thread(name = "watch-server", isDaemon = true) {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (e: Exception) { break }
                thread(name = "watch-client", isDaemon = true) { handle(client) }
            }
        }
    }

    private fun handle(client: Socket) { client.use {
        try {
            client.soTimeout = 5_000
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            val line = reader.readLine() ?: return@use
            // The headers are of no interest, but must be read off before answering.
            while (reader.readLine()?.isNotEmpty() == true) { /* skip */ }
            val path = line.split(' ').getOrNull(1)?.substringBefore('?').orEmpty()
            val (code, body) = when (path) {
                "/state" -> 200 to WatchFeed.stateJson()
                "/map" -> 200 to WatchFeed.mapJson()
                "/ping" -> 200 to """{"ok":true}"""
                else -> 404 to """{"error":"not found"}"""
            }
            served++
            lastRequestAt = System.currentTimeMillis()
            val bytes = body.toByteArray(Charsets.UTF_8)
            val head = "HTTP/1.1 $code ${if (code == 200) "OK" else "Not Found"}\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Connection: close\r\n\r\n"
            client.getOutputStream().apply {
                write(head.toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Request failed", e)
        }
    } }
}
