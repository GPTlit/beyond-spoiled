package com.example.data.stremio.transport

import com.example.data.stremio.model.StremioManifest
import com.example.data.stremio.model.StremioResourceDefinition
import com.example.data.stremio.model.StremioResourceJsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class HttpAddonTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) : StremioTransport {

    private val moshi: Moshi = Moshi.Builder()
        .add(StremioResourceDefinition::class.java, StremioResourceJsonAdapter())
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val manifestAdapter = moshi.adapter(StremioManifest::class.java)

    override fun supportsUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        return trimmed.startsWith("http://") ||
                trimmed.startsWith("https://") ||
                trimmed.startsWith("stremio://")
    }

    override fun normalizeManifestUrl(rawUrl: String): String {
        var url = rawUrl.trim()
        if (url.startsWith("stremio://", ignoreCase = true)) {
            url = "https://" + url.substring(10)
        }

        // If it's a configuration URL like https://addon.com/configure, convert to manifest URL
        if (url.endsWith("/configure", ignoreCase = true)) {
            url = url.removeSuffix("/configure")
        }

        // If it's a legacy stremio transport like /stremio/v1
        if (url.endsWith("/stremio/v1", ignoreCase = true)) {
            return url.trimEnd('/')
        }

        if (!url.endsWith("/manifest.json", ignoreCase = true)) {
            url = "${url.trimEnd('/')}/manifest.json"
        }

        return url
    }

    override fun getBaseUrl(manifestUrl: String): String {
        val normalized = normalizeManifestUrl(manifestUrl)
        if (normalized.endsWith("/manifest.json", ignoreCase = true)) {
            return normalized.removeSuffix("/manifest.json").trimEnd('/')
        }
        return normalized.trimEnd('/')
    }

    override suspend fun fetchManifest(manifestUrl: String): Result<StremioManifest> = withContext(Dispatchers.IO) {
        val targetUrl = normalizeManifestUrl(manifestUrl)

        try {
            val uri = URI(targetUrl)
            if (uri.host.isNullOrBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Invalid URL: Host cannot be empty"))
            }
        } catch (e: Exception) {
            return@withContext Result.failure(IllegalArgumentException("Invalid URL syntax: ${e.message}"))
        }

        val request = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", com.example.data.stremio.client.StremioApiClient.USER_AGENT)
            .header("Accept", "application/json")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("HTTP error ${response.code}: ${response.message}")
                    )
                }

                val body = response.body?.string()
                    ?: return@withContext Result.failure(IOException("Empty response body from add-on"))

                val manifest = try {
                    manifestAdapter.fromJson(body)
                } catch (e: Exception) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Invalid manifest JSON: ${e.localizedMessage ?: e.message}")
                    )
                } ?: return@withContext Result.failure(
                    IllegalArgumentException("Failed to parse manifest JSON")
                )

                // Validate required fields according to Stremio specification
                if (manifest.id.isBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("Manifest missing required field: 'id'"))
                }
                if (manifest.name.isBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("Manifest missing required field: 'name'"))
                }
                if (manifest.version.isBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("Manifest missing required field: 'version'"))
                }
                if (manifest.resources.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Add-on declared no supported resources")
                    )
                }

                Result.success(manifest)
            }
        } catch (e: SocketTimeoutException) {
            Result.failure(IOException("Network timeout: add-on server took too long to respond"))
        } catch (e: UnknownHostException) {
            Result.failure(IOException("Network unavailable or host not found: ${e.message}"))
        } catch (e: IOException) {
            Result.failure(IOException("Connection error: ${e.message}"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchResource(
        baseUrl: String,
        resource: String,
        type: String,
        id: String,
        extraArgs: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        val encodedResource = URLEncoder.encode(resource, "UTF-8")
        val encodedType = URLEncoder.encode(type, "UTF-8")
        val encodedId = URLEncoder.encode(id, "UTF-8")

        val path = if (!extraArgs.isNullOrBlank()) {
            val encodedExtra = URLEncoder.encode(extraArgs, "UTF-8")
            "$baseUrl/$encodedResource/$encodedType/$encodedId/$encodedExtra.json"
        } else {
            "$baseUrl/$encodedResource/$encodedType/$encodedId.json"
        }

        val request = Request.Builder()
            .url(path)
            .header("User-Agent", com.example.data.stremio.client.StremioApiClient.USER_AGENT)
            .header("Accept", "application/json")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP error ${response.code}"))
                }
                val body = response.body?.string() ?: ""
                Result.success(body)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
