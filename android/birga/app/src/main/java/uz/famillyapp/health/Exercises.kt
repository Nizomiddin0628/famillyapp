package uz.famillyapp.health

import uz.famillyapp.tr

import kotlin.math.sqrt

/** How the phone counts an exercise. */
enum class Sensing {
    /** Push-ups: the phone lies on the floor under the chest; the proximity sensor sees the chest come near. */
    PROXIMITY,

    /** Squats, jumping jacks, pull-ups: the phone is in a trouser pocket; the accelerometer feels each move. */
    MOTION,

    /** The plank: held, so it is timed. */
    TIMER,

    /** No sensor can feel it (sit-ups, bridges): without the camera a tap on the screen counts each time. */
    TAP,
}

/**
 * One exercise of Sog'lom hayot: its name, how it is done, where the phone goes and how it is
 * counted. The codes are the server's (health.models.Kind). No Android here: checks/ExerciseTest.kt
 * runs the counters on the computer.
 */
class Exercise(
    val code: String,
    val name: String,
    val defaultTarget: Int,
    val sensing: Sensing,
    /** Where the phone goes, in one sentence. */
    val phone: String,
    /** How it is done, step by step; the last step says what counts as one time. */
    val steps: List<String>,
    /** The mistake to watch for. */
    val mistake: String,
    /** Where the phone stands when the camera counts, in one sentence. */
    val camera: String = "",
    /** The camera sees this move best with the phone on its side (the body lies along the picture). */
    val cameraWide: Boolean = false,
    /** MOTION only: the counter's settings (see MotionCounter). */
    val high: Float = 0f,
    val low: Float = 0f,
    val minGapMs: Long = 0L,
    val peaksPerRep: Int = 1,
) {
    val timed: Boolean get() = sensing == Sensing.TIMER
    val unit: String get() = if (timed) tr("soniya") else tr("marta")
}

