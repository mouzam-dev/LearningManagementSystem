package com.mujassir.daura.widgets

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight.Companion.Medium
import androidx.compose.ui.text.font.FontWeight.Companion.Normal
import androidx.compose.ui.text.style.TextAlign as LetterAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.settings.SupportLanguage
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.DauraSchemes
import com.mujassir.daura.core.design.Tints

class QuranReceiver : DauraReceiver(QuranWidget)
class LearningReceiver : DauraReceiver(LearningWidget)
class VerseReceiver : DauraReceiver(VerseWidget)
class QiblaReceiver : DauraReceiver(QiblaWidget)

// Qur'an

object QuranWidget : DauraWidget<QuranView>("quran", R.drawable.widget_book, Samples.quran, DpSize(320.dp, 110.dp)) {
    override fun shown(data: WidgetData) = data.quran

    @Composable
    override fun Content(content: QuranView, room: DpSize) {
        val size = LocalSize.current
        // Next to the button there is no room for words.
        if (room.height < 104.dp && size.width < 150.dp) PlayButton(content)
        else if (room.width >= 200.dp || room.height < 104.dp) Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (room.width >= 250.dp && room.height >= 84.dp) {
                IconTile(icon(content), 56.dp, GlanceTheme.colors.primary, softGreen, radius = 16.dp)
                Spacer(GlanceModifier.width(14.dp))
            }
            Column(GlanceModifier.defaultWeight()) {
                // Where it is narrow, the place matters more than the name of the mushaf.
                val narrow = room.width < 200.dp
                if (narrow) Title(content, size.width - 84.dp, size.height - 12.dp)
                else Words(content, if (room.height >= 104.dp) 2 else 1, withLabel = room.height >= TINY, withReciter = room.height >= 84.dp)
            }
            Spacer(GlanceModifier.width(8.dp))
            PlayButton(content)
        } else Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon(content), 26.dp, GlanceTheme.colors.primary)
                Spacer(GlanceModifier.defaultWeight())
                PlayButton(content)
            }
            Spacer(GlanceModifier.defaultWeight())
            if (room.height >= 148.dp) Words(content, 3, withLabel = true, withReciter = true) else Title(content, size.width - 28.dp, size.height - 82.dp)
        }
    }

    /** Only the place, as large as it fits. */
    @Composable
    private fun Title(view: QuranView, width: Dp, height: Dp) = Label(view.title, fitting(view.title, 15, width, height), weight = FontWeight.Medium, lines = 4)

    private fun icon(view: QuranView) = if (view.isOn) R.drawable.widget_playing else R.drawable.widget_book

    @Composable
    private fun Words(view: QuranView, lines: Int, withLabel: Boolean, withReciter: Boolean) {
        if (withLabel) Label(view.label, 12.sp, color = GlanceTheme.colors.primary, weight = FontWeight.Medium)
        Label(view.title, 15.sp, weight = FontWeight.Medium, lines = lines)
        if (withReciter) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(R.drawable.widget_reciter, 13.dp, GlanceTheme.colors.onSurfaceVariant)
            Spacer(GlanceModifier.width(4.dp))
            Label(view.reciter, 12.sp, color = GlanceTheme.colors.onSurfaceVariant)
        }
    }

    @Composable
    private fun PlayButton(view: QuranView) = Box(
        GlanceModifier.size(48.dp).background(GlanceTheme.colors.primary).cornerRadius(24.dp).clickable(actionRunCallback<PlayQuran>())
            .semantics { contentDescription = if (view.canPause) "Pause" else if (view.isOn) "Play" else "Listen from here" },
        Alignment.Center,
    ) { Icon(if (view.canPause) R.drawable.widget_pause else R.drawable.widget_play, 26.dp, GlanceTheme.colors.onPrimary) }
}

/** The play button. The recitation runs in the app, which need not be open. */
class PlayQuran : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = WidgetAccess.of(context).data().play()
}

// Learning

internal enum class LearningForm {
    Line, Small, /** Every place, one under the other. */ List, /** Side by side. */ Tiles;

    companion object {
        fun of(room: DpSize, places: Int) = when {
            places > 1 && room.width >= 250.dp && room.height >= 100.dp -> Tiles
            places > 1 && room.height >= 60.dp * places + 40.dp && room.width >= 130.dp -> List
            room.height >= 100.dp -> Small
            else -> Line
        }
    }
}

