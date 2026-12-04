package com.brian.dialbuddy.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneFormatTest {
    @Test
    fun tenDigitsUseNationalFormat() {
        assertEquals("(734) 365-6921", formatShownNumber("7343656921"))
        assertEquals("(734) 365-6921", formatShownNumber("734-365-6921"))
        assertEquals("(734) 365-6921", formatShownNumber("(734) 365-6921"))
    }

    @Test
    fun aLeadingOneIsNotPartOfTheTenDigits() {
        assertEquals("(734) 365-6921", formatShownNumber("+17343656921"))
        assertEquals("(734) 365-6921", formatShownNumber("1 734 365 6921"))
        assertEquals("(734) 365-6921", formatShownNumber("+1 (734) 365-6921"))
    }

    @Test
    fun otherLengthsStayAsWritten() {
        assertEquals("5550100", formatShownNumber("5550100"))
        assertEquals("+447911123456", formatShownNumber("+447911123456"))
        assertEquals("", formatShownNumber("  "))
    }
}
