package studio.veneruso.remote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import studio.veneruso.remote.core.DeviceType
import java.util.UUID

data class SavedDevice(
    val type: DeviceType,
    val name: String,
    val host: String = "",
    /** SHA-256 of the TV certificate, Google TV only. */
    val pin: String = "",
    val id: String = UUID.randomUUID().toString(),
)

class DeviceStore(context: Context) {
    private val prefs = context.getSharedPreferences("devices", Context.MODE_PRIVATE)

    fun load(): List<SavedDevice> = runCatching {
        val array = JSONArray(prefs.getString("list", "[]"))
        (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            SavedDevice(DeviceType.valueOf(item.getString("type")), item.getString("name"),
                item.getString("host"), item.getString("pin"), item.getString("id"))
        }
    }.getOrDefault(emptyList())

    fun save(devices: List<SavedDevice>) {
        val array = JSONArray()
        devices.forEach {
            array.put(JSONObject().put("type", it.type.name).put("name", it.name)
                .put("host", it.host).put("pin", it.pin).put("id", it.id))
        }
        prefs.edit().putString("list", array.toString()).apply()
    }
}
