package io.legado.app.help.http

import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class DecompressInterceptorTest {
    @Test
    fun uncompressedResponsePassesThroughWithoutOkHttpFiveEmptyField() {
        val response = response("仙逆 search results".toResponseBody(TEXT_MEDIA_TYPE))

        assertSame(response, decompressResponse(response))
    }

    @Test
    fun zeroLengthEncodedResponsePassesThroughWithoutTryingToDecompress() {
        val response = response(byteArrayOf().toResponseBody(TEXT_MEDIA_TYPE), "gzip")

        assertSame(response, decompressResponse(response))
        assertEquals("gzip", response.header("Content-Encoding"))
    }

    @Test
    fun gzipResponseIsDecodedAndEncodingHeadersAreRemoved() {
        val expected = "仙逆 search results"
        val compressed = ByteArrayOutputStream().use { output ->
            GZIPOutputStream(output).use { it.write(expected.toByteArray(Charsets.UTF_8)) }
            output.toByteArray()
        }
        val response = response(compressed.toResponseBody(TEXT_MEDIA_TYPE), "gzip")

        val decompressed = decompressResponse(response)
        assertEquals(expected, decompressed.body.string())
        assertNull(decompressed.header("Content-Encoding"))
        assertNull(decompressed.header("Content-Length"))
    }

    private fun response(body: ResponseBody, contentEncoding: String? = null): Response =
        Response.Builder()
            .request(Request.Builder().url("https://example.test/search").build())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .apply { contentEncoding?.let { header("Content-Encoding", it) } }
            .body(body)
            .build()

    private companion object {
        val TEXT_MEDIA_TYPE = "text/plain; charset=utf-8".toMediaType()
    }
}
