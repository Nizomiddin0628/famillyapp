package uz.famillyapp.parent

import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.util.Date
import java.util.Locale

/**
 * What the screens say, and the server's error codes in words. Kept in one file for now so the
 * Russian and English versions can be made from it in one go.
 */
object Texts {
    fun problem(reply: Reply): String = when {
        reply.offline -> "Internetga ulanib boʻlmadi. Aloqani tekshirib, qayta urinib koʻring."
        else -> when (reply.code) {
            "plan_limit" -> "Tarif chegarasiga yetdingiz. Koʻproq bola, katta yoki telefon uchun Oila Premium kerak."
            "family_exists" -> "Sizda oila bor. Yangi bolani oʻsha oilaga qoʻshing."
            "invalid_code" -> "Kod notoʻgʻri."
            "code_expired" -> "Kod eskirgan. Yangi kod oling."
            "too_many_attempts" -> "Juda koʻp notoʻgʻri urinish. Yangi kod oling."
            "code_requested_too_soon" -> "Bir daqiqa kutib, qayta urinib koʻring."
            "too_many_codes" -> "Bu raqamga juda koʻp kod soʻraldi. Keyinroq urinib koʻring."
            "country_not_supported" -> "Hozircha faqat +998 raqamlar bilan kirish mumkin."
            "sms_limit_reached", "sms_failed" -> "SMS yuborib boʻlmadi. Birozdan keyin urinib koʻring."
            "account_disabled" -> "Bu hisob oʻchirilgan."
            "pairing_expired" -> "15 daqiqa oʻtib ketdi. Yangi kod bilan qayta ulang."
            "device_revoked" -> "Bu telefon uzilgan. Yangi kod bilan qayta ulang."
            "not_enough_points" -> "Ball yetmaydi."
            "invalid_invite" -> "Taklif kodi notoʻgʻri, ishlatilgan yoki muddati oʻtgan."
            "already_member" -> "Siz bu oiladasiz."
            "too_many_families" -> "Siz juda koʻp oiladasiz."
            "last_parent" -> "Oilada kamida bitta ota-ona qolishi kerak."
            "telegram_not_configured" -> "Telegram bot hali sozlanmagan."
            "title_required" -> "Vazifa nomini yozing yoki tayyor vazifani tanlang."
            "too_many_tasks" -> "Vazifa juda koʻp. Eskilarini arxivlang."
            "validation_error" -> "Maʼlumot notoʻgʻri. Maydonlarni tekshiring."
            "permission_denied" -> "Buni faqat ota-ona oʻzgartira oladi."
            else -> "Server javob bermadi (${reply.status}). Birozdan keyin urinib koʻring."
        }
    }

    /** 2026-12-01T12:00:00Z from the server, as 01.12 17:00 in this phone's time. */
    fun time(text: String?): String {
        if (text.isNullOrEmpty() || text == "null") return "–"
        return try {
            SimpleDateFormat("dd.MM HH:mm", Locale.US).format(Date(OffsetDateTime.parse(text).toInstant().toEpochMilli()))
        } catch (e: Exception) {
            text
        }
    }

    /** "5 daqiqa oldin" for recent moments, the date and time for older ones. */
    fun ago(text: String?): String {
        if (text.isNullOrEmpty() || text == "null") return "hali aloqa boʻlmagan"
        return try {
            val then = OffsetDateTime.parse(text).toInstant().toEpochMilli()
            val minutes = ((System.currentTimeMillis() - then) / 60_000).coerceAtLeast(0)
            when {
                minutes < 1 -> "hozirgina"
                minutes < 60 -> "$minutes daqiqa oldin"
                minutes < 24 * 60 -> "${minutes / 60} soat oldin"
                else -> time(text)
            }
        } catch (e: Exception) {
            text
        }
    }

    fun minutes(seconds: Int): String {
        val m = seconds / 60
        return if (m >= 60) "${m / 60} soat ${m % 60} daq" else "$m daq"
    }

    fun repeat(code: String): String = when (code) {
        "daily" -> "har kuni"
        "weekdays" -> "dushanba–juma"
        "weekly" -> "haftada bir"
        else -> "bir marta"
    }
}
