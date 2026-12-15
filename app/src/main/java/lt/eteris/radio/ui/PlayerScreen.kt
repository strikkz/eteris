package lt.eteris.radio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import lt.eteris.radio.SleepTimer
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import lt.eteris.radio.About
import lt.eteris.radio.StationAbout
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import lt.eteris.radio.Timeshift
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lt.eteris.radio.AppState
import lt.eteris.radio.PlayStatus
import lt.eteris.radio.R

/** Full-screen player: station artwork in its own colours, live label, heart, previous / play / next. */
@Composable
fun PlayerScreen(app: AppState, onClose: () -> Unit, onOtherStations: () -> Unit) {
    val st = app.current ?: return
    val c = rememberColors(st)

    // Swipe down to close: the player follows the finger; far enough or fast enough closes it.
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val closeAt = with(LocalDensity.current) { 140.dp.toPx() }
    // Swipe up on the logo: it slides away and the station's description slides in (only the top part moves).
    val info = remember(st.id) { Animatable(0f) }
    var columnTop by remember { mutableFloatStateOf(0f) }
    var coverBottom by remember { mutableFloatStateOf(0f) }
    var coverHeight by remember { mutableFloatStateOf(1f) }
    var mode by remember { mutableIntStateOf(0) }   // 1 = moving the description, 2 = closing the player
    val dragState = rememberDraggableState { delta ->
        scope.launch {
            if (mode == 1 && info.value <= 0f && delta > 0f) mode = 2
            if (mode == 1) info.snapTo((info.value - delta / coverHeight).coerceIn(0f, 1f))
            else drag.snapTo((drag.value + delta).coerceAtLeast(0f))
        }
    }
    val ctx = LocalContext.current
    val about = remember(st.id) { About.of(ctx, st) }

    Column(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(0, drag.value.roundToInt()) }
            .onGloballyPositioned { columnTop = it.positionInRoot().y }
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStarted = { start -> mode = if (columnTop + start.y < coverBottom) 1 else 2 },
                onDragStopped = { velocity ->
                    if (mode == 1) {
                        val open = if (velocity < -1200f) true else if (velocity > 1200f) false else info.value > 0.5f
                        info.animateTo(if (open) 1f else 0f, tween(260))
                    } else {
                        if (drag.value > closeAt || velocity > 2200f) onClose() else drag.animateTo(0f)
                    }
                    mode = 0
                },
            )
            .blockTouchesBelow()
            // Translucent in the middle (the home screen shows through slightly), solid at the edges.
            .background(Brush.radialGradient(listOf(c.mid.copy(alpha = 0.85f), Color(0xFF16221E), Banga.bg), radius = 1400f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton48(R.drawable.ic_chevron_down, stringResource(R.string.collapse_player), onClose)
            Text(
                stringResource(R.string.now_playing).uppercase(),
                style = Banga.eyebrow,
                color = Color(0xFFC4D0C5),
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.size(48.dp))   // balances the collapse button, keeps the title centred
        }

        // Top part: the cover, or the station description after a swipe up. Everything below stays in place.
        Box(
            Modifier
                .padding(top = 8.dp)
                .widthIn(max = 340.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .onGloballyPositioned {
                    coverBottom = it.positionInRoot().y + it.size.height
                    coverHeight = it.size.height.toFloat().coerceAtLeast(1f)
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = -info.value * size.height
                        alpha = 1f - info.value
                    }
                    .shadow(24.dp, RoundedCornerShape(32.dp))
                    .clip(RoundedCornerShape(32.dp))
                    .background(Brush.radialGradient(listOf(c.light, c.mid, c.dark))),
                contentAlignment = Alignment.Center,
            ) {
                WaveRing(Color.White.copy(alpha = 0.35f), Modifier.fillMaxSize().padding(start = 60.dp, top = 40.dp), stroke = 56.dp)
                val logo = rememberLogo(st)
                if (logo != null) {
                    Image(
                        logo, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth(0.56f).aspectRatio(1f).shadow(16.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)),
                    )
                }
            }
            AboutPanel(
                st.name, about,
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = (1f - info.value) * size.height
                        alpha = info.value
                    },
            )
        }
        // Hint / tap target for the description.
        Text(
            (if (info.value > 0.5f) "﹀  " else "︿  ") + stringResource(R.string.about_station),
            style = Banga.eyebrow,
            color = Color.White.copy(alpha = 0.55f),
            modifier = Modifier
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { scope.launch { info.animateTo(if (info.value > 0.5f) 0f else 1f, tween(260)) } }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )

        val rewound = Timeshift.stationId == st.id && Timeshift.behindMs > 0
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val liveColor = when {
                app.status == PlayStatus.ERROR -> Banga.error
                rewound -> Color(0xFFC4D0C5)
                else -> Banga.accent
            }
            Box(Modifier.size(7.dp).clip(CircleShape).background(liveColor))
            Text(
                "  " + (if (rewound) stringResource(R.string.behind_live, clock(Timeshift.behindMs)) else stringResource(R.string.live)).uppercase(),
                style = Banga.eyebrow,
                color = liveColor,
                modifier = Modifier.weight(1f),
            )
            HeartButton(st.id in app.favorites, { app.toggleFavorite(st.id) }, tint = Banga.text)
        }
        Text(st.name, style = Banga.screenTitle, color = Banga.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        val genre = st.genres.firstOrNull()?.let { stringResource(it.label) }
        val line = when (app.status) {
            PlayStatus.CONNECTING -> stringResource(R.string.connecting)
            PlayStatus.BUFFERING -> stringResource(R.string.buffering)
            PlayStatus.ERROR -> stringResource(if (app.online) R.string.stream_unavailable else R.string.offline)
            else -> app.song ?: listOfNotNull(genre, if (rewound) null else stringResource(R.string.live)).joinToString(" · ")
        }
        Text(
            line,
            style = Banga.body,
            color = if (app.status == PlayStatus.ERROR) Banga.error else Color(0xFFB1C2B8),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        if (Timeshift.stationId == st.id && Timeshift.windowMs > 0) {
            Spacer(Modifier.height(6.dp))
            TimeshiftBar()
        } else {
            Spacer(Modifier.height(20.dp))
            LiveWave(playing = app.status == PlayStatus.PLAYING, modifier = Modifier.fillMaxWidth().height(22.dp))
        }

        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val canRewind = Timeshift.stationId == st.id && Timeshift.windowMs > 0
            if (canRewind) IconButton48(R.drawable.ic_replay15, stringResource(R.string.skip_back), { Timeshift.listenBehind(Timeshift.behindMs + 15_000L) })
            IconButton48(R.drawable.ic_prev, stringResource(R.string.previous), app::previous, big = true)
            if (app.status == PlayStatus.ERROR) {
                Pill(stringResource(R.string.retry), app::retry, accent = true)
            } else {
                PlayButton(app.status, 80.dp, app::toggle)
            }
            IconButton48(R.drawable.ic_next, stringResource(R.string.next), app::next, big = true)
            if (canRewind) IconButton48(R.drawable.ic_forward15, stringResource(R.string.skip_forward), {
                Timeshift.listenBehind((Timeshift.behindMs - 15_000L).let { if (it < 20_000L) 0L else it })
            })
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill(stringResource(R.string.other_stations), onOtherStations, small = true)
            Spacer(Modifier.weight(1f))
            SleepTimerButton()
        }
    }
}

