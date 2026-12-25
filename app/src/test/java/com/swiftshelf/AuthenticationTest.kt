package com.swiftshelf

import com.swiftshelf.data.model.LoginRequest
import com.swiftshelf.data.model.ProgressUpdateRequest
import com.swiftshelf.data.network.AudiobookshelfApi
import com.swiftshelf.data.network.RetrofitClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.net.HttpURLConnection

/**
 * Unit tests for authentication, URL normalization, and API endpoints using MockWebServer.
 */
class AuthenticationTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var api: AudiobookshelfApi

    @Before
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        RetrofitClient.reset()
    }

    @After
    fun tearDown() {
        RetrofitClient.reset()
        mockWebServer.shutdown()
    }

    @Test
    fun `normalizeHostUrl handles schemes, capitalization, whitespace, and trailing slashes`() {
        assertEquals("https://abs.example.com", RetrofitClient.normalizeHostUrl("  abs.example.com  "))
        assertEquals("http://192.168.1.10:13378", RetrofitClient.normalizeHostUrl("Http://192.168.1.10:13378/"))
        assertEquals("https://example.com/abs", RetrofitClient.normalizeHostUrl("HTTPS://example.com/abs///"))
        assertEquals("https://example.com/abs/", RetrofitClient.ensureTrailingSlash("https://example.com/abs"))
        assertEquals("", RetrofitClient.normalizeHostUrl("   "))
    }

    @Test
    fun `normalizeHostUrl appends default port 13378 for local connections unless overridden`() {
        // Local IPs & hostnames default to http://<host>:13378
        assertEquals("http://192.168.1.50:13378", RetrofitClient.normalizeHostUrl("192.168.1.50"))
        assertEquals("http://192.168.1.50:13378", RetrofitClient.normalizeHostUrl("http://192.168.1.50"))
        assertEquals("http://10.0.0.12:13378/abs", RetrofitClient.normalizeHostUrl("10.0.0.12/abs/"))
        assertEquals("http://172.16.0.5:13378", RetrofitClient.normalizeHostUrl("172.16.0.5"))
        assertEquals("http://localhost:13378", RetrofitClient.normalizeHostUrl("localhost"))
        assertEquals("http://homeserver.local:13378", RetrofitClient.normalizeHostUrl("homeserver.local"))
        assertEquals("http://unraid:13378", RetrofitClient.normalizeHostUrl("unraid"))

        // Explicit ports, explicit HTTPS, and public domains are preserved
        assertEquals("http://192.168.1.50:8080", RetrofitClient.normalizeHostUrl("192.168.1.50:8080"))
        assertEquals("https://192.168.1.50", RetrofitClient.normalizeHostUrl("https://192.168.1.50"))
        assertEquals("https://books.mydomain.com", RetrofitClient.normalizeHostUrl("books.mydomain.com"))

        // Opting out of default local port keeps http:// without :13378
        assertEquals(
            "http://192.168.1.50",
            RetrofitClient.normalizeHostUrl("192.168.1.50", autoDefaultLocalPort = false)
        )
    }

    @Test
    fun `login with HTTP endpoint returns token successfully`() = runTest {
        val mockResponse = MockResponse()
            .setResponseCode(HttpURLConnection.HTTP_OK)
            .setBody(
                """
                {
                    "user": {
                        "id": "user-123",
                        "username": "testuser",
                        "token": "test-token-abc123"
                    },
                    "userDefaultLibraryId": "lib-456"
                }
                """.trimIndent()
            )
        mockWebServer.enqueue(mockResponse)

        val baseUrl = mockWebServer.url("/").toString()
        api = RetrofitClient.createUnauthenticatedApi(baseUrl)

        val response = api.login(LoginRequest(username = "testuser", password = "testpass"))

        assertTrue("Login should be successful", response.isSuccessful)
        assertNotNull("Response body should not be null", response.body())
        assertEquals("test-token-abc123", response.body()?.user?.token)
        assertEquals("testuser", response.body()?.user?.username)

        val recordedRequest = mockWebServer.takeRequest()
        assertEquals("POST", recordedRequest.method)
        assertEquals("/login", recordedRequest.path)
        assertTrue(recordedRequest.body.readUtf8().contains("testuser"))
    }

    @Test
    fun `login with invalid credentials returns 401`() = runTest {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(HttpURLConnection.HTTP_UNAUTHORIZED)
                .setBody("""{"error": "Invalid credentials"}""")
        )

        val baseUrl = mockWebServer.url("/").toString()
        api = RetrofitClient.createUnauthenticatedApi(baseUrl)

        val response = api.login(LoginRequest(username = "wronguser", password = "wrongpass"))

        assertFalse("Login should fail", response.isSuccessful)
        assertEquals(HttpURLConnection.HTTP_UNAUTHORIZED, response.code())
    }

    @Test
    fun `authenticated request includes Bearer token in header`() = runTest {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(HttpURLConnection.HTTP_OK)
                .setBody("""{"libraries": []}""")
        )

        val baseUrl = mockWebServer.url("/").toString()
        val testToken = "test-bearer-token-xyz789"

        RetrofitClient.initialize(baseUrl, testToken)
        api = RetrofitClient.getApi()

        val response = api.getLibraries()

        assertTrue("Request should be successful", response.isSuccessful)
        val recordedRequest = mockWebServer.takeRequest()
        assertEquals("Bearer $testToken", recordedRequest.getHeader("Authorization"))
    }

    @Test
    fun `updateProgress sends PATCH to item-specific endpoint and accepts empty 200 body`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(HttpURLConnection.HTTP_OK))

        val baseUrl = mockWebServer.url("/").toString()
        RetrofitClient.initialize(baseUrl, "token-123")
        api = RetrofitClient.getApi()

        val response = api.updateProgress(
            libraryItemId = "li_abc123",
            request = ProgressUpdateRequest(
                duration = 3600.0,
                progress = 0.25,
                currentTime = 900.0,
                isFinished = false
            )
        )

        assertTrue("PATCH progress should succeed with empty 200 OK", response.isSuccessful)
        val recordedRequest = mockWebServer.takeRequest()
        assertEquals("PATCH", recordedRequest.method)
        assertEquals("/api/me/progress/li_abc123", recordedRequest.path)
    }

    @Test
    fun `client supports subpath reverse proxy base URLs without trailing slash`() = runTest {
        val subpathUrl = mockWebServer.url("/audiobookshelf").toString()
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(HttpURLConnection.HTTP_OK)
                .setBody("""{"libraries": []}""")
        )

        RetrofitClient.initialize(subpathUrl, "token-subpath")
        val response = RetrofitClient.getApi().getLibraries()

        assertTrue(response.isSuccessful)
        val recordedRequest = mockWebServer.takeRequest()
        assertEquals("/audiobookshelf/api/libraries", recordedRequest.path)
    }

    @Test
    fun `server returns 500 error handled properly`() = runTest {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(HttpURLConnection.HTTP_INTERNAL_ERROR)
                .setBody("""{"error": "Internal server error"}""")
        )

        val baseUrl = mockWebServer.url("/").toString()
        api = RetrofitClient.createUnauthenticatedApi(baseUrl)

        val response = api.login(LoginRequest(username = "testuser", password = "testpass"))

        assertFalse(response.isSuccessful)
        assertEquals(HttpURLConnection.HTTP_INTERNAL_ERROR, response.code())
    }

    @Test
    fun `login against Audiobookshelf 3_0 uses accessToken when legacy token is missing`() = runTest {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(HttpURLConnection.HTTP_OK)
                .setBody(
                    """
                    {
                        "user": {
                            "id": "user-123",
                            "username": "testuser",
                            "accessToken": "access-1",
                            "refreshToken": "refresh-1"
                        },
                        "userDefaultLibraryId": "lib-456"
                    }
                    """.trimIndent()
                )
        )

        api = RetrofitClient.createUnauthenticatedApi(mockWebServer.url("/").toString())
        val response = api.login(LoginRequest(username = "testuser", password = "testpass"))

        val user = response.body()?.user
        assertNull(user?.token)
        assertEquals("access-1", user?.bearerToken)
        assertEquals("refresh-1", user?.refreshToken)
        assertEquals("true", mockWebServer.takeRequest().getHeader("x-return-tokens"))
    }

    @Test
    fun `legacy login response still yields a bearer token`() {
        val user = com.swiftshelf.data.model.LoginUser(id = "u", username = "n", token = "legacy-1")
        assertEquals("legacy-1", user.bearerToken)
        val empty = com.swiftshelf.data.model.LoginUser(id = "u", username = "n")
        assertNull(empty.bearerToken)
    }

    @Test
    fun `expired access token is refreshed and the request retried`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(HttpURLConnection.HTTP_UNAUTHORIZED))
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(HttpURLConnection.HTTP_OK)
                .setBody("""{"user": {"id": "u", "username": "n", "accessToken": "access-2", "refreshToken": "refresh-2"}}""")
        )
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(HttpURLConnection.HTTP_OK)
                .setBody("""{"libraries": []}""")
        )

        var persisted: List<String>? = null
        RetrofitClient.onTokensRefreshed = { _, oldRefresh, newAccess, newRefresh ->
            persisted = listOf(oldRefresh, newAccess, newRefresh)
        }
        try {
            RetrofitClient.initialize(mockWebServer.url("/").toString(), "access-1", refreshToken = "refresh-1")
            val response = RetrofitClient.getApi().getLibraries()

            assertTrue(response.isSuccessful)
            assertEquals("Bearer access-1", mockWebServer.takeRequest().getHeader("Authorization"))
            val refreshRequest = mockWebServer.takeRequest()
            assertEquals("/auth/refresh", refreshRequest.path)
            assertEquals("refresh-1", refreshRequest.getHeader("x-refresh-token"))
            assertEquals("Bearer access-2", mockWebServer.takeRequest().getHeader("Authorization"))
            assertEquals(listOf("refresh-1", "access-2", "refresh-2"), persisted)
            assertEquals("access-2", RetrofitClient.currentAccessToken())
            assertEquals("refresh-2", RetrofitClient.currentRefreshToken())
        } finally {
            RetrofitClient.onTokensRefreshed = null
        }
    }

    @Test
    fun `api key session does not try to refresh on 401`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(HttpURLConnection.HTTP_UNAUTHORIZED))

        RetrofitClient.initialize(mockWebServer.url("/").toString(), "api-key-1")
        val response = RetrofitClient.getApi().getLibraries()

        assertEquals(HttpURLConnection.HTTP_UNAUTHORIZED, response.code())
        assertEquals(1, mockWebServer.requestCount)
    }
}
