// Adapted from RescueLinkASR_V1; see THIRD_PARTY_NOTICES.md.
package com.rescuelink.core

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

class SarRecorder {

    private val sampleRate = 16000
    private val maxSamples = sampleRate * 10

    @Volatile
    private var recording = false

    @Volatile
    private var worker: Thread? = null

    @SuppressLint("MissingPermission")
    fun start(
        onComplete: (FloatArray) -> Unit,
        onError: (String) -> Unit
    ) {
        if (worker != null) return

        recording = true

        worker = Thread {
            var recorder: AudioRecord? = null

            try {
                val bufferSize =
                    AudioRecord.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    )

                require(bufferSize > 0) {
                    "Invalid audio buffer"
                }

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(bufferSize, 4096)
                )

                require(
                    recorder.state ==
                            AudioRecord.STATE_INITIALIZED
                ) {
                    "Microphone initialization failed"
                }

                val samples = FloatArray(maxSamples)
                val buffer = ShortArray(1024)

                var position = 0

                recorder.startRecording()

                while (recording &&
                    position < maxSamples
                ) {
                    val count = recorder.read(
                        buffer,
                        0,
                        minOf(
                            buffer.size,
                            maxSamples - position
                        )
                    )

                    if (count < 0) {
                        error("Audio recording failed: $count")
                    }

                    for (i in 0 until count) {
                        samples[position++] =
                            buffer[i] / 32768f
                    }
                }

                require(position >= 4000) {
                    "Recording is too short"
                }

                onComplete(samples.copyOf(position))

            } catch (e: Exception) {

                onError(e.message ?: "Recording error")

            } finally {

                recording = false

                recorder?.let {
                    if (it.recordingState ==
                        AudioRecord.RECORDSTATE_RECORDING
                    ) {
                        it.stop()
                    }
                    it.release()
                }

                worker = null
            }
        }

        worker?.start()
    }

    fun stop() {
        recording = false
    }
}