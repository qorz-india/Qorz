package `in`.qorz.hero

import android.content.Context
import android.util.Log
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.postgresChangeFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

/**
 * Authenticated Supabase Postgres Changes bridge for Hero.
 *
 * The public anon key is fetched from the QORZ backend; all database visibility
 * remains constrained by the Hero's Supabase JWT and the existing RLS policies.
 * This client deliberately does not install the Auth plugin because it supplies
 * a backend-managed accessToken callback and refresh-token rotation is centralized.
 */
internal class HeroRealtimeBridge(
    context: Context,
    private val onBookingChanged: () -> Unit,
    private val onChatChanged: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile private var connected = false

    suspend fun connect() {
        if (connected) return
        val config = withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("https://hero.qorz.in/api/hero/realtime-config")
                .header("Accept", "application/json")
                .header("Cache-Control", "no-store")
                .build()
            http.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Realtime config endpoint returned HTTP ${response.code}")
                }
                val json = JSONObject(raw)
                val url = json.optString("url")
                val key = json.optString("anon_key")
                require(url.startsWith("https://") && url.endsWith(".supabase.co")) {
                    "Realtime config contains an invalid Supabase URL"
                }
                require(key.isNotBlank()) { "Realtime publishable key is missing" }
                url to key
            }
        }

        val userId = HeroSessionRefreshCoordinator.userId(appContext)
        require(userId.isNotBlank()) { "Hero session user ID is missing" }

        val supabase = createSupabaseClient(config.first, config.second) {
            accessToken = {
                HeroSessionRefreshCoordinator.validAccessToken(appContext)
            }
            install(Realtime) {
                reconnectDelay = 5.seconds
            }
        }

        val channel = supabase.channel("qorz-hero-live-$userId")
        channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "bookings"
        }.onEach {
            Log.i("QORZ_REALTIME", "Booking database event received")
            onBookingChanged()
        }.launchIn(scope)

        channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "chat_messages"
        }.onEach {
            Log.i("QORZ_REALTIME", "Chat database event received")
            onChatChanged()
        }.launchIn(scope)

        channel.subscribe()
        connected = true
        Log.i("QORZ_REALTIME", "Supabase Realtime subscribed to bookings and chat_messages")
    }

    fun close() {
        connected = false
        scope.cancel()
    }
}
