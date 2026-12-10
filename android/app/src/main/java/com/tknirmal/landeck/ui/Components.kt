package com.tknirmal.landeck.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// touch feel

enum class Buzz { Tap, Tick, Confirm, Reject, Heavy }

fun View.buzz(kind: Buzz) {
    val c = when (kind) {
        Buzz.Tap -> HapticFeedbackConstants.KEYBOARD_TAP
        Buzz.Tick -> HapticFeedbackConstants.CLOCK_TICK
        Buzz.Confirm -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        Buzz.Reject -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        Buzz.Heavy -> HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(c)
}

@Composable
fun rememberBuzz(): (Buzz) -> Unit {
    val view = LocalView.current
    return remember(view) { { k: Buzz -> view.buzz(k) } }
}

/** Every pressable thing in the app: a quick spring squash, a haptic tick, no ripple. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
    enabled: Boolean = true,
    scale: Float = 0.96f,
    haptic: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && enabled) scale else 1f, Motion.press(), label = "press")
    val view = LocalView.current
    return this
        .graphicsLayer { scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.4f }
        .combinedClickable(
            interactionSource = source, indication = null, enabled = enabled,
            onLongClick = onLongClick?.let { cb -> { if (haptic) view.buzz(Buzz.Heavy); cb() } },
            onClick = { if (haptic) view.buzz(Buzz.Tap); onClick() },
        )
}

/** Content that rises into place shortly after it first appears, staggered by [index]. */
@Composable
fun Modifier.enter(index: Int = 0, distance: Dp = 14.dp): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(40L * index.coerceAtMost(10))
        p.animateTo(1f, tween(420, easing = Motion.Emphasized))
    }
    val px = with(LocalDensity.current) { distance.toPx() }
    return graphicsLayer { alpha = p.value; translationY = (1f - p.value) * px }
}

// ---------------------------------------------------------------------------------------------
// surfaces and text

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    color: Color = Ld.Surface,
    radius: Dp = Dims.CardRadius,
    padding: PaddingValues = PaddingValues(Dims.Pad),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier
            .then(if (onClick != null) Modifier.pressable(scale = 0.985f, onClick = onClick) else Modifier)
            .clip(shape)
            .background(color)
            .padding(padding),
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = Type.Heading, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(action, style = Type.Label.copy(color = Ld.Ink2),
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).pressable(onClick = onAction).padding(8.dp))
        }
    }
}

@Composable
fun Meta(text: String, modifier: Modifier = Modifier, color: Color = Ld.Ink3, maxLines: Int = 1) {
    Text(text, style = Type.Meta.copy(color = color), modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

// ---------------------------------------------------------------------------------------------
// buttons

enum class Tone { Primary, Secondary, Ghost, Danger }

@Composable
fun PillButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
    tone: Tone = Tone.Secondary,
    enabled: Boolean = true,
    busy: Boolean = false,
    height: Dp = 52.dp,
    onClick: () -> Unit,
) {
    val (bg, fg) = when (tone) {
        Tone.Primary -> Ld.Accent to Ld.AccentInk
        Tone.Secondary -> Ld.Raised to Ld.Ink
        Tone.Ghost -> Color.Transparent to Ld.Ink2
        Tone.Danger -> Ld.DangerTint to Ld.Danger
    }
    Row(
        modifier
            .heightIn(min = height)
            .pressable(enabled = enabled && !busy, onClick = onClick)
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(busy, label = "busy", transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) }) { b ->
            if (b) Spinner(color = fg, size = 18.dp)
            else if (icon != null) Glyph(icon, tint = fg, size = 19.dp)
        }
        if (icon != null || busy) Spacer(Modifier.width(10.dp))
        Text(text, style = Type.Label.copy(fontSize = Type.Body.fontSize, color = fg), maxLines = 1)
    }
}

