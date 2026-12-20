package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.child.Brain
import uz.famillyapp.child.Contest
import uz.famillyapp.child.Games
import uz.famillyapp.child.GameArt

import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * A child's brain games (Aql oʻyinlari) for the parents: whether the games are on, the most points
 * a day they give, the child's level and right answers in each game, and the last week.
 * Grandparents may look; the settings are for parents.
 */
class GamesReportActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var games = JSONObject()
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Aql oʻyinlari"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "children/$child/games/") { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Aql oʻyinlari"), reply) { load() } else failed(reply)
                return@call
            }
            loaded = true
            games = reply.obj ?: JSONObject()
            draw()
        }
    }

    private fun objects(key: String): List<JSONObject> {
        val array = games.optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private fun save(body: JSONObject) {
        call("PATCH", "children/$child/games/", body) { reply ->
            if (failed(reply)) return@call
            games = reply.obj ?: games
            toast(tr("Saqlandi"))
            draw()
        }
    }

    /** The same age as in the child's profile (Bola haqida), changed from here for convenience. */
    private fun pickAge(age: Int?) {
        val ages = (3..17).toList()
        android.app.AlertDialog.Builder(this)
            .setTitle(tr("{0} necha yoshda?", name))
            .setSingleChoiceItems(ages.map { tr("{0} yosh", it) }.toTypedArray(), ages.indexOf(age)) { dialog, which ->
                dialog.dismiss()
                setAge(ages[which])
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    /** The age as a birth year (this year less the age): the games and their first levels follow it. */
    private fun setAge(age: Int) {
        val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - age
        call("PATCH", "children/$child/", JSONObject().put("birth_year", year)) { reply ->
            if (failed(reply)) return@call
            toast(tr("Saqlandi"))
            load()
        }
    }

    private fun draw() {
        clear()
        title(tr("Aql oʻyinlari"))
        page.addView(text(tr("{0} telefonida {1} ta oʻyin bor: aql oʻyinlari, jumboqlar va harakatli oʻyinlar. Yaxshi oʻynasa ball oladi, ballar sovgʻalarga yigʻiladi.", name, Brain.ALL.size), 14f, R.color.text_second))
        gap(16)
        val enabled = games.optBoolean("enabled", true)
        val daily = games.optInt("daily_points", 20)

        // --- Settings ---
        val settings = group()
        settings.addView(line(R.drawable.ic_puzzle, R.color.violet_tint, tr("Oʻyinlar yoqilgan"),
            hint = if (enabled) tr("Bola oʻyinlarni oʻz telefonida ochadi") else tr("Oʻyinlar bolaning telefonida koʻrinmaydi"),
            end = switch(enabled, locked = !parent), last = true,
            onTap = if (parent) ({ save(JSONObject().put("enabled", !enabled)) }) else null))
        page.addView(settings)
        gap(12)
        if (enabled) {
            groupTitle(tr("Kuniga oʻyinlardan koʻpi bilan"))
            if (parent) {
                val options = listOf(0, 10, 20, 30, 50).map { it.toString() to if (it == 0) tr("Ball yoʻq") else tr("{0} ball", it) }
                page.addView(choices(options, daily.toString()) { pick -> save(JSONObject().put("daily_points", pick.toInt())) })
            } else {
                page.addView(text(if (daily == 0) tr("Ball yoʻq") else tr("{0} ball", daily), 15f))
            }
            gap(6)
            page.addView(text(tr("10 tadan 7 tasi toʻgʻri boʻlsa 2–4 ball beriladi. Oʻyinlar ekran vaqtiga kiradi: qulf, dars vaqti va kunlik limit ularni ham yopadi."), 13f, R.color.text_second))
            gap(18)
        }

        // --- The family game and board ---
        val places = Games.places(games.optJSONArray("family"))
        val today = games.optJSONObject("challenge")
        val todayGame = today?.optString("game")?.takeIf { it in Brain.ALL }
        if (todayGame != null || places.size > 1) {
            groupTitle(tr("Musobaqa"))
            if (todayGame != null) {
                page.addView(text(tr("Kunning oʻyini: {0}. Bugun hamma bolalar shu oʻyinni oʻynaydi, birinchi yaxshi natija uchun +{1} ball.",
                    GameArt.name(todayGame), today?.optInt("bonus") ?: 3), 14f, R.color.text_second))
                gap(12)
            }
            if (places.size > 1) {
                page.addView(Contest.board(this, places, todayGame?.let { GameArt.name(it) }, Contest.Reader.PARENT))
                gap(6)
                page.addView(text(tr("Shu hafta oʻyinlardan yigʻilgan ballar. Har dushanba yangidan boshlanadi."), 13f, R.color.text_second))
            }
            gap(18)
        }

        // --- The child's age and the games they see ---
        val age = if (games.isNull("age") || !games.has("age")) null else games.optInt("age")
        groupTitle(tr("Bolaning yoshi"))
        // The age is kept in the child's profile (Bola haqida): one place for the games, the video
        // lessons and the calories. Here it is only shown, with the way to change it.
        val ageBox = group()
        ageBox.addView(line(R.drawable.ic_star, if (age == null) R.color.rose_tint else R.color.teal_tint,
            age?.let { tr("{0} yosh", it) } ?: tr("Yoshi kiritilmagan"),
            hint = tr("Bolaning profilida, «Bola haqida»da oʻzgartiriladi"), last = true,
            onTap = if (parent) ({ pickAge(age) }) else null))
        page.addView(ageBox)
        gap(6)
        page.addView(text(
            if (age == null) tr("Yoshni tanlang: ilova bolaga mos oʻyinlarni oldinga qoʻyadi va qiyin oʻyinlarni u oʻz oʻyinlarini yaxshi oʻynagandan keyin ochadi.")
            else tr("{0} yoshga mos oʻyinlar oldinda. Qiyinroqlari bola oʻz yoshidagi {1} ta oʻyinda yaxshi natijaga chiqqanda oʻzi ochiladi.", age, Brain.MASTERED_TO_OPEN),
            13f, R.color.text_second))
        gap(18)

        val hidden = games.optJSONArray("hidden")?.let { list -> (0 until list.length()).map { list.optString(it) } }.orEmpty()
        groupTitle(tr("Oʻyinlar"))
        page.addView(text(
            if (parent) tr("Oʻchirilgan oʻyin bolaning telefonida koʻrinmaydi. Hammasi yoqilgan boʻlsa, ilova yoshga qarab oʻzi tanlaydi.")
            else tr("Qaysi oʻyinlar ochiq: buni ota-ona tanlaydi."),
            13f, R.color.text_second))
        gap(10)
        val progress = objects("progress").associateBy { it.optString("game") }
        val list = group()
        val ordered = Brain.order(Brain.ALL, age, emptyMap())
        ordered.forEachIndexed { index, game ->
            val item = progress[game] ?: JSONObject()
            val rounds = item.optInt("rounds")
            val answered = item.optInt("answered")
            val from = tr("{0} yoshdan", Brain.fromAge(game))
            val hint = if (rounds == 0) {
                tr("{0} · hali oʻynamagan", from)
            } else {
                val share = if (answered > 0) item.optInt("correct") * 100 / answered else 0
                tr("{0} · {1}-daraja · {2} ta oʻyin · {3}% toʻgʻri", from, item.optInt("level", 1), rounds, share)
            }
            val open = game !in hidden
            list.addView(line(R.drawable.ic_puzzle, GameArt.tint(game), GameArt.name(game), hint = hint,
                end = switch(open, locked = !parent), last = index == ordered.lastIndex,
                onTap = if (parent) ({
                    val next = if (open) hidden + game else hidden - game
                    if (next.size >= Brain.ALL.size) toast(tr("Kamida bitta oʻyin ochiq qolsin")) else save(JSONObject().put("hidden", JSONArray(next.distinct())))
                }) else null))
        }
        page.addView(list)
        if (parent && hidden.isNotEmpty()) {
            gap(10)
            page.addView(Ui.button(this, tr("Hammasini ochish: ilova yoshga qarab tanlasin"), primary = false) { save(JSONObject().put("hidden", JSONArray())) })
        }
        gap(12)
        page.addView(Ui.button(this, tr("Oʻyinlarni oʻzim oʻynab koʻraman"), primary = false) { open(FamilyGamesActivity::class.java) })
        gap(18)

        // --- The last week ---
        groupTitle(tr("Oxirgi 7 kun"))
        val week = group()
        val days = objects("days")
        days.forEachIndexed { index, day ->
            val rounds = day.optInt("rounds")
            val hint = if (rounds == 0) {
                tr("Oʻynamagan")
            } else {
                tr("{0} ta oʻyin · {1}/{2} toʻgʻri · {3} daq", rounds, day.optInt("correct"), day.optInt("total"), day.optInt("minutes"))
            }
            val points = day.optInt("points")
            week.addView(line(R.drawable.ic_time, R.color.bg, Texts.day(day.optString("date")), hint = hint,
                value = if (points > 0) tr("+{0} ball", points) else "", chevron = false, last = index == days.lastIndex))
        }
        page.addView(week)
    }
}
