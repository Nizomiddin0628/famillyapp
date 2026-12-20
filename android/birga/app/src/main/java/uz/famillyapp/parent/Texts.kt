package uz.famillyapp.parent

import uz.famillyapp.tr

import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.util.Date
import java.util.Locale

/**
 * What the screens say, and the server's error codes in words (in the app's language, see L.kt).
 */
object Texts {
    fun problem(reply: Reply): String = when {
        reply.offline -> offline(reply.failure)
        else -> when (reply.code) {
            "plan_limit" -> planLimit(reply)
            "family_exists" -> tr("Sizda oila bor. Yangi bolani oʻsha oilaga qoʻshing.")
            "invalid_code" -> tr("Kod notoʻgʻri.")
            "code_expired" -> tr("Kod eskirgan. Yangi kod oling.")
            "too_many_attempts" -> tr("Juda koʻp notoʻgʻri urinish. Yangi kod oling.")
            "code_requested_too_soon" -> tr("Bir daqiqa kutib, qayta urinib koʻring.")
            "too_many_codes" -> tr("Bu raqamga juda koʻp kod soʻraldi. Keyinroq urinib koʻring.")
            "country_not_supported" -> tr("Hozircha faqat +998 raqamlar bilan kirish mumkin.")
            "sms_limit_reached", "sms_failed" -> tr("SMS yuborib boʻlmadi. Birozdan keyin urinib koʻring.")
            "account_disabled" -> tr("Bu hisob oʻchirilgan.")
            "pairing_expired" -> tr("15 daqiqa oʻtib ketdi. Yangi kod bilan qayta ulang.")
            "device_revoked" -> tr("Bu telefon uzilgan. Yangi kod bilan qayta ulang.")
            "not_enough_points" -> tr("Ball yetmaydi.")
            "invalid_invite" -> tr("Taklif kodi notoʻgʻri, ishlatilgan yoki muddati oʻtgan.")
            "already_member" -> tr("Siz bu oiladasiz.")
            "too_many_families" -> tr("Siz juda koʻp oiladasiz.")
            "last_parent" -> tr("Oilada kamida bitta ota-ona qolishi kerak.")
            "telegram_not_configured" -> tr("Telegram bot hali sozlanmagan.")
            "title_required" -> tr("Vazifa nomini yozing yoki tayyor vazifani tanlang.")
            "too_many_tasks" -> tr("Vazifa juda koʻp. Eskilarini arxivlang.")
            "validation_error" -> invalid(reply)
            "permission_denied" -> tr("Buni faqat ota-ona oʻzgartira oladi.")
            "already_approved" -> tr("Bu vazifa allaqachon tasdiqlangan.")
            "reward_given" -> tr("Bu sovgʻa berilgan, uni oʻzgartirib boʻlmaydi.")
            "too_many_rewards" -> tr("Sovgʻalar juda koʻp. Avval bir nechtasini bering yoki oʻchiring.")
            "too_many_app_rules" -> tr("Ilovalar qoidasi juda koʻp.")
            "not_found" -> tr("Topilmadi. Balki oʻchirilgan.")
            "throttled" -> tr("Juda koʻp soʻrov yuborildi. Bir daqiqadan keyin urinib koʻring.")
            "try_again" -> tr("Hozir boʻlmadi. Qayta urinib koʻring.")
            "invalid_phone" -> tr("Telefon raqami notoʻgʻri. +998 dan keyin 9 ta raqam boʻlishi kerak.")
            "session_ended" -> tr("Kirish muddati tugagan. Qaytadan kiring.")
            "not_approved" -> tr("Tarbiyachi hali tasdiqlamagan.")
            "note_empty" -> tr("Xabarni toʻliq yozing.")
            "invalid_until" -> tr("Oxirgi kun bugun yoki keyinroq boʻlsin.")
            "too_many_medicines" -> tr("Dorilar juda koʻp. Tugaganlarini toʻxtating.")
            "too_many_appointments" -> tr("Qabullar juda koʻp. Boʻlganlarini belgilang.")
            "no_such_dose" -> tr("Bu dori shu vaqtda ichilmaydi.")
            "too_late" -> tr("Faqat bugungi va oxirgi ikki kungi dorilarni belgilash mumkin.")
            else -> if (reply.status >= 500) {
                tr("Serverda nosozlik ({0}). Birozdan keyin urinib koʻring.", reply.status)
            } else {
                tr("Soʻrov bajarilmadi ({0}). Qayta urinib koʻring.", reply.status)
            }
        }
    }

    /**
     * The server refused what was sent. Its "problems" give each field's reason (max_length,
     * blank, min_value...): said in plain words, since most screens have no field to point at.
     */
    private fun invalid(reply: Reply): String {
        // Every refusal from the server of this version carries "problems". Without it the server
        // is older than the app (not updated after an update of the app's code): say that, since
        // trying again would only be refused again.
        if (reply.obj != null && reply.obj?.has("problems") == false) {
            return tr("Server hali yangilanmagan, shuning uchun bu saqlanmadi. Server yangilangach qayta urinib koʻring.")
        }
        val problems = reply.obj?.optJSONObject("problems")
        val codes = problems?.keys()?.asSequence()?.map { problems.optString(it) }?.toSet().orEmpty()
        return when {
            "max_length" in codes || "max_string_length" in codes -> tr("Matn juda uzun. Qisqaroq yozing.")
            "blank" in codes || "required" in codes || "null" in codes || "min_length" in codes ->
                tr("Kerakli joy boʻsh qolgan. Toʻldirib, qayta urinib koʻring.")
            "min_value" in codes || "max_value" in codes -> tr("Bu son juda katta yoki juda kichik.")
            else -> tr("Bu oʻzgarishni saqlab boʻlmadi. Qayta urinib koʻring.")
        }
    }

