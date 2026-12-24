package com.jeiel85.teotbat

import com.jeiel85.teotbat.core.Bed
import com.jeiel85.teotbat.core.Tending
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private val beds = (1..30).map { Bed(it) }
    private fun Tending.picture() = (0 until bed.cells).map { at(it) }
    private fun Tending.filled() = (0 until bed.cells).count { at(it) != 0 }

    @Test fun `a bed is the same every time, starts with a few seedlings and no full line, and later beds ask for more`() {
        for (n in listOf(1, 8, 21)) { assertArrayEquals(Bed(n).start, Bed(n).start); assertEquals(Bed(n).trays(3, 1).map { it.id }, Bed(n).trays(3, 1).map { it.id }) }
        assertEquals(listOf(6, 7, 8), listOf(beds[0].side, beds[5].side, beds[12].side)); assertEquals(3, beds[0].goal); assertEquals(14, beds.last().goal)
        assertTrue(beds.zipWithNext().all { (a, b) -> a.goal <= b.goal && a.side <= b.side })
        for (b in beds) {
            val planted = b.start.count { it != 0 }; assertTrue("bed ${b.number}: $planted", planted in 2..b.cells / 3); assertTrue(b.start.all { it in 0..Bed.KINDS })
            for (k in 0 until b.side) { assertTrue((0 until b.side).any { b.start[k * b.side + it] == 0 }); assertTrue((0 until b.side).any { b.start[it * b.side + k] == 0 }) }
            // The same on the left as on the right.
            for (c in 0 until b.cells) assertEquals(b.start[c], b.start[c / b.side * b.side + b.side - 1 - c % b.side])
            for (batch in 0..20) for (p in b.trays(batch, batch % 3)) assertTrue(p.wide <= b.side - 2 && p.tall <= b.side - 2 && (b.number > 2 || p.size <= 3))
        }
        assertNotEquals(beds[3].trays(0, 0).map { it.id }, beds[3].trays(0, 1).map { it.id }.also { })
        assertEquals(29, Bed.PIECES.size); assertEquals(Bed.PIECES.size, Bed.PIECES.map { it.cells.toSet() }.toSet().size)
    }

    @Test fun `a tray is set down only where all of it lies on bare earth inside the bed`() {
        val t = Tending(beds[10]); val side = t.bed.side
        val slot = 0; val p = t.trays[slot]!!
        val free = (0 until t.bed.cells).first { t.fits(p, it) }
        val taken = (0 until t.bed.cells).first { c -> c % side + p.wide <= side && c / side + p.tall <= side && !t.fits(p, c) }
        assertNull(t.place(slot, taken)); assertNull(t.place(slot, -1)); assertNull(t.place(slot, t.bed.cells)); assertNull(t.place(3, free)); assertNull(t.place(-1, free))
        if (p.wide > 1) assertFalse(t.fits(p, side - 1)); if (p.tall > 1) assertFalse(t.fits(p, t.bed.cells - side))
        val before = t.filled(); val bloomed = t.place(slot, free)
        assertEquals(emptyList<Int>(), bloomed); assertEquals(before + p.size, t.filled()); assertNull(t.trays[slot]); assertEquals("0@$free", t.log)
        for ((dx, dy) in p.cells) assertEquals(1 + p.id % Bed.KINDS, t.at(free + dy * side + dx))
        assertNull(t.place(slot, free)); assertFalse(t.fits(p, free))
        // When the third tray is down, three new ones come.
        for (s in 1..2) { val q = t.trays[s]!!; assertNotNull(t.place(s, (0 until t.bed.cells).first { t.fits(q, it) })) }
        assertTrue(t.trays.all { it != null }); assertEquals(t.bed.trays(1, 0).map { it.id }, t.trays.map { it!!.id })
    }

    @Test fun `a full row or column blooms and is cleared, and both at once count as two`() {
        var rows = 0; var both = 0
        for (b in beds) {
            val t = Tending(b); val side = b.side; var guard = 0
            while (!t.done && guard++ < 400) {
                val (slot, cell) = t.hint() ?: run { assertTrue(t.swap()); null } ?: continue
                val before = t.picture().toIntArray(); val p = t.trays[slot]!!; val had = t.lines
                for ((dx, dy) in p.cells) before[cell + dy * side + dx] = -1
                val bloomed = t.place(slot, cell)!!
                // Exactly the lines that the tray filled bloom, and only their cells are cleared.
                val full = (0 until side).filter { r -> (0 until side).all { before[r * side + it] != 0 } } + (0 until side).filter { c -> (0 until side).all { before[it * side + c] != 0 } }.map { it + side }
                assertEquals(full, bloomed); assertEquals(had + full.size, t.lines)
                for (c in 0 until b.cells) { val gone = c / side in full || c % side + side in full; assertEquals("bed ${b.number} cell $c", if (gone) false else before[c] != 0, t.at(c) != 0) }
                if (full.size == 1) rows++; if (full.any { it < side } && full.any { it >= side }) both++
            }
            assertTrue("bed ${b.number} not done after $guard steps", t.done); assertNull(t.place(0, 0)); assertFalse(t.swap()); assertFalse(t.undo())
        }
        assertTrue(rows > 50); assertTrue("a row and a column never bloomed together", both > 0)
    }

    @Test fun `when no tray fits the bed is stuck, and new trays always bring one that fits`() {
        val random = kotlin.random.Random(3); var stuck = 0
        for (b in beds) repeat(2) {
            val t = Tending(b); var guard = 0
            // A careless gardener: any tray anywhere it fits.
            while (!t.done && guard++ < 600) {
                val can = (0..2).flatMap { s -> t.trays[s]?.let { p -> (0 until b.cells).filter { t.fits(p, it) }.map { s to it } } ?: emptyList() }
                assertEquals(can.isEmpty(), t.stuck); assertEquals(can.isEmpty(), t.hint() == null)
                if (can.isEmpty()) { stuck++; assertTrue(t.swap()); assertFalse(t.stuck); assertTrue(t.trays.all { it != null }) }
                else can.random(random).let { (s, c) -> assertNotNull(t.place(s, c)) }
            }
            assertTrue("bed ${b.number}", t.done)
        }
        assertTrue("the careless gardener was never stuck", stuck > 0)
    }

    @Test fun `taking back undoes one step, also new trays and a line that bloomed`() {
        val t = Tending(beds[14]); val seen = ArrayList<Triple<List<Int>, List<Int?>, Int>>()
        fun now() = Triple(t.picture(), t.trays.map { it?.id }, t.lines)
        assertFalse(t.undo())
        var swapped = false
        while (t.lines < 3 || !swapped) {
            seen += now()
            if (seen.size == 4) { t.swap(); swapped = true } else t.hint()?.let { (s, c) -> t.place(s, c) } ?: t.swap()
        }
        for (was in seen.reversed()) { assertTrue(t.undo()); assertEquals(was, now()) }
        assertFalse(t.undo()); assertEquals("", t.log); assertEquals(0, t.count)
    }

    @Test fun `help sets trays down where they fit and finishes every bed`() = beds.forEach { b ->
        val t = Tending(b); var steps = 0; var swaps = 0
        while (!t.done) { val h = t.hint(); if (h == null) { t.swap(); swaps++ } else { assertTrue(t.fits(t.trays[h.first]!!, h.second)); t.place(h.first, h.second) }; assertTrue(++steps < 400) }
        assertTrue(t.lines >= b.goal); println("bed ${b.number}: $steps steps, $swaps swaps"); assertTrue("bed ${b.number}: $swaps swaps in $steps steps", swaps <= steps / 10)
    }

    @Test fun `a bed comes back from its log, and a log that could not have been played is not used`() {
        val b = beds[17]; val t = Tending(b)
        repeat(9) { k -> if (k == 5) t.swap() else t.hint()!!.let { (s, c) -> t.place(s, c) } }
        val back = Tending(b, t.log)
        assertEquals(t.log, back.log); assertEquals(t.picture(), back.picture()); assertEquals(t.trays.map { it?.id }, back.trays.map { it?.id }); assertEquals(t.lines, back.lines)
        val taken = Tending(b).let { fresh -> (0 until b.cells).first { !fresh.fits(fresh.trays[0]!!, it) } }
        for (bad in listOf("x", "0", "0@", "0@$taken", "3@0", "0@999", "0@-1", "s,x", "0@1@2")) { val x = Tending(b, bad); assertEquals("log $bad", "", x.log); assertEquals(b.start.toList(), x.picture()); assertEquals(0, x.lines) }
        val whole = Tending(b); while (!whole.done) whole.hint()?.let { (s, c) -> whole.place(s, c) } ?: whole.swap()
        assertTrue(Tending(b, whole.log).done)
    }
}