object Exercises {
    // A getter, not a value: the names and steps are read in the language in use (0.12).
    val all: List<Exercise> get() = listOf(
        Exercise(
            code = "pushup",
            name = tr("Adjimaniya"),
            defaultTarget = 10,
            sensing = Sensing.PROXIMITY,
            phone = tr("Telefonni yerga, koʻkragingiz ostiga qoʻying, ekrani tepaga qarasin."),
            steps = listOf(
                tr("Qoʻllaringizni yelka kengligida yerga qoʻying."),
                tr("Tanangiz boshdan tovongacha toʻgʻri chiziq boʻlsin."),
                tr("Koʻkragingiz telefonga yaqinlashguncha sekin pastga tushing."),
                tr("Qoʻllaringizni toʻgʻrilab, yuqoriga chiqing. Bu bir marta."),
            ),
            mistake = tr("Belni pastga osiltirmang va dumbani koʻtarmang. Qiyin boʻlsa, tizzada qiling."),
            camera = tr("Telefonni 2 metr narida, yon tomoningizga yerga qoʻying: yotiq holatda, biror narsaga suyab tik turgʻizing. Kamera sizni yon tomondan koʻrsin."),
            cameraWide = true,
        ),
        Exercise(
            code = "squat",
            name = tr("Oʻtirib-turish"),
            defaultTarget = 15,
            sensing = Sensing.MOTION,
            phone = tr("Telefonni shim choʻntagiga soling."),
            steps = listOf(
                tr("Oyoqlaringizni yelka kengligida qoʻying, qoʻllaringizni oldinga choʻzing."),
                tr("Stulga oʻtirayotgandek dumbani orqaga va pastga tushiring."),
                tr("Sonlaringiz yerga parallel boʻlguncha tushing."),
                tr("Tovoningizga tayanib, turing. Bu bir marta."),
            ),
            mistake = tr("Tizzalar oyoq uchidan oldinga chiqmasin, orqa toʻgʻri tursin."),
            camera = tr("Telefonni roʻparangizga, 2–3 metr narida, bel balandligida tik qoʻying: boshdan oyoqqacha kadrga sigʻing. Yon tomondan turib ham sanaydi."),
            high = 1.3f,
            low = 0.2f,
            minGapMs = 900L,
        ),
        Exercise(
            code = "jumping_jack",
            name = tr("Sakrab qoʻl-oyoq ochish"),
            defaultTarget = 20,
            sensing = Sensing.MOTION,
            phone = tr("Telefonni shim choʻntagiga soling."),
            steps = listOf(
                tr("Toʻgʻri turing: qoʻllar yonda, oyoqlar birga."),
                tr("Sakrab oyoqlarni oching va qoʻllarni boshdan yuqoriga koʻtaring."),
                tr("Yana sakrab, boshlangʻich holatga qayting. Bu bir marta."),
            ),
            mistake = tr("Tovonga emas, oyoq uchiga tushing; tizzalarni biroz bukib turing."),
            camera = tr("Telefonni roʻparangizga, 2–3 metr narida tik qoʻying: boshdan oyoqqacha kadrga sigʻing."),
            high = 4.0f,
            low = 0.5f,
            minGapMs = 280L,
            peaksPerRep = 2, // two landings: legs apart, legs together
        ),
        Exercise(
            code = "pullup",
            name = tr("Turnikda tortilish"),
            defaultTarget = 5,
            sensing = Sensing.MOTION,
            phone = tr("Telefonni yopiq shim choʻntagiga soling."),
            steps = listOf(
                tr("Turnikni yelkadan biroz kengroq ushlang, kaftlar oldinga qarasin."),
                tr("Qoʻllaringizni toʻliq toʻgʻrilab osilib turing."),
                tr("Iyagingiz turnikdan oshguncha tortiling."),
                tr("Sekin pastga tushing. Bu bir marta."),
            ),
            mistake = tr("Oyoqlarni silkitmang: tana tebranmasdan torting."),
            camera = tr("Telefonni turnikdan 2–3 metr narida, roʻparangizga tik qoʻying: turnik va butun tanangiz kadrda koʻrinsin."),
            high = 1.0f,
            low = 0.2f,
            minGapMs = 1200L,
        ),
        Exercise(
            code = "plank",
            name = tr("Planka"),
            defaultTarget = 30,
            sensing = Sensing.TIMER,
            phone = tr("Telefonni yoningizga qoʻying: u vaqtni sanaydi."),
            steps = listOf(
                tr("Tirsaklaringizni yelka ostiga qoʻyib, yerga yoting."),
                tr("Tanani koʻtaring: boshdan tovongacha toʻgʻri chiziq."),
                tr("Qorinni tortib, shu holatda turing."),
            ),
            mistake = tr("Dumbani koʻtarmang va belni osiltirmang. Nafasni ushlamang."),
            camera = tr("Telefonni 2 metr narida, yon tomoningizga yerga qoʻying: yotiq holatda, biror narsaga suyab tik turgʻizing. Kamera sizni yon tomondan koʻrsin."),
            cameraWide = true,
        ),
        // --- 0.11: more moves, each counted by the camera ---
        Exercise(
            code = "lunge",
            name = tr("Hamla (oldinga qadam)"),
            defaultTarget = 10,
            sensing = Sensing.MOTION,
            phone = tr("Telefonni shim choʻntagiga soling."),
            steps = listOf(
                tr("Toʻgʻri turing, qoʻllar belda."),
                tr("Bir oyoq bilan katta qadam oldinga tashlang."),
                tr("Ikkala tizza toʻgʻri burchak boʻlguncha pastga tushing: orqa tizza yerga deyarli tegsin."),
                tr("Oldingi oyoqqa tayanib, boshlangʻich holatga qayting. Bu bir marta; navbat bilan oyoq almashtiring."),
            ),
            mistake = tr("Oldingi tizza oyoq uchidan oldinga chiqmasin, gavda tik tursin."),
            camera = tr("Telefonni yon tomoningizga, 2–3 metr narida tik qoʻying: boshdan oyoqqacha kadrga sigʻing. Roʻparadan ham sanaydi."),
            high = 1.3f,
            low = 0.2f,
            minGapMs = 1000L,
        ),
        Exercise(
            code = "high_knees",
            name = tr("Tizzani baland koʻtarish"),
            defaultTarget = 30,
            sensing = Sensing.MOTION,
            phone = tr("Telefonni shim choʻntagiga soling."),
            steps = listOf(
                tr("Toʻgʻri turing, qoʻllarni bel balandligida oldinga tuting."),
                tr("Joyida yugurgandek bir tizzani bel balandligigacha koʻtaring."),
                tr("Uni tushirib, ikkinchisini koʻtaring. Har bir tizza bir marta."),
            ),
            mistake = tr("Orqaga egilmang; tizza belgacha chiqsin, oyoq uchiga yengil tushing."),
            camera = tr("Telefonni roʻparangizga, 2–3 metr narida tik qoʻying: boshdan oyoqqacha kadrga sigʻing."),
            high = 2.0f,
            low = 0.4f,
            minGapMs = 250L,
        ),
        Exercise(
            code = "situp",
            name = tr("Qorin pressi"),
            defaultTarget = 10,
            sensing = Sensing.TAP,
            phone = tr("Telefonni yoningizga qoʻying: har koʻtarilganda ekranga bosing."),
            steps = listOf(
                tr("Chalqancha yoting, tizzalarni bukib, tovonlarni yerga qoʻying."),
                tr("Qoʻllarni koʻkrakda chalishtiring yoki boshning orqasiga qoʻying."),
                tr("Qorin bilan tortib, gavdani tizzalarga qadar koʻtaring."),
                tr("Sekin yotib, boshlangʻich holatga qayting. Bu bir marta."),
            ),
            mistake = tr("Boshni qoʻl bilan tortmang: qorin ishlasin. Oyoqlar yerdan koʻtarilmasin."),
            camera = tr("Telefonni 2 metr narida, yon tomoningizga yerga qoʻying: yotiq holatda, biror narsaga suyab tik turgʻizing. Kamera sizni yon tomondan koʻrsin."),
            cameraWide = true,
        ),
        Exercise(
            code = "glute_bridge",
            name = tr("Koʻprikcha"),
            defaultTarget = 12,
            sensing = Sensing.TAP,
            phone = tr("Telefonni yoningizga qoʻying: har koʻtarilganda ekranga bosing."),
            steps = listOf(
                tr("Chalqancha yoting, tizzalarni bukib, tovonlarni yerga qoʻying; qoʻllar yonda."),
                tr("Tovonga tayanib, tosni yuqoriga koʻtaring: yelka, tos va tizza bir chiziq boʻlsin."),
                tr("Bir soniya ushlab, sekin tushiring. Bu bir marta."),
            ),
            mistake = tr("Belni haddan ortiq egmang: tos bilan koʻtaring, bel bilan emas."),
            camera = tr("Telefonni 2 metr narida, yon tomoningizga yerga qoʻying: yotiq holatda, biror narsaga suyab tik turgʻizing. Kamera sizni yon tomondan koʻrsin."),
            cameraWide = true,
        ),
        Exercise(
            code = "toe_touch",
            name = tr("Engashib oyoq uchiga tegish"),
            defaultTarget = 10,
            sensing = Sensing.TAP,
            phone = tr("Telefonni roʻparangizga qoʻying: har engashganda ekranga bosing."),
            steps = listOf(
                tr("Toʻgʻri turing, oyoqlar yelka kengligida."),
                tr("Tizzalarni bukmasdan engashib, qoʻllar bilan oyoq uchiga tegining."),
                tr("Sekin rostlanib, qoʻllarni yuqoriga koʻtaring. Bu bir marta."),
            ),
            mistake = tr("Tizzalarni bukmang va silkinmang: sekin, choʻzilib bajaring."),
            camera = tr("Telefonni yon tomoningizga, 2–3 metr narida tik qoʻying: boshdan oyoqqacha kadrga sigʻing. Roʻparadan ham sanaydi."),
        ),
        Exercise(
            code = "wall_sit",
            name = tr("Devor yonida oʻtirish"),
            defaultTarget = 30,
            sensing = Sensing.TIMER,
            phone = tr("Telefonni yoningizga qoʻying: u vaqtni sanaydi."),
            steps = listOf(
                tr("Devorga orqa bilan suyaning, oyoqlarni devordan bir qadam oldinga qoʻying."),
                tr("Devorga sirpanib, sonlar yerga parallel boʻlguncha pastga tushing."),
                tr("Shu holatda turing: tizzalar toʻgʻri burchak."),
            ),
            mistake = tr("Tizzalar oyoq uchidan oldinga chiqmasin; qoʻllar bilan songa tiralmang."),
            camera = tr("Telefonni yon tomoningizga, 2–3 metr narida tik qoʻying: boshdan oyoqqacha kadrga sigʻing."),
        ),
        Exercise(
            code = "jump_rope",
            name = tr("Arqon sakrash"),
            defaultTarget = 50,
            sensing = Sensing.MOTION,
            phone = tr("Telefonni yopiq shim choʻntagiga soling."),
            steps = listOf(
                tr("Arqon dastalarini ushlab, arqonni orqangizda tuting."),
                tr("Bilak bilan arqonni boshdan oshirib aylantiring."),
                tr("Arqon oyoq ostiga kelganda ikki oyoqda yengil sakrang. Har sakrash bir marta."),
            ),
            mistake = tr("Baland sakramang: 3–5 sm yetadi. Oyoq uchiga tushing, tizzalar yumshoq."),
            camera = tr("Telefonni roʻparangizga, 3 metr narida tik qoʻying: boshdan oyoqqacha va arqon kadrga sigʻsin."),
            high = 2.5f,
            low = 0.5f,
            minGapMs = 250L,
        ),
        Exercise(
            code = "one_leg",
            name = tr("Bir oyoqda turish"),
            defaultTarget = 30,
            sensing = Sensing.TIMER,
            phone = tr("Telefonni yoningizga qoʻying: u vaqtni sanaydi."),
            steps = listOf(
                tr("Toʻgʻri turing, qoʻllarni yonga yoying."),
                tr("Bir tizzani bel balandligiga koʻtaring."),
                tr("Muvozanatni saqlab turing; keyingi safar oyoqni almashtiring."),
            ),
            mistake = tr("Tayanch oyoq tizzasini qulflamang, nigohni bir nuqtaga qarating."),
            camera = tr("Telefonni roʻparangizga, 2–3 metr narida tik qoʻying: boshdan oyoqqacha kadrga sigʻing."),
        ),
    )

