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
        reply.offline -> offline(reply.failure)
        else -> when (reply.code) {
            "plan_limit" -> planLimit(reply)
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
            "already_approved" -> "Bu vazifa allaqachon tasdiqlangan."
            "reward_given" -> "Bu sovgʻa berilgan, uni oʻzgartirib boʻlmaydi."
            "too_many_rewards" -> "Sovgʻalar juda koʻp. Avval bir nechtasini bering yoki oʻchiring."
            "too_many_app_rules" -> "Ilovalar qoidasi juda koʻp."
            "not_found" -> "Topilmadi. Balki oʻchirilgan."
            "throttled" -> "Juda koʻp soʻrov yuborildi. Bir daqiqadan keyin urinib koʻring."
            "try_again" -> "Hozir boʻlmadi. Qayta urinib koʻring."
            "invalid_phone" -> "Telefon raqami notoʻgʻri. +998 dan keyin 9 ta raqam boʻlishi kerak."
            "session_ended" -> "Kirish muddati tugagan. Qaytadan kiring."
            else -> if (reply.status >= 500) {
                "Serverda nosozlik (${reply.status}). Birozdan keyin urinib koʻring."
            } else {
                "Soʻrov bajarilmadi (${reply.status}). Qayta urinib koʻring."
            }
        }
    }

    /** No answer at all: why, in words, from what failed on the way. */
    private fun offline(failure: String): String = when {
        failure == "UnknownHostException" ->
            "Server manzili topilmadi. Internet yoqilganini tekshiring. Internet bor boʻlsa, telefondagi DNS (Shaxsiy DNS) yoki VPN manzilni toʻsayotgan boʻlishi mumkin."
        failure == "SocketTimeoutException" ->
            "Server oʻz vaqtida javob bermadi. Internet sekin boʻlishi mumkin: qayta urinib koʻring."
        failure.contains("SSL") || failure.contains("Certificate") || failure.contains("CertPath") ->
            "Xavfsiz ulanish oʻrnatilmadi. Telefonning sanasi va soati toʻgʻriligini tekshiring."
        failure == "ConnectException" || failure == "NoRouteToHostException" ->
            "Serverga ulanib boʻlmadi. Internet aloqasini tekshiring."
        else -> "Internetga ulanib boʻlmadi. Aloqani tekshirib, qayta urinib koʻring."
    }

    /**
     * The technical name of a failure in small print ("Texnik sabab: UnknownHostException"): what
     * to send to support when the words above do not help. Empty when the server answered.
     */
    fun detail(reply: Reply): String = when {
        reply.offline && reply.failure.isNotEmpty() -> "Texnik sabab: ${reply.failure}"
        // A refusal the words above already explain (wrong code, plan limit) needs no code beside it.
        reply.status >= 500 -> "Texnik sabab: server ${reply.status}" + if (reply.code.isNotEmpty()) ", ${reply.code}" else ""
        else -> ""
    }

    /** The plan by its code: the server's name is the admin's English one ("Free", "Family Premium"). */
    fun plan(code: String?): String = if (code == "premium") "Oila Premium" else "Bepul"

    /** Which limit of the plan was reached: the server names it ("children", "adults", "devices_per_child"). */
    private fun planLimit(reply: Reply): String {
        val allowed = reply.obj?.optInt("allowed") ?: 0
        return when (reply.obj?.optString("limit")) {
            "children" -> "Tarifingizda $allowed ta bola. Koʻproq bola uchun Oila Premium kerak."
            "adults" -> "Tarifingizda $allowed ta katta. Koʻproq katta uchun Oila Premium kerak."
            "devices_per_child" -> "Tarifingizda bir bolaga $allowed ta telefon. Avval eski telefonni uzing yoki Oila Premium oling."
            else -> "Tarif chegarasiga yetdingiz. Koʻproq bola, katta yoki telefon uchun Oila Premium kerak."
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

    private val months = listOf(
        "yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr",
    )
    private val weekdays = listOf("dushanba", "seshanba", "chorshanba", "payshanba", "juma", "shanba", "yakshanba")

    /** 2026-12-02 as "2-dekabr, chorshanba". */
    fun day(text: String?): String = try {
        date(java.time.LocalDate.parse(text))
    } catch (e: Exception) {
        ""
    }

    fun date(day: java.time.LocalDate): String =
        "${day.dayOfMonth}-${months[day.monthValue - 1]}, ${weekdays[day.dayOfWeek.value - 1]}"

    /** A moment from the server as 18:30 in this phone's time. */
    fun clock(text: String?): String = try {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(OffsetDateTime.parse(text).toInstant().toEpochMilli()))
    } catch (e: Exception) {
        ""
    }

    fun minutes(seconds: Int): String {
        val m = seconds / 60
        return when {
            m < 60 -> "$m daq"
            m % 60 == 0 -> "${m / 60} soat"
            else -> "${m / 60} soat ${m % 60} daq"
        }
    }

    fun repeat(code: String): String = when (code) {
        "daily" -> "har kuni"
        "weekdays" -> "dushanba–juma"
        "weekly" -> "haftada bir"
        else -> "bir marta"
    }
}
