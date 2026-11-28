package ir.daftar.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {

    @Test
    fun `groups thousands`() {
        assertEquals("1,720,000", Money.group(1_720_000))
        assertEquals("116,145", Money.group(116_145))
        assertEquals("0", Money.group(0))
        assertEquals("-416,400", Money.group(-416_400))
    }

    @Test
    fun `formats rial and toman`() {
        assertEquals("۱٬۷۲۰٬۰۰۰ ریال", Money.format(1_720_000))
        assertEquals("۱۷۲٬۰۰۰ تومان", Money.format(1_720_000, CurrencyUnit.TOMAN))
        assertEquals("۱٬۷۲۰٬۰۰۰", Money.format(1_720_000, withLabel = false))
    }

    @Test
    fun `parses user input in both units`() {
        assertEquals(1_720_000L, Money.parseUserInput("1,720,000", CurrencyUnit.RIAL))
        assertEquals(1_720_000L, Money.parseUserInput("۱۷۲۰۰۰۰", CurrencyUnit.RIAL))
        assertEquals(1_720_000L, Money.parseUserInput("172000 تومان", CurrencyUnit.TOMAN))
        assertEquals(1_720_000L, Money.parseUserInput("172,000 تومان", CurrencyUnit.TOMAN))
        assertEquals(25_000L, Money.parseUserInput("۲۵۰۰۰ ریال", CurrencyUnit.RIAL))
        assertNull(Money.parseUserInput("", CurrencyUnit.RIAL))
        assertNull(Money.parseUserInput("abc", CurrencyUnit.RIAL))
    }

    @Test
    fun `user input never overflows a long`() {
        assertEquals(Long.MAX_VALUE, Money.parseUserInput("9223372036854775807", CurrencyUnit.RIAL))
        assertNull(Money.parseUserInput("9223372036854775807", CurrencyUnit.TOMAN))
        assertNull(Money.parseUserInput("92233720368547758.07", CurrencyUnit.TOMAN))
    }

    @Test
    fun `compact form is persian and short`() {
        assertEquals("۱.۷ میلیون", Money.compact(1_720_000).replace("۱.۷", "۱.۷"))
        assertEquals("۲۵۰ هزار", Money.compact(250_000))
    }

    @Test
    fun `digits normalize both directions`() {
        assertEquals("1405", Digits.normalize("۱۴۰۵"))
        assertEquals("1405", Digits.normalize("١٤٠٥"))
        assertEquals("۱۴۰۵", Digits.toPersian("1405"))
    }
}