    fun byCode(code: String): Exercise? = all.firstOrNull { it.code == code }
}

/**
 * Push-ups over the proximity sensor: every time the chest comes near the phone, one more. A
 * second "near" sooner than [minGapMs] after the last count is the sensor flickering at the edge
 * of its range, not a push-up.
 */
class ProximityCounter(private val minGapMs: Long = 600L) {
    var count = 0
        private set
    var near = false
        private set
    private var lastCountAt = Long.MIN_VALUE / 2

    /** One reading. True when it made a new repetition. */
    fun feed(isNear: Boolean, timeMs: Long): Boolean {
        if (isNear == near) return false
        near = isNear
        if (!isNear || timeMs - lastCountAt < minGapMs) return false
        lastCountAt = timeMs
        count++
        return true
    }
}

/**
 * Repetitions from the accelerometer of a phone in a pocket. What stays of the acceleration over
 * a couple of seconds is gravity; the rest, smoothed, rises over [high] once per move and falls
 * back under [low]. A fall under [low] is one peak; peaks closer than [minGapMs] are one move
 * shaking. Some moves make two peaks (a jumping jack lands twice): [peaksPerRep].
 */
class MotionCounter(
    private val high: Float,
    private val low: Float,
    private val minGapMs: Long,
    private val peaksPerRep: Int = 1,
) {
    var count = 0
        private set
    private var gravity = 0f
    private var smooth = 0f
    private var started = false
    private var above = false
    private var peaks = 0
    private var lastPeakAt = Long.MIN_VALUE / 2

    /** One reading in m/s². True when it made a new repetition. */
    fun feed(x: Float, y: Float, z: Float, timeMs: Long): Boolean {
        val magnitude = sqrt(x * x + y * y + z * z)
        if (!started) {
            gravity = magnitude
            started = true
            return false
        }
        gravity += (magnitude - gravity) * 0.01f
        smooth += ((magnitude - gravity) - smooth) * 0.3f
        if (!above) {
            if (smooth > high) above = true
            return false
        }
        if (smooth >= low) return false
        above = false
        if (timeMs - lastPeakAt < minGapMs) return false
        lastPeakAt = timeMs
        peaks++
        if (peaks % peaksPerRep != 0) return false
        count++
        return true
    }
}
