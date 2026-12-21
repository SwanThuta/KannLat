package com.rescuelink.core

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.io.File
import java.nio.FloatBuffer
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlin.math.sqrt

/** Baseline Nara SAR acoustic model and decoder. Run off the UI thread. */
internal class NaraSarTranscriber(context: Context) {
    private val app = context.applicationContext

    private fun assetFile(name: String): File = synchronized(installLock) {
        val base = File(app.noBackupFilesDir, "rescuelink-nara-v1").apply { mkdirs() }
        val dest = File(base, name)
        val marker = File(base, name + ".complete")
        val expected = when (name) {
            "acoustic.onnx" -> "f16c6e4bc3274699004bef99af18bb4be08add6ec7d8b0a036fa48210cdab058" to 365906429L
            "language.lm" -> "a3d35159009285b32973acbfea40ebc1dd03df71032b83119217f255d4ce3558" to 83704940L
            else -> error("Unknown ASR asset.")
        }
        if (dest.isFile && dest.length() == expected.second && marker.isFile && marker.readText() == expected.first) {
            return@synchronized dest
        }
        val temp = File(base, name + ".tmp")
        val digest = MessageDigest.getInstance("SHA-256")
        app.assets.open("rescuelink/asr/" + name).use { input ->
            DigestInputStream(input, digest).use { checked ->
                temp.outputStream().use { output -> checked.copyTo(output) }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        if (temp.length() != expected.second || actual != expected.first) {
            temp.delete()
            error("ASR asset integrity check failed: " + name)
        }
        if (!temp.renameTo(dest)) {
            if (dest.exists()) check(dest.delete())
            check(temp.renameTo(dest)) { "Cannot install " + name }
        }
        marker.writeText(expected.first)
        dest
    }

    @Synchronized
    fun transcribe(samples: FloatArray, sampleRate: Int): String {
        require(sampleRate == 16000) { "Audio must be 16 kHz mono PCM." }
        require(samples.size >= 4000) { "Recording is too short." }
        require(samples.size <= 16000 * 60) { "Audio must be at most 60 seconds." }
        require(samples.all { it.isFinite() && it >= -1f && it <= 1f }) {
            "Audio samples must be finite floats in [-1, 1]."
        }
        val model = assetFile("acoustic.onnx")
        val lm = assetFile("language.lm")
        val metadata = app.assets.open("rescuelink/asr/sar.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val env = OrtEnvironment.getEnvironment()
        val pieces = mutableListOf<String>()
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            env.createSession(model.absolutePath, options).use { session ->
                SarDecoder(metadata, lm).use { decoder ->
                    var start = 0
                    while (start < samples.size) {
                        var end = minOf(start + 16000 * 10, samples.size)
                        if (end < samples.size) {
                            val limit = end
                            var quietest = Double.POSITIVE_INFINITY
                            for (at in (limit - 32000)..(limit - 3200) step 320) {
                                var energy = 0.0
                                for (i in at until at + 3200) {
                                    val s = samples[i].toDouble()
                                    energy += s * s
                                }
                                if (energy < quietest) {
                                    quietest = energy
                                    end = maxOf(start + 128000, at + 1600)
                                }
                            }
                        }
                        if (samples.size - end < 4000) end = samples.size
                        val audio = samples.copyOfRange(start, end)
                        if (audio.size >= 4000) {
                            val mean = audio.average()
                            val variance = audio.sumOf { val d = it - mean; d * d } / audio.size
                            if (variance > 1e-10) {
                                val std = sqrt(variance + 1e-5)
                                for (i in audio.indices) audio[i] = ((audio[i] - mean) / std).toFloat()
                                OnnxTensor.createTensor(env, FloatBuffer.wrap(audio),
                                    longArrayOf(1, audio.size.toLong())).use { tensor ->
                                    session.run(mapOf("audio" to tensor)).use { result ->
                                        @Suppress("UNCHECKED_CAST")
                                        val logits = (result[0].value as Array<Array<FloatArray>>)[0]
                                        val text = decoder.decode(logits).trim()
                                        if (text.isNotEmpty()) pieces.add(text)
                                    }
                                }
                            }
                        }
                        start = end
                    }
                }
            }
        }
        return pieces.joinToString(" ")
    }

    companion object { private val installLock = Any() }
}
