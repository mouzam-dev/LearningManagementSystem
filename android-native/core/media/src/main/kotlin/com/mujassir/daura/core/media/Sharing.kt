package com.mujassir.daura.core.media

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.design.ArabicFont
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The typeface chosen for Arabic, for pages drawn without Compose. */
fun ArabicFont.face(context: Context): Typeface = when (this) {
    ArabicFont.IndoPak -> Typeface.createFromAsset(context.assets, "IndoPakNastaleeq.ttf")
    ArabicFont.Madinah -> Typeface.createFromAsset(context.assets, "UthmanicHafs.ttf")
    ArabicFont.System -> Typeface.DEFAULT
}

/** Words of the Qur'an in their colours. The Madinah font writes some marks under other codes, and has dots for what it lacks: see [ArabicFont.styled]. */
fun colored(words: List<Pair<String, Color>>, font: ArabicFont, assets: AssetManager, gap: String = " "): SpannableStringBuilder {
    val line = SpannableStringBuilder()
    for ((word, color) in words) {
        val start = line.length
        // A size of 1 is only for telling which parts are in the phone's own font.
        val styled = font.styled(word, 1.sp, assets)
        line.append(styled.text)
        for (span in styled.spanStyles) if (span.item.fontFamily == FontFamily.Default && font != ArabicFont.System) {
            line.setSpan(TypefaceSpan(Typeface.DEFAULT), start + span.start, start + span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        line.append(gap)
        line.setSpan(ForegroundColorSpan(color.toArgb()), start, line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return line
}

private var urduFace: Typeface? = null
/** Noto Nastaliq Urdu, for Urdu on paper. */
fun nastaliqFace(context: Context): Typeface = urduFace ?: Typeface.createFromAsset(context.assets, "NotoNastaliqUrdu.ttf").also { urduFace = it }

/** Urdu for [PaperText] with [nastaliqFace]. The Arabic words in it, marked as {words}, are in [arabic]. */
fun urdu(text: String, arabic: Typeface): SpannableStringBuilder {
    val line = SpannableStringBuilder()
    text.split('{', '}').forEachIndexed { index, part ->
        val start = line.length
        line.append(part)
        if (index % 2 == 1) for (span in listOf(TypefaceSpan(arabic), RelativeSizeSpan(1.2f))) line.setSpan(span, start, line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return line
}

/** Makes files of a report and hands them to the phone's share sheet. Leaving the screen stops it. */
@Composable
fun ShareButtons(make: List<ShareAction>) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var working by remember { mutableStateOf<ShareAction?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var failed by remember { mutableStateOf(false) }
    val view = LocalView.current
    DisposableEffect(view, working?.isLong == true) {
        // A phone that goes dark stops the video being made.
        if (working?.isLong == true) view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) {
        for (action in make) FilledTonalButton({
            working = action
            progress = 0f
            scope.launch {
                try {
                    val file = action.make { progress = it }
                    SharedFiles.share(context, file, action.type(file))
                } catch (reason: CancellationException) { throw reason } catch (error: Exception) {
                    android.util.Log.w("Daura", "Nothing to share was made", error)
                    failed = true
                } finally { working = null }
            }
        }, Modifier.heightIn(min = 48.dp), enabled = working == null) {
            if (working?.title == action.title) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(action.icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (working?.title == action.title && action.isLong) "Making the video… ${(progress * 100).toInt()}%" else action.title)
        }
    }
    if (failed) AlertDialog({ failed = false }, { TextButton({ failed = false }) { Text("OK") } }, title = { Text("Could not prepare it") }, text = { Text("Check that the phone has room, then try again.") })
}

class ShareAction(val title: String, val icon: ImageVector, val isLong: Boolean = false, val make: suspend (progress: (Float) -> Unit) -> File) {
    fun type(file: File) = when (file.extension) { "png" -> "image/png"; "pdf" -> "application/pdf"; "m4a" -> "audio/mp4"; else -> "video/mp4" }
}
