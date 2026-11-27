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
}
