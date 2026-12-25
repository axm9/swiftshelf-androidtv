package com.swiftshelf.data.network

import com.google.gson.Gson
import com.swiftshelf.BuildConfig
import com.swiftshelf.data.model.LoginResponse
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

object RetrofitClient {

    const val DEFAULT_ABS_PORT = 13378

    @Volatile
    private var retrofit: Retrofit? = null

    @Volatile
    private var authenticatedClient: OkHttpClient? = null

    @Volatile
    private var session: AuthSession? = null

    /**
     * Called (on an OkHttp worker thread) after Audiobookshelf rotated the tokens, so the caller can
     * persist them. Arguments: server base URL, the refresh token that was used, new access token,
     * new refresh token.
     */
    @Volatile
    var onTokensRefreshed: ((baseUrl: String, oldRefreshToken: String, newAccessToken: String, newRefreshToken: String) -> Unit)? = null

    private val gson = Gson()

    /**
     * Tokens for one server connection. Audiobookshelf 2.26+ (and 3.x, where the legacy token is gone)
     * issues a short-lived access token plus a rotating refresh token. API keys and pre-2.26 legacy
     * tokens have no refresh token and are used as-is.
     */
    private class AuthSession(
        val baseUrl: String,
        @Volatile var accessToken: String,
        @Volatile var refreshToken: String?
    ) {
        val lock = Any()
    }

    /**
     * Returns true when [host] refers to a local LAN IP, loopback address, or local hostname
     * (e.g. `192.168.x.x`, `10.x.x.x`, `172.16-31.x.x`, `localhost`, `*.local`, or single-label host).
     */
    fun isLocalHost(host: String): Boolean {
        val h = host.trim().lowercase().removeSurrounding("[", "]")
        if (h.isEmpty()) return false
        if (h == "localhost" || h == "::1") return true
        if (h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home") || h.endsWith(".internal")) {
            return true
        }

        // Check IPv4 private / loopback / link-local ranges
        val ipv4Parts = h.split('.')
        if (ipv4Parts.size == 4 && ipv4Parts.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }) {
            val a = ipv4Parts[0].toInt()
            val b = ipv4Parts[1].toInt()
            return a == 10 ||
                a == 127 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                (a == 169 && b == 254)
        }