    /** No answer at all: why, in words, from what failed on the way. */
    private fun offline(failure: String): String = when {
        failure == "UnknownHostException" ->
            tr("Server manzili topilmadi. Internet yoqilganini tekshiring. Internet bor boʻlsa, telefondagi DNS (Shaxsiy DNS) yoki VPN manzilni toʻsayotgan boʻlishi mumkin.")
        failure == "SocketTimeoutException" ->
            tr("Server oʻz vaqtida javob bermadi. Internet sekin boʻlishi mumkin: qayta urinib koʻring.")
        failure.contains("SSL") || failure.contains("Certificate") || failure.contains("CertPath") ->
            tr("Xavfsiz ulanish oʻrnatilmadi. Telefonning sanasi va soati toʻgʻriligini tekshiring.")
        failure == "ConnectException" || failure == "NoRouteToHostException" ->
            tr("Serverga ulanib boʻlmadi. Internet aloqasini tekshiring.")
        else -> tr("Internetga ulanib boʻlmadi. Aloqani tekshirib, qayta urinib koʻring.")
    }

    /**
     * The technical name of a failure in small print ("Texnik sabab: UnknownHostException"): what
     * to send to support when the words above do not help. Empty when the server answered.
     */
    fun detail(reply: Reply): String = when {
        reply.offline && reply.failure.isNotEmpty() -> tr("Texnik sabab: {0}", reply.failure)
        // A refusal the words above already explain (wrong code, plan limit) needs no code beside it.
        reply.status >= 500 -> tr("Texnik sabab: server {0}", reply.status) + if (reply.code.isNotEmpty()) ", ${reply.code}" else ""
        else -> ""
    }

    /** The plan by its code: the server's name is the admin's English one ("Free", "Family Premium"). */
    fun plan(code: String?): String = if (code == "premium") tr("Oila Premium") else tr("Bepul")

    /** Which limit of the plan was reached: the server names it ("children", "adults", "devices_per_child"). */
    private fun planLimit(reply: Reply): String {
        val allowed = reply.obj?.optInt("allowed") ?: 0
        return when (reply.obj?.optString("limit")) {
            "children" -> tr("Tarifingizda {0} ta bola. Koʻproq bola uchun Oila Premium kerak.", allowed)
            "adults" -> tr("Tarifingizda {0} ta katta. Koʻproq katta uchun Oila Premium kerak.", allowed)
            "devices_per_child" -> tr("Tarifingizda bir bolaga {0} ta telefon. Avval eski telefonni uzing yoki Oila Premium oling.", allowed)
            "per_app_limits" -> tr("Ilovaga alohida limit Oila Premium tarifida.")
            "zones" -> tr("Tarifingizda {0} ta zona. Koʻproq zona uchun Oila Premium kerak.", allowed)
            "youtube_whitelist" -> tr("YouTube videolar roʻyxati Oila Premium tarifida.")
            else -> tr("Tarif chegarasiga yetdingiz. Koʻproq bola, katta yoki telefon uchun Oila Premium kerak.")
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
        if (text.isNullOrEmpty() || text == "null") return tr("hali aloqa boʻlmagan")
        return try {
            val then = OffsetDateTime.parse(text).toInstant().toEpochMilli()
            val minutes = ((System.currentTimeMillis() - then) / 60_000).coerceAtLeast(0)
            when {
                minutes < 1 -> tr("hozirgina")
                minutes < 60 -> tr("{0} daqiqa oldin", minutes)
                minutes < 24 * 60 -> tr("{0} soat oldin", minutes / 60)
                else -> time(text)
            }
        } catch (e: Exception) {
            text
        }
    }

    // Getters: read in the language in use (0.12).
    private val months get() = listOf(
        tr("yanvar"), tr("fevral"), tr("mart"), tr("aprel"), tr("may"), tr("iyun"), tr("iyul"), tr("avgust"), tr("sentabr"), tr("oktabr"), tr("noyabr"), tr("dekabr"),
    )
    private val weekdays get() = listOf(tr("dushanba"), tr("seshanba"), tr("chorshanba"), tr("payshanba"), tr("juma"), tr("shanba"), tr("yakshanba"))

    /** 2026-12-02 as "2-dekabr, chorshanba". */
    fun day(text: String?): String = try {
        date(java.time.LocalDate.parse(text))
    } catch (e: Exception) {
        ""
    }

    fun date(day: java.time.LocalDate): String =
        tr("{0}-{1}, {2}", day.dayOfMonth, months[day.monthValue - 1], weekdays[day.dayOfWeek.value - 1])

    /** A moment from the server as 18:30 in this phone's time. */
    fun clock(text: String?): String = try {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(OffsetDateTime.parse(text).toInstant().toEpochMilli()))
    } catch (e: Exception) {
        ""
    }

    /** 9960 → "2:46": hours and minutes, short enough for a ring or a narrow column. */
    fun hm(seconds: Int): String {
        val m = seconds / 60
        return "${m / 60}:${"%02d".format(m % 60)}"
    }

    fun minutes(seconds: Int): String {
        val m = seconds / 60
        return when {
            m < 60 -> tr("{0} daq", m)
            m % 60 == 0 -> tr("{0} soat", m / 60)
            else -> tr("{0} soat {1} daq", m / 60, m % 60)
        }
    }

    fun repeat(code: String): String = when (code) {
        "daily" -> tr("har kuni")
        "weekdays" -> tr("dushanba–juma")
        "weekly" -> tr("haftada bir")
        else -> tr("bir marta")
    }
}
