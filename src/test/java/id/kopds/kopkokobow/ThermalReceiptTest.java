package id.kopds.kopkokobow;

import com.lowagie.text.pdf.PdfReader;
import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.lending.domain.LoanDeductionBreakdown;
import id.kopds.kopkokobow.lending.domain.LoanStatus;
import id.kopds.kopkokobow.lending.domain.LoanType;
import id.kopds.kopkokobow.membership.domain.ActiveLoanItem;
import id.kopds.kopkokobow.reporting.domain.ThermalDisbursementReceiptData;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig.ConnectionMode;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.reporting.infrastructure.EscPosReceiptFormatter;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ReceiptSignatureStampHelper;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.shared.domain.IndonesianTerbilang;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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

    @Test
    void modelKmIncludesStampedBendaharaSignatureRasterAndFitsOnePagePerCopy() throws Exception {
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

        assertTrue(ReceiptSignatureStampHelper.getKmSigStampPdfPng().length > 500,
                "MODEL: KM PDF signature+stamp PNG must be generated");

        EscPosReceiptFormatter formatter = new EscPosReceiptFormatter();
        byte[] raw = formatter.formatBytes(receipt, 2, true, true);
        byte[] kmSigHeader = {0x1D, 0x76, 0x30, 0x00, 28, 0x00, 96, 0x00};
        assertEquals(2, countSequence(raw, kmSigHeader),
                "Expected one 224x96 stamped Bendahara signature raster per copy in MODEL: KM");

        String rawStr = new String(raw, StandardCharsets.US_ASCII);
        int bendIdx = rawStr.indexOf("Bendahara,");
        int sigIdx = indexOfSequence(raw, kmSigHeader, 0);
        assertTrue(bendIdx > 0 && sigIdx > bendIdx,
                "MODEL: KM stamped signature raster must appear after 'Bendahara,'");

        PdfReportWriter pdfWriter = new PdfReportWriter();
        byte[] pdf = pdfWriter.exportThermalReceipt80mm(receipt, 2, true);
        try (PdfReader reader = new PdfReader(pdf)) {
            assertEquals(2, reader.getNumberOfPages(),
                    "MODEL: KM PDF 80mm must stay strictly 1 page per copy with stamped signature");
        }
    }

    @Test
    void modelKkMatchesOldBlankoWithAll7ItemsFiveCopiesAndStampedSignatures() throws Exception {
        ThermalDisbursementReceiptData kk = new ThermalDisbursementReceiptData(
                "001 / BEND. / X / 2026",
                "PK-2026-001",
                LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 2),
                256,
                "KADEK BUDIARIANI",
                Money.of(5_000_000),
                10,
                "November 2026",
                Money.of(500_000),
                1.5,
                Money.of(75_000),
                "Sumbawa Besar",
                "I Gede Suweca",
                "I Dewa Putu Ariyoga"
        );
        assertEquals(Money.of(575_000), kk.totalAngsuranBulanan());
        assertEquals("Lima Juta Rupiah", kk.terbilang());
        assertTrue(ReceiptSignatureStampHelper.getKkSigStampPdfPng().length > 500,
                "MODEL: KK PDF signature+stamp PNG must be generated");

        EscPosReceiptFormatter formatter = new EscPosReceiptFormatter();
        String preview = formatter.formatDisbursementPreview(kk, 1);
        assertTrue(preview.contains("KOPERASI DHARMA SENTANA"));
        assertTrue(preview.contains("BANJAR SUKA DUKA"));
        assertTrue(preview.contains("RT.17/RW.05 Kel. Seketeng SUMBAWA BESAR"));
        assertTrue(preview.contains("BUKTI PENGELUARAN UANG KAS"));
        assertTrue(preview.contains("MODEL : KK"));
        assertTrue(preview.contains("001 / BEND. / X / 2026"));
        assertTrue(preview.contains("1. Diberikan Pinjaman Uang/Membeli Barang"));
        assertTrue(preview.contains("2. Banyaknya Uang: Rp. 5.000.000"));
        assertTrue(preview.contains("Lima Juta Rupiah"));
        assertTrue(preview.contains("3. Untuk Pembayaran"));
        assertTrue(preview.contains("4. Terhitung mulai diangsur"));
        assertTrue(preview.contains("November 2026"));
        assertTrue(preview.contains("5. Pokok Pinjaman Uang Rp. 5.000.000"));
        assertTrue(preview.contains("Angsuran Pokok"));
        assertTrue(preview.contains("6. Pokok Pinjaman Uang Rp. 5.000.000"));
        assertTrue(preview.contains("1,5 per %"));
        assertTrue(preview.contains("Bunga/Jasa"));
        assertTrue(preview.contains("7. Jumlah yang harus dibayar setiap bulan"));
        assertTrue(preview.contains("575.000"));
        assertTrue(preview.contains("CATATAN :"));
        assertTrue(preview.contains("- Lembar 1 Penerima"));
        assertTrue(preview.contains("- Lembar 5 Ketua Koperasi"));
        assertTrue(preview.contains("[LEMBAR 1: PENERIMA]"));

        for (String line : preview.split("\\R")) {
            assertTrue(line.length() <= EscPosReceiptFormatter.WIDTH,
                    "MODEL: KK line exceeds 48 chars (" + line.length() + "): '" + line + "'");
        }

        byte[] raw = formatter.formatDisbursementBytes(kk, 5, true);
        String rawStr = new String(raw, StandardCharsets.US_ASCII);
        assertTrue(rawStr.contains("LEMBAR 1: PENERIMA"));
        assertTrue(rawStr.contains("LEMBAR 2: BENDAHARA"));
        assertTrue(rawStr.contains("LEMBAR 3: SEKRETARIS"));
        assertTrue(rawStr.contains("LEMBAR 4: BADAN PENGAWAS"));
        assertTrue(rawStr.contains("LEMBAR 5: KETUA KOPERASI"));

        // Authentic old blanko: NO top 160x160 logo raster
        byte[] topLogoHeader = {0x1D, 0x76, 0x30, 0x00, 20, 0x00, (byte) 160, 0x00};
        assertEquals(0, countSequence(raw, topLogoHeader),
                "MODEL: KK must NOT print top 160x160 header logo");

        // Stamped Ketua+Bendahara signature raster present on each of 5 copies
        byte[] kkSigHeader = {0x1D, 0x76, 0x30, 0x00, 48, 0x00, 104, 0x00};
        assertEquals(5, countSequence(raw, kkSigHeader),
                "Expected one 384x104 stamped Ketua+Bendahara signature raster per copy");

        // Auto-cut command present 5 times
        byte[] cutCmd = {0x1D, 0x56, 0x42, 0x00};
        assertEquals(5, countSequence(raw, cutCmd));

        // Combined KM + KK print job
        ThermalReceiptData km = new ThermalReceiptData(
                "BKM-001", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 2),
                256, "KADEK BUDIARIANI", "Kas Tunai", true, LocalDate.of(2026, 10, 1),
                Money.of(5_000_000), 10, Money.ZERO, Money.ZERO, Money.ZERO,
                Money.of(500_000), Money.of(75_000), Money.ZERO, 0, Money.ZERO, 0,
                Money.ZERO, 0, Money.ZERO, "1x", "9x (4.500.000)", "", "I Dewa Putu Ariyoga"
        );
        byte[] combined = formatter.formatCombinedKmAndKkBytes(km, 1, true, kk, 2, true);
        String combinedStr = new String(combined, StandardCharsets.US_ASCII);
        assertTrue(combinedStr.contains("MODEL: KM"));
        assertTrue(combinedStr.contains("MODEL : KK"));
        assertEquals(3, countSequence(combined, cutCmd));

        // 80mm PDF 5 copies
        PdfReportWriter pdfWriter = new PdfReportWriter();
        byte[] pdf = pdfWriter.exportThermalDisbursement80mm(kk, 5);
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
        try (PdfReader reader = new PdfReader(pdf)) {
            assertEquals(5, reader.getNumberOfPages());
            assertEquals(226.77f, reader.getPageSize(1).getWidth(), 1.0f);
        }
    }

    @Test
    void printerServiceBuildsKkFromLoanAndActiveLoanAndPersistsNewConfigFields() throws Exception {
        EscPosReceiptFormatter formatter = new EscPosReceiptFormatter();
        ThermalPrinterService service = new ThermalPrinterService(formatter);

        LoanDeductionBreakdown ded = LoanDeductionBreakdown.fromPercentages(Money.of(10_000_000), 1, 2, 0, 1);
        LoanApplication loan = new LoanApplication(
                1L, "PK-2026-007", 10L, 42, 42, "MADE SUARTA",
                LoanType.REGULER, "NEW_2026", Money.of(10_000_000),
                LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 5),
                20, 1.5, Money.of(500_000), ded, Money.of(10_000_000),
                null, Money.ZERO, Money.ZERO, LoanStatus.BERJALAN,
                "1101", "bendahara", "ketua", LocalDate.of(2026, 10, 5),
                null, 100L, 101L
        );
        ThermalDisbursementReceiptData kkLoan = service.fromLoanDisbursementKk(loan);
        assertEquals("007 / BEND. / X / 2026", kkLoan.noSurat());
        assertEquals("November 2026", kkLoan.mulaiDiangsurBulan());
        assertEquals(Money.of(500_000), kkLoan.angsuranPokok());
        assertEquals(Money.of(150_000), kkLoan.bungaBulanan());
        assertEquals(Money.of(650_000), kkLoan.totalAngsuranBulanan());

        ActiveLoanItem active = new ActiveLoanItem(
                2L, "PK-2026-012", "REGULER", Money.of(6_000_000),
                LocalDate.of(2026, 12, 10), 12, 2.0, Money.of(500_000),
                Money.of(3_000_000), "BERJALAN"
        );
        ThermalDisbursementReceiptData kkActive = service.fromActiveLoanKk(
                active, 99, "NYOMAN RAI", LocalDate.of(2026, 12, 20)
        );
        assertEquals("012 / BEND. / XII / 2026", kkActive.noSurat());
        assertEquals("Januari 2027", kkActive.mulaiDiangsurBulan());
        assertEquals(Money.of(500_000), kkActive.angsuranPokok());
        assertEquals(Money.of(120_000), kkActive.bungaBulanan());

        // Round-trip new fields
        Path cfgFile = tempDir.resolve("printer-v2.properties");
        ThermalPrinterConfig saved = new ThermalPrinterConfig(
                ConnectionMode.LAN_TCP, "IWARE XH-80UL", "192.168.1.250", 9100,
                3, true, true, "I Dewa Putu Ariyoga", 5, "I Gede Suweca Custom"
        );
        service.saveConfig(cfgFile, saved);
        assertEquals(saved, service.loadConfig(cfgFile));

        // Backwards compatibility with legacy properties missing kk keys
        Path legacyFile = tempDir.resolve("printer-legacy.properties");
        Files.writeString(legacyFile, """
                mode=USB_OS
                usb.printer.name=POS-80
                default.copies=3
                bendahara.name=Bendahara Lama
                """);
        ThermalPrinterConfig loadedLegacy = service.loadConfig(legacyFile);
        assertEquals(3, loadedLegacy.defaultCopies());
        assertEquals(3, loadedLegacy.defaultKkCopies());
        assertEquals("Bendahara Lama", loadedLegacy.namaBendahara());
        assertEquals("I Gede Suweca", loadedLegacy.namaKetua());
    }

    private static int countSequence(byte[] haystack, byte[] needle) {
        int count = 0;
        int idx = 0;
        while ((idx = indexOfSequence(haystack, needle, idx)) >= 0) {
            count++;
            idx += needle.length;
        }
        return count;
    }

    private static int indexOfSequence(byte[] haystack, byte[] needle, int fromIndex) {
        for (int i = Math.max(0, fromIndex); i <= haystack.length - needle.length; i++) {
            boolean match = true;
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    match = false;
                    break;
                }
            }
            if (match) return i;
        }
        return -1;
    }
}