/**
 * Rewinding live radio (stations whose server keeps the broadcast, see [Timeshift]):
 * the bar ends at "now" on the right; "back to live" next to it; −15 / +15 seconds sit beside the play controls.
 */
@Composable
private fun TimeshiftBar() {
    val window = Timeshift.windowMs.coerceAtLeast(1L)
    val behind = Timeshift.behindMs
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging?.let { ((1f - it) * window).toLong() } ?: behind
    Slider(
        value = (1f - shown.toFloat() / window).coerceIn(0f, 1f),
        onValueChange = { dragging = it },
        onValueChangeFinished = {
            dragging?.let { v ->
                val b = ((1f - v) * window).toLong()
                Timeshift.listenBehind(if (b < 20_000L) 0L else b)
            }
            dragging = null
        },
        colors = SliderDefaults.colors(
            thumbColor = Banga.accent, activeTrackColor = Banga.accent,
            inactiveTrackColor = Color.White.copy(alpha = 0.15f),
        ),
        modifier = Modifier.fillMaxWidth().height(32.dp),
    )
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("−" + clock(window), style = Banga.supporting, color = Banga.textSecondary)
        Spacer(Modifier.weight(1f))
        if (shown > 0) {
            Text("−" + clock(shown), style = Banga.supporting, color = Banga.text)
            Spacer(Modifier.size(10.dp))
            Pill(stringResource(R.string.back_to_live), { Timeshift.listenBehind(0L) }, accent = true, small = true)
        } else {
            Text(stringResource(R.string.live), style = Banga.supporting, color = Banga.accent)
        }
    }
}

@Composable
fun IconButton48(icon: Int, description: String, onClick: () -> Unit, big: Boolean = false) {
    Box(
        Modifier
            .size(if (big) 60.dp else 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = Banga.text, modifier = Modifier.size(if (big) 32.dp else 26.dp))
    }
}

/** Overlays (player, settings) must not let taps reach the screen underneath. */
@Composable
fun Modifier.blockTouchesBelow(): Modifier = this.clickable(
    interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
    indication = null,
    onClick = {},
)

