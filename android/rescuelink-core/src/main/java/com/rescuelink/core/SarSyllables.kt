// Modified for RescueLink integration: package name changed.
// SPDX-License-Identifier: Apache-2.0
// Adapted from Nara SAR, Copyright 2026 Nara contributors

package com.rescuelink.core

class SarSyllables {

    private val cons = "က-အ"
    private val indep = "ဣ-ဪ"
    private val symbol = "၌၍၎၏"
    private val extraCons = "ဿၐ-ၙ"

    private val onset =
        "$cons$indep$symbol$extraCons"

    private val medials = "ျြွှ"
    private val tones = "့း"
    private val marks = "ါာိီုူေဲံ့းျြွှ်္"

    private val asat = '်'
    private val virama = '္'

    private val maxSyl = 10

    private val wordReset =
        " \t\n\r\u00a0\u200b။၊"

    private val onsetRegex =
        Regex("[$onset]")

    private val policed =
        Regex("[${onset}ါ-ှ]")

    private val doubleMark =
        Regex("([$marks])\\1")

    private val pileup =
        Regex("[ုူ]{2,}|[ိီ]{2,}|[ာါ]{2,}|[ေဲ]{2,}")

    private val asatOkRegex =
        Regex(
            "(?:[$cons$extraCons$indep]" +
                    "[$medials]*|[ာါ])[$tones]?်"
        )

    private val medialOrder =
        Regex("ျ?ြ?ွ?ှ?")

    private val noNucleus =
        Regex("^[$onset][$medials]*်[$tones]?$")

    private val afterAsat =
        Regex("်[$onset]")

    data class State(
        val buffer: String,
        val wordInitial: Boolean
    )

    fun startState(): Set<State> {
        return setOf(State("", true))
    }

    private fun marksOk(s: String): Boolean {

        if (doubleMark.containsMatchIn(s) ||
            pileup.containsMatchIn(s) ||
            afterAsat.containsMatchIn(s)
        ) {
            return false
        }

        if (s.count { it == asat } > 2) {
            return false
        }

        val med = s.filter { it in medials }

        return medialOrder.matches(med)
    }

    private fun asatOk(s: String): Boolean {

        for (i in s.indices) {

            if (s[i] == asat) {

                val prefix = s.substring(0, i + 1)

                if (!asatOkRegex.containsMatchIn(prefix)) {
                    return false
                }
            }
        }

        return true
    }

    private fun feasible(s: String): Boolean {

        if (s.isEmpty() || s.length > maxSyl) {
            return false
        }

        if (!marksOk(s) || !asatOk(s)) {
            return false
        }

        return onsetRegex.matches(s.first().toString())
    }

    private fun done(
        s: String,
        wordInitial: Boolean
    ): Boolean {

        if (!feasible(s)) return false

        if (s.endsWith(virama)) return false

        if (wordInitial && noNucleus.matches(s)) {
            return false
        }

        return true
    }

    fun step(
        states: Set<State>,
        ch: String
    ): Set<State>? {

        if (ch.isEmpty()) return null

        if (!policed.matches(ch.first().toString())) {

            if (!canFinish(states)) return null

            return setOf(
                State("", ch.length == 1 &&
                        ch.first() in wordReset)
            )
        }

        val next = linkedSetOf<State>()

        for (state in states) {

            val b = state.buffer
            val w = state.wordInitial

            val grown = b + ch

            if (feasible(grown)) {
                next.add(State(grown, w))
            }

            val nw = if (b.isEmpty()) w else false

            if ((b.isEmpty() || done(b, w)) &&
                feasible(ch)
            ) {
                next.add(State(ch, nw))
            }
        }

        return if (next.isEmpty()) null else next
    }

    fun canFinish(states: Set<State>): Boolean {

        return states.any {
            it.buffer.isEmpty() ||
                    done(it.buffer, it.wordInitial)
        }
    }
}
