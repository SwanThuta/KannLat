// Modified for RescueLink integration: package name changed.
// SPDX-License-Identifier: Apache-2.0
// Adapted from Nara SAR, Copyright 2026 Nara contributors

package com.rescuelink.core

import java.io.File
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.ln

class SarDecoder(
    metadata: String,
    lmFile: File
) : AutoCloseable {

    private val lm = SarLanguageModel(lmFile)
    private val gate = SarSyllables()

    private val id2char = HashMap<Int, String>()

    private val beamSize = 16
    private val topK = 10
    private val alpha = 0.6

    private val negInf = Double.NEGATIVE_INFINITY

    init {
        val json = JSONObject(metadata)
        val chars = json.getJSONObject("id2char")

        val keys = chars.keys()

        while (keys.hasNext()) {
            val key = keys.next()
            id2char[key.toInt()] = chars.getString(key)
        }
    }

    private data class Beam(
        var pb: Double = Double.NEGATIVE_INFINITY,
        var pnb: Double = Double.NEGATIVE_INFINITY,
        var lmScore: Double = 0.0,
        var history: List<Int> = emptyList(),
        var states: Set<SarSyllables.State> = emptySet()
    )

    private fun logsum(a: Double, b: Double): Double {

        if (a == negInf) return b
        if (b == negInf) return a

        val high = maxOf(a, b)

        return high + ln(
            exp(a - high) + exp(b - high)
        )
    }

    private fun rank(beam: Beam): Double {
        return logsum(beam.pb, beam.pnb) +
                alpha * beam.lmScore
    }

    private fun topIndices(row: FloatArray): IntArray {

        val ids = IntArray(topK) { -1 }

        for (i in row.indices) {

            for (j in ids.indices) {

                if (ids[j] == -1 ||
                    row[i] > row[ids[j]]
                ) {

                    for (k in topK - 1 downTo j + 1) {
                        ids[k] = ids[k - 1]
                    }

                    ids[j] = i
                    break
                }
            }
        }

        return ids
    }

    fun decode(logits: Array<FloatArray>): String {

        var beams = linkedMapOf(
            "" to Beam(
                pb = 0.0,
                history = lm.bos,
                states = gate.startState()
            )
        )

        for (row in logits) {

            require(row.size == 9865)
            require(row.all { it.isFinite() })

            val candidates = topIndices(row)
            val shift = row[candidates[0]].toDouble()

            val following = linkedMapOf<String, Beam>()

            for ((prefix, beam) in beams) {

                val total = logsum(beam.pb, beam.pnb)

                val last = if (prefix.isEmpty()) {
                    null
                } else {
                    val cp = prefix.codePointBefore(prefix.length)
                    String(Character.toChars(cp))
                }

                for (index in candidates) {

                    val lp = row[index].toDouble() - shift

                    if (index == 0) {

                        val item = following.getOrPut(prefix) {
                            Beam()
                        }

                        item.pb = logsum(
                            item.pb, total + lp
                        )

                        item.lmScore = beam.lmScore
                        item.history = beam.history
                        item.states = beam.states

                        continue
                    }

                    val char = id2char[index] ?: continue

                    val nextStates = gate.step(
                        beam.states, char
                    ) ?: continue

                    val (nextScore, nextHistory) =
                        lm.advance(beam.history, char)

                    val nextPrefix = prefix + char

                    val probability: Double

                    if (char == last) {

                        val item = following.getOrPut(prefix) {
                            Beam()
                        }

                        item.pnb = logsum(
                            item.pnb, beam.pnb + lp
                        )

                        item.lmScore = beam.lmScore
                        item.history = beam.history
                        item.states = beam.states

                        probability = beam.pb + lp

                    } else {

                        probability = total + lp
                    }

                    val item = following.getOrPut(nextPrefix) {
                        Beam()
                    }

                    item.pnb = logsum(
                        item.pnb, probability
                    )

                    item.lmScore =
                        beam.lmScore + nextScore

                    item.history = nextHistory
                    item.states = nextStates
                }
            }

            require(following.isNotEmpty()) {
                "SAR decoder has no legal beam"
            }

            beams = following.entries
                .sortedByDescending { rank(it.value) }
                .take(beamSize)
                .associateTo(linkedMapOf()) {
                    it.key to it.value
                }
        }

        val legal = beams.filterValues {
            gate.canFinish(it.states)
        }

        val finalBeams = if (legal.isEmpty()) {
            beams
        } else {
            legal
        }

        return finalBeams.entries
            .maxByOrNull { rank(it.value) }
            ?.key?.trim() ?: ""
    }

    override fun close() {
        lm.close()
    }
}
