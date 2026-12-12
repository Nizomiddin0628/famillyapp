package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The child's home screen: today's screen time, today's tasks, the points, the SOS button and the
 * page that says what the parents see. It also decides which screen comes first: pairing,
 * permissions or this one.
 */
class MainActivity : BaseActivity() {

    private companion object {
        const val REQUEST_PHOTO = 7
        const val ASK_CAMERA = 8
        /** The permissions screen is shown again once when a version asks for something new (0.2: location). */
        const val SETUP_VERSION = 2L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var hello: TextView
    private lateinit var usedView: TextView
    private lateinit var limitView: TextView
    private lateinit var leftView: TextView
    private lateinit var bonusView: TextView
    private lateinit var bar: ProgressBar
    private lateinit var tasksBox: LinearLayout
    private lateinit var pointsView: TextView
    private lateinit var nextRewardView: TextView
    private lateinit var sosButton: TextView
    private lateinit var stateView: TextView
    private lateinit var contactView: TextView
    private lateinit var webCard: LinearLayout
    private lateinit var webLine: TextView
    private lateinit var webGap: View
    private lateinit var gamesCard: LinearLayout
    private lateinit var gamesLine: TextView
    private lateinit var gamesGap: View
    private lateinit var wordsCard: LinearLayout
    private lateinit var wordsLine: TextView
    private lateinit var wordsGap: View
    private lateinit var langCard: LinearLayout
    private lateinit var langLine: TextView
    private lateinit var langGap: View
    private lateinit var diaryCard: LinearLayout
    private lateinit var diaryLine: TextView
    private lateinit var diaryGap: View
    private lateinit var careCard: LinearLayout
    private lateinit var careBox: LinearLayout
    private lateinit var careGap: View
    private var shownCare = ""
    private var shownLists = ""
    private var listsAskedAt = 0L
    private var sosBusy = false
    /** The task whose photo waits for the camera permission. */
    private var waitingPhoto: Pair<TaskItem, String>? = null

    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 2_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)

        hello = Ui.label(this, "", 24f, heading = true)
        page.addView(hello)
        page.addView(Ui.gap(this, 16))

