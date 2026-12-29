package id.kopds.kopkokobow;

import com.lowagie.text.pdf.PdfReader;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig.ConnectionMode;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.reporting.infrastructure.EscPosReceiptFormatter;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.shared.domain.IndonesianTerbilang;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ThermalReceiptTest {

    @TempDir
    Path tempDir;

    @Test
    void indonesianTerbilangFormatsCommonRupiahAmounts() {
        assertEquals("Nol Rupiah", IndonesianTerbilang.toRupiahWords(0));
        assertEquals("Sebelas Rupiah", IndonesianTerbilang.toRupiahWords(11));
        assertEquals("Dua Puluh Satu Ribu Rupiah", IndonesianTerbilang.toRupiahWords(21_000));
        assertEquals("Seratus Lima Puluh Ribu Rupiah", IndonesianTerbilang.toRupiahWords(150_000));
        assertEquals("Satu Juta Tiga Ratus Ribu Rupiah", IndonesianTerbilang.toRupiahWords(1_300_000));
        assertEquals("Lima Puluh Juta Rupiah", IndonesianTerbilang.toRupiahWords(50_000_000));
        assertEquals("Dua Ratus Juta Rupiah", IndonesianTerbilang.toRupiahWords(200_000_000));
    }

    @Test
    void escPosAndPdf80mmMatchOfficialModelKmReceiptWithAll11Items() throws Exception {
        ThermalReceiptData receipt = new ThermalReceiptData(
                "19 / BEND. / X / 2026",
                LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 2),
                256,
                "KADEK BUDIARIANI",
                "Kas Tunai",
                true,
                LocalDate.of(2026, 10, 1),
                Money.of(5_000_000),
                10,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.of(50_000), 1.0,
                Money.of(50_000), 1.0,
                Money.of(50_000), 1.0,
                Money.ZERO,
                "-",
                "10x (5.000.000)",
                "",
                "I Dewa Putu Ariyoga"
        );
        assertEquals(Money.of(150_000), receipt.totalDiterima());
        assertEquals("Seratus Lima Puluh Ribu Rupiah", receipt.terbilang());

        EscPosReceiptFormatter formatter = new EscPosReceiptFormatter();
        String preview = formatter.formatPlainTextPreview(receipt, 1, true);
        assertTrue(preview.contains("MODEL: KM"));
        assertTrue(preview.contains("Realisasi / Jangka waktu: 01-10-2026 / 10 bulan"));
        assertTrue(preview.contains("KADEK BUDIARIANI"));
        assertTrue(preview.contains("1. Simpanan Pokok"));
        assertTrue(preview.contains("6. Pot. Adm Pinjaman"));
        assertTrue(preview.contains("7. Pot. SWK"));
        assertTrue(preview.contains("8. Pot. Asuransi Pinj."));
        assertTrue(preview.contains("11. Sisa Angs. belum byr"));
        assertTrue(preview.contains("Seratus Lima Puluh Ribu Rupiah"));
        assertTrue(preview.contains("LEMBAR 1: PENYETOR"));

        byte[] raw = formatter.formatBytes(receipt, 2, true, true);
        assertEquals(0x1B, raw[0] & 0xFF); // ESC @ init
        assertEquals(0x40, raw[1] & 0xFF);
        String rawStr = new String(raw, StandardCharsets.US_ASCII);
        assertTrue(rawStr.contains("Realisasi / Jangka waktu: 01-10-2026 / 10 bulan"));
        assertTrue(rawStr.contains("LEMBAR 1: PENYETOR"));
        assertTrue(rawStr.contains("LEMBAR 2: BENDAHARA"));
        // Verify GS V 66 0 cut command present
        boolean foundCut = false;
        for (int i = 0; i < raw.length - 3; i++) {
            if ((raw[i] & 0xFF) == 0x1D && (raw[i + 1] & 0xFF) == 0x56 && (raw[i + 2] & 0xFF) == 0x42 && raw[i + 3] == 0x00) {
                foundCut = true;
                break;
            }
        }
        assertTrue(foundCut, "ESC/POS auto-cut command must be present");

        // 80mm PDF check
        PdfReportWriter pdfWriter = new PdfReportWriter();
        byte[] pdf = pdfWriter.exportThermalReceipt80mm(receipt, 2, true);
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
        try (PdfReader reader = new PdfReader(pdf)) {
            assertEquals(2, reader.getNumberOfPages());
            assertEquals(226.77f, reader.getPageSize(1).getWidth(), 1.0f);
        }

        // Printer config persistence round-trip
        ThermalPrinterService service = new ThermalPrinterService(formatter);
        Path cfgFile = tempDir.resolve("printer.properties");
        ThermalPrinterConfig saved = new ThermalPrinterConfig(
                ConnectionMode.LAN_TCP, "IWARE XH-80UL", "192.168.1.250", 9100, 3, true, true, "I Dewa Putu Ariyoga"
        );
        service.saveConfig(cfgFile, saved);
        assertEquals(saved, service.loadConfig(cfgFile));
    }

    @Test
    void escPosIncludesCenteredRasterLogoHeaderPerCopy() {
        ThermalReceiptData receipt = new ThermalReceiptData(
                "19 / BEND. / X / 2026",
                LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 2),
                256,
                "KADEK BUDIARIANI",
                "Kas Tunai",
                true,
                LocalDate.of(2026, 10, 1),
                Money.of(5_000_000),
                10,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.of(50_000), 1.0,
                Money.of(50_000), 1.0,
                Money.of(50_000), 1.0,
                Money.ZERO,
                "-",
                "10x (5.000.000)",
                "",
                "I Dewa Putu Ariyoga"
        );

        EscPosReceiptFormatter formatter = new EscPosReceiptFormatter();
        byte[] raw = formatter.formatBytes(receipt, 2, true, true);

        byte[] logoHeader = {0x1D, 0x76, 0x30, 0x00, 20, 0x00, (byte) 160, 0x00};
        int count = 0;
        int firstLogoIdx = -1;
        for (int i = 0; i <= raw.length - logoHeader.length; i++) {
            boolean match = true;
            for (int j = 0; j < logoHeader.length; j++) {
                if (raw[i + j] != logoHeader[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                count++;
                if (firstLogoIdx < 0) firstLogoIdx = i;
            }
        }
        assertEquals(2, count, "Expected one GS v 0 raster logo header per copy");

        String headerText = "KOPERASI SIMPAN PINJAM DANA HIDUP SEJAHTERA";
        String rawStr = new String(raw, StandardCharsets.US_ASCII);
        int firstHeaderTextIdx = rawStr.indexOf(headerText);
        assertTrue(firstLogoIdx > 0 && firstLogoIdx < firstHeaderTextIdx,
                "Raster logo must appear before the organization title");

        int payloadStart = firstLogoIdx + logoHeader.length;
        int payloadLen = 20 * 160;
        boolean hasBlackDot = false;
        boolean hasWhiteSpace = false;
        for (int i = payloadStart; i < payloadStart + payloadLen; i++) {
            int val = raw[i] & 0xFF;
            if (val != 0x00) hasBlackDot = true;
            if (val != 0xFF) hasWhiteSpace = true;
        }
        assertTrue(hasBlackDot && hasWhiteSpace, "Raster logo payload must contain both black dots and white space");

        byte[] testPage = formatter.formatTestPageBytes("IWARE XH-80UL", true);
        boolean foundInTestPage = false;
        for (int i = 0; i <= testPage.length - logoHeader.length; i++) {
            boolean match = true;
            for (int j = 0; j < logoHeader.length; j++) {
                if (testPage[i + j] != logoHeader[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                foundInTestPage = true;
                break;
            }
        }
        assertTrue(foundInTestPage, "Test page must include the GS v 0 raster logo header");
    }
}
