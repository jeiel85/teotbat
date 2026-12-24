package com.jeiel85.teotbat.core

import kotlin.random.Random

/** A tray of seedlings: the cells it covers, as steps right and down from its top left corner. */
class Piece(val id: Int, rows: String) {
    val cells: List<Pair<Int, Int>> = rows.split("/").flatMapIndexed { y, row -> row.mapIndexedNotNull { x, c -> if (c == '#') x to y else null } }
    val wide = cells.maxOf { it.first } + 1
    val tall = cells.maxOf { it.second } + 1
    val size get() = cells.size
}

/**
 * Garden bed [number]: a square bed with a nearly full row or two of seedlings at its foot, and trays of seedlings that come three at a time. A row or a column that is full blooms and is cleared;
 * the bed is done when [goal] lines have bloomed. The number seeds the bed and its trays, so they are the same for everyone.
 */
class Bed(val number: Int) {
    val side = if (number <= 3) 6 else if (number <= 9) 7 else 8
    val goal = (3 + number / 2).coerceAtMost(14)
    /** What grows in every cell at the start: 0 for bare earth, else a kind of plant from 1. */
    val start: IntArray
    /** The trays that can come: bigger ones on later beds, and the big ones half as often as the small. */
    private val pool = PIECES.filter { it.size <= (if (number <= 2) 3 else if (number <= 6) 4 else if (number <= 15) 5 else 9) && it.wide <= side - 2 && it.tall <= side - 2 }.flatMap { p -> List(if (p.size >= 5) 1 else 2) { p } }

    val cells get() = side * side

    init {
        val random = Random(number * 7919L + 61)
        start = IntArray(cells)
        // A row or two at the foot of the bed stand nearly full already, the same on the left as on the right, so that the first lines are soon in bloom.
        // The rest of the bed is bare: every tray finds room at the start.
        val rows = if (number <= 2) 1 else if (number <= 12) 2 else 2 + number % 2
        for (y in side - rows until side) {
            val half = (side + 1) / 2; val gaps = HashSet<Int>(); repeat(if (side >= 8) 1 + random.nextInt(2) else 1) { gaps += random.nextInt(half) }
            for (x in 0 until half) if (x !in gaps) { val kind = 1 + random.nextInt(KINDS); start[y * side + x] = kind; start[y * side + side - 1 - x] = kind }
        }
    }

    /** The three trays that come as the [batch]th, after the trays were sent back [swaps] times. */
    fun trays(batch: Int, swaps: Int): List<Piece> = Random(number * 7919L + 67 + batch * 104729L + swaps * 1299709L).let { r -> List(3) { pool[r.nextInt(pool.size)] } }

    companion object {
        /** How many kinds of plants there are. */
        const val KINDS = 6
        val PIECES = listOf("#", "##", "#/#", "###", "#/#/#", "#./##", ".#/##", "##/#.", "##/.#", "####", "#/#/#/#", "##/##", "###/#..", "###/..#", "#../###", "..#/###",
            "#./#./##", ".#/.#/##", "##/#./#.", "##/.#/.#", ".#./###", "###/.#.", "#./##/#.", ".#/##/.#", "#####", "#/#/#/#/#", "###/###", "##/##/##", "###/###/###").mapIndexed { i, rows -> Piece(i, rows) }
    }
}