@Composable
private fun AboutPanel(name: String, about: StationAbout, modifier: Modifier) {
    val uri = LocalUriHandler.current
    Column(
        modifier
            .clip(RoundedCornerShape(32.dp))
            .background(Color.Black.copy(alpha = 0.38f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(32.dp))
            .padding(22.dp),
    ) {
        Text(stringResource(R.string.about_station).uppercase(), style = Banga.eyebrow, color = Banga.accent)
        Spacer(Modifier.height(10.dp))
        Text(name, style = Banga.section, color = Banga.text)
        Spacer(Modifier.height(10.dp))
        // The whole text; if it is longer than the panel, it scrolls inside it.
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(
                about.text ?: stringResource(R.string.about_none),
                style = Banga.body,
                color = if (about.text != null) Color(0xFFD8E0DA) else Banga.textSecondary,
            )
        }
        Spacer(Modifier.height(14.dp))
        about.url?.let { url ->
            val domain = url.substringAfter("://").substringBefore('/').removePrefix("www.")
            Pill(stringResource(R.string.open_website) + " · " + domain + " ↗", { runCatching { uri.openUri(url) } }, accent = true)
        }
    }
}

/** "Timer" pill next to "Other stations": choose when the radio stops. Turns lime and shows minutes left while on. */
@Composable
internal fun SleepTimerButton() {
    var open by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    // Re-read the minutes left every 20 s while the timer runs.
    val left by produceState(SleepTimer.minutesLeft(), SleepTimer.endAt) {
        while (true) {
            value = SleepTimer.minutesLeft()
            if (!SleepTimer.isOn) break
            kotlinx.coroutines.delay(20_000)
        }
    }
    val label = stringResource(R.string.sleep_timer)
    Box {
        val on = SleepTimer.isOn && left > 0
        Row(
            Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(50.dp))
                .background(if (on) Banga.accent else Color.White.copy(alpha = 0.09f))
                .clickable { open = true }
                .semantics { contentDescription = label }
                .padding(start = 12.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_timer), null,
                tint = if (on) Banga.onAccent else Banga.text,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                if (on) stringResource(R.string.sleep_minutes, left) else stringResource(R.string.sleep_short),
                style = Banga.supporting,
                fontWeight = FontWeight.SemiBold,
                color = if (on) Banga.onAccent else Banga.text,
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.background(Banga.surfaceRaised),
        ) {
            Text(
                if (SleepTimer.isOn) stringResource(R.string.sleep_left, left) else label,
                style = Banga.eyebrow, color = Banga.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
            listOf(10, 15, 30, 45, 60, 90).forEach { m ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sleep_minutes, m), style = Banga.rowTitle, color = Banga.text) },
                    onClick = {
                        SleepTimer.set(m)
                        open = false
                        android.widget.Toast.makeText(ctx, ctx.getString(R.string.sleep_set, m), android.widget.Toast.LENGTH_SHORT).show()
                    },
                )
            }
            if (SleepTimer.isOn) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sleep_off), style = Banga.rowTitle, color = Banga.error) },
                    onClick = { SleepTimer.set(0); open = false },
                )
            }
        }
    }
}

/** Decorative "live wave": one smooth lime line, like the BANGA logo. While the radio plays it moves like a
 *  sound trace (fading out at the ends); paused it settles almost flat. Still when the phone has animations off. */
@Composable
fun LiveWave(playing: Boolean, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val animationsOff = remember {
        android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(
        initialValue = 0f, targetValue = (2 * Math.PI).toFloat(),
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1800, easing = androidx.compose.animation.core.LinearEasing)),
        label = "phase",
    )
    val moving = playing && !animationsOff
    val level by androidx.compose.animation.core.animateFloatAsState(if (moving) 1f else 0.12f, tween(600), label = "level")
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val mid = size.height / 2
        val amp = size.height * 0.42f * level
        val p = if (moving) phase else 0f
        fun y(x: Float): Float {
            val u = x / w
            val envelope = kotlin.math.sin(Math.PI.toFloat() * u)                      // quiet at both ends
            val beat = 0.65f + 0.35f * kotlin.math.sin(p * 2f + u * 9f)              // "loudness" changes along the line
            return mid + amp * envelope * beat * kotlin.math.sin(u * 22f - p * 3f)
        }
        val path = androidx.compose.ui.graphics.Path()
        val steps = 120
        for (i in 0..steps) {
            val x = w * i / steps
            if (i == 0) path.moveTo(x, y(x)) else path.lineTo(x, y(x))
        }
        // Soft glow under the line, then the line itself.
        drawPath(path, Banga.accent.copy(alpha = 0.18f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawPath(path, Banga.accent.copy(alpha = if (moving) 0.95f else 0.55f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}
