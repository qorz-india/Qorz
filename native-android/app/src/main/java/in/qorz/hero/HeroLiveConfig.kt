package `in`.qorz.hero

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Hero-only, non-financial presentation flags. The endpoint must be an approved
 * HTTPS Hero API backed by Supabase; never put a service-role key in the APK.
 * Call refresh on a background dispatcher. Defaults preserve the existing UI.
 */
internal data class HeroLiveConfig(
    val revision: Long = 0,
    val rewardsVisible: Boolean = true,
    val promotionsVisible: Boolean = true,
) {
    companion object {
        fun parse(raw: String): HeroLiveConfig? = runCatching {
            val json = JSONObject(raw)
            require(json.getString("app") == "qorz_hero")
            val revision = json.getLong("revision")
            require(revision >= 0)
            val flags = json.getJSONObject("flags")
            HeroLiveConfig(
                revision,
                if (flags.has("rewards_visible")) flags.getBoolean("rewards_visible") else true,
                if (flags.has("promotions_visible")) flags.getBoolean("promotions_visible") else true,
            )
        }.getOrNull()
    }
}

internal class HeroLiveConfigRepository(context: Context) {
    private val cache = context.getSharedPreferences("qorz_hero_live_config_v1", Context.MODE_PRIVATE)
    @Volatile var current: HeroLiveConfig = HeroLiveConfig.parse(cache.getString("payload", "") ?: "") ?: HeroLiveConfig()
        private set

    /** Only a trusted, fixed Hero endpoint supplied by the caller is allowed. */
    @Synchronized
    fun refresh(endpoint: String): HeroLiveConfig {
        val uri = android.net.Uri.parse(endpoint)
        require(uri.scheme == "https" && uri.host == "hero.qorz.in" &&
            uri.path == "/api/hero/live-config" && uri.userInfo == null &&
            uri.query == null && uri.fragment == null && (uri.port == -1 || uri.port == 443))
        var connection: HttpURLConnection? = null
        try {
            connection = URL(endpoint).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != 200) return current
            if (connection.contentLength > 16384) return current
            val bytes = connection.inputStream.use { it.readBytesLimited(16384) } ?: return current
            val raw = bytes.toString(Charsets.UTF_8)
            val candidate = HeroLiveConfig.parse(raw) ?: return current
            if (candidate.revision < current.revision) return current
            if (candidate.revision == current.revision && candidate != current) return current
            if (candidate.revision > current.revision) {
                cache.edit().putString("payload", raw).apply()
                current = candidate
            }
        } catch (_: Exception) {
            // Offline, malformed or unavailable configuration keeps last-known-good values.
        } finally {
            connection?.disconnect()
        }
        return current
    }

    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray? {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toByteArray()
            if (output.size() + count > limit) return null
            output.write(buffer, 0, count)
        }
    }
}