object LearningWidget : DauraWidget<LearningView>("learn", R.drawable.widget_school, Samples.learning, DpSize(320.dp, 160.dp)) {
    override fun shown(data: WidgetData) = data.learning

    @Composable
    override fun Content(content: LearningView, room: DpSize) = when (LearningForm.of(room, content.tiles.size)) {
        LearningForm.Line -> OneLine(content.lead, GlanceModifier.fillMaxSize(), room.height < TINY)
        LearningForm.Small -> Tile(content.lead, room, GlanceModifier.fillMaxSize(), content.lead.stage.title)
        LearningForm.List -> Column(GlanceModifier.fillMaxSize()) { for (tile in content.tiles) OneLine(tile, link(tile).fillMaxWidth().defaultWeight(), tiny = false) }
        LearningForm.Tiles -> Column(GlanceModifier.fillMaxSize(), Alignment.Vertical.CenterVertically) {
            if (room.height >= 150.dp) {
                Label("Learning", 12.sp, color = GlanceTheme.colors.onSurfaceVariant, weight = FontWeight.Medium)
                Spacer(GlanceModifier.height(8.dp))
            }
            Row(GlanceModifier.fillMaxWidth()) {
                content.tiles.forEachIndexed { index, tile ->
                    if (index > 0) Spacer(GlanceModifier.width(10.dp))
                    Tile(tile, room, link(tile).defaultWeight(), tile.stage.short)
                }
            }
        }
    }

    private fun link(tile: LearningTile) = GlanceModifier.clickable(open(tile.stage.key))

    @Composable
    private fun Tile(tile: LearningTile, room: DpSize, modifier: GlanceModifier, name: String) = Column(modifier, Alignment.Vertical.CenterVertically) {
        val roomy = room.height >= 134.dp
        Icon(icon(tile), 24.dp, tint(tile))
        Spacer(GlanceModifier.height(4.dp))
        Label(name, 14.sp, weight = FontWeight.Bold)
        Label(tile.title.ifEmpty { tile.detail }, 12.sp, lines = if (room.height >= 120.dp) 2 else 1)
        if (roomy && tile.title.isNotEmpty() && tile.detail.isNotEmpty()) Detail(tile, 2)
        Bar(tile)
    }

    @Composable
    private fun OneLine(tile: LearningTile, modifier: GlanceModifier, tiny: Boolean) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon(tile), 24.dp, tint(tile))
        Spacer(GlanceModifier.width(10.dp))
        if (tiny) Label(tile.stage.short, fittingLine(tile.stage.short, 14, LocalSize.current.width - 62.dp), GlanceModifier.defaultWeight(), weight = FontWeight.Bold)
        else Column(GlanceModifier.defaultWeight()) {
            Label(tile.stage.short, 14.sp, weight = FontWeight.Bold)
            Label(listOf(tile.title, tile.detail).filter { it.isNotEmpty() }.joinToString(" · "), 12.sp, color = if (tile.isLate) GlanceTheme.colors.secondary else GlanceTheme.colors.onSurfaceVariant)
            Bar(tile)
        }
    }

    @Composable
    private fun Detail(tile: LearningTile, lines: Int) =
        Label(tile.detail, 11.sp, color = if (tile.isLate) GlanceTheme.colors.secondary else GlanceTheme.colors.onSurfaceVariant, lines = lines)

    @Composable
    private fun Bar(tile: LearningTile) {
        val progress = tile.progress ?: return
        Spacer(GlanceModifier.height(5.dp))
        LinearProgressIndicator(progress.coerceIn(0f, 1f), GlanceModifier.fillMaxWidth().height(4.dp), tint(tile), GlanceTheme.colors.surfaceVariant)
    }

    private fun icon(tile: LearningTile) = when (tile.stage) {
        Stage.Qaida -> R.drawable.widget_qaida
        Stage.Nazra -> R.drawable.widget_nazra
        Stage.Hifz -> R.drawable.widget_hifz
    }

    @Composable
    private fun tint(tile: LearningTile) = when (tile.stage) {
        Stage.Qaida -> GlanceTheme.colors.tertiary
        Stage.Nazra -> plain(Tints.red)
        Stage.Hifz -> plain(Tints.purple)
    }
}

// Verse of the day

object VerseWidget : DauraWidget<VerseView>("today", R.drawable.widget_quote, Samples.verse, DpSize(320.dp, 180.dp)) {
    override fun shown(data: WidgetData) = data.verse

