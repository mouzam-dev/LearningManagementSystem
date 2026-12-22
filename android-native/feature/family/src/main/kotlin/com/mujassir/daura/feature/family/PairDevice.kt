package com.mujassir.daura.feature.family

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.mujassir.daura.core.data.family.PairingCode
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.SettingsGroup
import java.util.concurrent.Executors
import kotlinx.coroutines.awaitCancellation

private const val MEANING = "This phone will show only that child. Lessons come from the parent, and results are sent to them: when your child practised, their score, and what they missed. Planning and deleting stay with the parent."

/** On the child's phone: scan the parent's code, or type it. [link]: a code that came with a link, which waits for a yes, since a link can come from anywhere. */
@Composable
internal fun PairScreen(link: String, onBack: () -> Unit, model: FamilyViewModel = hiltViewModel(), onConnected: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    var found by rememberSaveable { mutableStateOf(PairingCode.typed(link).takeIf { it.isNotEmpty() }) }
    var typed by rememberSaveable { mutableStateOf("") }
    // The last code that was tried, so that neither the camera nor the field tries it over and over.
    var tried by rememberSaveable { mutableStateOf<String?>(null) }
    val working = model.busy != null
    fun connect(code: String) { if (!working) { tried = code; model.connect(code) } }

    LaunchedEffect(state.role, working) { if (!working) { if (state.role is FamilyRole.OwnDevice) onConnected() else if (state.role == FamilyRole.Parent) onBack() } }

    DauraScreen("Connect to a Parent", onBack) { padding ->
        Form(padding) {
            val code = found
            if (code != null) {
                DauraCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Make this phone your child’s?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                        Note(MEANING)
                        Button({ connect(code) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), !working) { Text(if (working) "Connecting…" else "Connect") }
                        TextButton({ found = null; model.problem = null }, enabled = !working) { Text("Use Another Code") }
                    }
                }
            } else {
                Scanner(working) { text -> PairingCode.find(text)?.let { if (it != tried) connect(it) } }
                SettingsGroup("Or type the code", if (working) "Checking the code…" else "It connects by itself once the code is complete. $MEANING") {
                    OutlinedTextField(typed, { text ->
                        typed = PairingCode.typed(text)
                        if (typed.length == 8) { if (typed != tried) connect(typed) } else { tried = null; model.problem = null }
                    }, Modifier.fillMaxWidth().padding(16.dp), enabled = !working, singleLine = true, label = { Text("8 letters and numbers") },
                        textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace), visualTransformation = ::spaced,
                        trailingIcon = if (working) ({ CircularProgressIndicator(Modifier.size(24.dp)) }) else null,
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii))
                }
            }
            if (model.problem != null) {
                Problem(model.problem)
                // The code may be fine: it was the connection that failed.
                val again = tried
                if (again != null && found == null && model.problem != FamilyViewModel.WRONG_CODE) TextButton({ connect(again) }, enabled = !working) { Text("Try Again") }
            }
        }
    }
}

/** A gap after the fourth letter, as the parent's phone shows it. The text itself stays without. */
private fun spaced(text: AnnotatedString) = TransformedText(AnnotatedString(PairingCode.spaced(text.text)), object : OffsetMapping {
    private val gap = text.length > 4
    override fun originalToTransformed(offset: Int) = if (gap && offset > 4) offset + 1 else offset
    override fun transformedToOriginal(offset: Int) = if (gap && offset > 4) offset - 1 else offset
})

/** The camera, once it is allowed. The permission is asked for with a tap, not as the screen opens. */
@Composable
private fun Scanner(working: Boolean, onText: (String) -> Unit) {
    val context = LocalContext.current
    if (!remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }) return
    var allowed by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; refused = !it }
    DauraCard(Modifier.padding(top = 8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (allowed && !working) Camera(onText)
            Note("Point the camera at the code on the parent’s device: Settings, Account Setup, the child, Their Own Device.")
            if (!allowed) Button({ permission.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Scan With the Camera") }
            if (refused) Note("The camera is not allowed. Type the code below, or allow the camera for Daura in the phone’s Settings.")
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun Camera(onText: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val found by rememberUpdatedState(onText)
    var surface by remember { mutableStateOf<SurfaceRequest?>(null) }
    var broken by remember { mutableStateOf(false) }

    LaunchedEffect(owner) {
        val reader = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
        val worker = Executors.newSingleThreadExecutor()
        val preview = Preview.Builder().build().apply { setSurfaceProvider { surface = it } }
        val pictures = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build().apply {
            setAnalyzer(worker) { picture ->
                val image = picture.image
                if (image == null) { picture.close(); return@setAnalyzer }
                reader.process(InputImage.fromMediaImage(image, picture.imageInfo.rotationDegrees))
                    .addOnSuccessListener { codes -> codes.firstNotNullOfOrNull { it.rawValue }?.let { found(it) } }
                    .addOnCompleteListener { picture.close() }
            }
        }
        var camera: ProcessCameraProvider? = null
        try {
            camera = ProcessCameraProvider.awaitInstance(context)
            val lens = if (camera.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
            camera.bindToLifecycle(owner, lens, preview, pictures)
            awaitCancellation()
        } catch (stopped: kotlinx.coroutines.CancellationException) {
            throw stopped
        } catch (_: Exception) {
            broken = true
        } finally {
            camera?.unbind(preview, pictures)
            worker.shutdown()
            reader.close()
        }
    }
    if (broken) Note("The camera could not be opened. Type the code below.")
    else surface?.let { CameraXViewfinder(it, Modifier.fillMaxWidth().height(260.dp).clip(MaterialTheme.shapes.medium)
        .semantics { contentDescription = "Camera, looking for the code on the parent’s device" }) }
}
