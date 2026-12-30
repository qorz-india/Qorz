package `in`.qorz.hero

import org.junit.After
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
        "COMPLETE TRIP & GENERATE BILL"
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
    fun englishKeepsTheOriginalUiCopy() {
        QorzI18n.language.value = "English"
        redesignedUiStrings.forEach { source ->
            assertTrue(QorzI18n.t(source) == source)
        }
    }
}
