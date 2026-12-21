package com.rescuelink.core

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Decode a device-supported audio URI to 16 kHz mono PCM. */
internal object AudioFileDecoder {
    private const val MAX_SECONDS = 60

    fun decode(context: Context, uri: Uri): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("No audio track found.")
            val format = extractor.getTrackFormat(track)
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                require(format.getLong(MediaFormat.KEY_DURATION) <= MAX_SECONDS * 1_000_000L) {
                    "Audio must be at most 60 seconds."
                }
            }
            extractor.selectTrack(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var samples = FloatArray(4096)
            var size = 0
            var idle = 0
            while (!outputDone) {
                if (!inputDone) {
                    val index = decoder.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val buffer = decoder.getInputBuffer(index) ?: error("Missing input buffer.")
                        val count = extractor.readSampleData(buffer, 0)
                        if (count < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(index, 0, count, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val index = decoder.dequeueOutputBuffer(info, 10_000)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = decoder.outputFormat
                        val newRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        require(size == 0 || newRate == rate) { "Audio sample rate changed." }
                        rate = newRate
                        channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        encoding = if (out.containsKey(MediaFormat.KEY_PCM_ENCODING))
                            out.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                        require(rate in 8000..192000 && channels in 1..8)
                        require(encoding == AudioFormat.ENCODING_PCM_16BIT ||
                            encoding == AudioFormat.ENCODING_PCM_FLOAT) { "Unsupported PCM format." }
                        idle = 0
                    }
                    index >= 0 -> {
                        try {
                            if (info.size > 0) {
                                val buffer = decoder.getOutputBuffer(index) ?: error("Missing output buffer.")
                                buffer.order(ByteOrder.nativeOrder())
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                val bytes = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
                                val frames = buffer.remaining() / (bytes * channels)
                                require(size + frames <= rate * MAX_SECONDS) { "Audio must be at most 60 seconds." }
                                if (size + frames > samples.size) {
                                    samples = samples.copyOf(maxOf(size + frames, samples.size * 2))
                                }
                                repeat(frames) {
                                    var sum = 0f
                                    repeat(channels) {
                                        sum += if (bytes == 4) buffer.float else buffer.short / 32768f
                                    }
                                    samples[size++] = (sum / channels).coerceIn(-1f, 1f)
                                }
                            }
                            outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        } finally {
                            decoder.releaseOutputBuffer(index, false)
                        }
                        idle = 0
                    }
                    else -> {
                        idle++
                        check(idle < 3000) { "Audio decoder timed out." }
                    }
                }
            }
            require(size >= rate / 4) { "Audio is too short." }
            val outputSize = (size * (16000.0 / rate)).roundToInt().coerceAtMost(16000 * MAX_SECONDS)
            return FloatArray(outputSize) { i ->
                val position = i * (rate / 16000.0)
                val low = position.toInt().coerceAtMost(size - 1)
                val high = minOf(low + 1, size - 1)
                val fraction = (position - low).toFloat()
                samples[low] * (1 - fraction) + samples[high] * fraction
            }
        } finally {
            codec?.release()
            extractor.release()
        }
    }
}
