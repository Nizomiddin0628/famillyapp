package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.child.AdultPlay
import uz.famillyapp.child.Brain
import uz.famillyapp.child.Contest
import uz.famillyapp.child.GameActivity
import uz.famillyapp.child.GameArt
import uz.famillyapp.child.GameFrame
import uz.famillyapp.child.Games
import uz.famillyapp.child.PuzzleActivity

import android.content.Intent
import android.os.Bundle
import org.json.JSONObject

/**
 * Oila musobaqasi for the adults: a parent or grandparent plays today's family game, or any brain
 * game or puzzle, on their own phone and stands on the family board with the children. Their rounds earn the children nothing;
 * the round is sent by [AdultPlay].
 */
class FamilyGamesActivity : Screen() {
    private val family by lazy { Session.family(this) }
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Oila musobaqasi"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        work({
            AdultPlay.flush(this)
            Api.call(this, "GET", "families/$family/games/")
        }) { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Oila musobaqasi"), reply) { load() } else failed(reply)
                return@work
            }
            loaded = true
            val json = reply.obj ?: JSONObject()
            AdultPlay.save(this, json)
            draw(json)
        }
    }

    private fun draw(json: JSONObject) {
        clear()
        title(tr("Oila musobaqasi"))
        page.addView(text(tr("Bolalaringiz oʻynaydigan oʻyinlarni oʻzingiz ham oʻynang: ular reytingda sizni koʻradi. Natijangiz bolalarning ballariga taʼsir qilmaydi."), 14f, R.color.text_second))
        gap(16)
        val places = Games.places(json.optJSONArray("family"))
        val challenge = AdultPlay.challenge(this)
        if (challenge != null) {
            page.addView(Contest.challengeCard(this, challenge, places.firstOrNull { it.me }, adult = true) { play(challenge.game) })
            gap(18)
        }
        groupTitle(tr("Hamma oʻyinlar"))
        page.addView(text(tr("Istaganini tanlang. Har oʻyinda 10 ta daraja bor: 10 tadan 8 tasi toʻgʻri boʻlsa, keyingisiga oʻtasiz."), 13f, R.color.text_second))
        gap(10)
        for (game in Brain.GAMES + Brain.PUZZLES) {
            page.addView(GameFrame.card(this, game, AdultPlay.level(this, game), adult = true) { play(game) })
            gap(10)
        }
        page.addView(text(tr("Kamera va ovoz bilan oʻynaladigan harakatli oʻyinlar faqat bolaning telefonida."), 13f, R.color.text_second))
        gap(18)
        if (places.isNotEmpty()) {
            groupTitle(tr("Oila reytingi"))
            page.addView(Contest.board(this, places, challenge?.let { GameArt.name(it.game) }, Contest.Reader.ADULT))
            gap(6)
            page.addView(text(tr("Shu hafta oʻyinlardan yigʻilgan ballar. Har dushanba yangidan boshlanadi."), 13f, R.color.text_second))
        }
    }

    private fun play(game: String) {
        val screen = if (game in Brain.PUZZLES) PuzzleActivity::class.java else GameActivity::class.java
        val key = if (game in Brain.PUZZLES) PuzzleActivity.GAME else GameActivity.GAME
        startActivity(Intent(this, screen).putExtra(key, game).putExtra(AdultPlay.EXTRA, family))
    }
}
