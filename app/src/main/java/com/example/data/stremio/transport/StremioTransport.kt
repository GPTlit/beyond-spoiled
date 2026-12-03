package com.example.data.stremio.transport

import com.example.data.stremio.model.StremioManifest

interface StremioTransport {
    fun supportsUrl(url: String): Boolean
    fun normalizeManifestUrl(rawUrl: String): String
    fun getBaseUrl(manifestUrl: String): String
    suspend fun fetchManifest(manifestUrl: String): Result<StremioManifest>
    suspend fun fetchResource(
        baseUrl: String,
        resource: String,
        type: String,
        id: String,
        extraArgs: String? = null
    ): Result<String>
}