@Composable
fun RoundIcon(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 21.dp,
    bg: Color = Ld.Raised,
    tint: Color = Ld.Ink,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(size).pressable(enabled = enabled, scale = 0.9f, onClick = onClick).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) { Glyph(name, tint = tint, size = iconSize) }
}

/** A square-ish action tile: icon on top, label under it. Used for quick actions and power. */
@Composable
fun ActionTile(
    icon: String,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = Ld.Ink,
    sub: String? = null,
    busy: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .pressable(enabled = !busy, scale = 0.94f, onLongClick = onLongClick, onClick = onClick)
            .clip(RoundedCornerShape(22.dp))
            .background(Ld.Surface)
            .padding(horizontal = 14.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Ld.Raised), contentAlignment = Alignment.Center) {
            if (busy) Spinner(size = 18.dp, color = tint) else Glyph(icon, tint = tint, size = 20.dp)
        }
        Spacer(Modifier.height(14.dp))
        Text(label, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub != null) Meta(sub)
    }
}

/**
 * Press and hold until the ring closes. Letting go early springs it back. Used for anything that
 * takes the PC away (shut down, restart, sign out) so a pocket tap can never do it.
 */
@Composable
fun HoldTile(
    icon: String,
    label: String,
    modifier: Modifier = Modifier,
    sub: String = "Hold",
    tint: Color = Ld.Danger,
    holdMillis: Int = 900,
    onConfirmed: () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var job by remember { mutableStateOf<Job?>(null) }
    val confirmed by rememberUpdatedState(onConfirmed)
    val sc by animateFloatAsState(if (progress.value > 0f) 0.95f else 1f, Motion.press(), label = "hold")
    Column(
        modifier
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .clip(RoundedCornerShape(22.dp))
            .background(Ld.Surface)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    view.buzz(Buzz.Tap)
                    job?.cancel()
                    job = scope.launch {
                        var lastTick = 0
                        progress.animateTo(1f, tween(holdMillis, easing = LinearEasing)) {
                            val step = (value * 4).toInt()
                            if (step > lastTick) { lastTick = step; view.buzz(Buzz.Tick) }
                        }
                        view.buzz(Buzz.Confirm)
                        confirmed()
                        progress.animateTo(0f, tween(300))
                    }
                    // wait for the finger to lift
                    do {
                        val ev = awaitPointerEvent()
                    } while (ev.changes.any { it.pressed })
                    if (progress.value < 1f) {
                        job?.cancel()
                        scope.launch { progress.animateTo(0f, Motion.settle()) }
                    }
                }
            }
            .padding(horizontal = 14.dp, vertical = 16.dp),
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Ld.Raised)
                if (progress.value > 0f) {
                    drawArc(tint, -90f, 360f * progress.value, false,
                        topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                        size = Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()),
                        style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            Glyph(icon, tint = if (progress.value > 0f) tint else Ld.Ink, size = 20.dp)
        }
        Spacer(Modifier.height(14.dp))
        Text(label, style = Type.Label, maxLines = 1)
        Meta(if (progress.value > 0f) "Keep holding" else sub, color = if (progress.value > 0f) tint else Ld.Ink3)
    }
}

// ---------------------------------------------------------------------------------------------
// inputs

@Composable
fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val x by animateDpAsState(if (checked) 22.dp else 0.dp, Motion.bouncy(), label = "thumb")
    val track by animateColorAsState(if (checked) Ld.Accent else Ld.Pressed, label = "track")
    val thumb by animateColorAsState(if (checked) Ld.AccentInk else Ld.Ink2, label = "thumbc")
    Box(
        modifier.width(52.dp).height(30.dp).pressable(enabled = enabled, scale = 0.92f) { onChange(!checked) }
            .clip(CircleShape).background(track).padding(4.dp),
    ) {
        Box(Modifier.offset(x = x).size(22.dp).clip(CircleShape).background(thumb))
    }
}

