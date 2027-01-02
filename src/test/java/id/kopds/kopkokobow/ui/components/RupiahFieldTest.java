package id.kopds.kopkokobow.ui.components;

import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RupiahFieldTest {

    @Test
    void formatDigitsFormatsIndonesianThousands() {
        assertEquals("0", RupiahField.formatDigits(0L));
        assertEquals("500", RupiahField.formatDigits(500L));
        assertEquals("1.000", RupiahField.formatDigits(1_000L));
        assertEquals("18.000.000", RupiahField.formatDigits(18_000_000L));
        assertEquals("-5.250.000", RupiahField.formatDigits(-5_250_000L));
    }

    @Test
    void parseRupiahHandlesFormattedPastedAndEdgeInputs() {
        assertEquals(18_000_000L, RupiahField.parseRupiah("18.000.000", false));
        assertEquals(18_000_000L, RupiahField.parseRupiah("18.000.000,-", false));
        assertEquals(18_000_000L, RupiahField.parseRupiah("Rp 18.000.000,-", false));
        assertEquals(18_000_000L, RupiahField.parseRupiah("18.000.000,00", false));
        assertEquals(18_000_000L, RupiahField.parseRupiah("18000000", false));
        assertEquals(18_000_000L, RupiahField.parseRupiah("18,000,000", false));
        assertEquals(0L, RupiahField.parseRupiah("0", false));
        assertEquals(0L, RupiahField.parseRupiah("", false));
        assertEquals(0L, RupiahField.parseRupiah("   ", false));
        assertEquals(0L, RupiahField.parseRupiah(null, false));
        assertEquals(0L, RupiahField.parseRupiah("-", true));
        assertEquals(0L, RupiahField.parseRupiah("-0", true));
    }

    @Test
    void parseRupiahRespectsAllowNegativeFlag() {
        assertEquals(-5_000_000L, RupiahField.parseRupiah("-5.000.000", true));
        assertEquals(-5_000_000L, RupiahField.parseRupiah("-5.000.000,-", true));
        assertEquals(5_000_000L, RupiahField.parseRupiah("-5.000.000", false));
    }

    @Test
    void parseRupiahCapsToMaxDigits() {
        assertEquals(123_456_789_012_345L, RupiahField.parseRupiah("12345678901234567890", false));
        assertEquals(-123_456_789_012_345L, RupiahField.parseRupiah("-12345678901234567890", true));
    }

    @Test
    void instanceAccessorsRoundTripAndClampNegatives() {
        RupiahField field = new RupiahField("Pokok Pinjaman", 18_000_000L);
        assertFalse(field.isAllowNegative());
        assertEquals("18.000.000", field.getValue());
        assertEquals(18_000_000L, field.getRupiah());
        assertEquals(Money.of(18_000_000L), field.getMoney());

        field.setRupiah(-5_000_000L);
        assertEquals("0", field.getValue());
        assertEquals(0L, field.getRupiah());

        field.setMoney(Money.of(2_500_000L));
        assertEquals("2.500.000", field.getValue());
        field.setMoney(null);
        assertEquals(0L, field.getRupiah());

        field.setAllowNegative(true);
        assertTrue(field.isAllowNegative());
        field.setRupiah(-5_000_000L);
        assertEquals("-5.000.000", field.getValue());
        assertEquals(-5_000_000L, field.getRupiah());
    }

    @Test
    void compactVariantOmitsPrefixAndAddsCompactClass() {
        RupiahField compact = RupiahField.compact(2_000_000L);
        assertEquals("2.000.000", compact.getValue());
        assertEquals(2_000_000L, compact.getRupiah());
        assertTrue(compact.hasClassName("kop-rupiah-field"));
        assertTrue(compact.hasClassName("kop-rupiah-compact"));
    }
}
