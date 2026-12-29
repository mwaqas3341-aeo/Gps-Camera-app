package pk.waqas.gpscamera

import android.content.Context

private val words = mapOf(
    "Close" to "بند کریں",
    "Delete" to "حذف کریں",
    "Details" to "تفصیل",
    "Share" to "شیئر کریں",
    "Cancel" to "منسوخ",
    "OK" to "ٹھیک ہے",
    "Delete this file?" to "یہ فائل حذف کریں؟",
    "Nothing here yet" to "ابھی کچھ نہیں",
    "Share all shown" to "دکھائی گئی تمام شیئر کریں",
    "Current location not known yet. Open the camera first." to "موجودہ مقام معلوم نہیں۔ پہلے کیمرہ کھولیں۔",
    "Narrow the search to 30 files or fewer" to "تلاش کو 30 یا کم فائلوں تک محدود کریں",
    "Stamped photos and videos" to "مہر والی تصاویر اور ویڈیوز",
    "Photos" to "تصاویر",
    "Videos" to "ویڈیوز",
    "Original photos" to "اصل تصاویر",
    "Favourites" to "پسندیدہ",
    "Photos taken near me (500 m)" to "قریب لی گئی تصاویر (500 میٹر)",
    "Cancel download" to "ڈاؤن لوڈ منسوخ کریں",
    "Download offline map" to "آف لائن نقشہ ڈاؤن لوڈ کریں",
    "Online map" to "آن لائن نقشہ",
    "Delete offline map" to "آف لائن نقشہ حذف کریں",
    "Delete the offline map?" to "آف لائن نقشہ حذف کریں؟",
    "Downloading…" to "ڈاؤن لوڈ ہو رہا ہے…",
    "The map file could not be read. Delete it and download again." to "نقشہ فائل نہیں پڑھی گئی۔ حذف کر کے دوبارہ ڈاؤن لوڈ کریں۔",
)

// Screens outside the camera look up their English text here; unknown text stays English
internal fun Context.tr(en: String): String =
    if (getSharedPreferences("visit", Context.MODE_PRIVATE).getBoolean("urdu", false)) words[en] ?: en else en