@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    icon: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(scale = 0.985f, onClick = onClick) else Modifier)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, tint = Ld.Ink2, size = 20.dp)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Body)
            if (sub != null) Meta(sub, maxLines = 3)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/**
 * The fat slider used for volumes: the whole bar is the touch target, the fill shows the level,
 * the figure sits inside it. Ticks of haptic at the ends and the middle.
 */
@Composable
fun LevelSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onDone: (Float) -> Unit = {},
    height: Dp = 56.dp,
    icon: String? = null,
    label: String? = null,
    muted: Boolean = false,
) {
    var width by remember { mutableFloatStateOf(1f) }
    var live by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    if (!dragging) live = value
    val shown by animateFloatAsState(live, if (dragging) tween(0) else Motion.settle(), label = "lvl")
    val view = LocalView.current
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    fun snapTick(old: Float, new: Float) {
        for (m in floatArrayOf(0f, 0.5f, 1f)) if ((old - m) * (new - m) < 0f || (new == m && old != m)) view.buzz(Buzz.Tick)
    }
    Box(
        modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(18.dp)).background(Ld.Raised)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val v = (o.x / width).coerceIn(0f, 1f)
                    snapTick(live, v); live = v; change(v); done(v)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false; done(live) },
                    onDragCancel = { dragging = false; done(live) },
                ) { ch, dx ->
                    ch.consume()
                    val v = (live + dx / width).coerceIn(0f, 1f)
                    snapTick(live, v); live = v; change(v)
                }
            },
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(shown.coerceIn(0f, 1f))
            .background(if (muted) Ld.Pressed else Ld.Accent.copy(alpha = 0.22f)))
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Glyph(icon, tint = if (muted) Ld.Ink3 else Ld.Ink, size = 20.dp)
                Spacer(Modifier.width(12.dp))
            }
            Text(label ?: "", style = Type.Label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${(live * 100).roundToInt()}", style = Type.Num.copy(color = if (muted) Ld.Ink3 else Ld.Ink))
        }
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(Ld.Surface).padding(4.dp)) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * selected, Motion.bouncy(), label = "seg")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().clip(CircleShape).background(Ld.Raised))
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, o ->
                val c by animateColorAsState(if (i == selected) Ld.Ink else Ld.Ink3, label = "segc")
                Box(Modifier.weight(1f).fillMaxHeight().pressable(scale = 0.97f) { onSelect(i) }, contentAlignment = Alignment.Center) {
                    Text(o, style = Type.Label.copy(color = c))
                }
            }
        }
    }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    icon: String? = null,
    singleLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
    ime: ImeAction = ImeAction.Done,
    onSubmit: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(Dims.ControlRadius)).background(Ld.Surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Glyph(icon, tint = Ld.Ink3, size = 19.dp); Spacer(Modifier.width(12.dp)) }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = Type.Body.copy(color = Ld.Ink3), maxLines = 1)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = singleLine,
                textStyle = Type.Body, cursorBrush = SolidColor(Ld.Accent),
                keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ime),
                keyboardActions = KeyboardActions(onAny = { onSubmit?.invoke() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

// ---------------------------------------------------------------------------------------------
// state bits

@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 22.dp, color: Color = Ld.Accent, stroke: Dp = 2.5.dp) {
    val t = rememberInfiniteTransition(label = "spin")
    val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a")
    val sweep by t.animateFloat(40f, 250f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    Canvas(modifier.size(size)) {
        val s = stroke.toPx()
        drawArc(color, a, sweep, false, topLeft = Offset(s / 2, s / 2),
            size = Size(this.size.width - s, this.size.height - s), style = Stroke(s, cap = StrokeCap.Round))
    }
}

/** A grey block that breathes while its content loads. */
@Composable
fun Placeholder(modifier: Modifier = Modifier, radius: Dp = 14.dp) {
    val t = rememberInfiniteTransition(label = "ph")
    val a by t.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pa")
    Box(modifier.graphicsLayer { alpha = a }.clip(RoundedCornerShape(radius)).background(Ld.Raised))
}

@Composable
fun EmptyState(icon: String, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(Ld.Surface), contentAlignment = Alignment.Center) {
            Glyph(icon, tint = Ld.Ink2, size = 26.dp)
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = Type.Heading, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = Type.Body.copy(color = Ld.Ink2), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp))
        if (action != null) { Spacer(Modifier.height(20.dp)); action() }
    }
}

