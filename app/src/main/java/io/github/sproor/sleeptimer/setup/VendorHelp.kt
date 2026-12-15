package io.github.sproor.sleeptimer.setup

/** A phone maker known to stop background apps, with its page on dontkillmyapp.com (null when there is none). */
data class Vendor(val displayName: String, val slug: String?)

/** Manufacturer → dontkillmyapp.com help link. Pure Kotlin, no Android. */
object VendorHelp {
    const val HOME_URL = "https://dontkillmyapp.com/"

    // Slugs checked against dontkillmyapp.com on 2026-12-15. Honor has no page of its own.
    private val vendors: Map<String, Vendor> = mapOf(
        "xiaomi" to Vendor("Xiaomi", "xiaomi"),
        "redmi" to Vendor("Xiaomi", "xiaomi"),
        "poco" to Vendor("Xiaomi", "xiaomi"),
        "samsung" to Vendor("Samsung", "samsung"),
        "huawei" to Vendor("Huawei", "huawei"),
        "honor" to Vendor("Honor", null),
        "oneplus" to Vendor("OnePlus", "oneplus"),
        "oppo" to Vendor("Oppo", "oppo"),
        "realme" to Vendor("Realme", "realme"),
        "vivo" to Vendor("Vivo", "vivo"),
    )

    /** The aggressive vendor for `Build.MANUFACTURER`, or null for everyone else. Case does not matter. */
    fun vendorOf(manufacturer: String): Vendor? = vendors[manufacturer.trim().lowercase()]

    /** The vendor's page, or the home page for unknown makers and vendors without a page. */
    fun urlFor(manufacturer: String): String {
        val slug = vendorOf(manufacturer)?.slug ?: return HOME_URL
        return HOME_URL + slug
    }
}
