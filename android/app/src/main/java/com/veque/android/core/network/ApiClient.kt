package com.veque.android.core.network

import com.veque.android.core.session.SessionStore
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.IOException
import java.net.URI

@Serializable
data class HealthResponse(val status: String, val database: String)

class ApiClient(
    private val client: HttpClient,
    private val session: SessionStore,
    baseUrl: String,
) {
    private val baseUrl = baseUrl.trimEnd('/')
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    init {
        val uri = URI(this.baseUrl)
        require(uri.scheme in setOf("https", "http") && uri.host != null && uri.userInfo == null)
        require(uri.query == null && uri.fragment == null && uri.path.isNullOrEmpty())
    }

    suspend fun health(): ApiResult<HealthResponse> =
        get("/health", authenticated = false)

    suspend inline fun <reified T> get(
        path: String,
        queryParams: Map<String, String> = emptyMap(),
        authenticated: Boolean = true,
    ): ApiResult<T> = decodeResult(
        request(HttpMethod.Get, path, authenticated = authenticated, queryParams = queryParams)
    )

    suspend inline fun <reified T> post(
        path: String,
        payload: JsonElement? = null,
        authenticated: Boolean = true,
        operationKey: String? = null,
    ): ApiResult<T> = decodeResult(
        request(HttpMethod.Post, path, authenticated = authenticated, payload = payload, operationKey = operationKey)
    )

    suspend inline fun <reified T> patch(
        path: String,
        payload: JsonElement,
        authenticated: Boolean = true,
        operationKey: String? = null,
    ): ApiResult<T> = decodeResult(
        request(HttpMethod.Patch, path, authenticated = authenticated, payload = payload, operationKey = operationKey)
    )

    suspend inline fun <reified T> put(
        path: String,
        payload: JsonElement,
        authenticated: Boolean = true,
        operationKey: String? = null,
    ): ApiResult<T> = decodeResult(
        request(HttpMethod.Put, path, authenticated = authenticated, payload = payload, operationKey = operationKey)
    )

    @PublishedApi
    internal inline fun <reified T> decodeResult(result: ApiResult<String>): ApiResult<T> = when (result) {
        is ApiResult.Success -> try {
            ApiResult.Success(json.decodeFromString<T>(result.data))
        } catch (_: Exception) {
            ApiResult.Failure(AppError.ServerFailure("Phản hồi máy chủ không đúng định dạng."))
        }
        is ApiResult.Failure -> result
        ApiResult.StaleSession -> ApiResult.StaleSession
    }

    /** Relative API paths only; redirects are disabled in the supplied HttpClient. */
    suspend fun request(
        method: HttpMethod,
        path: String,
        authenticated: Boolean = true,
        payload: JsonElement? = null,
        operationKey: String? = null,
        queryParams: Map<String, String> = emptyMap(),
    ): ApiResult<String> {
        require(path.startsWith('/') && !path.startsWith("//") && !path.contains(":") && !path.contains(".."))
        val captured = session.capture()
        if (authenticated && captured.accessToken == null) return ApiResult.Failure(AppError.Unauthorized("Vui lòng đăng nhập."))
        return try {
            val response = client.request(baseUrl + path) {
                this.method = method
                queryParams.forEach { (key, value) -> parameter(key, value) }
                if (authenticated) bearerAuth(captured.accessToken!!)
                operationKey?.let { header("Idempotency-Key", it) }
                if (payload != null) {
                    contentType(ContentType.Application.Json)
                    setBody(payload.toString())
                }
            }
            val text = response.bodyAsText()
            if (!session.isCurrent(captured.stamp)) return ApiResult.StaleSession
            if (response.status.value in 200..299) ApiResult.Success(text)
            else {
                val envelope = runCatching { json.decodeFromString<ErrorEnvelope>(text) }.getOrNull()
                ApiResult.Failure(mapError(response.status.value, envelope))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: HttpRequestTimeoutException) {
            if (!session.isCurrent(captured.stamp)) ApiResult.StaleSession
            else ApiResult.Failure(AppError.Connectivity("Hết thời gian chờ phản hồi. Nếu đã gửi thao tác, cần tra lại kết quả trước khi gửi lại."))
        } catch (_: IOException) {
            if (!session.isCurrent(captured.stamp)) ApiResult.StaleSession
            else ApiResult.Failure(AppError.Connectivity("Không kết nối được máy chủ. Kiểm tra mạng và thử lại."))
        } catch (_: Exception) {
            if (!session.isCurrent(captured.stamp)) ApiResult.StaleSession
            else ApiResult.Failure(AppError.ServerFailure("Không đọc được phản hồi máy chủ."))
        }
    }
}
