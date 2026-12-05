package uz.famillyapp.health

import uz.famillyapp.R

/** The pictures of each exercise and what each one shows (ExerciseActivity, the lists). */
object Pictures {
    fun of(code: String): List<Pair<Int, String>> = when (code) {
        "pushup" -> listOf(R.drawable.ex_pushup_a to "Yuqorida", R.drawable.ex_pushup_b to "Pastda")
        "squat" -> listOf(R.drawable.ex_squat_a to "Turgan holda", R.drawable.ex_squat_b to "Oʻtirgan holda")
        "jumping_jack" -> listOf(R.drawable.ex_jump_a to "Oyoqlar birga", R.drawable.ex_jump_b to "Oyoqlar ochiq")
        "pullup" -> listOf(R.drawable.ex_pullup_a to "Osilib", R.drawable.ex_pullup_b to "Tepada")
        "lunge" -> listOf(R.drawable.ex_lunge_a to "Turgan holda", R.drawable.ex_lunge_b to "Qadam tashlab pastda")
        "high_knees" -> listOf(R.drawable.ex_knees_a to "Bir tizza tepada", R.drawable.ex_knees_b to "Ikkinchisi tepada")
        "situp" -> listOf(R.drawable.ex_situp_a to "Yotgan holda", R.drawable.ex_situp_b to "Koʻtarilgan holda")
        "glute_bridge" -> listOf(R.drawable.ex_bridge_a to "Tos yerda", R.drawable.ex_bridge_b to "Tos tepada")
        "toe_touch" -> listOf(R.drawable.ex_toes_a to "Qoʻllar tepada", R.drawable.ex_toes_b to "Oyoq uchida")
        "wall_sit" -> listOf(R.drawable.ex_wallsit_a to "Shu holatda turing")
        "jump_rope" -> listOf(R.drawable.ex_rope_a to "Arqon tepada", R.drawable.ex_rope_b to "Arqon oyoq ostida")
        "one_leg" -> listOf(R.drawable.ex_oneleg_a to "Shu holatda turing")
        else -> listOf(R.drawable.ex_plank_a to "Shu holatda turing")
    }
}
