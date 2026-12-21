package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast

/**
 * Aql oʻyinlari: today's points from games, the day's family game, then a choice of two kinds, games
 * on the screen and games with the camera (Brain.CAMERA), remembered between visits. Then every game
 * of that kind the parents left open, in one list: the ones made for the child's age first, then the harder ones, locked until the
 * child has mastered two of their own (Brain.opens), then the family board ([Contest]). A game opens
 * in [GameActivity], [PuzzleActivity], [ArcadeActivity], the camera games ([MoveGameActivity],
 * [RunnerActivity], [BubbleGameActivity]) or [VoiceGameActivity].
 */
class GamesActivity : BaseActivity() {

    private companion object {
        const val ASK_CAMERA = 61
        const val PREFS = "games_view"
        const val CAMERA_KIND = "camera"
    }

    /** True when the child last picked the camera games. */
    private var camera = false

    /** The camera game to open once the camera is allowed. */
    private var afterCamera: String? = null

    private lateinit var list: LinearLayout
    private var shown = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        camera = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(CAMERA_KIND, false)
        val page = Ui.page(this)
        page.addView(Ui.header(this, tr("Aql oʻyinlari"), 24f))
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, tr("Har kuni bir-ikki oʻyin oʻyna: fikrlash tezlashadi, ball yigʻiladi."), 15f, R.color.text_second))
        page.addView(Ui.gap(this, 16))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
    }

    override fun onResume() {
        super.onResume()
        show()
        Sync.games(this) { runOnUiThread { if (!isFinishing) show() } }
    }

    private fun show() {
        val state = Games.state(this)
        // Games that train the child's weak subjects (the parents' marks in Kundalik) come first.
        val boosts = Focus.boosts(DiaryBook.state(this).subjects.map { Triple(it.name, it.topic, it.level) })
        val fingerprint = boosts.toString() + camera.toString() + state.toString() + Brain.ALL.joinToString { GameFrame.best(this, it).toString() }
        if (fingerprint == shown) return
        shown = fingerprint
        list.removeAllViews()
        if (!state.enabled) {
            val card = Ui.card(this)
            card.addView(Ui.label(this, tr("Ota-onang oʻyinlarni hozircha oʻchirib qoʻygan."), 16f, weight = 600))
            card.addView(Ui.label(this, tr("Oʻynamoqchi boʻlsang, ota-onangdan soʻra."), 14f, R.color.text_second))
            list.addView(card)
            return
        }

        val points = Ui.card(this, R.color.saffron_tint, radiusDp = 20)
        if (state.dailyPoints == 0) {
            points.addView(Ui.label(this, tr("Oʻyinlar uchun ball berilmaydi"), 16f, weight = 600))
            points.addView(Ui.label(this, tr("Ota-onang shunday tanlagan. Oʻynash baribir foydali."), 14f, R.color.text_second))
        } else {
            points.addView(Ui.label(this, tr("Bugun oʻyinlardan"), 14f, R.color.text_second, weight = 500))
            points.addView(Ui.label(this, tr("{0} / {1} ball", state.pointsToday, state.dailyPoints), 26f, heading = true))
            val line = if (state.pointsLeft == 0) {
                tr("Bugungi ballar yigʻildi. Oʻynayversang boʻladi, ertaga yana ball beriladi.")
            } else {
                tr("7 ta va undan koʻp toʻgʻri javob ball beradi.")
            }
            points.addView(Ui.label(this, line, 14f, R.color.text_second))
        }
        list.addView(points)
        list.addView(Ui.gap(this, 16))

        val challenge = state.challenge
        if (challenge != null && challenge.game !in state.hidden) {
            list.addView(Contest.challengeCard(this, challenge, state.family.firstOrNull { it.me }) { startGame(challenge.game) })
            list.addView(Ui.gap(this, 16))
        }

        list.addView(kinds())
        list.addView(Ui.gap(this, 18))

        // The games of the chosen kind for the child's age first, the youngest first; then the harder
        // ones, which open once the child has mastered two of their own (Brain.opens). The parents'
        // closed games are left out.
        val kind = Brain.ALL.filter { (it in Brain.CAMERA) == camera }
        val games = Brain.order(state.shown(kind), state.age, state.rounds)
        val mine = games.filter { Brain.suits(it, state.age) }.sortedBy { if (it in boosts) 0 else 1 }
        val harder = games - mine.toSet()
        list.addView(Ui.label(this, if (state.age != null) tr("Senga mos oʻyinlar") else tr("Oʻyinlar"), 20f, heading = true))
        list.addView(Ui.gap(this, 4))
        val about = when {
            camera -> tr("Telefonni tik qoʻyib, bir-ikki qadam orqaga tur: kamera harakatingni koʻradi. Rasmlar hech qayerga yuborilmaydi.")
            state.age != null -> tr("{0} yoshga moslab tanlangan.", state.age)
            else -> tr("Barmoq bilan ekranda oʻynaladi.")
        }
        list.addView(Ui.label(this, about, 14f, R.color.text_second))
        if (games.isEmpty()) {
            list.addView(Ui.gap(this, 12))
            list.addView(Ui.label(this, tr("Bu boʻlimdagi oʻyinlarni ota-onang yopib qoʻygan."), 15f, weight = 600))
        }
        list.addView(Ui.gap(this, 12))
        for (game in mine) {
            list.addView(gameCard(game, state.level(game), boosts[game]?.let { tr("{0} fanini kuchaytiradi", it) }))
            list.addView(Ui.gap(this, 10))
        }
        if (harder.isNotEmpty()) {
            val open = state.opens(harder.first())
            val done = Brain.masteredCount(state.age, state.levels, state.rounds)
            val target = minOf(Brain.startLevel(state.age) + 2, Brain.MAX_LEVEL)
            list.addView(Ui.gap(this, 14))
            list.addView(Ui.label(this, tr("Qiyinroq oʻyinlar"), 20f, heading = true))
            list.addView(Ui.gap(this, 4))
            list.addView(Ui.label(this,
                if (open) tr("Oʻz oʻyinlaringni yaxshi oʻynading, endi bular ham ochiq!")
                else tr("Yuqoridagi {0} ta oʻyinda {1}-darajaga chiqsang, bular ochiladi. Hozir: {2} / {0}.", Brain.MASTERED_TO_OPEN, target, done),
                14f, R.color.text_second))
            list.addView(Ui.gap(this, 12))
            for (game in harder) {
                val card = if (open) gameCard(game, state.level(game))
                    else GameFrame.card(this, game, state.level(game), note = tr("🔒 {0} yoshdan", Brain.fromAge(game)), onTap = null).apply { alpha = 0.6f }
                list.addView(card)
                list.addView(Ui.gap(this, 10))
            }
        }

        if (state.family.size > 1) {
            list.addView(Ui.gap(this, 14))
            list.addView(Ui.label(this, tr("Oila reytingi"), 20f, heading = true))
            list.addView(Ui.gap(this, 4))
            list.addView(Ui.label(this, tr("Shu hafta oʻyinlardan yigʻilgan ballar. Har dushanba yangidan boshlanadi."), 14f, R.color.text_second))
            list.addView(Ui.gap(this, 12))
            list.addView(Contest.board(this, state.family, challenge?.let { GameArt.name(it.game) }))
        }
    }

    /** Two big tiles: games on the screen, or games with the camera. The choice is kept for next time. */
    private fun kinds(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun tile(cameraKind: Boolean, title: String, line: String, icon: String): View {
            val on = cameraKind == camera
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.rounded(this@GamesActivity, if (on) R.color.brand_tint else R.color.card, 20).apply {
                    setStroke(Ui.dp(this@GamesActivity, if (on) 2 else 1), getColor(if (on) R.color.brand else R.color.line))
                }
                setPadding(Ui.dp(this@GamesActivity, 12), Ui.dp(this@GamesActivity, 14), Ui.dp(this@GamesActivity, 12), Ui.dp(this@GamesActivity, 14))
                contentDescription = title
                isSelected = on
            }
            tile.addView(GameIcon(this, icon), LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)))
            tile.addView(Ui.gap(this, 8))
            tile.addView(Ui.label(this, title, 16f, if (on) R.color.brand_text else R.color.text, heading = true).apply { gravity = Gravity.CENTER })
            tile.addView(Ui.label(this, line, 12f, R.color.text_second).apply { gravity = Gravity.CENTER })
            Ui.tap(tile, 20) {
                if (camera != cameraKind) {
                    camera = cameraKind
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(CAMERA_KIND, camera).apply()
                    show()
                }
            }
            return tile
        }
        row.addView(tile(false, tr("Ekranda"), tr("Barmoq bilan oʻynaladi"), Brain.CATCH),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@GamesActivity, 10) })
        row.addView(tile(true, tr("Kamera bilan"), tr("Butun tanang bilan harakat"), Brain.BUBBLES),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun startGame(game: String) {
        when (game) {
            in Brain.GAMES -> startActivity(Intent(this, GameActivity::class.java).putExtra(GameActivity.GAME, game))
            in Brain.ARCADE -> startActivity(Intent(this, ArcadeActivity::class.java).putExtra(ArcadeActivity.GAME, game))
            in Brain.PUZZLES -> startActivity(Intent(this, PuzzleActivity::class.java).putExtra(PuzzleActivity.GAME, game))
            Brain.VOICE -> startActivity(Intent(this, VoiceGameActivity::class.java))
            else -> {
                if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
                    Toast.makeText(this, tr("Bu telefonda kamera yoʻq"), Toast.LENGTH_SHORT).show()
                    return
                }
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    startCamera(game)
                } else {
                    afterCamera = game
                    requestPermissions(arrayOf(Manifest.permission.CAMERA), ASK_CAMERA)
                }
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != ASK_CAMERA) return
        val game = afterCamera ?: return
        afterCamera = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startCamera(game)
        } else {
            Toast.makeText(this, tr("Bu oʻyin uchun kamera ruxsati kerak"), Toast.LENGTH_LONG).show()
        }
    }

    private fun startCamera(game: String) {
        if (game == Brain.RUNNER) {
            startActivity(Intent(this, RunnerActivity::class.java))
        } else if (game == Brain.BUBBLES) {
            startActivity(Intent(this, BubbleGameActivity::class.java))
        } else if (game == Brain.NINJA) {
            startActivity(Intent(this, NinjaGameActivity::class.java))
        } else if (game == Brain.WALL) {
            startActivity(Intent(this, WallGameActivity::class.java))
        } else {
            startActivity(Intent(this, MoveGameActivity::class.java).putExtra(MoveGameActivity.GAME, game))
        }
    }

    private fun gameCard(game: String, level: Int, note: String? = null): View = GameFrame.card(this, game, level, note = note) { startGame(game) }
}
