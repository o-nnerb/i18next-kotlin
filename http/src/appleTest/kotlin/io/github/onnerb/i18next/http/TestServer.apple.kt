// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.posix.AF_INET
import platform.posix.POLLIN
import platform.posix.SOCK_STREAM
import platform.posix.accept
import platform.posix.bind
import platform.posix.getsockname
import platform.posix.listen
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recv
import platform.posix.send
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.usleep
import kotlin.native.concurrent.Future
import kotlin.native.concurrent.ObsoleteWorkersApi
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker

// 127.0.0.1 as the bytes of the address, in the little-endian integer that holds them.
private const val LOOPBACK = 0x0100007Fu

@OptIn(ExperimentalForeignApi::class, ObsoleteWorkersApi::class)
internal actual class TestServer {
    private class Answer(
        val status: Int,
        val body: String,
        val headers: Map<String, String>,
    )

    private val lock = NSRecursiveLock()
    private val answers = ArrayDeque<Answer>()
    private val requests = ArrayDeque<TestRequest>()
    private var received = 0
    private var isClosed = false

    private val listener = socket(AF_INET, SOCK_STREAM, 0)
    private val port: Int
    private val worker = Worker.start()
    private val serving: Future<Unit>

    init {
        check(listener >= 0) { "no socket" }
        port =
            memScoped {
                val address = alloc<sockaddr_in>()
                address.sin_family = AF_INET.convert()
                address.sin_addr.s_addr = LOOPBACK
                val length = alloc<UIntVar>()
                length.value = sizeOf<sockaddr_in>().convert()
                check(bind(listener, address.ptr.reinterpret(), length.value) == 0) { "bind failed" }
                check(listen(listener, 16) == 0) { "listen failed" }
                check(getsockname(listener, address.ptr.reinterpret(), length.ptr) == 0) { "no port" }
                // The port comes in network byte order.
                val raw = address.sin_port.toInt()
                ((raw and 0xFF) shl 8) or ((raw shr 8) and 0xFF)
            }
        serving = worker.execute(TransferMode.SAFE, { this }) { it.serve() }
    }

    actual fun url(path: String): String = "http://127.0.0.1:$port$path"

    actual fun answer(
        status: Int,
        body: String,
        headers: Map<String, String>,
    ) {
        locked { answers.addLast(Answer(status, body, headers)) }
    }

    actual fun takeRequest(): TestRequest {
        repeat(1_000) {
            locked { requests.removeFirstOrNull() }?.let { return it }
            usleep(10_000u)
        }
        error("no request")
    }

    actual val requestCount: Int
        get() = locked { received }

    actual fun close() {
        if (locked { isClosed.also { isClosed = true } }) return
        // Only the server thread closes the socket, once it has left it. Closed from here, its number could go to the
        // next server while the thread was still about to `accept` on it, and answer that server's requests.
        serving.result
        worker.requestTermination()
    }

    /** Waits until [descriptor] has something to read; false once the server is closed. */
    private fun readable(descriptor: Int): Boolean =
        memScoped {
            val waiting = alloc<pollfd>()
            waiting.fd = descriptor
            waiting.events = POLLIN.convert()
            while (!locked { isClosed }) {
                if (poll(waiting.ptr, 1u, 10) > 0) return true
            }
            false
        }

    private fun serve() {
        while (readable(listener)) {
            val connection = accept(listener, null, null)
            if (connection < 0) continue
            val request = read(connection)
            if (request != null) {
                val answer =
                    locked {
                        received++
                        requests.addLast(request)
                        answers.removeFirstOrNull()
                    }
                write(connection, answer ?: Answer(500, "", emptyMap()))
            }
            platform.posix.close(connection)
        }
        platform.posix.close(listener)
    }

    private fun read(connection: Int): TestRequest? {
        var bytes = ByteArray(0)
        val chunk = ByteArray(4096)
        while (true) {
            val text = bytes.decodeToString()
            val end = text.indexOf("\r\n\r\n")
            if (end >= 0) {
                val lines = text.substring(0, end).split("\r\n")
                val headers =
                    lines.drop(1).associate {
                        it.substringBefore(':').lowercase() to it.substringAfter(':').trim()
                    }
                val body = text.substring(end + 4)
                if (body.encodeToByteArray().size >= (headers["content-length"]?.toInt() ?: 0)) {
                    val (method, target) = lines.first().split(' ')
                    return TestRequest(method, target, headers, body)
                }
            }
            if (!readable(connection)) return null
            val count = chunk.usePinned { recv(connection, it.addressOf(0), chunk.size.convert(), 0) }.toInt()
            if (count <= 0) return null
            bytes += chunk.copyOf(count)
        }
    }

    private fun write(
        connection: Int,
        answer: Answer,
    ) {
        val body = answer.body.encodeToByteArray()
        val head =
            buildString {
                append("HTTP/1.1 ${answer.status} Status\r\n")
                answer.headers.forEach { (name, value) -> append("$name: $value\r\n") }
                if (answer.status != 304) append("Content-Length: ${body.size}\r\n")
                append("Connection: close\r\n\r\n")
            }
        val response = head.encodeToByteArray() + body
        response.usePinned { send(connection, it.addressOf(0), response.size.convert(), 0) }
    }

    private fun <T> locked(block: () -> T): T {
        lock.lock()
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }
}

internal actual fun temporaryDirectory(): String = NSTemporaryDirectory() + NSUUID().UUIDString
