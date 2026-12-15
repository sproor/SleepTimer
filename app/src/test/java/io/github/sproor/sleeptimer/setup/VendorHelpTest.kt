package io.github.sproor.sleeptimer.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VendorHelpTest {

    @Test
    fun caseDoesNotMatter() {
        for (name in listOf("Xiaomi", "XIAOMI", "xiaomi", " Xiaomi ")) {
            assertEquals("url for '$name'", "https://dontkillmyapp.com/xiaomi", VendorHelp.urlFor(name))
        }
        assertEquals("url for SAMSUNG", "https://dontkillmyapp.com/samsung", VendorHelp.urlFor("SAMSUNG"))
    }

    @Test
    fun redmiAndPocoMapToXiaomi() {
        assertEquals("Redmi", "https://dontkillmyapp.com/xiaomi", VendorHelp.urlFor("Redmi"))
        assertEquals("POCO", "https://dontkillmyapp.com/xiaomi", VendorHelp.urlFor("POCO"))
        assertEquals("POCO display name", "Xiaomi", VendorHelp.vendorOf("POCO")?.displayName)
    }

    @Test
    fun unknownMakerGetsHomePage() {
        assertEquals("Google", VendorHelp.HOME_URL, VendorHelp.urlFor("Google"))
        assertNull("Google is not an aggressive vendor", VendorHelp.vendorOf("Google"))
        assertEquals("empty", VendorHelp.HOME_URL, VendorHelp.urlFor(""))
    }

    @Test
    fun vendorWithoutPageGetsHomePage() {
        assertEquals("Honor", VendorHelp.HOME_URL, VendorHelp.urlFor("HONOR"))
        assertEquals("Honor is still highlighted", "Honor", VendorHelp.vendorOf("HONOR")?.displayName)
    }

    @Test
    fun everyListedVendorHasItsPage() {
        val expected = mapOf(
            "Huawei" to "huawei",
            "OnePlus" to "oneplus",
            "OPPO" to "oppo",
            "realme" to "realme",
            "vivo" to "vivo",
        )
        for ((maker, slug) in expected) {
            assertEquals("url for $maker", "https://dontkillmyapp.com/$slug", VendorHelp.urlFor(maker))
        }
    }
}