    /** The Arabic needs room: below this only the meaning shows, as on iOS. */
    internal fun hasArabic(room: DpSize) = room.width >= 200.dp && room.height >= 140.dp

    @Composable
    override fun Content(content: VerseView, room: DpSize) {
        if (content.language == SupportLanguage.Urdu) return InUrdu(content, room)
        val verse = content.verse
        if (!hasArabic(room)) return Column(GlanceModifier.fillMaxSize(), Alignment.Vertical.CenterVertically) {
            val size = LocalSize.current
            val quote = room.height >= 120.dp
            val reference = room.height >= 74.dp
            if (quote) Icon(R.drawable.widget_quote, 22.dp, GlanceTheme.colors.tertiary)
            val taken = (if (quote) 52.dp else 14.dp) + (if (reference) 19.dp else 0.dp) * LocalContext.current.resources.configuration.fontScale + if (!quote && room.height >= 96.dp) 18.dp else 0.dp
            Label(verse.english, fitting(verse.english, if (quote) 16 else 14, size.width - PADDING * 2, size.height - taken), weight = FontWeight.Medium, lines = 9)
            if (reference) Label(verse.reference, fittingLine(verse.reference, 11, size.width - PADDING * 2), GlanceModifier.padding(top = 3.dp), GlanceTheme.colors.primary, FontWeight.Medium)
        }
        val large = room.height >= 260.dp
        Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Label("Verse of the day", 12.sp, GlanceModifier.fillMaxWidth(), GlanceTheme.colors.onSurfaceVariant, FontWeight.Medium)
            // What the other lines leave, with the meaning on two of them.
            Arabic(content, GlanceModifier.fillMaxWidth().defaultWeight(), large, LocalSize.current.height - PADDING * 2 - (if (large) 100.dp else 74.dp) * LocalContext.current.resources.configuration.fontScale)
            Label(verse.english, if (large) 17.sp else 14.sp, align = TextAlign.Center, lines = 3)
            Spacer(GlanceModifier.height(if (large) 8.dp else 3.dp))
            Label(verse.reference, 12.sp, color = GlanceTheme.colors.secondary, weight = FontWeight.Medium)
        }
    }

    /** The same with the meaning and the reference in Urdu. */
    @Composable
    private fun InUrdu(content: VerseView, room: DpSize) {
        val context = LocalContext.current
        val size = LocalSize.current
        val scale = context.resources.configuration.fontScale
        val width = size.width - PADDING * 2
        val verse = content.verse
        val arabic = hasArabic(room)
        val large = arabic && room.height >= 260.dp
        val quote = !arabic && room.height >= 120.dp
        val space = size.height - when {
            arabic -> PADDING * 2 + 18.dp * scale + if (large) 8.dp else 0.dp
            quote -> 52.dp
            else -> if (room.height >= 96.dp) 32.dp else 14.dp
        }
        val align = if (arabic) LetterAlign.Center else LetterAlign.Right
        val reference = if (room.height < 74.dp) null else remember(content, size) {
            Drawings.urdu(context, verse.urduReference, width, space * 0.36f, if (arabic) 12 else 11, Medium, align, lines = 1)
        }
        val left = space - (reference?.let { heightOf(it, context) } ?: 0.dp)
        val meaning = remember(content, size) {
            Drawings.urdu(context, verse.urdu, width, if (arabic) left * 0.5f else left, if (large) 21 else if (arabic || !quote) 17 else 19, if (arabic) Normal else Medium, align)
        }
        if (!arabic) return Column(
            GlanceModifier.fillMaxSize(), Alignment.Vertical.CenterVertically,
            // On the right, also on a phone that is itself in a language written from there.
            if (context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) Alignment.Horizontal.Start else Alignment.Horizontal.End,
        ) {
            if (quote) Icon(R.drawable.widget_quote, 22.dp, GlanceTheme.colors.tertiary)
            Urdu(verse.urdu, meaning, left, GlanceTheme.colors.onSurface)
            reference?.let { Urdu(verse.urduReference, it, space, GlanceTheme.colors.primary) }
        }
        Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Label("Verse of the day", 12.sp, GlanceModifier.fillMaxWidth(), GlanceTheme.colors.onSurfaceVariant, FontWeight.Medium)
            Arabic(content, GlanceModifier.fillMaxWidth().defaultWeight(), large, left - heightOf(meaning, context))
            Urdu(verse.urdu, meaning, left, GlanceTheme.colors.onSurface)
            if (large) Spacer(GlanceModifier.height(8.dp))
            reference?.let { Urdu(verse.urduReference, it, space, GlanceTheme.colors.secondary) }
        }
    }

    private fun heightOf(picture: Bitmap, context: Context) = (picture.height / context.resources.displayMetrics.density).dp

    /** A [picture] of [text] in its own size. One that is still too tall in the smallest letters shrinks to [height]. */
    @Composable
    private fun Urdu(text: String, picture: Bitmap, height: Dp, color: ColorProvider) {
        val context = LocalContext.current
        val tall = min(heightOf(picture, context), height)
        Image(ImageProvider(picture), text, GlanceModifier.width(tall * (picture.width.toFloat() / picture.height)).height(tall), ContentScale.Fit, ColorFilter.tint(color))
    }

    /**
     * Drawn as a picture: a widget cannot use the app's Arabic fonts, and a phone's own may lack the marks of the Qur'an. It
     * takes the largest size that fits, so nothing is ever cut.
     */
    @Composable
    private fun Arabic(view: VerseView, modifier: GlanceModifier, large: Boolean, room: Dp) {
        val context = LocalContext.current
        val size = LocalSize.current
        val width = size.width - PADDING * 2
        val height = room.coerceAtLeast(40.dp)
        val picture = remember(view, size) { Drawings.arabic(context, view.verse.arabic, ArabicFont.of(view.font), width, height, if (large) 40 else 30) }
        Image(ImageProvider(picture), view.verse.arabic, modifier, ContentScale.Fit, ColorFilter.tint(GlanceTheme.colors.primary))
    }
}

