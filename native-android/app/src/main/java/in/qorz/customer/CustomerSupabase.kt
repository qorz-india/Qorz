package `in`.qorz.customer

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.realtime

/**
 * Shared Supabase Kotlin SDK client for the legacy native Customer Android app.
 *
 * Existing OTP/session storage and REST booking paths remain unchanged during this
 * staged SDK introduction. The stored access token is forwarded to Realtime before
 * authenticated database-change subscriptions are started.
 */
object CustomerSupabase {
    val client by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
        ) {
            install(Auth)
            install(Realtime)
        }
    }

    suspend fun applyCustomerAccessToken(accessToken: String) {
        if (accessToken.isNotBlank()) {
            client.realtime.setAuth(accessToken)
        }
    }
}