@Composable
fun Bar(fraction: Float, modifier: Modifier = Modifier, color: Color = Ld.Ink2, height: Dp = 6.dp) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), Motion.settle(), label = "bar")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(Ld.Raised)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(CircleShape).background(color))
    }
}

// ---------------------------------------------------------------------------------------------
// toasts: one line that drops in from the top and leaves on its own

data class ToastMsg(val text: String, val icon: String = "check", val tone: Tone = Tone.Secondary, val id: Long = System.nanoTime())

class Toaster {
    var current by mutableStateOf<ToastMsg?>(null)
        private set

    fun show(text: String, icon: String = "check", tone: Tone = Tone.Secondary) {
        current = ToastMsg(text, icon, tone)
    }

    fun error(text: String) = show(text, "alert", Tone.Danger)
    internal fun clear(id: Long) { if (current?.id == id) current = null }
}

val LocalToaster = staticCompositionLocalOf { Toaster() }

@Composable
fun ToastHost(toaster: Toaster, modifier: Modifier = Modifier) {
    val msg = toaster.current
    LaunchedEffect(msg?.id) {
        if (msg != null) { delay(2600); toaster.clear(msg.id) }
    }
    Box(modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = msg != null,
            enter = slideInVertically(Motion.slide) { -it * 2 } + fadeIn(),
            exit = slideOutVertically { -it * 2 } + fadeOut(),
        ) {
            val m = remember(msg?.id) { msg } ?: return@AnimatedVisibility
            val (bg, fg) = when (m.tone) {
                Tone.Danger -> Ld.DangerTint to Ld.Danger
                Tone.Primary -> Ld.AccentTint to Ld.Accent
                else -> Ld.Raised to Ld.Ink
            }
            Row(
                Modifier.padding(horizontal = 20.dp).clip(CircleShape).background(bg)
                    .border(1.dp, Ld.Line, CircleShape).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(m.icon, tint = fg, size = 18.dp)
                Spacer(Modifier.width(10.dp))
                Text(m.text, style = Type.Label.copy(color = fg), maxLines = 2)
            }
        }
    }
}

@Composable
fun ProvideToaster(toaster: Toaster, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalToaster provides toaster, content = content)

// ---------------------------------------------------------------------------------------------
// layout helpers

@Composable
fun Gap(h: Dp = Dims.Gap) = Spacer(Modifier.height(h))

/** Phones use the full width; tablets and desktop windows get a comfortable centred column. */
fun Modifier.readable(max: Dp = 640.dp): Modifier =
    this.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max)

@Composable
fun RowScope.Fill() = Spacer(Modifier.weight(1f))

@Composable
fun Collapsible(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = expandVertically(Motion.settle()) + fadeIn(), exit = shrinkVertically(Motion.settle()) + fadeOut()) {
        content()
    }
}

fun IntOffset.Companion.y(v: Int) = IntOffset(0, v)

@Composable
fun Dot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(modifier.size(size).clip(CircleShape).background(color))
}

/** A dot that breathes while something is in progress (connecting, scanning). */
@Composable
fun PulseDot(color: Color, active: Boolean, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    val t = rememberInfiniteTransition(label = "pulse")
    val a by t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pa")
    Box(modifier.size(size).graphicsLayer { alpha = if (active) a else 1f }.clip(CircleShape).background(color))
}

@Composable
fun PlainText(text: String, style: TextStyle = Type.Body, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
    Text(text, style = style, modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
