package uz.famillyapp

/**
 * The arithmetic of a row of choices that wraps (see Flow in Ui.kt). No Android here, so
 * checks/RowsTest.kt can run it on a computer.
 */
object Rows {
    /**
     * Which children stand in which row: each row is the indices of its children. A child that
     * does not fit after the ones before it starts a new row; a child wider than [inner] gets a
     * row of its own.
     */
    fun split(widths: List<Int>, inner: Int, gap: Int): List<List<Int>> {
        val rows = ArrayList<List<Int>>()
        var row = ArrayList<Int>()
        var used = 0
        for ((index, width) in widths.withIndex()) {
            if (row.isNotEmpty() && used + gap + width > inner) {
                rows.add(row)
                row = ArrayList()
                used = 0
            }
            used += if (row.isEmpty()) width else gap + width
            row.add(index)
        }
        if (row.isNotEmpty()) rows.add(row)
        return rows
    }

    /**
     * The widths of one row made to fill [inner] exactly. Equal widths when every child fits in
     * an equal share (the look of a segmented control); otherwise each keeps its own width and
     * they share what is left over. A row already wider than [inner] is squeezed to fit.
     */
    fun fill(widths: List<Int>, inner: Int, gap: Int): List<Int> {
        if (widths.isEmpty()) return widths
        val room = inner - gap * (widths.size - 1)
        if (room <= 0) return widths.map { 0 }
        val share = room / widths.size
        val result = if (widths.all { it <= share }) {
            widths.map { share }.toMutableList()
        } else {
            val extra = room - widths.sum()
            widths.map { (it + extra / widths.size).coerceAtLeast(0) }.toMutableList()
        }
        // What integer division left over goes to the last child, so the row ends at the edge.
        result[result.size - 1] = (result.last() + room - result.sum()).coerceAtLeast(0)
        return result
    }
}
