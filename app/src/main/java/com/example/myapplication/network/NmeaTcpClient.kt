package com.example.myapplication.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/** Closing the socket on cancellation unblocks readLine even when the gateway is silent. */
class NmeaTcpClient(private val host: String, private val port: Int = 1457) {
    fun receive(onConnected: suspend () -> Unit = {}): Flow<String> = callbackFlow {
        val socket = Socket()
        val readerJob = launch(Dispatchers.IO) {
            try {
                socket.connect(InetSocketAddress(host, port), 5000)
                withContext(Dispatchers.Main) { onConnected() }
                val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                while (!socket.isClosed) {
                    // No read timeout: a fragmented RAW line must survive pauses between packets.
                    // awaitClose closes this socket immediately when the flow is cancelled.
                    val line = reader.readLine()
                    if (line == null) break
                    if (line.isNotBlank()) send(line.trim())
                }
                close()
            } catch (e: Exception) { close(e) }
            finally { socket.close() }
        }
        awaitClose { socket.close(); readerJob.cancel() }
    }
}
