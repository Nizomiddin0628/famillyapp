package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast

/**
 * Aql oʻyinlari: the list of Birga's brain games with the child's level in each and today's points
 * from games, then the day's family game and the family board ([Contest]). A game opens in [GameActivity]. Then Jumboqlar ([PuzzleActivity]), and Harakatli
 * oʻyinlar: played with the body in front of the camera ([MoveGameActivity], [RunnerActivity]) or
 * with the voice ([VoiceGameActivity]).
 */
class GamesActivity : BaseActivity() {

    private companion object {
        const val ASK_CAMERA = 61
    }

    /** The camera game to open once the camera is allowed. */
    private var afterCamera: String? = null

    private lateinit var list: LinearLayout
    private var shown = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.label(this, tr("Aql oʻyinlari"), 24f, heading = true))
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
        val fingerprint = state.toString()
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
        if (challenge != null) {
            list.addView(Contest.challengeCard(this, challenge, state.family.firstOrNull { it.me }) { startGame(challenge.game) })
            list.addView(Ui.gap(this, 16))
        }
        if (state.family.size > 1) {
            list.addView(Ui.label(this, tr("Oila reytingi"), 20f, heading = true))
            list.addView(Ui.gap(this, 4))
            list.addView(Ui.label(this, tr("Shu hafta oʻyinlardan yigʻilgan ballar. Har dushanba yangidan boshlanadi."), 14f, R.color.text_second))
            list.addView(Ui.gap(this, 12))
            list.addView(Contest.board(this, state.family, challenge?.let { GameArt.name(it.game) }))
            list.addView(Ui.gap(this, 20))
        }

        for (game in Brain.GAMES) {
            list.addView(gameCard(game, state.level(game)))
            list.addView(Ui.gap(this, 10))
        }

        list.addView(Ui.gap(this, 14))
        list.addView(Ui.label(this, tr("Jumboqlar"), 20f, heading = true))
        list.addView(Ui.gap(this, 4))
        list.addView(Ui.label(this, tr("Shoshilmasdan oʻylab yechiladigan mantiqiy jumboqlar. Har bir xato natijadan 1 ball kamaytiradi."), 14f, R.color.text_second))
        list.addView(Ui.gap(this, 12))
        for (game in Brain.PUZZLES) {
            list.addView(gameCard(game, state.level(game)))
            list.addView(Ui.gap(this, 10))
        }

        list.addView(Ui.gap(this, 14))
        list.addView(Ui.label(this, tr("Harakatli oʻyinlar"), 20f, heading = true))
        list.addView(Ui.gap(this, 4))
        list.addView(Ui.label(this, tr("Telefonni tik qoʻyib, bir-ikki qadam orqaga tur: kamera seni koʻradi. Rasmlar hech qayerga yuborilmaydi."), 14f, R.color.text_second))
        list.addView(Ui.gap(this, 12))
        for (game in Brain.MOVING) {
            list.addView(gameCard(game, state.level(game)))
            list.addView(Ui.gap(this, 10))
        }
    }

    private fun startGame(game: String) {
        when (game) {
            in Brain.GAMES -> startActivity(Intent(this, GameActivity::class.java).putExtra(GameActivity.GAME, game))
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
        } else {
            startActivity(Intent(this, MoveGameActivity::class.java).putExtra(MoveGameActivity.GAME, game))
        }
    }

    private fun gameCard(game: String, level: Int): View {
        val card = Ui.card(this, radiusDp = 20)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(GameIcon(this, game).apply {
            background = Ui.rounded(this@GamesActivity, GameArt.tint(game), 14)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)))
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(this, GameArt.name(game), 17f, weight = 600))
        words.addView(Ui.label(this, GameArt.about(game), 14f, R.color.text_second))
        words.addView(Ui.label(this, tr("{0}-daraja", level), 13f, R.color.brand, weight = 600))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@GamesActivity, 14)
        })
        row.addView(Ui.chevron(this))
        card.addView(row)
        Ui.tap(card, 20) { startGame(game) }
        return card
    }
}
