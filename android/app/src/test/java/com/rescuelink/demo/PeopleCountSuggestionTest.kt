package com.rescuelink.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeopleCountSuggestionTest {
    @Test fun savesAndRestoresReviewedAddressSeparatelyFromGps() {
        val draft = PublicDraft(description = "Flood", fix = LocationFix(16.84, 96.19, 10f, 1234L),
            address = ReadableAddress("Yangon Region", "Kamayut Township", "Hledan", "University Road"))
        val restored = PublicDraft.fromJson(draft.toJson())
        assertEquals(draft.address, restored.address)
        assertEquals(draft.fix, restored.fix)
    }

    @Test fun addressPayloadOmitsUnknownFields() {
        assertEquals(mapOf("township" to "Kamayut"), ReadableAddress(township = " Kamayut ").fields())
        assertEquals(emptyMap<String, String>(), ReadableAddress().fields())
    }

    @Test fun suggestsClearReportedAndAgeGroups() {
        assertEquals(5, PeopleCountEvidence(minimum = 5, source = "reported_group").suggestedCount())
        assertEquals(5, PeopleCountEvidence(minimum = 5, source = "age_group_estimate",
            children = 2, adults = 3).suggestedCount())
        assertEquals(5, PeopleCountEvidence(total = 5, source = "explicit_total").suggestedCount())
    }

    @Test fun leavesUncertainAndSubsetCountsBlank() {
        assertNull(PeopleCountEvidence(minimum = 5, source = "reported_group", needsCountReview = true).suggestedCount())
        assertNull(PeopleCountEvidence(minimum = 2, source = "reported_group", healthCounts = listOf(2)).suggestedCount())
        assertNull(PeopleCountEvidence(minimum = 5, source = "conflicting").suggestedCount())
        assertNull(PeopleCountEvidence(minimum = 5, source = "age_group_estimate",
            children = 2, healthCounts = listOf(5)).suggestedCount())
    }

    @Test fun acceptsBurmeseDigitsAndRejectsInvalidCounts() {
        assertEquals("125", normalizePeopleInput("၁၂၅"))
        assertEquals("", normalizePeopleInput(""))
        assertNull(normalizePeopleInput("12a"))
        assertNull(normalizePeopleInput("1000001"))
    }

    @Test fun breakdownKeepsDimensionsSeparate() {
        val groups = PeopleBreakdown(children = "1", adults = "1", elderly = "1", men = "1", women = "2")
        assertEquals(3L, groups.ageSum())
        assertEquals(3L, groups.genderSum())
        org.junit.Assert.assertTrue(groups.fits(3))
        org.junit.Assert.assertFalse(groups.fits(2))
        org.junit.Assert.assertTrue(groups.fits(null))
    }
}
