package uz.famillyapp.health

import uz.famillyapp.tr

import uz.famillyapp.R

/** The pictures of each exercise and what each one shows (ExerciseActivity, the lists). */
object Pictures {
    fun of(code: String): List<Pair<Int, String>> = when (code) {
        "pushup" -> listOf(R.drawable.ex_pushup_a to tr("Yuqorida"), R.drawable.ex_pushup_b to tr("Pastda"))
        "squat" -> listOf(R.drawable.ex_squat_a to tr("Turgan holda"), R.drawable.ex_squat_b to tr("Oʻtirgan holda"))
        "jumping_jack" -> listOf(R.drawable.ex_jump_a to tr("Oyoqlar birga"), R.drawable.ex_jump_b to tr("Oyoqlar ochiq"))
        "pullup" -> listOf(R.drawable.ex_pullup_a to tr("Osilib"), R.drawable.ex_pullup_b to tr("Tepada"))
        "lunge" -> listOf(R.drawable.ex_lunge_a to tr("Turgan holda"), R.drawable.ex_lunge_b to tr("Qadam tashlab pastda"))
        "high_knees" -> listOf(R.drawable.ex_knees_a to tr("Bir tizza tepada"), R.drawable.ex_knees_b to tr("Ikkinchisi tepada"))
        "situp" -> listOf(R.drawable.ex_situp_a to tr("Yotgan holda"), R.drawable.ex_situp_b to tr("Koʻtarilgan holda"))
        "glute_bridge" -> listOf(R.drawable.ex_bridge_a to tr("Tos yerda"), R.drawable.ex_bridge_b to tr("Tos tepada"))
        "toe_touch" -> listOf(R.drawable.ex_toes_a to tr("Qoʻllar tepada"), R.drawable.ex_toes_b to tr("Oyoq uchida"))
        "wall_sit" -> listOf(R.drawable.ex_wallsit_a to tr("Shu holatda turing"))
        "jump_rope" -> listOf(R.drawable.ex_rope_a to tr("Arqon tepada"), R.drawable.ex_rope_b to tr("Arqon oyoq ostida"))
        "one_leg" -> listOf(R.drawable.ex_oneleg_a to tr("Shu holatda turing"))
        else -> listOf(R.drawable.ex_plank_a to tr("Shu holatda turing"))
    }
}
