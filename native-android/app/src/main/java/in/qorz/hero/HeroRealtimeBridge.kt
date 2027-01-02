package `in`.qorz.hero

import android.content.Context
import android.util.Log
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlin.time.Duration.Companion.seconds

/**
 * Authenticated Supabase Postgres Changes bridge for Hero.
 *
 * The public publishable key is embedded as a mobile-client credential; all database visibility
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
    @Volatile private var connected = false

    suspend fun connect() {
        if (connected) return
        val userId = HeroSessionRefreshCoordinator.userId(appContext)
        require(userId.isNotBlank()) { "Hero session user ID is missing" }

        val supabase = createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY) {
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
