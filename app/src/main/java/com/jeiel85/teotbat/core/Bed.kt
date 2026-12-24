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
 * Garden bed [number]: a square bed with a few seedlings already in, and trays of seedlings that come three at a time. A row or a column that is full blooms and is cleared;
 * the bed is done when [goal] lines have bloomed. The number seeds the bed and its trays, so they are the same for everyone.
 */
class Bed(val number: Int) {
    val side = if (number <= 3) 6 else if (number <= 9) 7 else 8
    val goal = (3 + number / 2).coerceAtMost(14)
    /** What grows in every cell at the start: 0 for bare earth, else a kind of plant from 1. */
    val start: IntArray
    private val pool = PIECES.filter { it.size <= (if (number <= 2) 3 else if (number <= 6) 4 else 9) && it.wide <= side - 2 && it.tall <= side - 2 }

    val cells get() = side * side

    init {
        val random = Random(number * 7919L + 61)
        start = IntArray(cells)
        // A few seedlings stand in the bed already, the same on the left as on the right, and never a whole line of them.
        repeat((3 + number / 2).coerceAtMost(cells / 6)) {
            val x = random.nextInt(side / 2); val y = random.nextInt(side); val kind = 1 + random.nextInt(KINDS)
            if ((0 until side).count { start[y * side + it] != 0 } < side - 3) { start[y * side + x] = kind; start[y * side + side - 1 - x] = kind }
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
