package com.docforge.app.pdf

/** The kinds of content a generated QR code can carry. */
enum class BarcodeContentType(val label: String) {
    URL("URL"),
    TEXT("Text"),
    VCARD("Contact (vCard)"),
    WIFI("Wi-Fi"),
    EMAIL("Email"),
    SMS("SMS"),
    GEO("Location"),
    EVENT("Calendar event")
}

/**
 * Builds the payload strings for the extra barcode content types.
 *
 * The formats are the public, well documented ones (vCard 3.0, WIFI:, mailto:, SMSTO:, geo: and
 * the vEvent block), so any scanner app can read the result. Values are escaped so a name with
 * a comma or a semicolon does not break the payload.
 */
object BarcodeContent {

    fun build(type: BarcodeContentType, fields: Map<String, String>): String {
        fun value(key: String): String = fields[key].orEmpty().trim()
        return when (type) {
            BarcodeContentType.URL -> {
                val url = value("url").ifBlank { "https://example.com" }
                if (url.startsWith("http", ignoreCase = true)) url else "https://$url"
            }
            BarcodeContentType.TEXT -> value("text")
            BarcodeContentType.VCARD -> buildString {
                append("BEGIN:VCARD\r\nVERSION:3.0\r\n")
                append("N:").append(escapeVcard(value("name"))).append("\r\n")
                append("FN:").append(escapeVcard(value("name"))).append("\r\n")
                if (value("phone").isNotBlank()) append("TEL:").append(escapeVcard(value("phone"))).append("\r\n")
                if (value("email").isNotBlank()) append("EMAIL:").append(escapeVcard(value("email"))).append("\r\n")
                if (value("address").isNotBlank()) {
                    append("ADR:;;").append(escapeVcard(value("address"))).append("\r\n")
                }
                if (value("org").isNotBlank()) append("ORG:").append(escapeVcard(value("org"))).append("\r\n")
                append("END:VCARD")
            }
            BarcodeContentType.WIFI -> {
                val security = value("security").ifBlank { "WPA" }.uppercase()
                "WIFI:T:$security;S:${escapeWifi(value("ssid"))};P:${escapeWifi(value("password"))};;"
            }
            BarcodeContentType.EMAIL -> buildString {
                append("mailto:").append(value("to"))
                val query = mutableListOf<String>()
                if (value("subject").isNotBlank()) query += "subject=" + encode(value("subject"))
                if (value("body").isNotBlank()) query += "body=" + encode(value("body"))
                if (query.isNotEmpty()) append('?').append(query.joinToString("&"))
            }
            BarcodeContentType.SMS -> "SMSTO:${value("phone")}:${value("message")}"
            BarcodeContentType.GEO -> {
                val lat = value("lat").ifBlank { "0" }
                val lon = value("lon").ifBlank { "0" }
                "geo:$lat,$lon"
            }
            BarcodeContentType.EVENT -> buildString {
                append("BEGIN:VEVENT\r\n")
                append("SUMMARY:").append(escapeVcard(value("title"))).append("\r\n")
                if (value("start").isNotBlank()) append("DTSTART:").append(stamp(value("start"))).append("\r\n")
                if (value("end").isNotBlank()) append("DTEND:").append(stamp(value("end"))).append("\r\n")
                if (value("location").isNotBlank()) {
                    append("LOCATION:").append(escapeVcard(value("location"))).append("\r\n")
                }
                append("END:VEVENT")
            }
        }
    }

    /** The form fields each type shows, in display order. */
    fun fieldsFor(type: BarcodeContentType): List<String> = when (type) {
        BarcodeContentType.URL -> listOf("url")
        BarcodeContentType.TEXT -> listOf("text")
        BarcodeContentType.VCARD -> listOf("name", "phone", "email", "address", "org")
        BarcodeContentType.WIFI -> listOf("ssid", "password", "security")
        BarcodeContentType.EMAIL -> listOf("to", "subject", "body")
        BarcodeContentType.SMS -> listOf("phone", "message")
        BarcodeContentType.GEO -> listOf("lat", "lon")
        BarcodeContentType.EVENT -> listOf("title", "start", "end", "location")
    }

    fun labelFor(field: String): String = when (field) {
        "url" -> "Web address"
        "text" -> "Text"
        "name" -> "Full name"
        "phone" -> "Phone"
        "email" -> "Email"
        "address" -> "Address"
        "org" -> "Company"
        "ssid" -> "Network name (SSID)"
        "password" -> "Password"
        "security" -> "Security (WPA / WEP / nopass)"
        "to" -> "To"
        "subject" -> "Subject"
        "body" -> "Body"
        "message" -> "Message"
        "lat" -> "Latitude"
        "lon" -> "Longitude"
        "title" -> "Title"
        "start" -> "Start (2026-01-31 09:00)"
        "end" -> "End (2026-01-31 10:00)"
        "location" -> "Location"
        else -> field
    }

    private fun stamp(value: String): String {
        val digits = value.filter { it.isDigit() }
        if (digits.length >= 12) return digits
        if (digits.length >= 8) return digits + "T000000"
        return value
    }

    private fun escapeVcard(value: String): String = value
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\n", "\\n")

    private fun escapeWifi(value: String): String = value
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace(":", "\\:")
        .replace("\"", "\\\"")

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8")
}
