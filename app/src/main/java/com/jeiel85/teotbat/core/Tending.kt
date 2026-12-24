package com.jeiel85.teotbat.core

/** One bed being planted: the trays set down so far. [log] is an earlier [Tending.log]. */
class Tending(val bed: Bed, log: String = "") {
    private val side = bed.side
    private val grown = bed.start.copyOf()
    private val moves = ArrayList<String>()
    private var batch = 0
    private var swaps = 0
    /** The three trays to set down, null where one has been. */
    val trays = arrayOfNulls<Piece>(3)
    /** How many lines have bloomed. */
    var lines = 0; private set

    init {
        deal()
        // A log is used only when every step in it could have been taken.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { step -> if (step == "s") swap() else step.split("@").map { it.toIntOrNull() }.let { it.size == 2 && it[0] != null && it[1] != null && place(it[0]!!, it[1]!!) != null } }) reset()
    }

    /** What grows in [cell]: 0 for bare earth, else a kind of plant from 1. */
    fun at(cell: Int) = grown[cell]
    val log get() = moves.joinToString(",")
    val done get() = lines >= bed.goal
    val count get() = moves.size
    /** No tray that is left can be set down anywhere. */
    val stuck get() = !done && trays.none { p -> p != null && (0 until bed.cells).any { fits(p, it) } }

    private fun deal() { val three = bed.trays(batch, swaps); for (i in 0..2) trays[i] = three[i] }

    /** Whether [piece] can be set down with its top left corner on [cell]. */
    fun fits(piece: Piece, cell: Int): Boolean {
        if (cell !in 0 until bed.cells) return false
        val x = cell % side; val y = cell / side
        return piece.cells.all { (dx, dy) -> x + dx < side && y + dy < side && grown[(y + dy) * side + x + dx] == 0 }
    }

    /**
     * Sets the tray in [slot] down with its top left corner on [cell]. Returns the lines that bloomed for it, rows as 0 until side and columns as side until 2 * side,
     * or null when the tray does not fit there.
     */
    fun place(slot: Int, cell: Int): List<Int>? {
        val piece = trays.getOrNull(slot) ?: return null
        if (done || !fits(piece, cell)) return null
        val x = cell % side; val y = cell / side; val kind = 1 + piece.id % Bed.KINDS
        for ((dx, dy) in piece.cells) grown[(y + dy) * side + x + dx] = kind
        val full = (0 until side).filter { r -> (0 until side).all { grown[r * side + it] != 0 } } + (0 until side).filter { c -> (0 until side).all { grown[it * side + c] != 0 } }.map { it + side }
        for (line in full) for (k in 0 until side) grown[if (line < side) line * side + k else k * side + line - side] = 0
        lines += full.size; trays[slot] = null; moves += "$slot@$cell"
        if (trays.all { it == null }) { batch++; deal() }
        return full
    }

    /** Sends the trays back for three new ones, of which at least one fits; false when the bed is done. */
    fun swap(): Boolean {
        if (done) return false
        // The bed can never be full, so a single seedling always fits: it comes when nothing else will.
        var tries = 0
        do { swaps++; deal(); tries++ } while (stuck && tries < 40)
        if (stuck) trays[0] = Bed.PIECES[0]
        moves += "s"
        return true
    }

    /** Takes the last step back; false when there is none, or the bed is done. */
    fun undo(): Boolean {
        if (moves.isEmpty() || done) return false
        val keep = moves.dropLast(1); reset()
        for (step in keep) if (step == "s") swap() else step.split("@").let { place(it[0].toInt(), it[1].toInt()) }
        return true
    }

    fun reset() { bed.start.copyInto(grown); moves.clear(); batch = 0; swaps = 0; lines = 0; deal() }

    /** A good place for one of the trays, as slot and cell: where most lines bloom, else where it leaves the fewest gaps; null when nothing fits. */
    fun hint(): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null; var worth = -1
        for (slot in 0..2) { val p = trays[slot] ?: continue
            for (cell in 0 until bed.cells) if (fits(p, cell)) {
                val x = cell % side; val y = cell / side
                val rows = p.cells.map { it.second + y }.distinct().count { r -> (0 until side).all { c -> grown[r * side + c] != 0 || p.cells.any { (dx, dy) -> x + dx == c && y + dy == r } } }
                val cols = p.cells.map { it.first + x }.distinct().count { c -> (0 until side).all { r -> grown[r * side + c] != 0 || p.cells.any { (dx, dy) -> x + dx == c && y + dy == r } } }
                // Next to what is there already, or to the edge, a tray leaves fewer gaps.
                val snug = p.cells.sumOf { (dx, dy) -> listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).count { (ax, ay) -> val nx = x + dx + ax; val ny = y + dy + ay; nx !in 0 until side || ny !in 0 until side || grown[ny * side + nx] != 0 } }
                val w = (rows + cols) * 1000 + snug * 10 + p.size
                if (w > worth) { worth = w; best = slot to cell }
            }
        }
        return best
    }
}
