package com.mujassir.daura.feature.prayer

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.prayer.Qibla
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.rememberHaptics
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

@Composable
fun QiblaScreen(onBack: () -> Unit, model: PrayerControls = hiltViewModel()) {
    val place by model.place.collectAsStateWithLifecycle()
    val search by model.locator.state.collectAsStateWithLifecycle()
    val locate = rememberLocate(model.locator)
    LocationDialog(model.locator, place, locate)
    val context = LocalContext.current
    DauraScreen("Qibla", onBack) { padding ->
        val here = place
        val problem = search.problem
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                here != null && !here.isEstimate -> Compass(here)
                search.searching || here == null -> LoadingState("Finding your location…")
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    Icon(if (problem == null) Icons.Rounded.LocationOn else Icons.Rounded.LocationOff, null, tint = Daura.colors.gold)
                    Text("Location needed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(problem?.text ?: "Daura uses your location for prayer times and the Qibla. It stays on this phone.",
                        style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)
                    Button(locate) { Text(if (problem == null) "Use My Location" else "Try Again") }
                    problem?.let { openLocationSettings(context, it) }?.let { TextButton(it) { Text("Open Settings") } }
                }
            }
        }
    }
}

/**
 * Where the phone points, from true north. The sensor gives magnetic north, so the place's declination is added.
 * [heading] goes on past 360 and below 0, so that turning over north is never the long way round.
 */
@Stable
private class CompassState(context: Context, place: Place) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val sensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: manager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val declination = GeomagneticField(place.latitude.toFloat(), place.longitude.toFloat(), 0f, System.currentTimeMillis()).declination
    private val matrix = FloatArray(9)
    private val turned = FloatArray(9)
    private val angles = FloatArray(3)
    private var view: View? = null

    val exists = sensor != null
    var started by mutableStateOf(false)
        private set
    var poor by mutableStateOf(false)
        private set
    var heading by mutableDoubleStateOf(0.0)
        private set

    fun start(view: View) {
        this.view = view
        sensor?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }
    fun stop() { manager.unregisterListener(this); view = null }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        // The top of the screen, however the phone is turned.
        val (x, y) = when (view?.display?.rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(matrix, x, y, turned)
        SensorManager.getOrientation(turned, angles)
        val measured = Math.toDegrees(angles[0].toDouble()) + declination
        if (!started) { heading = (measured + 360) % 360; started = true } else heading += Qibla.turn(measured, heading)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) { poor = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW }
}

@Composable
private fun Compass(place: Place) {
    val context = LocalContext.current
    val view = LocalView.current
    val compass = remember(place) { CompassState(context, place) }
    LifecycleStartEffect(compass) {
        compass.start(view)
        onStopOrDispose { compass.stop() }
    }
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val bearing = remember(place) { Qibla.bearing(place.latitude, place.longitude) }
    val distance = remember(place) { Qibla.distanceKm(place.latitude, place.longitude) }
    // The dial follows the sensor through a spring, which takes out its trembling at the screen's full rate.
    val shown = remember(compass) { Animatable(0f) }
    LaunchedEffect(compass) {
        var first = true
        snapshotFlow { if (compass.started) compass.heading else null }.collect { heading ->
            if (heading == null) return@collect
            if (first) { shown.snapTo(heading.toFloat()); first = false }
            else launch { shown.animateTo(heading.toFloat(), spring(Spring.DampingRatioNoBouncy, Spring.StiffnessLow)) }
        }
    }
    // On under 5°, off above 7°, so that it does not flicker at the edge.
    var aligned by remember(compass) { mutableStateOf(false) }
    val haptics = rememberHaptics()
    LaunchedEffect(compass, bearing) {
        snapshotFlow { if (compass.started) abs(Qibla.turn(bearing, shown.value.toDouble())) else null }.collect { away ->
            if (away == null) return@collect
            if (!aligned && away < 5) { aligned = true; haptics.success() } else if (aligned && away > 7) aligned = false
        }
    }
    val live = compass.started

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Dial(bearing, { shown.value }, aligned)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (live) {
                Directions(bearing, { shown.value.toDouble() }, aligned)
            } else if (!compass.exists) {
                Text("${bearing.roundToInt()}° ${Qibla.compassPoint(bearing)}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("This phone has no compass. The Qibla is ${bearing.roundToInt()}° clockwise from true north, as drawn above.",
                    style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)
            }
        }
        DauraCard(padding = 14.dp) {
            Row(Modifier.fillMaxWidth()) {
                Stat("Qibla", "${bearing.roundToInt()}°", Modifier.weight(1f))
                if (compass.exists) HeadingStat({ shown.value.toDouble() }, live, Modifier.weight(1f))
                Stat("Kaaba", "${distance.roundToInt()} km", Modifier.weight(1f))
            }
        }
        if (distance < NEAR_KM) Text("You are close to the Kaaba, and Daura knows only roughly where you are. Follow the signs and the rows of the mosque here.",
            style = MaterialTheme.typography.bodySmall, color = Daura.colors.goldDeep, textAlign = TextAlign.Center)
        if (compass.exists) Text(
            if (compass.poor) "The compass is not sure of itself. Move your phone in a figure of eight a few times, away from metal and magnets."
            else "Hold your phone flat, away from metal and magnets.",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall,
            color = if (compass.poor) Daura.colors.goldDeep else Daura.colors.muted, textAlign = TextAlign.Center,
        )
    }
}

