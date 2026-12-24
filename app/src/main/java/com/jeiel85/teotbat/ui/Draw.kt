package com.jeiel85.teotbat.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.teotbat.core.Bed
import com.jeiel85.teotbat.core.Piece
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** The time of year a bed lies in. */
class Season(val name: String, ground: Long, soil: Long, ink: Long) { val ground = Color(ground); val soil = Color(soil); val ink = Color(ink) }
val SEASONS = listOf(Season("봄 텃밭", 0xFFEAF2DC, 0xFFCDB592, 0xFF31452B), Season("여름 텃밭", 0xFFDDEFE3, 0xFFBFA683, 0xFF1F4035), Season("가을 텃밭", 0xFFF6E8D2, 0xFFC9A77C, 0xFF4E3620), Season("달밤 텃밭", 0xFF17231F, 0xFF4A5646, 0xFFE2EEDC))
val Bed.season get() = SEASONS[(number - 1) % SEASONS.size]
private val TRAYS = listOf(0xFFB9D99A, 0xFFF3D98B, 0xFFF4B9A7, 0xFFC9B6E8, 0xFFA9D6E2, 0xFFF2B8D0).map { Color(it) }
private val PETALS = listOf(0xFFF28FAE, 0xFFF7C948, 0xFFFFFFFF, 0xFFB79CF0, 0xFFFF9E6B).map { Color(it) }

/** Where the cells of a bed lie in [area]; the same for the screen and the touches. */
class Plot(val bed: Bed, area: Rect, most: Float) {
    /** A split screen can leave no room at all; the cells are then small, never of no size. */
    val cell = minOf(area.width / (bed.side + .4f), area.height / (bed.side + .4f), most).coerceAtLeast(4f)
    val left = area.center.x - bed.side * cell / 2
    val top = area.center.y - bed.side * cell / 2
    val earth = Rect(left, top, left + bed.side * cell, top + bed.side * cell)
    fun at(c: Int) = Offset(left + (c % bed.side + .5f) * cell, top + (c / bed.side + .5f) * cell)
    fun cellAt(p: Offset): Int? {
        val x = floor((p.x - left) / cell).toInt(); val y = floor((p.y - top) / cell).toInt()
        return if (x in 0 until bed.side && y in 0 until bed.side) y * bed.side + x else null
    }
    /** The cell on which the top left corner of [piece] comes to lie when its middle is at [p]; null when it would stick out of the bed. */
    fun corner(piece: Piece, p: Offset): Int? {
        val x = Math.round((p.x - left) / cell - piece.wide / 2f); val y = Math.round((p.y - top) / cell - piece.tall / 2f)
        return if (x in 0..bed.side - piece.wide && y in 0..bed.side - piece.tall) y * bed.side + x else null
    }
}

/** One cell of a seedling tray of [kind] around [at], [s] wide: a little pot with two leaves. */
fun DrawScope.seedling(kind: Int, at: Offset, s: Float, alpha: Float = 1f) {
    if (s <= 0f || alpha <= 0f) return
    val tint = TRAYS[(kind - 1).mod(TRAYS.size)]; val w = s * .9f; val corner = CornerRadius(s * .2f)
    drawRoundRect(lerp(tint, Color.Black, .22f).copy(alpha = alpha), Offset(at.x - w / 2, at.y - w / 2 + s * .05f), Size(w, w), corner)
    drawRoundRect(tint.copy(alpha = alpha), Offset(at.x - w / 2, at.y - w / 2), Size(w, w * .95f), corner)
    val leaf = Color(0xFF3F7A3A).copy(alpha = alpha)
    for (side in listOf(-1f, 1f)) drawPath(Path().apply {
        moveTo(at.x, at.y + s * .14f); quadraticTo(at.x + side * s * .3f, at.y + s * .08f, at.x + side * s * .26f, at.y - s * .2f); quadraticTo(at.x + side * s * .02f, at.y - s * .14f, at.x, at.y + s * .14f); close()
    }, leaf)
}

/** A flower that opens where a line has bloomed; [age] runs from 0 to 1, and it is gone at 1. */
fun DrawScope.flower(seed: Int, at: Offset, s: Float, age: Float) {
    if (s <= 0f || age >= 1f) return
    val open = (age / .35f).coerceAtMost(1f); val fade = ((1f - age) / .35f).coerceAtMost(1f); val petal = PETALS[seed.mod(PETALS.size)]
    for (k in 0 until 6) { val a = k * 1.0472f + seed; drawCircle(petal.copy(alpha = fade), s * .17f * open, at + Offset(cos(a), sin(a)) * (s * .22f * open)) }
    drawCircle(Color(0xFFF7C948).copy(alpha = fade), s * .12f * open, at)
}

/** The bare bed: earth with a hollow for every cell. */
fun DrawScope.earth(plot: Plot, season: Season) {
    val e = plot.earth; val c = plot.cell; val rim = c * .2f
    drawRoundRect(lerp(season.soil, Color.Black, .25f), e.topLeft - Offset(rim, rim - c * .08f), Size(e.width + rim * 2, e.height + rim * 2), CornerRadius(c * .35f))
    drawRoundRect(season.soil, e.topLeft - Offset(rim, rim), Size(e.width + rim * 2, e.height + rim * 2), CornerRadius(c * .35f))
    for (i in 0 until plot.bed.cells) drawRoundRect(lerp(season.soil, Color.Black, .1f), plot.at(i) - Offset(c * .44f, c * .44f), Size(c * .88f, c * .88f), CornerRadius(c * .18f))
}

/** A whole tray with its middle at [mid], each of its cells [s] wide. */
fun DrawScope.tray(piece: Piece, mid: Offset, s: Float, alpha: Float = 1f) {
    val corner = mid - Offset(piece.wide * s / 2, piece.tall * s / 2)
    for ((dx, dy) in piece.cells) seedling(1 + piece.id % Bed.KINDS, corner + Offset((dx + .5f) * s, (dy + .5f) * s), s, alpha)
}

/** A bed as it lay at the start, as a picture for the album. */
fun portrait(bed: Bed, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val plot = Plot(bed, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .04f), side.toFloat())
        earth(plot, bed.season)
        for (c in 0 until bed.cells) if (bed.start[c] != 0) seedling(bed.start[c], plot.at(c), plot.cell)
    }
}
