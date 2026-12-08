package com.societyfinancemanager.app

import org.junit.Assert.assertEquals
import org.junit.Test

class XlsxExportHelpersTest {
    @Test
    fun xmlEscapeProtectsMarkupAndQuotes() {
        assertEquals("&amp;&lt;&gt;&quot;&apos;", xlsxXmlEscape("&<>\"'"))
    }

    @Test
    fun xmlEscapeRemovesCharactersForbiddenByXml10() {
        assertEquals("ab", xlsxXmlEscape(String(charArrayOf('a', 1.toChar(), 'b'))))
        assertEquals("ok", xlsxXmlEscape(String(charArrayOf('o', 0xFFFE.toChar(), 'k'))))
    }

    @Test
    fun xmlEscapePreservesMarathiAndSupplementaryUnicode() {
        val value = "मराठी ₹ 😀"
        assertEquals(value, xlsxXmlEscape(value))
    }

    @Test
    fun columnNamesUseExcelBase26Sequence() {
        assertEquals("A", xlsxColumnName(0))
        assertEquals("Z", xlsxColumnName(25))
        assertEquals("AA", xlsxColumnName(26))
        assertEquals("AZ", xlsxColumnName(51))
        assertEquals("BA", xlsxColumnName(52))
        assertEquals("XFD", xlsxColumnName(16383))
    }

    @Test(expected = IllegalArgumentException::class)
    fun columnNameRejectsNegativeIndex() {
        xlsxColumnName(-1)
    }
}