package com.mujassir.daura.feature.family

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.mujassir.daura.core.data.family.Family
import com.mujassir.daura.core.data.family.FamilyError
import com.mujassir.daura.core.data.family.FamilyPairing
import com.mujassir.daura.core.data.family.FamilyTime
import com.mujassir.daura.core.data.family.PairingCode
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Makes a code and waits for the child's device to use it. Kept here so that turning the phone makes no new code. */
@HiltViewModel
class ConnectDeviceViewModel @Inject constructor(private val family: Family, val people: People) : ViewModel() {
    var pairing by mutableStateOf<FamilyPairing?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var connected by mutableStateOf(false)
        private set
    private var job: Job? = null

    fun make(child: UUID, again: Boolean = false) {
        if (job != null && !again) return
        job?.cancel()
        pairing = null
        problem = null
        job = viewModelScope.launch {
            val before = family.now.devicesOf(child).map { it.id }.toSet()
            try { pairing = family.connectCode(child) } catch (error: FamilyError) { problem = error.message; return@launch }
            while (!connected) {
                delay(3_000)
                family.refresh()
                connected = family.now.devicesOf(child).any { it.id !in before }
            }
        }
    }
}

/** A QR code and a short code for one child, on the parent's device. */
@Composable
internal fun ConnectDeviceScreen(id: UUID, onDone: () -> Unit) {
    val model: ConnectDeviceViewModel = hiltViewModel()
    val who by model.people.who.collectAsStateWithLifecycle()
    val name = who.all.firstOrNull { it.id == id }?.name ?: "your child"
    LaunchedEffect(id) { model.make(id) }
    // Long enough to read, then back to the child, where the device is listed.
    LaunchedEffect(model.connected) { if (model.connected) { delay(2_500); onDone() } }
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }

    DauraScreen("Connect a Device", onDone, actions = { TextButton(onDone) { Text("Done") } }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
            val pairing = model.pairing
            if (model.connected) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.padding(top = 40.dp).size(72.dp), tint = Daura.colors.green)
                Text("Connected", Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
                Middle("The device is now $name’s. Lessons you plan for $name appear on it under Today.")
            } else if (pairing != null) {
                Middle("On $name’s device, open Daura, then Settings, Account Setup, and choose “This Is My Child’s Phone” (or iPhone, or iPad). Scan this code, or type the letters.")
                val code = remember(pairing.link) { qr(pairing.link) }
                // Always black on white, or some cameras cannot read it.
                Canvas(Modifier.widthIn(max = 268.dp).fillMaxWidth().aspectRatio(1f).background(Color.White, RoundedCornerShape(16.dp)).padding(18.dp)
                    .semantics { contentDescription = "QR code to connect $name’s device" }) {
                    val side = size.width / code.width
                    for (y in 0 until code.height) {
                        var x = 0
                        while (x < code.width) {
                            if (!code[x, y]) { x++; continue }
                            val from = x
                            while (x < code.width && code[x, y]) x++
                            // A hair larger, so that no light lines show between the squares.
                            drawRect(Color.Black, Offset(from * side, y * side), Size((x - from) * side + 0.5f, side + 0.5f))
                        }
                    }
                }
                SelectionContainer {
                    Text(PairingCode.spaced(pairing.code), Modifier.semantics { contentDescription = "Code: ${pairing.code.toList().joinToString(" ")}" },
                        style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
                }
                val ends = remember(pairing) { FamilyTime.read(pairing.expiresAt)?.toEpochMilli() ?: 0 }
                var left by remember(pairing) { mutableLongStateOf((ends - System.currentTimeMillis()) / 1000) }
                LaunchedEffect(pairing) { while (left > 0) { delay(1_000); left = (ends - System.currentTimeMillis()) / 1000 } }
                if (left > 0) Middle("Works once, for ${left / 60}:${"%02d".format(left % 60)}")
                else Button({ model.make(id, again = true) }) { Text("Make a New Code") }
            } else if (model.problem != null) {
                Problem(model.problem, Modifier.padding(top = 40.dp))
                Button({ model.make(id, again = true) }) { Text("Try Again") }
            } else CircularProgressIndicator(Modifier.padding(60.dp))
        }
    }
}

@Composable
private fun Middle(text: String) = Text(text, Modifier.widthIn(max = 480.dp), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)

internal fun qr(text: String): BitMatrix =
    QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0))