        // --- Screen time ---
        val time = Ui.card(this, radiusDp = 20)
        time.addView(Ui.label(this, tr("Bugungi ekran vaqti"), 14f, R.color.text_second, weight = 500))
        usedView = Ui.label(this, "", 34f, heading = true).apply { setPadding(0, Ui.dp(this@MainActivity, 6), 0, 0) }
        time.addView(usedView)
        limitView = Ui.label(this, "", 15f, R.color.text_second)
        time.addView(limitView)
        bar = progress(R.color.brand, R.color.brand_tint)
        time.addView(
            bar,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 10)).apply {
                topMargin = Ui.dp(this@MainActivity, 14)
                bottomMargin = Ui.dp(this@MainActivity, 10)
            },
        )
        leftView = Ui.label(this, "", 16f, weight = 600)
        time.addView(leftView)
        bonusView = Ui.label(this, "", 14f, R.color.text_second)
        time.addView(bonusView)
        page.addView(time)
        page.addView(Ui.gap(this, 12))

        // --- Today's medicines and the next doctor's visits (Dori, shifokor va emlash) ---
        careCard = Ui.card(this, radiusDp = 20)
        val careHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        careHead.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_pill)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text))
            val inset = Ui.dp(this@MainActivity, 9)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(this@MainActivity, R.color.rose_tint, 12)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
        careHead.addView(Ui.label(this, tr("Dorilar va shifokor"), 17f, weight = 600), LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
        ).apply { leftMargin = Ui.dp(this@MainActivity, 12) })
        careCard.addView(careHead)
        careBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        careCard.addView(careBox)
        page.addView(careCard)
        careGap = Ui.gap(this, 12)
        page.addView(careGap)

        // --- The sites and videos the parents allow (Birga's safe internet) ---
        webCard = Ui.card(this, radiusDp = 20)
        val webRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        webRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_globe)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text))
            val inset = Ui.dp(this@MainActivity, 9)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(this@MainActivity, R.color.brand_tint, 12)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
        val webWords = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        webWords.addView(Ui.label(this, tr("Saytlar va videolar"), 17f, weight = 600))
        webLine = Ui.label(this, "", 14f, R.color.text_second)
        webWords.addView(webLine)
        webRow.addView(webWords, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@MainActivity, 12)
        })
        webRow.addView(Ui.chevron(this))
        webCard.addView(webRow)
        Ui.tap(webCard, 20) { startActivity(Intent(this@MainActivity, WebActivity::class.java)) }
        page.addView(webCard)
        webGap = Ui.gap(this, 12)
        page.addView(webGap)

        // --- Birga's brain games (Aql oʻyinlari) ---
        gamesCard = Ui.card(this, radiusDp = 20)
        val gamesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        gamesRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_puzzle)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text))
            val inset = Ui.dp(this@MainActivity, 9)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(this@MainActivity, R.color.violet_tint, 12)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
        val gamesWords = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        gamesWords.addView(Ui.label(this, tr("Aql oʻyinlari"), 17f, weight = 600))
        gamesLine = Ui.label(this, "", 14f, R.color.text_second)
        gamesWords.addView(gamesLine)
        gamesRow.addView(gamesWords, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@MainActivity, 12)
        })
        gamesRow.addView(Ui.chevron(this))
        gamesCard.addView(gamesRow)
        Ui.tap(gamesCard, 20) { startActivity(Intent(this@MainActivity, GamesActivity::class.java)) }
        page.addView(gamesCard)
        gamesGap = Ui.gap(this, 20)
        page.addView(gamesGap)

        // --- Soʻz yodlash ---
        wordsCard = Ui.card(this, radiusDp = 20)
        val wordsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        wordsRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_book)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text))
            val inset = Ui.dp(this@MainActivity, 9)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(this@MainActivity, R.color.teal_tint, 12)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
        val wordsWords = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wordsWords.addView(Ui.label(this, tr("Soʻz yodlash"), 17f, weight = 600))
        wordsLine = Ui.label(this, "", 14f, R.color.text_second)
        wordsWords.addView(wordsLine)
        wordsRow.addView(wordsWords, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@MainActivity, 12)
        })
        wordsRow.addView(Ui.chevron(this))
        wordsCard.addView(wordsRow)
        Ui.tap(wordsCard, 20) { startActivity(Intent(this@MainActivity, WordsActivity::class.java)) }
        page.addView(wordsCard)
        wordsGap = Ui.gap(this, 20)
        page.addView(wordsGap)

        // --- Tillar ---
        langCard = Ui.card(this, radiusDp = 20)
        val langRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        langRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_language)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text))
            val inset = Ui.dp(this@MainActivity, 9)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(this@MainActivity, R.color.violet_tint, 12)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
        val langWords = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        langWords.addView(Ui.label(this, tr("Tillar"), 17f, weight = 600))
        langLine = Ui.label(this, "", 14f, R.color.text_second)
        langWords.addView(langLine)
        langRow.addView(langWords, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@MainActivity, 12)
        })
        langRow.addView(Ui.chevron(this))
        langCard.addView(langRow)
        Ui.tap(langCard, 20) { startActivity(Intent(this@MainActivity, LanguagesActivity::class.java)) }
        page.addView(langCard)
        langGap = Ui.gap(this, 20)
        page.addView(langGap)

        // --- Kundalik ---
        diaryCard = Ui.card(this, radiusDp = 20)
        val diaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        diaryRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_school)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text))
            val inset = Ui.dp(this@MainActivity, 9)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(this@MainActivity, R.color.teal_tint, 12)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
        val diaryWords = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        diaryWords.addView(Ui.label(this, tr("Kundalik"), 17f, weight = 600))
        diaryLine = Ui.label(this, "", 14f, R.color.text_second)
        diaryWords.addView(diaryLine)
        diaryRow.addView(diaryWords, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@MainActivity, 12)
        })
        diaryRow.addView(Ui.chevron(this))
        diaryCard.addView(diaryRow)
        Ui.tap(diaryCard, 20) { startActivity(Intent(this@MainActivity, DiaryActivity::class.java)) }
        page.addView(diaryCard)
        diaryGap = Ui.gap(this, 20)
        page.addView(diaryGap)

        // --- Today's tasks ---
        page.addView(Ui.label(this, tr("Bugungi vazifalar"), 19f, heading = true))
        page.addView(Ui.gap(this, 10))
        tasksBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(tasksBox)
        page.addView(Ui.gap(this, 10))

        // --- Points ---
        val points = Ui.card(this, R.color.saffron_tint, radiusDp = 20)
        Ui.tap(points, 20) { startActivity(Intent(this@MainActivity, RewardsActivity::class.java)) }
        points.addView(Ui.label(this, tr("Ballaring"), 14f, R.color.text_second, weight = 500))
        pointsView = Ui.label(this, "0", 34f, heading = true)
        points.addView(pointsView)
        nextRewardView = Ui.label(this, "", 15f)
        points.addView(nextRewardView)
        points.addView(Ui.gap(this, 6))
        points.addView(Ui.label(this, tr("Sovgʻalarni koʻrish"), 14f, R.color.brand_text, weight = 600))
        page.addView(points)
        page.addView(Ui.gap(this, 12))

        // --- SOS ---
        sosButton = Ui.label(this, tr("SOS"), 30f, R.color.on_danger, heading = true, weight = 800).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@MainActivity, 72)
            background = Ui.rounded(this@MainActivity, R.color.danger, 16)
            Ui.tap(this, 16, onDark = true) { askSos() }
        }
        page.addView(sosButton)
        page.addView(
            Ui.label(this, tr("Xavf boʻlsa yoki yordam kerak boʻlsa bos"), 13f, R.color.text_second).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 6), 0, 0)
            },
        )
        page.addView(Ui.gap(this, 16))

        // --- Protection ---
        val state = Ui.card(this, R.color.teal_tint)
        stateView = Ui.label(this, "", 16f, weight = 600)
        state.addView(stateView)
        contactView = Ui.label(this, "", 13f, R.color.text_second).apply { setPadding(0, Ui.dp(this@MainActivity, 4), 0, 0) }
        state.addView(contactView)
        page.addView(state)
        page.addView(Ui.gap(this, 12))

        page.addView(Ui.button(this, tr("Ota-onam nimani koʻradi")) { startActivity(Intent(this, AboutActivity::class.java)) })
        page.addView(Ui.gap(this, 10))
        page.addView(Ui.button(this, tr("Ruxsatlar"), primary = false) {
            startActivity(Intent(this, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_REVIEW, true))
        })
        page.addView(Ui.gap(this, 10))
        // The child's own language (0.12): the screens, the protection notice and the reminders.
        page.addView(Ui.button(this, tr("Til: {0}", uz.famillyapp.Lang.name(uz.famillyapp.Lang.chosen(this))), primary = false) { pickLanguage() })

        page.addView(Ui.gap(this, 24))
        if (uz.famillyapp.Dev.on(this)) {
            // The journal is how we learn what each phone model does to the service. A developer's
            // tool: on a test build (and for the team) only, a family's child never sees it.
            page.addView(Ui.label(this, tr("Sinov uchun"), 13f, R.color.text_second, weight = 600))
            page.addView(Ui.gap(this, 6))
            page.addView(Ui.button(this, tr("Jurnalni yuborish"), primary = false) { shareJournal() })
            page.addView(Ui.gap(this, 10))
            page.addView(Ui.button(this, tr("Sinov rejimi: kim boʻlib koʻrish"), primary = false) { uz.famillyapp.Dev.open(this) })
            page.addView(Ui.gap(this, 10))
        }
        page.addView(
            Ui.label(this, tr("Versiya {0}", Config.APP_VERSION), 12f, R.color.text_second).apply {
                gravity = Gravity.CENTER
            },
        )
        ChildMenu.show(this, page, ChildMenu.TODAY)
    }

    override fun onResume() {
        super.onResume()
        when {
            // The other screen takes this one's place (and comes back here when it is done),
            // so Back on it leaves the app instead of landing here and being sent away again.
            Store.status(this) != Store.ACTIVE -> {
                startActivity(Intent(this, PairActivity::class.java))
                finish()
                return
            }
            !Permissions.complete(this) || Store.getLong(this, Store.SETUP_VERSION) < SETUP_VERSION -> {
                startActivity(Intent(this, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_VERSION, SETUP_VERSION))
                finish()
                return
            }
        }
        // Push: the token goes with the next heartbeat.
        uz.famillyapp.lib.Push.refresh(this)
        // If Android or the phone maker killed the service, opening the app brings it back.
        if (!GuardService.isRunning) GuardService.start(this, "app opened")
        HeartbeatReceiver.schedule(this)
        Sync.rules(this)
        listsAskedAt = 0L
        handler.post(refresher)
    }

    override fun onPause() {
        handler.removeCallbacks(refresher)
        super.onPause()
    }

    private fun refresh() {
        if (Store.status(this) != Store.ACTIVE) {
            // A parent disconnected the phone while this screen was open.
            handler.removeCallbacks(refresher)
            startActivity(Intent(this, PairActivity::class.java))
            finish()
            return
        }
        hello.text = tr("Salom, {0}!", Store.childName(this))
        val rules = Store.rules(this)
        val now = TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime())
        val used = if (GuardService.isRunning) GuardService.usedSeconds else 0
        usedView.text = duration(used)

        val limit = rules?.let { Decider.limitSeconds(it, now) }
        val locked = rules?.lockedUntil?.takeIf { it > now }
        if (limit == null) {
            limitView.text = tr("Bugun cheklov yoʻq")
            bar.progress = 0
            leftView.text = ""
        } else {
            limitView.text = tr("{0} dan", duration(limit))
            bar.progress = if (limit == 0) 1000 else (used.toLong() * 1000 / limit).toInt().coerceIn(0, 1000)
            val left = limit - used
            leftView.text = if (left > 0) tr("{0} qoldi", duration(left)) else tr("Bugungi vaqt tugadi")
            leftView.setTextColor(getColor(if (left > 0) R.color.text else R.color.danger))
        }
        val allowed = Store.allowed(this)
        val lessons = allowed.open(allowed.sites, now).size + allowed.open(allowed.videos, now).size
        val showWeb = lessons > 0 || allowed.webFilter || allowed.youtubeFilter || allowed.studying(now)
        webCard.visibility = if (showWeb) View.VISIBLE else View.GONE
        webGap.visibility = webCard.visibility
        webLine.text = when {
            allowed.studying(now) -> tr("Dars vaqti: {0} gacha", clock(allowed.studyUntil ?: 0L, rules?.zone ?: ""))
            lessons == 0 -> tr("Ota-onang hali qoʻshmagan")
            else -> tr("{0} ta ochiq", lessons)
        }
        val games = Games.state(this)
        gamesCard.visibility = if (games.enabled) View.VISIBLE else View.GONE
        gamesGap.visibility = gamesCard.visibility
        gamesLine.text = if (games.dailyPoints > 0) {
            tr("Bugun: {0} / {1} ball", games.pointsToday, games.dailyPoints)
        } else {
            tr("Fikrlashni charxlaydigan oʻyinlar")
        }
        val words = WordBook.state(this)
        wordsCard.visibility = if (words.enabled) View.VISIBLE else View.GONE
        wordsGap.visibility = wordsCard.visibility
        wordsLine.text = when {
            words.words.isEmpty() -> tr("Bugungi soʻzlar tugadi")
            words.dailyPoints > 0 -> tr("Bugun {0} ta soʻz · {1} / {2} ball", words.words.size, words.pointsToday, words.dailyPoints)
            else -> tr("Bugun {0} ta soʻz", words.words.size)
        }
        val lang = LangBook.state(this)
        langCard.visibility = if (lang.enabled) View.VISIBLE else View.GONE
        langGap.visibility = langCard.visibility
        val lessonsDone = lang.passed.count { Course.lesson(it)?.lang in lang.languages }
        val lessonsAll = lang.languages.sumOf { Course.lessons(it).size }
        langLine.text = if (lang.dailyPoints > 0) {
            tr("{0} / {1} dars · bugun {2} / {3} ball", lessonsDone, lessonsAll, lang.pointsToday, lang.dailyPoints)
        } else {
            tr("{0} / {1} dars oʻtildi", lessonsDone, lessonsAll)
        }
        val diary = DiaryBook.state(this)
        // Shown once the parents have put in the school's subjects: an empty diary is theirs to fill.
        diaryCard.visibility = if (diary.subjects.isNotEmpty()) View.VISIBLE else View.GONE
        diaryGap.visibility = diaryCard.visibility
        val school = Diary.schoolDay(diary.today)
        val lessonsThen = Diary.lessons(diary.timetable, Diary.weekday(school)).size
        val homeworkLeft = Diary.open(diary.homework, diary.today).size
        diaryLine.text = when {
            homeworkLeft > 0 -> tr("{0} ta uy vazifasi bajarilmagan", homeworkLeft)
            lessonsThen > 0 && school == diary.today -> tr("Bugun {0} ta dars", lessonsThen)
            lessonsThen > 0 -> tr("Dushanba {0} ta dars", lessonsThen)
            else -> tr("Dars jadvali, uy vazifasi va baholar")
        }
        val bonus = if (rules != null && rules.date == Decider.today(rules.zone, now)) rules.bonusMinutes else 0
        bonusView.text = if (bonus > 0) tr("Vazifalar uchun qoʻshimcha: +{0} daqiqa", bonus) else ""

        stateView.text = when {
            !GuardService.isRunning -> tr("Himoya ishlamayapti. Ilovani yopib, qayta oching.")
            rules == null -> tr("Qoidalar hali yuklanmadi. Internetni tekshiring.")
            locked != null -> tr("Telefon {0} gacha qulflangan", clock(locked, rules.zone))
            else -> tr("Himoya yoqilgan")
        }
        val contact = Store.getLong(this, Store.LAST_CONTACT)
        contactView.text = if (contact == 0L) {
            tr("Server bilan hali aloqa boʻlmadi")
        } else {
            tr("Server bilan oxirgi aloqa: {0}", SimpleDateFormat("dd.MM HH:mm", Locale.US).format(Date(contact)))
        }

        val uptime = SystemClock.elapsedRealtime()
        if (listsAskedAt == 0L || uptime - listsAskedAt >= Config.LISTS_EVERY_MS) {
            listsAskedAt = uptime
            Sync.lists(this) { runOnUiThread { showLists() } }
            Sync.care(this)
            Sync.games(this)
            Sync.words(this)
            Sync.languages(this)
            Sync.diary(this)
        }
        showLists()
        showCare()
    }

    /** Today's doses with an "Ichdim" button, and the visits of the coming week. Drawn again only when something changed. */
    private fun showCare() {
        val now = CareReminders.now()
        val zone = CareReminders.zone(this)
        val doses = CareReminders.today(this)
        val visits = Care.soon(CareReminders.visits(this), now)
        // A dose can be marked from an hour before its time; the minute decides when that starts.
        val key = doses.joinToString { "${it.key}${it.taken}${it.late}" } + visits.joinToString { "${it.id}${it.at}" } + (now / 60_000L)
        if (key == shownCare) return
        shownCare = key
        val show = doses.isNotEmpty() || visits.isNotEmpty()
        careCard.visibility = if (show) View.VISIBLE else View.GONE
        careGap.visibility = careCard.visibility
        careBox.removeAllViews()
        for (dose in doses) {
            careBox.addView(Ui.gap(this, 12))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val what = listOf(dose.medicine.name, dose.medicine.dose).filter { it.isNotBlank() }.joinToString(", ")
            words.addView(Ui.label(this, "${dose.time}  $what", 16f, weight = 600))
            val state = when {
                dose.taken -> tr("Ichildi") to R.color.teal
                dose.late -> tr("Vaqti oʻtdi, ichib, belgilang") to R.color.danger
                else -> (dose.medicine.note.ifBlank { tr("Hali vaqti kelmadi") }) to R.color.text_second
            }
            words.addView(Ui.label(this, state.first, 14f, state.second))
            row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val time = java.time.ZonedDateTime.of(java.time.LocalDate.parse(dose.date), java.time.LocalTime.parse(dose.time), zone).toInstant().toEpochMilli()
            if (!dose.taken && time - now <= Care.HOUR_MS) {
                row.addView(Ui.button(this, tr("Ichdim")) {
                    CareReminders.take(this, dose.medicine.id, dose.date, dose.time)
                    shownCare = ""
                    showCare()
                })
            }
            careBox.addView(row)
        }
        val day = SimpleDateFormat("dd.MM HH:mm", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone(zone) }
        for (visit in visits) {
            careBox.addView(Ui.gap(this, 12))
            val title = if (visit.kind == "vaccine") tr("Emlash: {0}", visit.title) else tr("Shifokor: {0}", visit.title)
            careBox.addView(Ui.label(this, title, 16f, weight = 600))
            careBox.addView(Ui.label(this, listOf(day.format(Date(visit.at)), visit.place).filter { it.isNotBlank() }.joinToString(" · "), 14f, R.color.text_second))
        }
    }

    // --- Tasks and points ------------------------------------------------------------------------

    /** Draws the tasks and the points again, only when something changed (the list keeps its place). */
    private fun showLists() {
        val tasksJson = Store.getString(this, Store.TASKS)
        val rewardsJson = Store.getString(this, Store.REWARDS)
        val waiting = Queues.items(this, Queues.SUBMISSIONS).map { it.optString("task") }.toSet()
        val key = tasksJson + "|" + rewardsJson + "|" + waiting.sorted().joinToString(",")
        if (key == shownLists) return
        shownLists = key

        val list = Queues.parse(tasksJson)
        val day = list?.optString("date").orEmpty()
        val tasks = Lists.tasks(list)
        tasksBox.removeAllViews()
        if (tasks.isEmpty()) {
            val empty = Ui.card(this)
            empty.addView(Ui.label(this, tr("Bugun vazifa yoʻq. Ota-onang vazifa bersa, shu yerda chiqadi."), 15f, R.color.text_second))
            tasksBox.addView(empty)
        }
        for (task in tasks) {
            tasksBox.addView(taskCard(task, day, task.id in waiting))
            tasksBox.addView(Ui.gap(this, 10))
        }

        val rewards = Queues.parse(rewardsJson)
        pointsView.text = (rewards?.optInt("points_balance") ?: 0).toString()
        val open = Lists.rewards(rewards).filter { it.status != "given" }
        val reached = open.firstOrNull { it.status == "reached" }
        val next = open.filter { it.status == "active" }.minByOrNull { it.needed }
        nextRewardView.text = when {
            reached != null -> tr("«{0}» ga yetding! Ota-onangga ayt.", reached.title)
            next != null -> tr("«{0}» uchun yana {1} ball", next.title, next.needed)
            else -> tr("Ota-onang hali sovgʻa qoʻshmagan")
        }
    }

    private fun taskCard(task: TaskItem, day: String, sending: Boolean): View {
        val card = Ui.card(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // The task's kind as one of the app's own icons (emoji until design v3: they look
        // different on every phone and made the list look like a template).
        val badge = ImageView(this).apply {
            setImageResource(icon(task.category))
            imageTintList = ColorStateList.valueOf(getColor(R.color.text))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val inset = Ui.dp(this@MainActivity, 12)
            setPadding(inset, inset, inset, inset)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(getColor(tint(task.category)))
            }
        }
        row.addView(badge, LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)))
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 14), 0, 0, 0)
        }
        text.addView(Ui.label(this, task.title, 17f, weight = 600))
        val reward = if (task.bonusMinutes > 0) {
            tr("+{0} ball · +{1} daqiqa", task.points, task.bonusMinutes)
        } else {
            tr("+{0} ball", task.points)
        }
        text.addView(Ui.label(this, reward, 14f, R.color.text_second))
        row.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row)

        val status: Pair<String, Int>? = when {
            sending -> tr("Yuborilmoqda…") to R.color.text_second
            task.status == "pending" -> tr("Ota-onang tekshiryapti") to R.color.brand_text
            task.status == "approved" -> tr("Tasdiqlandi: +{0} ball", task.pointsAwarded) to R.color.teal
            task.status == "rejected" && task.note.isNotEmpty() -> tr("Qaytarildi: {0}", task.note) to R.color.danger
            task.status == "rejected" -> tr("Qaytarildi. Yana bir bor bajarib koʻr.") to R.color.danger
            else -> null
        }
        if (status != null) {
            card.addView(Ui.gap(this, 10))
            card.addView(Ui.label(this, status.first, 15f, status.second, weight = 600))
        }
        val canHandIn = !sending && (task.status == null || task.status == "rejected")
        if (canHandIn && task.exercise.isNotEmpty()) {
            // An exercise is handed in by counting it: the phone does that on the next screen.
            card.addView(Ui.gap(this, 12))
            card.addView(Ui.button(this, tr("Boshlash: kamera sanaydi")) {
                startActivity(
                    Intent(this, uz.famillyapp.health.ExerciseActivity::class.java)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_CODE, task.exercise)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_TARGET, task.exerciseTarget)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_TASK, task.id)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_TITLE, task.title)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_POINTS, task.points)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_WHO, uz.famillyapp.health.HealthSync.CHILD),
                )
            })
        } else if (canHandIn) {
            card.addView(Ui.gap(this, 12))
            val label = when {
                task.status == "rejected" -> tr("Qayta yuborish")
                task.requiresPhoto -> tr("Rasmga olish")
                else -> tr("Bajardim")
            }
            card.addView(Ui.button(this, label) {
                if (task.requiresPhoto) takePhoto(task, day) else Sync.submit(this, task.id, task.title, day, "")
                shownLists = ""
                showLists()
            })
        }
        return card
    }

    private fun icon(category: String): Int = when (category) {
        "study" -> R.drawable.ic_book
        "sport" -> R.drawable.ic_run
        "hygiene" -> R.drawable.ic_drop
        "family" -> R.drawable.ic_heart
        else -> R.drawable.ic_home
    }

    private fun tint(category: String): Int = when (category) {
        "study", "hygiene" -> R.color.teal_tint
        "sport" -> R.color.saffron_tint
        else -> R.color.brand_tint
    }

    // --- Task photo --------------------------------------------------------------------------------

    private fun takePhoto(task: TaskItem, day: String) {
        val capture = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        @Suppress("DEPRECATION")
        val cameras = packageManager.queryIntentActivities(capture, 0).map { it.activityInfo.packageName }.toSet()
        if (cameras.isEmpty()) {
            Toast.makeText(this, tr("Bu telefonda kamera ilovasi topilmadi"), Toast.LENGTH_LONG).show()
            return
        }
        // Since 0.9 the app may use the camera itself (counting exercises), so its manifest asks for
        // CAMERA. Android then lets the phone's camera app take a photo for it only once that is allowed.
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            waitingPhoto = task to day
            requestPermissions(arrayOf(Manifest.permission.CAMERA), ASK_CAMERA)
            return
        }
        val (file, uri) = Photos.newPhoto(this)
        capture.putExtra(MediaStore.EXTRA_OUTPUT, uri)
        capture.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Remembered on disk: the camera may close this screen while it is open.
        val note = JSONObject().put("task", task.id).put("title", task.title).put("date", day).put("photo", file.name)
        Store.setString(this, Store.CAPTURE, note.toString())
        GuardService.allowForAWhile(cameras)
        try {
            startActivityForResult(capture, REQUEST_PHOTO)
        } catch (e: Exception) {
            GuardService.endPass()
            Toast.makeText(this, tr("Bu telefonda kamera ilovasi topilmadi"), Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != ASK_CAMERA) return
        val waiting = waitingPhoto ?: return
        waitingPhoto = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            takePhoto(waiting.first, waiting.second)
        } else {
            Toast.makeText(this, tr("Rasm olish uchun kameraga ruxsat ber. Soʻralmasa: Sozlamalar → Ilovalar → Birga → Ruxsatlar → Kamera."), Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("The platform's own Activity, without libraries: this is how it returns a result.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PHOTO) return
        GuardService.endPass()
        val note = Queues.parse(Store.getString(this, Store.CAPTURE)) ?: return
        Store.setString(this, Store.CAPTURE, "")
        val name = note.optString("photo")
        val file = Photos.fileFor(this, name) ?: return
        if (resultCode != RESULT_OK) {
            file.delete()
            return
        }
        val app = applicationContext
        Thread {
            if (Photos.shrink(file)) {
                Sync.submit(app, note.optString("task"), note.optString("title"), note.optString("date"), name)
            } else {
                file.delete()
                runOnUiThread { Toast.makeText(app, tr("Rasm saqlanmadi. Yana bir bor urinib koʻr."), Toast.LENGTH_LONG).show() }
            }
            runOnUiThread {
                shownLists = ""
                showLists()
            }
        }.start()
    }

    // --- SOS ---------------------------------------------------------------------------------------

    private fun askSos() {
        if (sosBusy) return
        AlertDialog.Builder(this)
            .setTitle(tr("SOS yuborilsinmi?"))
            .setMessage(tr("Ota-onangga darhol xabar boradi. Joylashuvga ruxsat bergan boʻlsang, qayerdaliging ham."))
            .setPositiveButton(tr("Yuborish")) { _, _ -> sendSos() }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    private fun sendSos() {
        sosBusy = true
        sosButton.text = tr("Yuborilmoqda…")
        val app = applicationContext
        Thread {
            val location = Places.current(app, 6_000)
            Sync.sos(app, location) { sent ->
                runOnUiThread {
                    sosBusy = false
                    sosButton.text = tr("SOS")
                    if (isFinishing) return@runOnUiThread
                    if (sent) {
                        Toast.makeText(this, tr("SOS yuborildi. Ota-onangga xabar ketdi."), Toast.LENGTH_LONG).show()
                    } else {
                        AlertDialog.Builder(this)
                            .setMessage(tr("Internet yoʻq. SOS internet paydo boʻlishi bilan yuboriladi. Iloji boʻlsa, ota-onangga qoʻngʻiroq qil."))
                            .setPositiveButton(tr("Qoʻngʻiroq qilish")) { _, _ -> openDialer() }
                            .setNegativeButton(tr("Yaxshi"), null)
                            .show()
                    }
                }
            }
        }.start()
    }

    private fun openDialer() {
        try {
            startActivity(Intent(Intent.ACTION_DIAL))
        } catch (e: Exception) {
            // No phone app: nothing more can be done from here.
        }
    }

    // --- Helpers -----------------------------------------------------------------------------------

    private fun progress(color: Int, background: Int): ProgressBar =
        ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = getColorStateList(color)
            progressBackgroundTintList = getColorStateList(background)
        }

    private fun duration(seconds: Int): String {
        val minutes = seconds / 60
        return if (minutes >= 60) {
            tr("{0} soat {1} daq", minutes / 60, minutes % 60)
        } else {
            tr("{0} daq", minutes)
        }
    }

    private fun clock(time: Long, zone: String): String {
        val format = SimpleDateFormat("HH:mm", Locale.US)
        format.timeZone = java.util.TimeZone.getTimeZone(Decider.zoneOf(zone))
        return format.format(Date(time))
    }

    private fun deviceLine(): String =
        tr("{0} {1}, Android {2} (API {3}), ilova {4}", Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT, Config.APP_VERSION)

    private fun pickLanguage() {
        val langs = uz.famillyapp.L.ALL
        val current = langs.indexOf(uz.famillyapp.Lang.chosen(this))
        AlertDialog.Builder(this)
            .setTitle(tr("Til"))
            .setSingleChoiceItems(langs.map { uz.famillyapp.Lang.name(it) }.toTypedArray(), current) { dialog, which ->
                dialog.dismiss()
                if (which != current) uz.famillyapp.Lang.change(this, langs[which])
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    private fun shareJournal() {
        val lines = Journal.lines(this)
        val queues = tr("Navbatda: vazifa {0}, joylashuv {1}, ", Queues.size(this, Queues.SUBMISSIONS), Queues.size(this, Queues.LOCATIONS)) +
            tr("SOS {0}. Joylashuv ruxsati: ", Queues.size(this, Queues.SOS)) +
            (if (Places.allowedAlways(this)) tr("har doim") else if (Places.allowed(this)) tr("faqat ochiq paytda") else tr("yoʻq"))
        val body = Report.build(lines, deviceLine(), GuardService.isRunning) + "\n" + queues +
            tr("\n\n--- Jurnal (oxirgi {0} qator) ---\n", minOf(lines.size, 400)) +
            lines.takeLast(400).joinToString("\n")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
        startActivity(Intent.createChooser(send, tr("Jurnalni yuborish")))
    }
}

/** Turns the journal into the numbers the 24-hour test is judged by. */
object Report {
    private val timeFormat = SimpleDateFormat(Journal.TIME_PATTERN, Locale.US)
    private val shortFormat = SimpleDateFormat("dd.MM HH:mm", Locale.US)
    private val delayPattern = Regex("ms=(-?\\d+)")
    private const val GAP_MS = 2 * 60_000L

    private data class Entry(val time: Long, val type: String, val details: String)

    fun build(lines: List<String>, device: String, running: Boolean): String {
        val entries = lines.mapNotNull(::parse)
        val out = StringBuilder()
        out.appendLine(tr("Telefon: {0}", device))
        out.appendLine(tr("Himoya: ") + if (running) tr("xizmat ishlayapti") else tr("xizmat ishlamayapti"))
        if (entries.isEmpty()) {
            out.append(tr("Jurnal hali boʻsh."))
            return out.toString()
        }

        val first = entries.first().time
        val last = entries.last().time
        out.appendLine(tr("Sinov davri: {0} – {1} ({2})", shortFormat.format(Date(first)), shortFormat.format(Date(last)), hours(last - first)))

        // Only a blocked app that was just opened measures the speed; "time is up" and "locked"
        // also close apps that have been open for a while.
        val delays = entries.filter { it.type == "BLOCK" && it.details.contains("why=app") }
            .mapNotNull { delayPattern.find(it.details)?.groupValues?.get(1)?.toLongOrNull() }
            .filter { it in 0..60_000 } // an app already open when it became blocked is not a delay
        if (delays.isEmpty()) {
            out.appendLine(tr("Yopiq ilovani bloklash: hali boʻlmagan"))
        } else {
            val within = delays.count { it <= 1_000 }
            val fast = delays.count { it <= 300 }
            out.appendLine(tr("Yopiq ilovani bloklash: {0} marta, oʻrtacha {1} ms, eng uzoq {2} ms", delays.size, delays.average().toLong(), delays.max()))
            out.appendLine(tr("0,3 soniya ichida: {0} / {1}; 1 soniya ichida: {2} / {3}", fast, delays.size, within, delays.size))
        }
        val others = entries.count { it.type == "BLOCK" && !it.details.contains("why=app") }
        if (others > 0) out.appendLine(tr("Vaqt tugashi yoki qulf boʻyicha bloklash: {0} marta", others))

        // Downtime: from the last sign of a run to the next START.
        val gaps = mutableListOf<Pair<Long, Long>>()
        var lastSeen: Long? = null
        var restarts = 0
        for (entry in entries) {
            when (entry.type) {
                "START" -> {
                    val seen = lastSeen
                    if (seen != null) {
                        restarts++
                        if (entry.time - seen > GAP_MS) gaps.add(seen to entry.time)
                    }
                    lastSeen = entry.time
                }
                "ALIVE", "BLOCK" -> lastSeen = entry.time
                "UNPAIRED" -> lastSeen = null
            }
        }
        out.appendLine(tr("Xizmat qayta ishga tushgan: {0} marta", restarts))
        if (gaps.isEmpty()) {
            out.appendLine(tr("Xizmat toʻxtab qolgan vaqt: yoʻq"))
        } else {
            out.appendLine(tr("Xizmat toʻxtab qolgan vaqtlar:"))
            for ((from, to) in gaps) {
                out.appendLine("  ${shortFormat.format(Date(from))} – ${shortFormat.format(Date(to))} (${minutes(to - from)})")
            }
        }
        val lost = entries.count { it.type == "PERMISSION" && it.details.startsWith("lost") }
        if (lost > 0) out.appendLine(tr("Ruxsat oʻchirilgan: {0} marta", lost))
        val handedIn = entries.count { it.type == "TASK" && it.details.startsWith("handed in") }
        if (handedIn > 0) out.appendLine(tr("Topshirilgan vazifalar: {0}", handedIn))
        val sos = entries.count { it.type == "SOS" && it.details == "sent" }
        if (sos > 0) out.appendLine(tr("SOS yuborilgan: {0} marta", sos))
        val placesTaken = entries.count { it.type == "PLACE" && it.details == "taken" }
        val placesMissed = entries.count { it.type == "PLACE" && it.details == "none" }
        if (placesTaken + placesMissed > 0) out.appendLine(tr("Joylashuv olindi: {0} marta, olinmadi: {1} marta", placesTaken, placesMissed))
        val errors = entries.count { it.type == "ERROR" }
        if (errors > 0) out.appendLine(tr("Xatolar: {0} (jurnalda ERROR qatorlari)", errors))
        return out.toString().trimEnd()
    }

    private fun parse(line: String): Entry? {
        val parts = line.split('|', limit = 3)
        if (parts.size < 2) return null
        val time = try {
            timeFormat.parse(parts[0])?.time
        } catch (e: Exception) {
            null
        } ?: return null
        return Entry(time, parts[1], parts.getOrElse(2) { "" })
    }

    private fun minutes(ms: Long) = tr("{0} daq", ms / 60_000)

    private fun hours(ms: Long): String {
        val h = ms / 3_600_000
        val m = (ms % 3_600_000) / 60_000
        return tr("{0} soat {1} daq", h, m)
    }
}