/** An approximate place can be a few kilometres off, which turns the Qibla when the Kaaba is this near. */
private const val NEAR_KM = 40

/** TalkBack hears a change of side and the Qibla being met, not every degree. */
@Composable
private fun Directions(bearing: Double, heading: () -> Double, aligned: Boolean) {
    val turn by remember(bearing) { derivedStateOf { Qibla.turn(bearing, heading()).roundToInt() } }
    val right by remember { derivedStateOf { turn > 0 } }
    Text(
        if (aligned) "You are facing the Qibla" else if (right) "Turn right" else "Turn left", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = if (aligned) Daura.colors.green else Daura.colors.ink, textAlign = TextAlign.Center,
    )
    Text(if (aligned) "" else "${abs(turn)}° ${if (right) "to the right" else "to the left"}",
        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), color = Daura.colors.muted)
}

@Composable
private fun HeadingStat(heading: () -> Double, live: Boolean, modifier: Modifier) {
    val degrees by remember { derivedStateOf { heading().roundToInt().mod(360) } }
    Stat("Heading", if (live) "$degrees°" else "–", modifier)
}

@Composable
private fun Stat(title: String, value: String, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    Text(title, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
}

/**
 * A card that turns with the phone: ticks, the four directions and the Kaaba at its bearing. The arrow above it stays,
 * and is where the phone points. [heading] is read while drawing only.
 */
@Composable
private fun Dial(bearing: Double, heading: () -> Float, aligned: Boolean) {
    val colors = Daura.colors
    val measurer = rememberTextMeasurer()
    val letters = remember(measurer) { listOf("N", "E", "S", "W").map { measurer.measure(it, TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)) } }
    val accent = if (aligned) colors.green else colors.gold
    // The words below say all of this.
    Canvas(Modifier.widthIn(max = 330.dp).fillMaxWidth().aspectRatio(1f).clearAndSetSemantics {}) {
        val arrow = 22.dp.toPx()
        val radius = min(size.width, size.height) / 2 - arrow
        val center = Offset(size.width / 2, size.height / 2)
        val turned = heading()
        fun at(degrees: Double, distance: Float): Offset {
            val angle = Math.toRadians(degrees - turned)
            return Offset(center.x + distance * sin(angle).toFloat(), center.y - distance * cos(angle).toFloat())
        }
        drawCircle(colors.card, radius, center)
        val ring = (if (aligned) 4.dp else 1.5.dp).toPx()
        drawCircle(if (aligned) colors.green else colors.line, radius - ring / 2, center, style = Stroke(ring))
        for (tick in 0 until 72) {
            val long = tick % 6 == 0
            drawLine(
                if (tick % 18 == 0) colors.ink else colors.muted.copy(alpha = 0.55f), at(tick * 5.0, radius - 12.dp.toPx()),
                at(tick * 5.0, radius - (if (long) 24 else 18).dp.toPx()), (if (long) 2 else 1).dp.toPx(),
            )
        }
        letters.forEachIndexed { index, letter -> letter(letter, at(index * 90.0, radius - 40.dp.toPx()), if (index == 0) colors.red else colors.muted) }

        // The way to the Kaaba, and a small Kaaba: black, with a gold band.
        val kaaba = at(bearing, radius - 74.dp.toPx())
        val inner = at(bearing, 14.dp.toPx())
        drawLine(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0f)), kaaba, inner), kaaba, inner, 3.dp.toPx())
        val side = 28.dp.toPx()
        val corner = Offset(kaaba.x - side / 2, kaaba.y - side / 2)
        val edge = 2.dp.toPx()
        drawRoundRect(// On the dark card it needs a light edge, or it could not be seen.
            if (aligned) colors.green else if (colors.isDark) Color(0xFFEBEBEB) else colors.card, corner - Offset(edge, edge), Size(side + 2 * edge, side + 2 * edge), CornerRadius(6.dp.toPx()))
        drawRoundRect(Color(0xFF1A1A1A), corner, Size(side, side), CornerRadius(4.dp.toPx()))
        drawRect(Color(0xFFD9AE55), corner + Offset(0f, side * 0.25f), Size(side, side * 0.15f))

        val tip = center.y - radius - arrow * 0.85f
        drawPath(Path().apply { moveTo(center.x, tip); relativeLineTo(arrow * 0.5f, arrow * 0.7f); relativeLineTo(-arrow, 0f); close() }, if (aligned) colors.green else colors.ink)
        drawCircle(colors.ink, 5.dp.toPx(), center)
    }
}

private fun DrawScope.letter(text: TextLayoutResult, center: Offset, color: Color) =
    drawText(text, color, Offset(center.x - text.size.width / 2f, center.y - text.size.height / 2f))
