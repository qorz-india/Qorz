package `in`.qorz.hero

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QorzI18nTest {
    private val supportedLanguages = listOf("ಕನ್ನಡ", "हिन्दी", "தமிழ்", "తెలుగు")
    private val redesignedUiStrings = listOf(
        "Your workday",
        "Trips, earnings and live availability",
        "ONLINE",
        "OFFLINE",
        "ON TRIP",
        "TODAY'S TRIPS",
        "TODAY'S EARNINGS",
        "WALLET",
        "Floating Booking Bubble",
        "Allowed · appears while you are online and QORZ Hero is in the background",
        "Optional · allow display over other apps to show the booking reminder",
        "Map failed to load. Check your internet connection and retry.",
        "Loading map…",
        "CALCULATING FARE…",
        "COMPLETE TRIP & GENERATE BILL",
        "Stay informed about new bookings",
        "Allow notifications so you can receive booking alerts, trip updates and important account messages.",
        "ALLOW NOTIFICATIONS",
        "NOT NOW",
        "Notifications are optional. You can enable them later in Android Settings.",
        "Loading your trips",
        "Please wait while your latest trip history is retrieved.",
        "Trips could not be loaded",
        "RETRY",
        "Chat with customer",
        "Messages between you (Hero) and the customer for this booking.",
        "You (Hero)",
        "Customer",
        "Sending message…",
        "QUICK MESSAGES",
        "Message customer…",
        "Send",
        "Message not sent. Try again.",
        "Unable to load chat. Please retry.",
        "Chat could not be refreshed",
        "Loading chat messages",
        "Please wait while the conversation is retrieved.",
        "No messages yet",
        "Send a message to your customer when you need help.",
        "Review the pickup, destination and trip details before choosing an action.",
        "Route shown. Waiting for GPS to follow.",
        "In-app navigation active.",
        "Destination coordinates are unavailable.",
        "Open navigation in external map",
        "Open external map",
        "No external map app is installed.",
        "Trip starts automatically after valid OTP entry.",
        "VERIFYING OTP AND STARTING TRIP…",
        "Review the completed trip before collecting fare.",
        "Distance travelled",
        "Travel time duration",
        "Waiting charges",
        "Per km earning",
        "Not recorded",
        "Location unavailable",
        "FARE COLLECTED",
        "SLIDE TO COLLECT FARE",
        "PLEASE WAIT…",
        "REACHED PICKUP",
        "COMPLETE TRIP",
        "Create your QORZ Hero account. You can add your profile and vehicle details later.",
        "Change mobile number",
        "10-digit mobile number",
        "ANNOUNCE TRIP",
        "Loading bookings, earnings and account status…",
        "Preparing your dashboard",
        "Pickup · ",
        "Drop · ",
        "Pickup: ",
        "Drop: ",
        "1 completed trips",
        "10 completed trips",
        "25 completed trips",
        "50 completed trips",
        "New booking and account updates will appear here.",
        "Turn on GPS and wait for your location before going online.",
        "Allow QORZ Hero background location for automatic recovery and continuous live GPS.",
        "Keep QORZ Hero active in background?",
        "CONTINUE WITHOUT",
        "Exit QORZ Hero?",
        "Do you want to close QORZ Hero?",
        "Hero information could not be loaded.",
        "Trip action failed.",
        "Customer phone number is unavailable.",
        "Waiting for GPS location.",
        "Review the completed trip before collecting fare.",
        "Milestone unlocked",
        "IN PROGRESS",
        "Waiting for your current location.",
        "Could not load nearby places. Try again.",
        "Waiting for your location.",
        "Pin pickup location",
        "Pin destination",
        "Move the map. The pin stays in the centre.",
        "CONFIRM PIN LOCATION",
        "YOUR VEHICLE",
        "TRIP LOCATIONS",
        "From location",
        "Search pickup location",
        "Turn on GPS and wait for your location.",
        "Could not get current location name.",
        "RECENT SEARCHES",
        "Swap",
        "Destination",
        "Search destination",
        "SELECT ROUTES",
        "Confirm route direction",
        "TRIP TYPE · AUTO DETECTED",
        "Outstation",
        "Airport",
        "City",
        "Seats you want to offer on QORZ",
        "Previous",
        "Next",
        "CONFIRM ROUTE",
        "Wallet & Earnings",
        "Manage wallet balance, payouts and history",
        "For Hero duty and booking access",
        "Custom amount (₹)",
        "Enter a whole amount between ₹100 and ₹1,00,000.",
        "Wallet payment is unavailable. Reopen the app and retry.",
        "Could not start Cashfree checkout.",
        "New bookings are blocked. Recharge your wallet to continue.",
        "Incentives, bonuses and company payments",
        "Add your bank account and IFSC or UPI ID before withdrawal.",
        "ADD BANK ACCOUNT / UPI",
        "UPDATE BANK DETAILS",
        "No deductions recorded.",
        "No transactions yet.",
        "Recharge via Cashfree",
        "Legacy wallet entries are retained in the account ledger.",
        "Choose one active plan at a time.",
        "DAILY SUBSCRIPTION",
        "₹25 / day · Unlimited bookings and earnings. No per-ride fee.",
        "Auto-renew every 24 hours",
        "Please reopen the Hero app and try again.",
        "SUBSCRIBE · ₹25",
        "PER RIDE SUBSCRIPTION",
        "₹10 per completed ride · Deducted from Recharge Wallet.",
        "QUEUED · Starts after Daily ends",
        "Not active",
        "ACTIVATE · ₹10 / RIDE",
        "Payout bank details",
        "Account holder name",
        "Bank account number",
        "UPI ID (optional)",
        "Bank details API will be enabled with Cashfree Payout setup.",
        "Withdraw funds",
        "Amount (₹)",
        "Add bank details first.",
        "Cashfree Payout will be available after Payout API credentials are configured.",
        "Confirm subscription",
        "Subscription activation failed.",
        "Unable to open phone app.",
        "Not provided",
        "100 completed trips"
    )

    @After
    fun restoreEnglish() {
        QorzI18n.language.value = "English"
    }

    @Test
    fun redesignedUiStringsAreTranslatedForEverySupportedLanguage() {
        supportedLanguages.forEach { language ->
            QorzI18n.language.value = language
            redesignedUiStrings.forEach { source ->
                val translated = QorzI18n.t(source)
                assertTrue("Blank translation for '$source' in $language", translated.isNotBlank())
                assertNotEquals("Missing translation for '$source' in $language", source, translated)
            }
        }
    }

    @Test
    fun heroQuickRepliesMatchTheDriverApiAllowlist() {
        assertEquals(
            listOf("driver_arrived", "driver_traffic", "driver_cant_find_location", "driver_at_gate"),
            heroQuickReplyIds
        )
    }

    @Test
    fun englishKeepsTheOriginalUiCopy() {
        QorzI18n.language.value = "English"
        redesignedUiStrings.forEach { source ->
            assertTrue(QorzI18n.t(source) == source)
        }
    }
}
