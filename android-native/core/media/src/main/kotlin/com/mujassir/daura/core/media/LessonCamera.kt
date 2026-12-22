package com.mujassir.daura.core.media

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * The front camera while a lesson or quiz runs. It shows a preview and films each try into a file of its own: square, upright,
 * as in a mirror, without sound. It belongs to the lesson, not to the screen, so that turning the phone does not stop it.
 *
 * [open] once, then [begin] and [finish] or [drop] for each try, and [close] at the end. The screen asks for the permission
 * first ([rememberCameraAccess]). From the main thread.
 */
class LessonCamera @Inject constructor(@ApplicationContext private val context: Context) {
    /** Where the recording is, and when its first picture was taken, on the clock of [System.nanoTime], as the microphone's is. */
    class Clip(val file: File, val first: Long)

    private val owner = object : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "Camera") }
    private val dispatcher = thread.asCoroutineDispatcher()
    private var analysis: ImageAnalysis? = null
    private var preview: Preview? = null
    private var cameras: ProcessCameraProvider? = null
    private var closed = false

    private val _surface = MutableStateFlow<SurfaceRequest?>(null)
    /** For [CameraPreview]. */
    internal val surface: StateFlow<SurfaceRequest?> = _surface
    private val _filming = MutableStateFlow(false)
    val filming: StateFlow<Boolean> = _filming
    private val _isOpen = MutableStateFlow(false)
    val isOpen: StateFlow<Boolean> = _isOpen

    val isAllowed: Boolean get() = context.isCameraAllowed
    val isThere: Boolean get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)

    // Only on `thread`.
    private var writer: ClipWriter? = null
    private val picture by lazy { YuvPicture(ClipWriter.SIDE, ClipWriter.SIDE, YuvColors.Small) }

    /** Turns it on. false when the phone has no front camera, or it cannot be used now. */
    suspend fun open(): Boolean = withContext(Dispatchers.Main.immediate) {
        if (_isOpen.value) return@withContext true
        if (closed || !isAllowed) return@withContext false
        try {
            val cameras = ProcessCameraProvider.awaitInstance(context)
            if (closed || !cameras.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) return@withContext false
            val size = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            val shown = Preview.Builder().setResolutionSelector(size).build().apply { setSurfaceProvider { _surface.value = it } }
            val filmed = ImageAnalysis.Builder().setResolutionSelector(size).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                .apply { setAnalyzer(thread) { image -> image.use(::take) } }
            owner.registry.currentState = Lifecycle.State.RESUMED
            cameras.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, shown, filmed)
            preview = shown
            analysis = filmed
            this@LessonCamera.cameras = cameras
            _isOpen.value = true
            true
        } catch (stopped: CancellationException) { throw stopped } catch (error: Exception) {
            Log.w("Daura", "The camera could not start", error)
            false
        }
    }

    /** [rotation]: as `Display.getRotation` gives it, so that the child stays upright. */
    internal fun turned(rotation: Int) {
        if (rotation !in Surface.ROTATION_0..Surface.ROTATION_270) return
        preview?.targetRotation = rotation
        analysis?.targetRotation = rotation
    }

    /** Films into a new file from the next picture on. */
    fun begin(file: File) {
        if (!_isOpen.value || closed) return
        _filming.value = true
        thread.execute {
            writer?.drop()
            writer = runCatching { ClipWriter(file) }.onFailure { Log.w("Daura", "Filming could not start", it) }.getOrNull()
        }
    }

    /** Ends the clip. null when nothing was filmed. */
    suspend fun finish(): Clip? {
        _filming.value = false
        if (closed) return null
        return withContext(dispatcher) {
            val made = writer ?: return@withContext null
            writer = null
            val first = made.first
            if (made.finish()) Clip(made.file, first) else null
        }
    }

    /** Ends the clip and deletes it. */
    fun drop() {
        _filming.value = false
        if (!closed) thread.execute { writer?.drop(); writer = null }
    }

    /** Turns the camera off for good. */
    fun close() {
        if (closed) return
        drop()
        closed = true
        _isOpen.value = false
        _surface.value = null
        cameras?.unbind(*listOfNotNull(preview, analysis).toTypedArray())
        if (owner.registry.currentState != Lifecycle.State.INITIALIZED) owner.registry.currentState = Lifecycle.State.DESTROYED
        thread.shutdown()
    }

    private fun take(image: ImageProxy) {
        val writer = writer ?: return
        val time = nanos(image.imageInfo.timestamp, System.nanoTime(), SystemClock.elapsedRealtimeNanos())
        if (!writer.wants(time)) return
        val (y, u, v) = image.planes
        mirrored(y.buffer, y.rowStride, y.pixelStride, u.buffer, v.buffer, u.rowStride, u.pixelStride, image.width, image.height, image.imageInfo.rotationDegrees, picture)
        runCatching { writer.add(picture, time) }.onFailure {
            Log.w("Daura", "Filming stopped", it)
            writer.drop()
            this.writer = null
        }
    }

    internal companion object {
        /**
         * When a picture was taken, on the clock of [System.nanoTime]. Phones date pictures by that clock or by the one that goes on
         * while they sleep. The picture has just been taken, which tells them apart.
         */
        fun nanos(stamp: Long, awake: Long, always: Long): Long =
            if (abs(awake - stamp) <= abs(always - stamp)) stamp else stamp - (always - awake)
    }
}
