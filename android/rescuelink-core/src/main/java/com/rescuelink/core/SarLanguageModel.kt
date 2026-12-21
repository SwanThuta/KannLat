// Modified for RescueLink integration: package name changed.
// SPDX-License-Identifier: Apache-2.0
// Adapted from Nara SAR, Copyright 2026 Nara contributors

package com.rescuelink.core

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import org.json.JSONObject
import android.util.LruCache

class SarLanguageModel(file: File) : AutoCloseable {

    private val source = RandomAccessFile(file, "r")

    private val data = source.channel.map(
        FileChannel.MapMode.READ_ONLY,
        0,
        source.length()
    ).apply {
        order(ByteOrder.LITTLE_ENDIAN)
    }

    private val header: JSONObject
    private val start: Int
    private val width: Int
    private val vocab = HashMap<String, Int>()

    private val unknown: Int
    val bos: List<Int>

    private val cache =
        LruCache<List<Int>, Pair<Float, Float>>(65536)

    init {
        val magic = ByteArray(8)
        data.get(magic)

        require(String(magic, Charsets.US_ASCII) == "NARALM01") {
            "Invalid SAR language model"
        }

        val length = data.getInt(8)
        require(length > 0 && length <= data.capacity() - 12)

        val jsonBytes = ByteArray(length)

        data.position(12)
        data.get(jsonBytes)

        header = JSONObject(
            String(jsonBytes, Charsets.UTF_8)
        )

        start = 12 + length
        width = header.getInt("keyWidth")

        val words = header.getJSONArray("vocab")

        for (i in 0 until words.length()) {
            vocab[words.getString(i)] = i
        }

        unknown = vocab.getValue("<unk>")
        bos = listOf(vocab.getValue("<s>"))
    }

    fun lookup(ids: List<Int>): Pair<Float, Float>? {

        if (ids.isEmpty()) return null

        cache.get(ids)?.let { return it }

        val block = header.getJSONArray("blocks")
            .getJSONObject(ids.size - 1)

        val key = ByteArray(ids.size * width)

        for (i in ids.indices) {
            for (j in 0 until width) {
                key[i * width + j] =
                    (ids[i] ushr
                            (8 * (width - j - 1))).toByte()
            }
        }

        val recordSize = key.size + 8
        val first = start + block.getInt("offset")

        var low = 0
        var high = block.getInt("count")

        while (low < high) {

            val middle = (low + high) / 2
            val at = first + middle * recordSize

            var comparison = 0

            for (j in key.indices) {

                val a = data.get(at + j).toInt() and 255
                val b = key[j].toInt() and 255

                if (a != b) {
                    comparison = a.compareTo(b)
                    break
                }
            }

            when {
                comparison < 0 -> low = middle + 1
                comparison > 0 -> high = middle

                else -> {
                    val result = Pair(
                        data.getFloat(at + key.size),
                        data.getFloat(at + key.size + 4)
                    )

                    cache.put(ids.toList(), result)
                    return result
                }
            }
        }

        return null
    }

    fun advance(
        state: List<Int>,
        char: String
    ): Pair<Double, List<Int>> {

        val word = if (char == " ") "▁" else char
        val index = vocab[word] ?: unknown

        var history = state
        var backoff = 0.0

        while (true) {

            val found = lookup(history + index)

            if (found != null) {
                return Pair(
                    backoff + found.first,
                    (state + index).takeLast(5)
                )
            }

            require(history.isNotEmpty()) {
                "Missing SAR language-model unigram"
            }

            val context = lookup(history)

            if (context != null) {
                backoff += context.second
            }

            history = history.drop(1)
        }
    }

    override fun close() {
        cache.evictAll()
        source.close()
    }
}
