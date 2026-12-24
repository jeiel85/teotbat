package com.jeiel85.teotbat.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.teotbat.core.Tending
import com.jeiel85.teotbat.core.Bed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("bed", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val tending = remember(number) { Tending(Bed(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) SEASONS[0] else tending.bed.season
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (tending.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(tending, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("bed", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("한 줄씩 채우니 밭이 환해져요.", "막히면 새 모종이 와요, 걱정 말아요.", "빈 자리도 밭의 일부예요.", "오늘 심은 것이 내일 피어요.", "천천히 가꿔도 꽃은 펴요.")

private class Fly(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)
private class Bloom(val cell: Int, var age: Float)

@Composable
private fun Play(tending: Tending, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val bed = tending.bed; val season = bed.season
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(tending.done) }
    // The tray that a tap has chosen, the tray under a moving finger, and where that finger is.
    var picked by remember { mutableIntStateOf(-1) }
    var dragged by remember { mutableIntStateOf(-1) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    // A tray that did not fit where it was put shakes its head.
    var shake by remember { mutableFloatStateOf(1f) }
    val blooms = remember { ArrayList<Bloom>() }
    val flies = remember { ArrayList<Fly>() }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val wide = w > h; val bar = 60 * px; val gap = 16 * px
        // The trays wait in a strip below the bed, or beside it on a wide screen.
        val strip = if (wide) Rect(w * .6f, h / 2 - 64 * px, w - gap, h / 2 + 64 * px) else Rect(gap, h - bar - minOf(128 * px, h * .2f), w - gap, h - bar)
        val area = if (wide) Rect(gap, bar, w * .58f, h - bar) else Rect(gap, bar, w - gap, strip.top - 8 * px)
        val plot = remember(w, h) { Plot(bed, area, 64 * px) }
        val small = minOf(plot.cell * .6f, strip.width / 3 / 5.4f, strip.height / 5.4f).coerceAtLeast(2f)
        fun slot(k: Int) = Rect(strip.left + strip.width * k / 3, strip.top, strip.left + strip.width * (k + 1) / 3, strip.bottom)
        // A tray under the finger is held a little above it, so that the finger does not hide it.
        fun held(p: Offset) = p - Offset(0f, plot.cell * 1.4f)

        /** Sets the tray of [slot] down on [cell], or shakes it when it does not fit there. */
        fun put(slot: Int, cell: Int?): Boolean {
            val bloomed = cell?.let { tending.place(slot, it) }
            if (bloomed == null) { shake = 0f; sound.tok(.1f); return false }
            for (line in bloomed) for (k in 0 until bed.side) blooms += Bloom(if (line < bed.side) line * bed.side + k else k * bed.side + line - bed.side, -k * .04f)
            if (bloomed.isEmpty()) sound.tok(.16f) else { sound.place(tending.lines); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            picked = -1; version++; save(tending.log)
            if (tending.done && !finished) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
            return true
        }

        LaunchedEffect(w, h) {
            dragged = -1
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                // The bed is drawn anew only while something on it moves.
                if (finished || blooms.isNotEmpty() || flies.isNotEmpty() || shake < 1f) time += dt
                if (shake < 1f) shake = (shake + dt / .35f).coerceAtMost(1f)
                blooms.removeAll { it.age += dt / 1.1f; it.age >= 1f }
                flies.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && flies.size < 26 && Random.nextFloat() < dt * 5) flies += Fly(Offset(Random.nextFloat() * w, h * (.2f + Random.nextFloat() * .6f)), Offset((Random.nextFloat() - .5f) * 30 * px, -(8 + Random.nextFloat() * 22) * px), 1f, (1.6f + Random.nextFloat() * 2) * px, Random.nextFloat() * 6f)
            }
        }

        val told = when { version < 0 -> ""; finished -> "${bed.number}번째 텃밭에 꽃줄 ${bed.goal}줄이 피었어요"; else -> "꽃줄 ${bed.goal}줄 중 ${tending.lines}줄이 피었어요" }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = told }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown(); if (finished) return@awaitEachGesture
                // A drag that was broken off, by a turn of the screen for one, leaves nothing in the hand.
                down.consume(); dragged = -1; var far = false; var taken = false
                val from = (0..2).firstOrNull { slot(it).contains(down.position) && tending.trays[it] != null } ?: -1
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: nothing is set down for that.
                    if (!change.pressed && change.isConsumed) taken = true
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) far = true
                    change.consume()
                    if (!taken) finger = change.position
                    if (far && from >= 0 && dragged < 0) { dragged = from; picked = -1 }
                    if (!change.pressed) break
                }
                val was = dragged; dragged = -1
                when {
                    taken -> {}
                    // A tray let go over the bed lies down where it is; let go anywhere else it goes back.
                    was >= 0 -> tending.trays[was]?.let { p -> if (plot.earth.inflate(plot.cell).contains(held(finger))) put(was, plot.corner(p, held(finger))) }
                    far -> {}
                    from >= 0 -> { picked = if (picked == from) -1 else from; sound.tok(.1f) }
                    // A chosen tray goes where the bed is tapped, its middle on that cell.
                    picked >= 0 -> plot.cellAt(down.position)?.let { c -> tending.trays[picked]?.let { p -> put(picked, plot.corner(p, plot.at(c) + Offset((1 - p.wide % 2) * plot.cell / 2, (1 - p.tall % 2) * plot.cell / 2))) } }
                }
                version++
            }
        }) {
            time; version
            val c = plot.cell
            earth(plot, season)
            for (cell in 0 until bed.cells) if (tending.at(cell) != 0) seedling(tending.at(cell), plot.at(cell), c)
            // Where the tray under the finger would lie, when it fits there.
            if (dragged >= 0) tending.trays[dragged]?.let { p -> plot.corner(p, held(finger))?.takeIf { tending.fits(p, it) }?.let { at -> for ((dx, dy) in p.cells) drawRoundRect(season.ink.copy(alpha = .22f), plot.at(at + dy * bed.side + dx) - Offset(c * .44f, c * .44f), Size(c * .88f, c * .88f), CornerRadius(c * .18f)) } }
            for (b in blooms) if (b.age > 0f) flower(b.cell, plot.at(b.cell), c, b.age)
            // When the bed is done the trays that are left go: the closing words stand where they waited.
            if (!finished) for (k in 0..2) {
                val p = tending.trays[k] ?: continue; val s = slot(k)
                if (k == picked) drawRoundRect(season.ink.copy(alpha = .14f), s.topLeft + Offset(4 * px, 4 * px), Size(s.width - 8 * px, s.height - 8 * px), CornerRadius(16 * px))
                if (k == dragged) tray(p, held(finger), c, .95f)
                else tray(p, s.center + if (k == picked && shake < 1f) Offset(sin(shake * 19f) * (1 - shake) * small * .5f, 0f) else Offset.Zero, small)
            }
            for (f in flies) { val a = (f.life * 3).coerceAtMost(1f) * (.5f + .5f * sin(time * 4f + f.beat)); drawCircle(Color(0xFFFFD98A).copy(alpha = .25f * a), f.size * 3.2f, f.at); drawCircle(Color(0xFFFFF6DC).copy(alpha = a), f.size, f.at) }
        }
        // The bed and the trays as a screen reader meets them; a tray can be chosen from here.
        if (version >= 0 && !finished) {
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(plot.earth.left.roundToInt(), plot.earth.top.roundToInt()) }.size((plot.earth.width / px).dp).semantics { contentDescription = "텃밭, 가로세로 ${bed.side}칸" })
            for (k in 0..2) {
                val p = tending.trays[k] ?: continue; val s = slot(k)
                val saying = "${k + 1}번째 모종판, 가로 ${p.wide}칸 세로 ${p.tall}칸, 모종 ${p.size}개" + if (k == picked) ", 고름" else ""
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(s.left.roundToInt(), s.top.roundToInt()) }.size((s.width / px).dp, (s.height / px).dp).semantics {
                    contentDescription = saying
                    onClick("고르기") { picked = k; version++; true }
                })
            }
        }
        Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${bed.number}번째 텃밭", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = season.ink)
            Text(if (version >= 0) "꽃줄 ${tending.lines}/${bed.goal} · ${season.name.substringBefore(' ')}" else "", Modifier.weight(1f).padding(start = 10.dp), color = season.ink, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", season.ink, setSound)
            Tool(Icons.Outlined.GridView, "꽃 피운 텃밭 보기", season.ink, album)
        }
        if (!finished) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (version >= 0 && tending.stuck) "놓을 자리가 없어요. 전구를 누르면 새 모종판이 와요"
                else if (bed.number < 3) "모종판을 끌어다 밭에 놓아요. 한 줄이 가득 차면 꽃이 피어요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = season.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            // While a tray is in the hand the buttons wait: the bed does not change under it.
            Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", season.ink) { if (dragged < 0 && tending.undo()) { blooms.clear(); picked = -1; version++; save(tending.log); sound.tok(.18f) } }
            Tool(Icons.Outlined.Lightbulb, "하나 놓아 주기", season.ink) { val h = if (dragged < 0) tending.hint() else return@Tool; if (h != null) put(h.first, h.second) else if (tending.swap()) { picked = -1; version++; save(tending.log); sound.tok(.2f) } }
        }
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).fillMaxWidth(if (wide) .42f else 1f), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
                Text("꽃줄 ${bed.goal}줄이\n활짝 피었어요", color = season.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text(WORDS[bed.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = season.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(season.ink, season.ground)) { Text("다음 텃밭으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Season, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 꽃 피운 텃밭이\n없어요" else "꽃을 피운 텃밭\n${done}곳", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Bed, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Bed(i).let { it to portrait(it) } } }
            val light = card?.first?.season ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 텃밭" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Season) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
