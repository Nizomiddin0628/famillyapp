package uz.famillyapp.health

import uz.famillyapp.R

/** The pictures of each exercise and what each one shows (ExerciseActivity, the lists). */
object Pictures {
    fun of(code: String): List<Pair<Int, String>> = when (code) {
        "pushup" -> listOf(R.drawable.ex_pushup_a to "Yuqorida", R.drawable.ex_pushup_b to "Pastda")
        "squat" -> listOf(R.drawable.ex_squat_a to "Turgan holda", R.drawable.ex_squat_b to "Oʻtirgan holda")
        "jumping_jack" -> listOf(R.drawable.ex_jump_a to "Oyoqlar birga", R.drawable.ex_jump_b to "Oyoqlar ochiq")
        "pullup" -> listOf(R.drawable.ex_pullup_a to "Osilib", R.drawable.ex_pullup_b to "Tepada")
        else -> listOf(R.drawable.ex_plank_a to "Shu holatda turing")
    }
}