// Qibla

object QiblaWidget : DauraWidget<QiblaView>("qibla", R.drawable.widget_qibla, Samples.qibla, DpSize(160.dp, 160.dp)) {
    override fun shown(data: WidgetData) = data.qibla
    internal override fun spoken(content: QiblaView) = content.spoken

    /** Not a compass: it cannot know how the phone lies. So it is drawn as a map, with north at the top. */
    @Composable
    override fun Content(content: QiblaView, room: DpSize) {
        if (room.height < 96.dp) return Row(
            GlanceModifier.fillMaxSize(), if (room.width >= 120.dp) Alignment.Horizontal.Start else Alignment.Horizontal.CenterHorizontally, Alignment.CenterVertically,
        ) {
            Dial(content, min(60.dp, LocalSize.current.height - 10.dp))
            if (room.width >= 120.dp) {
                Spacer(GlanceModifier.width(10.dp))
                Column {
                    Label("Qibla", 12.sp, color = GlanceTheme.colors.onSurfaceVariant, weight = FontWeight.Medium)
                    Label(content.text, 16.sp, weight = FontWeight.Bold)
                }
            }
        }
        Column(GlanceModifier.fillMaxSize(), Alignment.Vertical.CenterVertically, Alignment.CenterHorizontally) {
            val words = room.height >= 150.dp
            val scale = LocalContext.current.resources.configuration.fontScale
            Dial(content, min(LocalSize.current.width - PADDING * 2, LocalSize.current.height - PADDING * 2 - (if (words) 44.dp else 26.dp) * scale).coerceAtMost(150.dp))
            Spacer(GlanceModifier.height(4.dp))
            Label(content.text, 16.sp, weight = FontWeight.Bold)
            if (words) Label("Qibla, from true north", fittingLine("Qibla, from true north", 11, LocalSize.current.width - PADDING * 2), color = GlanceTheme.colors.onSurfaceVariant, align = TextAlign.Center)
        }
    }

    @Composable
    private fun Dial(view: QiblaView, size: Dp) = Box(GlanceModifier.size(size), Alignment.Center) {
        val pixels = (size.value * LocalContext.current.resources.displayMetrics.density).toInt()
        Image(ImageProvider(Drawings.dial(pixels)), null, GlanceModifier.fillMaxSize(), colorFilter = ColorFilter.tint(GlanceTheme.colors.outline))
        Image(ImageProvider(Drawings.arrow(pixels, view.degrees.toFloat())), null, GlanceModifier.fillMaxSize(), colorFilter = ColorFilter.tint(plain(DauraSchemes.light.primary, DauraSchemes.dark.primary)))
    }
}
