package com.swiftshelf.data.network

import com.swiftshelf.BuildConfig
import okhttp3.Interceptor
import okhttp3.OkHttpClient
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
    private var apiToken: String? = null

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

    fun initialize(baseUrl: String, token: String, autoDefaultLocalPort: Boolean = false) {
        val cleanToken = token.trim()
        apiToken = cleanToken
        val retrofitBaseUrl = ensureTrailingSlash(baseUrl, autoDefaultLocalPort)

        val authInterceptor = Interceptor { chain ->
            val original = chain.request()
            val request = original.newBuilder()
                .header("Authorization", "Bearer $cleanToken")
                .method(original.method, original.body)
                .build()
            chain.proceed(request)
        }

        val client = baseClientBuilder()
            .addInterceptor(authInterceptor)
            .addInterceptor(createLoggingInterceptor())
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
        apiToken = null
    }

    fun isInitialized(): Boolean = retrofit != null
}
