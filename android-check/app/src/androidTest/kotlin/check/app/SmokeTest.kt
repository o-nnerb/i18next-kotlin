// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package check.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @Test
    fun translatesInAShrunkApp() {
        assertEquals(
            listOf("1 artículo", "3 artículos", "1000000 de artículos", "Hola, Ana :)", "he-IL"),
            Smoke.translate(),
        )
    }

    @Test
    fun formatsIcuMessagesInAShrunkApp() {
        val numbers = listOf("1,500 files", "€1,234.50", "25%", "USD 1,234.50")
        val dates = listOf("November 14, 2023", "11/14/2023", "12:30", "November")
        assertEquals(numbers + dates, Smoke.formatMessages())
    }

    @Test
    fun formatsWithTheLocaleDataOfAndroid() {
        assertEquals(
            listOf(
                "1,234.6",
                "€1,234.56",
                "123,456%",
                "November 14, 2023",
                "November 14, 2023",
                "22:13",
                "in 1,234.56 days",
                "Ana and Bia",
            ),
            Smoke.format(),
        )
    }

    @Test
    fun loadsOverHttpAndKeepsACopy() {
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        // Answers every request with the same bundle, which has to be revalidated each time.
        val serving =
            thread {
                while (!server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    socket.use {
                        val reader = it.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) continue
                        val body = """{"k":"do servidor"}"""
                        val head = "HTTP/1.1 200 OK\r\nCache-Control: max-age=0\r\nConnection: close\r\n"
                        val length = "Content-Length: ${body.toByteArray().size}\r\n\r\n"
                        it.getOutputStream().write((head + length + body).toByteArray())
                    }
                }
            }
        val cache = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "i18n")
        cache.deleteRecursively()

        val result =
            Smoke.load("http://127.0.0.1:${server.localPort}", cache) {
                server.close()
                serving.join()
            }

        assertEquals(listOf("do servidor", "do servidor", "true"), result)
    }

    @Test
    fun detectsTheSystemLanguage() {
        assertTrue(Smoke.systemLanguage().single().isNotEmpty())
    }
}
