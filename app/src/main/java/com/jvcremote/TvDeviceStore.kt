package com.jvcremote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedTvDevice(
    val host: String,
    val name: String,
    val isDefault: Boolean = false
)

class TvDeviceStore(context: Context) {
    private val prefs = context.getSharedPreferences("jvc_saved_devices", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<SavedTvDevice> {
        val raw = prefs.getString(KEY_DEVICES, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val host = item.optString("host").trim()
                if (host.isBlank()) null else SavedTvDevice(
                    host = host,
                    name = item.optString("name").ifBlank { "Android TV" },
                    isDefault = item.optBoolean("default", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun save(device: SavedTvDevice) {
        val devices = all().filterNot { it.host == device.host }.toMutableList()
        val makeDefault = device.isDefault || devices.isEmpty()
        val normalized = if (makeDefault) devices.map { it.copy(isDefault = false) } else devices
        write(normalized + device.copy(isDefault = makeDefault))
    }

    @Synchronized
    fun rename(host: String, name: String) {
        write(all().map { if (it.host == host) it.copy(name = name.trim().ifBlank { it.name }) else it })
    }

    @Synchronized
    fun setDefault(host: String) {
        write(all().map { it.copy(isDefault = it.host == host) })
    }

    @Synchronized
    fun remove(host: String) {
        val remaining = all().filterNot { it.host == host }
        write(if (remaining.none { it.isDefault } && remaining.isNotEmpty()) {
            remaining.mapIndexed { index, item -> item.copy(isDefault = index == 0) }
        } else remaining)
    }

    private fun write(devices: List<SavedTvDevice>) {
        val array = JSONArray()
        devices.forEach { device ->
            array.put(JSONObject().put("host", device.host).put("name", device.name).put("default", device.isDefault))
        }
        prefs.edit().putString(KEY_DEVICES, array.toString()).apply()
    }

    companion object { private const val KEY_DEVICES = "devices_json" }
}
