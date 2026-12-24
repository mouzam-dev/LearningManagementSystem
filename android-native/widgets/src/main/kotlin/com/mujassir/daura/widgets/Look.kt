package com.mujassir.daura.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.design.DauraSchemes
import com.mujassir.daura.core.design.Links
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** One of the six. It reads [WidgetData] itself, so it also draws in a process that was started only for it. */
abstract class DauraWidget<T : Any>(
    /** The screen a tap opens: `daura://…`. */
    private val link: String,
    @param:DrawableRes private val icon: Int, private val sample: T, previewSize: DpSize,
) : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact
    override val previewSizeMode: PreviewSizeMode = SizeMode.Responsive(setOf(previewSize))

    abstract fun shown(data: WidgetData): Flow<Shown<T>>

    /** [room]: see [roomOf]. */
    @Composable protected abstract fun Content(content: T, room: DpSize)

    /** What TalkBack says for the whole widget; null when its texts say it all. */
    internal open fun spoken(content: T): String? = null

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = WidgetAccess.of(context).data()
        val flow = shown(data)
        val first = flow.first()
        provideContent {
            val shown by remember { flow }.collectAsState(first)
            val turn by data.turn.collectAsState()
            Paper(shown, turn)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) = provideContent { Paper(Shown.Of(sample), 0) }

    @Composable
    internal fun Paper(shown: Shown<T>, turn: Int) = GlanceTheme(Colors) {
        val room = roomOf(LocalSize.current, LocalContext.current.resources.configuration.fontScale)
        val said = (shown as? Shown.Of)?.let { spoken(it.content) }
        Box(
            GlanceModifier.fillMaxSize().appWidgetBackground().card()
                .clickable(open(link)).padding(if (room.width < 140.dp) 10.dp else PADDING, if (room.height < LOW) 5.dp else PADDING).let { if (said != null) it.semantics { contentDescription = said } else it },
            Alignment.Center,
        ) {
            when (shown) {
                is Shown.Of -> androidx.compose.runtime.CompositionLocalProvider(LocalTurn provides turn) { Content(shown.content, room) }
                Shown.SetUp -> Prompt(icon, "Open Daura to set up", room)
                Shown.Choose -> Prompt(R.drawable.widget_person, "Choose who is using Daura", room)
                Shown.NoLocation -> Prompt(icon, "Allow location in Daura to see the Qibla", room)
            }
        }
    }
}

/** Before Android 12 a widget rounds its own corners, with a picture. */
@Composable
private fun GlanceModifier.card() = if (Build.VERSION.SDK_INT < 31) background(ImageProvider(R.drawable.widget_card))
    else background(GlanceTheme.colors.surface).cornerRadius(android.R.dimen.system_app_widget_background_radius)

internal val PADDING = 14.dp
/** Below this there is one row of content, and below [TINY] one line of text. */
private val LOW = 96.dp
internal val TINY = 58.dp
/** Before Android 12 the app and its widgets are always light. */
private val hasDark = Build.VERSION.SDK_INT >= 31
private val Colors by lazy {
    val light = DauraSchemes.light.copy(surface = DauraSchemes.light.surfaceContainerLow)
    ColorProviders(light, if (hasDark) DauraSchemes.dark.copy(surface = DauraSchemes.dark.surfaceContainerLow) else light)
}

/** Goes up when the time was read again, so that a countdown is set anew. */
internal val LocalTurn = androidx.compose.runtime.compositionLocalOf { 0 }

/** The size a widget has for text of the normal size: with text twice as large, half. The layouts are chosen by it, so that large text gets the simpler one. */
internal fun roomOf(size: DpSize, fontScale: Float): DpSize = size / fontScale.coerceAtLeast(1f)

@Composable
private fun Prompt(@DrawableRes icon: Int, text: String, room: DpSize) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    if (room.height >= 96.dp) Icon(icon, 26.dp, GlanceTheme.colors.primary)
    val size = LocalSize.current
    Label(text, fitting(text, 13, size.width - 28.dp, size.height - if (room.height >= 96.dp) 60.dp else 14.dp), weight = FontWeight.Medium, align = TextAlign.Center, lines = 9)
}