        // Single-label hostnames without dots (e.g. "nas", "unraid", "audiobookshelf") are LAN hosts
        return !h.contains('.') && !h.contains(':')
    }

    /**
     * Normalize user-supplied host URL:
     * - trims leading/trailing whitespace
     * - handles case-insensitive http:// or https:// schemes (TV keyboards often auto-capitalize)
     * - for local hosts without an explicit scheme, defaults to http:// (otherwise https://)
     * - when [autoDefaultLocalPort] is true and a local HTTP host has no explicit port,
     *   appends Audiobookshelf's default port `:13378`
     * - strips trailing slashes for consistent path concatenation
     */
    fun normalizeHostUrl(rawHost: String, autoDefaultLocalPort: Boolean = true): String {
        val trimmed = rawHost.trim()
        if (trimmed.isEmpty()) return ""

        val explicitScheme: String?
        val remainder: String
        when {
            trimmed.startsWith("https://", ignoreCase = true) -> {
                explicitScheme = "https"
                remainder = trimmed.substring("https://".length)
            }

            trimmed.startsWith("http://", ignoreCase = true) -> {
                explicitScheme = "http"
                remainder = trimmed.substring("http://".length)
            }

            else -> {
                explicitScheme = null
                remainder = trimmed
            }
        }

        val slashIndex = remainder.indexOf('/')
        val authority = if (slashIndex >= 0) remainder.substring(0, slashIndex) else remainder
        val path = if (slashIndex >= 0) remainder.substring(slashIndex).trimEnd('/') else ""

        // Split host & optional explicit port (handling IPv6 bracket notation)
        val hasExplicitPort: Boolean
        val hostOnly: String
        if (authority.startsWith("[")) {
            val closeBracket = authority.indexOf(']')
            hostOnly = if (closeBracket > 0) authority.substring(0, closeBracket + 1) else authority
            hasExplicitPort = closeBracket > 0 && closeBracket + 1 < authority.length && authority[closeBracket + 1] == ':'
        } else {
            val colonIndex = authority.lastIndexOf(':')
            val potentialPort = if (colonIndex > 0) authority.substring(colonIndex + 1) else ""
            hasExplicitPort = colonIndex > 0 && potentialPort.isNotEmpty() && potentialPort.all { it.isDigit() }
            hostOnly = if (hasExplicitPort) authority.substring(0, colonIndex) else authority
        }

        val isLocal = isLocalHost(hostOnly)
        val scheme = explicitScheme ?: if (isLocal) "http" else "https"

        val finalAuthority = if (
            autoDefaultLocalPort &&
            isLocal &&
            scheme == "http" &&
            !hasExplicitPort &&
            hostOnly.isNotEmpty()
        ) {
            "$hostOnly:$DEFAULT_ABS_PORT"
        } else {
            authority
        }

        return "$scheme://$finalAuthority$path".trimEnd('/')
    }

    /**
     * Ensures baseUrl ends with `/` as required by Retrofit (including reverse-proxy subpaths).
     */
    fun ensureTrailingSlash(url: String, autoDefaultLocalPort: Boolean = true): String {
        val normalized = normalizeHostUrl(url, autoDefaultLocalPort)
        return if (normalized.isEmpty()) "" else "$normalized/"
    }

    private fun safeLogWarn(message: String) {
        try {
            android.util.Log.w("RetrofitClient", message)
        } catch (_: RuntimeException) {
            // Running in JVM unit test environment where android.util.Log is not available
        }
    }

    /**
     * Create an unsafe OkHttpClient that trusts all certificates.
     * WARNING: ONLY USED IN DEBUG BUILDS FOR SELF-SIGNED / EMULATOR DEV SERVERS!
     */
    private fun getUnsafeOkHttpClient(): OkHttpClient.Builder {
        val trustAllCerts = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        })

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, trustAllCerts, java.security.SecureRandom())

        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustAllCerts[0] as X509TrustManager)
            .hostnameVerifier { _, _ -> true }
    }

    private fun baseClientBuilder(): OkHttpClient.Builder {
        return if (BuildConfig.DEBUG) {
            safeLogWarn("DEBUG: Using permissive SSL client for self-signed dev servers")
            getUnsafeOkHttpClient()
        } else {
            OkHttpClient.Builder()
        }
    }

    private fun createLoggingInterceptor(): HttpLoggingInterceptor {
        return HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
            redactHeader("Authorization")
            redactHeader("Cookie")
        }
    }

    fun initialize(
        baseUrl: String,
        token: String,
        autoDefaultLocalPort: Boolean = false,
        refreshToken: String? = null
    ) {
        val cleanToken = token.trim()
        val retrofitBaseUrl = ensureTrailingSlash(baseUrl, autoDefaultLocalPort)
        val authSession = AuthSession(
            baseUrl = retrofitBaseUrl,
            accessToken = cleanToken,
            refreshToken = refreshToken?.trim()?.takeIf { it.isNotEmpty() }
        )
        session = authSession

        val authInterceptor = Interceptor { chain ->
            val original = chain.request()
            val request = original.newBuilder()
                .header("Authorization", "Bearer ${authSession.accessToken}")
                .method(original.method, original.body)
                .build()
            chain.proceed(request)
        }

        val client = baseClientBuilder()
            .addInterceptor(authInterceptor)
            .addInterceptor(createLoggingInterceptor())
            .authenticator(TokenRefreshAuthenticator(authSession))
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        authenticatedClient = client
        retrofit = Retrofit.Builder()
            .baseUrl(retrofitBaseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    /** Access token currently used by the active connection (may have been refreshed since login). */
    fun currentAccessToken(): String? = session?.accessToken

    /** Refresh token currently held by the active connection, if any. */
    fun currentRefreshToken(): String? = session?.refreshToken

    /**
     * On a 401, exchanges the refresh token for a new access token (POST /auth/refresh with
     * `x-refresh-token`) and retries the request once. Does nothing for API keys / legacy tokens.
     */
    private class TokenRefreshAuthenticator(private val authSession: AuthSession) : Authenticator {
        override fun authenticate(route: Route?, response: Response): Request? {
            // Only retry once per request chain.
            if (response.priorResponse != null) return null
            val sentToken = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim()
            val newToken = refreshAccessToken(authSession, sentToken) ?: return null
            return response.request.newBuilder()
                .header("Authorization", "Bearer $newToken")
                .build()
        }
    }

    private fun refreshAccessToken(authSession: AuthSession, failedToken: String?): String? {
        synchronized(authSession.lock) {
            // Another request already refreshed while we waited for the lock.
            if (failedToken != null && authSession.accessToken != failedToken) {
                return authSession.accessToken
            }
            val oldRefresh = authSession.refreshToken ?: return null

            return try {
                val refreshClient = baseClientBuilder()
                    .addInterceptor(createLoggingInterceptor().apply { redactHeader("x-refresh-token") })
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .build()
                val request = Request.Builder()
                    .url(authSession.baseUrl + "auth/refresh")
                    .header("x-refresh-token", oldRefresh)
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .build()
                refreshClient.newCall(request).execute().use { refreshResponse ->
                    if (!refreshResponse.isSuccessful) {
                        safeLogWarn("Token refresh failed: HTTP ${refreshResponse.code}")
                        // The refresh token is no longer valid; stop retrying with it.
                        if (refreshResponse.code == 401) authSession.refreshToken = null
                        return null
                    }
                    val body = refreshResponse.body?.string().orEmpty()
                    val user = gson.fromJson(body, LoginResponse::class.java)?.user
                    val newAccess = user?.bearerToken ?: return null
                    val newRefresh = user.refreshToken?.takeIf { it.isNotBlank() } ?: oldRefresh
                    authSession.accessToken = newAccess
                    authSession.refreshToken = newRefresh
                    if (session === authSession) {
                        try {
                            onTokensRefreshed?.invoke(authSession.baseUrl, oldRefresh, newAccess, newRefresh)
                        } catch (e: RuntimeException) {
                            safeLogWarn("Failed to persist refreshed tokens: ${e.message}")
                        }
                    }
                    newAccess
                }
            } catch (e: Exception) {
                safeLogWarn("Token refresh error: ${e.message}")
                null
            }
        }
    }

    /**
     * Create an unauthenticated API client for login requests.
     */
    fun createUnauthenticatedApi(baseUrl: String, autoDefaultLocalPort: Boolean = false): AudiobookshelfApi {
        val retrofitBaseUrl = ensureTrailingSlash(baseUrl, autoDefaultLocalPort)

        val client = baseClientBuilder()
            .addInterceptor(createLoggingInterceptor())
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(retrofitBaseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AudiobookshelfApi::class.java)
    }

    fun getApi(): AudiobookshelfApi {
        return retrofit?.create(AudiobookshelfApi::class.java)
            ?: throw IllegalStateException("RetrofitClient not initialized. Call initialize() first.")
    }

    fun getOkHttpClient(): OkHttpClient {
        return authenticatedClient ?: baseClientBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun reset() {
        retrofit = null
        authenticatedClient = null
        session = null
    }

    fun isInitialized(): Boolean = retrofit != null
}
