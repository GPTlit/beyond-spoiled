package com.example.remote

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

class PairedDevicesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getOrCreateTvId(): String {
        val existing = prefs.getString(KEY_TV_ID, null)?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        val created = "tv_${RemoteCrypto.generateOpaqueId(8)}"
        prefs.edit().putString(KEY_TV_ID, created).apply()
        return created
    }

    fun getOrCreatePhoneClientId(): String {
        val existing = prefs.getString(KEY_PHONE_CLIENT_ID, null)?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        val created = "phone_${RemoteCrypto.generateOpaqueId(8)}"
        prefs.edit().putString(KEY_PHONE_CLIENT_ID, created).apply()
        return created
    }

    fun getTvDeviceName(): String {
        val saved = prefs.getString(KEY_TV_NAME, null)?.takeIf { it.isNotBlank() }
        if (saved != null) return saved
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android TV"
        return "Beyond $model"
    }

    fun getPhoneDeviceName(): String {
        val brand = Build.MANUFACTURER?.trim().orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL?.trim().orEmpty()
        return listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Beyond Phone" }
    }

    @Synchronized
    fun getAuthorizedClients(): List<AuthorizedRemoteClient> {
        val raw = prefs.getString(KEY_TV_AUTH_CLIENTS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("clientId", "")
                val name = obj.optString("clientName", "Beyond Phone")
                val hash = obj.optString("tokenHashSha256", "")
                val ts = obj.optLong("pairedAtMs", 0L)
                if (id.isNotBlank() && hash.isNotBlank()) {
                    add(AuthorizedRemoteClient(id, name, hash, ts))
                }
            }
        }
    }

    @Synchronized
    fun saveAuthorizedClient(client: AuthorizedRemoteClient) {
        val list = getAuthorizedClients().filterNot { it.clientId == client.clientId }.toMutableList()
        list.add(0, client)
        writeAuthorizedClients(list.take(20))
    }

    @Synchronized
    fun verifyClientToken(clientId: String, rawToken: String): AuthorizedRemoteClient? {
        if (clientId.isBlank() || rawToken.isBlank()) return null
        val presentedHash = RemoteCrypto.sha256Hex(rawToken)
        return getAuthorizedClients().firstOrNull {
            it.clientId == clientId && RemoteCrypto.constantTimeEquals(it.tokenHashSha256, presentedHash)
        }
    }

    @Synchronized
    fun revokeAuthorizedClient(clientId: String) {
        val updated = getAuthorizedClients().filterNot { it.clientId == clientId }
        writeAuthorizedClients(updated)
    }

    private fun writeAuthorizedClients(clients: List<AuthorizedRemoteClient>) {
        val arr = JSONArray()
        clients.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("clientId", c.clientId)
                    put("clientName", c.clientName)
                    put("tokenHashSha256", c.tokenHashSha256)
                    put("pairedAtMs", c.pairedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_TV_AUTH_CLIENTS, arr.toString()).apply()
    }

    @Synchronized
    fun getSavedTvs(): List<SavedTvDevice> {
        val raw = prefs.getString(KEY_PHONE_SAVED_TVS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val tvId = obj.optString("tvId", "")
                val tvName = obj.optString("tvName", "Beyond TV")
                val host = obj.optString("host", "")
                val port = obj.optInt("port", 0)
                val token = obj.optString("authToken", "")
                val last = obj.optLong("lastConnectedMs", 0L)
                if (tvId.isNotBlank() && host.isNotBlank() && port in 1..65535 && token.isNotBlank()) {
                    add(SavedTvDevice(tvId, tvName, host, port, token, last))
                }
            }
        }.sortedByDescending { it.lastConnectedMs }
    }

    @Synchronized
    fun saveOrUpdateTv(device: SavedTvDevice) {
        val list = getSavedTvs().filterNot { it.tvId == device.tvId }.toMutableList()
        list.add(0, device)
        writeSavedTvs(list.take(15))
    }

    @Synchronized
    fun removeSavedTv(tvId: String) {
        writeSavedTvs(getSavedTvs().filterNot { it.tvId == tvId })
    }

    private fun writeSavedTvs(devices: List<SavedTvDevice>) {
        val arr = JSONArray()
        devices.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("tvId", d.tvId)
                    put("tvName", d.tvName)
                    put("host", d.host)
                    put("port", d.port)
                    put("authToken", d.authToken)
                    put("lastConnectedMs", d.lastConnectedMs)
                }
            )
        }
        prefs.edit().putString(KEY_PHONE_SAVED_TVS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "beyond_remote_devices"
        private const val KEY_TV_ID = "tv_device_id"
        private const val KEY_TV_NAME = "tv_device_name"
        private const val KEY_PHONE_CLIENT_ID = "phone_client_id"
        private const val KEY_TV_AUTH_CLIENTS = "tv_authorized_clients"
        private const val KEY_PHONE_SAVED_TVS = "phone_saved_tvs"
    }
}
