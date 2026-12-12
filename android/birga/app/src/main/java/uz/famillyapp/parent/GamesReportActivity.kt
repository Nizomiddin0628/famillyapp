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
                gap(10)
                page.addView(Ui.button(this, tr("Oʻzim ham oʻynayman"), primary = false) { open(FamilyGamesActivity::class.java) })
                gap(12)
            }
            if (places.size > 1) {
                page.addView(Contest.board(this, places, todayGame?.let { GameArt.name(it) }, Contest.Reader.PARENT))
                gap(6)
                page.addView(text(tr("Shu hafta oʻyinlardan yigʻilgan ballar. Har dushanba yangidan boshlanadi."), 13f, R.color.text_second))
            }
            gap(18)
        }

        // --- Each game ---
        groupTitle(tr("Oʻyinlar"))
        val progress = objects("progress").associateBy { it.optString("game") }
        val list = group()
        Brain.ALL.forEachIndexed { index, game ->
            val item = progress[game] ?: JSONObject()
            val rounds = item.optInt("rounds")
            val answered = item.optInt("answered")
            val hint = if (rounds == 0) {
                tr("{0}-darajadan boshlaydi · hali oʻynamagan", item.optInt("level", 1))
            } else {
                val share = if (answered > 0) item.optInt("correct") * 100 / answered else 0
                tr("{0}-daraja · {1} ta oʻyin · {2}% toʻgʻri", item.optInt("level", 1), rounds, share)
            }
            list.addView(line(R.drawable.ic_puzzle, GameArt.tint(game), GameArt.name(game), hint = hint,
                chevron = false, last = index == Brain.ALL.lastIndex))
        }
        page.addView(list)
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
