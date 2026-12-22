package com.mujassir.daura.recitemodel

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.mujassir.daura.reciteengine.Ear
import com.mujassir.daura.reciteengine.Heard
import com.mujassir.daura.reciteengine.MelPicture
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * The speech model (HisnLabs Tajweed v2) on the phone's processor. Two forms of it work: the published one, which also asks
 * for the reading (`riwaya`, 0 is Hafs), and the smaller one made by recite/export_model_android.py. Opening it is slow.
 */
internal class OnnxEar(model: File) : Ear, AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment().apply { setTelemetry(false) }
    private val session: OrtSession = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, THREADS))
        options.setInterOpNumThreads(1)
        // Its threads sleep between two checks instead of waiting busily, which would only warm the phone.
        options.addConfigEntry("session.intra_op.allow_spinning", "0")
        // The sound has another length every time, so there is no pattern to prepare memory for.
        options.setMemoryPatternOptimization(false)
        environment.createSession(model.path, options)
    }
    private val asksReading = "riwaya" in session.inputNames
    private val output = if ("logprobs" in session.outputNames) "logprobs" else session.outputNames.first()
    private val picture = MelPicture()
    private var input: FloatBuffer = FloatBuffer.allocate(0)

    override fun hear(audio: FloatArray, count: Int): Heard {
        val width = picture.draw(audio, count)
        val size = MelPicture.BANDS * width
        if (input.capacity() < size) input = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        input.clear()
        input.put(picture.values, 0, size).flip()
        val inputs = HashMap<String, OnnxTensor>()
        try {
            inputs["mel"] = OnnxTensor.createTensor(environment, input, longArrayOf(1, MelPicture.BANDS.toLong(), width.toLong()))
            if (asksReading) inputs["riwaya"] = OnnxTensor.createTensor(environment, LongBuffer.wrap(longArrayOf(0)), longArrayOf(1))
            session.run(inputs, setOf(output)).use { result ->
                val values = (result[0] as OnnxTensor).floatBuffer
                val chances = FloatArray(values.remaining()).also { values.get(it) }
                return Heard.decode(chances, chances.size / Heard.LABELS, count + 2 * Ear.LEAD)
            }
        } finally {
            inputs.values.forEach { it.close() }
        }
    }

    override fun close() = session.close()

    private companion object {
        /** More of them reach the slow cores of a phone, which the fast ones then wait for. */
        const val THREADS = 4
    }
}