/** The largest size, up to [largest] sp, at which all of [text] fits. A widget's text cannot shrink by itself. */
@Composable
internal fun fitting(text: String, largest: Int, width: Dp, height: Dp): TextUnit {
    val metrics = LocalContext.current.resources.configuration
    return remember(text, largest, width, height) { Drawings.fitting(text, largest, metrics.fontScale, width.value, height.value) }
}

/** The same for a text that must stay on one line. */
@Composable
internal fun fittingLine(text: String, largest: Int, width: Dp) = fitting(text.replace(' ', '\u00A0'), largest, width, 1000.dp)

internal fun open(link: String): Action = actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Links.to(link))).setPackage(APP))
private const val APP = "com.mujassir.daura"

@Composable
internal fun Label(
    text: String, size: TextUnit, modifier: GlanceModifier = GlanceModifier, color: ColorProvider = GlanceTheme.colors.onSurface, weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Start, lines: Int = 1,
) = Text(text, modifier, TextStyle(color, size, weight, textAlign = align), lines)

@Composable
internal fun Icon(@DrawableRes icon: Int, size: Dp, tint: ColorProvider, modifier: GlanceModifier = GlanceModifier, label: String? = null) =
    Image(ImageProvider(icon), label, modifier.size(size), colorFilter = ColorFilter.tint(tint))

/** An icon on a round or rounded ground. */
@Composable
internal fun IconTile(@DrawableRes icon: Int, size: Dp, tint: ColorProvider, ground: ColorProvider?, modifier: GlanceModifier = GlanceModifier, radius: Dp = size / 2, label: String? = null) =
    Box(modifier.size(size).let { if (ground != null) it.background(ground).cornerRadius(radius) else it }, Alignment.Center) { Icon(icon, size * 0.5f, tint, label = label) }

/** The green of a tick or an icon's ground. */
internal val softGreen by lazy { pale(DauraSchemes.light.primary, DauraSchemes.dark.primary) }
private fun pale(day: Color, night: Color) = mixed(day, 0.13f, night, 0.2f)
internal fun faded(day: Color, night: Color) = mixed(day, 0.4f, night, 0.45f)
/** On the card, and solid: a see-through tint would let the white of an icon show. */
private fun mixed(day: Color, dayPart: Float, night: Color, nightPart: Float) = plain(
    day.copy(alpha = dayPart).compositeOver(DauraSchemes.light.surfaceContainerLow), night.copy(alpha = nightPart).compositeOver(DauraSchemes.dark.surfaceContainerLow),
)
internal fun plain(day: Color, night: Color = day) = ColorProvider(day, if (hasDark) night else day)

/**
 * The time left, counted down by the home screen itself. Where the phone lets the change to the next prayer wait, it goes
 * on below zero: the time since the prayer came in. [at] null: a preview.
 */
@Composable
internal fun Countdown(at: Instant?, atEnd: Boolean = false) {
    val context = LocalContext.current
    // Without a size it would take all there is.
    val scale = context.resources.configuration.fontScale
    val modifier = GlanceModifier.width(68.dp * scale).height(19.dp * scale)
    if (at == null) return Label("1:38:20", 13.sp, modifier, GlanceTheme.colors.onSurfaceVariant, FontWeight.Medium, if (atEnd) TextAlign.End else TextAlign.Start)
    val views = remember(at, atEnd, LocalTurn.current) {
        RemoteViews(context.packageName, if (atEnd) R.layout.widget_countdown_end else R.layout.widget_countdown).apply {
            setChronometer(R.id.widget_countdown, SystemClock.elapsedRealtime() + Duration.between(Instant.now(), at).toMillis(), null, true)
        }
    }
    AndroidRemoteViews(views, modifier)
}

@get:DrawableRes
internal val PrayerKind.symbol get() = when (this) {
    PrayerKind.Fajr, PrayerKind.Sunrise -> R.drawable.widget_fajr
    PrayerKind.Dhuhr -> R.drawable.widget_dhuhr
    PrayerKind.Asr -> R.drawable.widget_asr
    PrayerKind.Maghrib -> R.drawable.widget_maghrib
    PrayerKind.Isha -> R.drawable.widget_isha
}
