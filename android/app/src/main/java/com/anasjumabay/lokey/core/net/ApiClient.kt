package com.anasjumabay.lokey.core.net

import com.anasjumabay.lokey.core.api.APIError
import com.anasjumabay.lokey.core.api.APIErrorEnvelope
import com.anasjumabay.lokey.core.api.LKJson
import com.anasjumabay.lokey.core.api.RefreshRequest
import com.anasjumabay.lokey.core.api.SessionDTO
import com.anasjumabay.lokey.core.secure.SecureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.Sink
import okio.buffer
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** HTTP-клиент loKEY (аналог iOS LiveHTTP): Bearer, один refresh при 401, один повтор при сбое сети. */
class ApiClient(
    baseUrl: String,
    private val store: SecureStore,
    client: OkHttpClient? = null,
) {
    private val base = baseUrl.trimEnd('/')
    private val http: OkHttpClient = client ?: OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS).build()

    private val sessionLock = Any()
    private var session: SessionDTO? = null
    private var loaded = false
    private val refreshLock = Mutex()

    // region Сессия
    fun currentSession(): SessionDTO? = synchronized(sessionLock) {
        if (!loaded) {
            loaded = true
            session = store.read(SESSION_KEY)?.let { runCatching { LKJson.decodeFromString(SessionDTO.serializer(), String(it)) }.getOrNull() }
        }
        session
    }

    fun setSession(s: SessionDTO?) = synchronized(sessionLock) {
        loaded = true
        session = s
        if (s != null) store.write(SESSION_KEY, LKJson.encodeToString(SessionDTO.serializer(), s).toByteArray()) else store.delete(SESSION_KEY)
    }

    /** Single-flight: параллельные 401 приводят к одному обновлению; остальные берут уже свежий токен. */
    private suspend fun refreshSession(staleToken: String?): SessionDTO = refreshLock.withLock {
        val cur = currentSession()
        if (cur != null && staleToken != null && cur.accessToken != staleToken) return cur
        val rt = cur?.refreshToken ?: throw APIError.Unauthorized
        try {
            val data = raw(
                "POST", "/v1/auth/refresh", body = LKJson.encodeToString(RefreshRequest.serializer(), RefreshRequest(rt)).toByteArray(),
                contentType = JSON, auth = false, retry = false,
            )
            val s = decode(SessionDTO.serializer(), data)
            setSession(s)
            s
        } catch (e: APIError) {
            // Сессию стираем только когда сервер ОТКАЗАЛ. Сбой сети и 5xx не должны разлогинивать.
            when (e) {
                APIError.Unauthorized, APIError.Forbidden, APIError.MfaInvalid -> { setSession(null); throw APIError.Unauthorized }
                else -> throw e
            }
        }
    }

    /** restoreSession: expires_at > now -> как есть; иначе refresh. Сеть недоступна — остаёмся в аккаунте. */
    suspend fun restoreSession(): SessionDTO? {
        val s = currentSession() ?: return null
        if (s.expiresAt.isAfter(java.time.Instant.now())) return s
        return try {
            refreshLock.withLock {
                val cur = currentSession() ?: return null
                if (cur.accessToken != s.accessToken) return cur
                val data = raw(
                    "POST", "/v1/auth/refresh", body = LKJson.encodeToString(RefreshRequest.serializer(), RefreshRequest(cur.refreshToken)).toByteArray(),
                    contentType = JSON, auth = false, retry = false,
                )
                val n = runCatching { decode(SessionDTO.serializer(), data) }.getOrNull() ?: return cur
                setSession(n)
                n
            }
        } catch (e: APIError) {
            when (e) {
                APIError.Unauthorized, APIError.Forbidden, APIError.MfaInvalid -> { setSession(null); null }
                else -> s
            }
        }
    }
    // endregion

    // region Запросы
    fun <T> decode(ser: KSerializer<T>, data: ByteArray): T =
        try { LKJson.decodeFromString(ser, String(data, Charsets.UTF_8)) } catch (e: Exception) { throw APIError.Server("Некорректный ответ сервера") }

    suspend fun raw(
        method: String, path: String, query: Map<String, String> = emptyMap(), body: ByteArray? = null,
        contentType: String? = null, headers: Map<String, String> = emptyMap(), auth: Boolean = true, retry: Boolean = true,
        progress: ((Double) -> Unit)? = null,
    ): ByteArray {
        val urlBuilder = (base + path).toHttpUrl().newBuilder()
        query.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
        val url = urlBuilder.build()

        var token: String? = null
        if (auth) {
            token = currentSession()?.accessToken ?: throw APIError.Unauthorized
        }

        fun build(tok: String?): Request {
            val rb = Request.Builder().url(url)
                .header("Accept", if (path.endsWith("/blob")) "application/octet-stream" else "application/json")
            headers.forEach { (k, v) -> rb.header(k, v) }
            if (tok != null) rb.header("Authorization", "Bearer $tok")
            val mt = contentType?.toMediaTypeOrNull()
            val reqBody: RequestBody? = when {
                body == null -> if (method == "GET" || method == "HEAD") null else ByteArray(0).toRequestBody(null)
                progress != null && method == "PUT" -> ProgressBody(body, mt, progress)
                else -> body.toRequestBody(mt)
            }
            return rb.method(method, reqBody).build()
        }

        val resp: Response
        val bytes: ByteArray
        try {
            val first = try {
                execute(build(token))
            } catch (e: IOException) {
                // Соединение из пула могло умереть в простое: один раз повторяем, но только идемпотентные методы (POST — никогда).
                if (method != "GET" && method != "PUT" && method != "DELETE") throw e
                execute(build(token))
            }
            resp = first.first; bytes = first.second
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw APIError.Network
        }

        val code = resp.code
        if (code in 200..299) return bytes
        if (code == 401 && auth && retry && envelope(bytes)?.code != "mfa_invalid") {
            refreshSession(token)
            return raw(method, path, query, body, contentType, headers, auth, false, progress)
        }
        envelope(bytes)?.let { throw APIError.from(it) }
        when (code) {
            429 -> throw APIError.RateLimited(resp.header("Retry-After")?.toIntOrNull() ?: 60)
            else -> throw APIError.fromStatus(code)
        }
    }

    private fun envelope(data: ByteArray): APIErrorEnvelope? =
        if (data.isEmpty()) null else runCatching { LKJson.decodeFromString(APIErrorEnvelope.serializer(), String(data, Charsets.UTF_8)) }.getOrNull()

    private suspend fun execute(request: Request): Pair<Response, ByteArray> = suspendCancellableCoroutine { cont ->
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val b = response.use { it.body?.bytes() ?: ByteArray(0) }
                    if (cont.isActive) cont.resume(response to b)
                } catch (e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }
        })
    }

    suspend fun <B, R> json(
        method: String, path: String, bodySer: KSerializer<B>, body: B, respSer: KSerializer<R>,
        auth: Boolean = true, headers: Map<String, String> = emptyMap(), codec: Json = LKJson,
    ): R {
        val d = raw(method, path, body = codec.encodeToString(bodySer, body).toByteArray(), contentType = JSON, headers = headers, auth = auth)
        return decode(respSer, d)
    }

    suspend fun <B> sendJson(
        method: String, path: String, bodySer: KSerializer<B>, body: B, auth: Boolean = true,
        headers: Map<String, String> = emptyMap(), codec: Json = LKJson,
    ): ByteArray = raw(method, path, body = codec.encodeToString(bodySer, body).toByteArray(), contentType = JSON, headers = headers, auth = auth)

    suspend fun <R> get(path: String, respSer: KSerializer<R>, query: Map<String, String> = emptyMap()): R =
        decode(respSer, raw("GET", path, query = query))
    // endregion

    private class ProgressBody(private val data: ByteArray, private val type: okhttp3.MediaType?, private val cb: (Double) -> Unit) : RequestBody() {
        override fun contentType() = type
        override fun contentLength() = data.size.toLong()
        override fun writeTo(sink: BufferedSink) {
            val total = data.size.toDouble()
            var sent = 0L
            val counting = object : ForwardingSink(sink as Sink) {
                override fun write(source: Buffer, byteCount: Long) {
                    super.write(source, byteCount)
                    sent += byteCount
                    if (total > 0) cb(minOf(1.0, sent / total))
                }
            }.buffer()
            counting.write(data)
            counting.flush()
        }
    }

    companion object {
        const val SESSION_KEY = "session"
        const val JSON = "application/json"
    }
}
