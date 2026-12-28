package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.shared.domain.DomainException;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Generates Cutover_Supplement_Template.xlsx containing Neraca_Saldo_Awal,
 * Komparador_Aktif, and optional Kontak_Anggota sheets.
 */
@Component
public class CutoverSupplementTemplateWriter {

    public byte[] generateTemplateBytes(int fiscalYear) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = createStyles(wb);
            buildNeracaAwalSheet(wb, st, fiscalYear);
            buildKomparadorSheet(wb, st, fiscalYear);
            buildKontakSheet(wb, st, fiscalYear);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat template suplemen cutover: " + e.getMessage());
        }
    }

    private void buildNeracaAwalSheet(Workbook wb, Styles st, int fy) {
        Sheet s = wb.createSheet("Neraca_Saldo_Awal");
        Row r0 = s.createRow(0);
        Cell t = r0.createCell(0);
        t.setCellValue("TEMPLATE SUPLEMEN NERACA SALDO AWAL — KSP DANA HIDUP SEJAHTERA (TA " + fy + ")");
        t.setCellStyle(st.title);
        s.addMergedRegion(new CellRangeAddress(0, 0, 0, 4));

        Row r1 = s.createRow(1);
        Cell note = r1.createCell(0);
        note.setCellValue("Isi kolom 'Saldo Awal (Rp)' per 31 Des " + (fy - 1)
                + " (Mode A) atau per tanggal cutover (Mode B). Akun 1201 (Piutang SP), 3101/3102/3103/2101/2201 (Simpanan Anggota), "
                + "dan 2102 (Hutang Komparador) dihitung otomatis dari workbook Excel & sheet Komparador_Aktif.");
        note.setCellStyle(st.note);
        s.addMergedRegion(new CellRangeAddress(1, 1, 0, 4));
        r1.setHeightInPoints(30);

        String[] headers = {"Kode Akun", "Nama Akun", "Kelompok", "Saldo Awal (Rp)", "Keterangan"};
        Row hr = s.createRow(3);
        for (int i = 0; i < headers.length; i++) {
            Cell c = hr.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(st.header);
        }

        String[][] accounts = {
                {"1101", "Kas Tunai", "AKTIVA", "Saldo kas tunai di tangan bendahara"},
                {"1102", "Bank BRI", "AKTIVA", "Saldo rekening giro/tabungan BRI"},
                {"2202", "Cadangan Resiko Perlindungan Pinjaman (CRPPU)", "KEWAJIBAN_CADANGAN", "Saldo cadangan risiko pinjaman"},
                {"2103", "Hutang Pajak PPh", "KEWAJIBAN_CADANGAN", "Saldo hutang pajak yang belum disetor"},
                {"2301", "Dana Pengurus", "KEWAJIBAN_CADANGAN", "Saldo dana pengurus"},
                {"2302", "Dana Karyawan", "KEWAJIBAN_CADANGAN", "Saldo dana karyawan"},
                {"2303", "Dana Pendidikan", "KEWAJIBAN_CADANGAN", "Saldo dana pendidikan"},
                {"2304", "Dana Sosial", "KEWAJIBAN_CADANGAN", "Saldo dana sosial"},
                {"2305", "Dana Pembangunan Daerah Kerja", "KEWAJIBAN_CADANGAN", "Saldo dana PDK"},
                {"2306", "Penyisihan Insentif P & BP", "KEWAJIBAN_CADANGAN", "Saldo penyisihan insentif"},
                {"3201", "Dana Cadangan", "EKUITAS", "Saldo ekuitas / dana cadangan koperasi"}
        };

        for (int i = 0; i < accounts.length; i++) {
            Row r = s.createRow(4 + i);
            Cell c0 = r.createCell(0);
            c0.setCellValue(accounts[i][0]);
            c0.setCellStyle(st.textCenter);
            Cell c1 = r.createCell(1);
            c1.setCellValue(accounts[i][1]);
            c1.setCellStyle(st.text);
            Cell c2 = r.createCell(2);
            c2.setCellValue(accounts[i][2]);
            c2.setCellStyle(st.textCenter);
            Cell c3 = r.createCell(3);
            c3.setCellValue(0);
            c3.setCellStyle(st.rupiahInput);
            Cell c4 = r.createCell(4);
            c4.setCellValue(accounts[i][3]);
            c4.setCellStyle(st.text);
        }

        int[] widths = {14, 42, 22, 20, 42};
        for (int i = 0; i < widths.length; i++) {
            s.setColumnWidth(i, widths[i] * 256);
        }
    }

    private void buildKomparadorSheet(Workbook wb, Styles st, int fy) {
        Sheet s = wb.createSheet("Komparador_Aktif");
        Row r0 = s.createRow(0);
        Cell t = r0.createCell(0);
        t.setCellValue("DAFTAR TRANCHE PINJAMAN PIHAK KETIGA / KOMPARADOR AKTIF (TA " + fy + ")");
        t.setCellStyle(st.title);
        s.addMergedRegion(new CellRangeAddress(0, 0, 0, 10));

        Row r1 = s.createRow(1);
        Cell note = r1.createCell(0);
        note.setCellValue("Isi semua tranche Komparador aktif (per 31 Des " + (fy - 1)
                + " untuk Mode A, termasuk tranche baru yang cair di tahun " + fy
                + "). Baris dengan Nama Pemodal kosong atau Pokok Awal 0 otomatis diabaikan. "
                + "Gunakan kode unik per tranche jika 1 pemodal memiliki beberapa perjanjian.");
        note.setCellStyle(st.note);
        s.addMergedRegion(new CellRangeAddress(1, 1, 0, 10));
        r1.setHeightInPoints(30);

        String[] headers = {
                "Nama Pemodal", "Jenis (INDIVIDU/KOPERASI/LEMBAGA)", "Kode Tranche",
                "Pokok Awal (Rp)", "Tenor (Bulan)", "Cicilan Pokok/Bln (Rp)", "Bunga/Bln (Rp)",
                "Angsuran Ke (Awal)", "Sisa Pokok Awal (Rp)", "Tgl Mulai (YYYY-MM-DD)", "Status (AKTIF/LUNAS)"
        };
        Row hr = s.createRow(3);
        for (int i = 0; i < headers.length; i++) {
            Cell c = hr.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(st.header);
        }

        // Guidance comment row (empty numeric values so parser skips it safely)
        Row sample = s.createRow(4);
        sample.createCell(0).setCellValue("CONTOH (hapus/timpa): Sayu Made Sudiasih");
        sample.createCell(1).setCellValue("INDIVIDU");
        sample.createCell(2).setCellValue("SMS_01");
        sample.createCell(3).setCellValue(0);
        sample.createCell(4).setCellValue(25);
        sample.createCell(5).setCellValue(4_000_000);
        sample.createCell(6).setCellValue(1_000_000);
        sample.createCell(7).setCellValue(3);
        sample.createCell(8).setCellValue(0);
        sample.createCell(9).setCellValue((fy - 1) + "-09-01");
        sample.createCell(10).setCellValue("AKTIF");
        for (int i = 0; i <= 10; i++) {
            sample.getCell(i).setCellStyle(i == 3 || i == 5 || i == 6 || i == 8 ? st.rupiahMuted : st.muted);
        }

        int[] widths = {28, 22, 16, 18, 13, 20, 16, 16, 18, 20, 16};
        for (int i = 0; i < widths.length; i++) {
            s.setColumnWidth(i, widths[i] * 256);
        }
    }

    private void buildKontakSheet(Workbook wb, Styles st, int fy) {
        Sheet s = wb.createSheet("Kontak_Anggota");
        Row r0 = s.createRow(0);
        Cell t = r0.createCell(0);
        t.setCellValue("KONTAK & ALAMAT ANGGOTA (OPSIONAL — TA " + fy + ")");
        t.setCellStyle(st.title);
        s.addMergedRegion(new CellRangeAddress(0, 0, 0, 2));

        Row r1 = s.createRow(1);
        Cell note = r1.createCell(0);
        note.setCellValue("Opsional: lengkapi No. HP/WhatsApp dan alamat untuk fitur pengingat tunggakan. Boleh dikosongkan.");
        note.setCellStyle(st.note);
        s.addMergedRegion(new CellRangeAddress(1, 1, 0, 2));

        String[] headers = {"No. Anggota", "No. HP / WhatsApp", "Tempat Tinggal / Alamat"};
        Row hr = s.createRow(3);
        for (int i = 0; i < headers.length; i++) {
            Cell c = hr.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(st.header);
        }

        s.setColumnWidth(0, 16 * 256);
        s.setColumnWidth(1, 24 * 256);
        s.setColumnWidth(2, 42 * 256);
    }

    private Styles createStyles(Workbook wb) {
        Font titleFont = wb.createFont();
        titleFont.setBold(true);
        titleFont.setFontHeightInPoints((short) 12);
        titleFont.setColor(IndexedColors.DARK_BLUE.getIndex());
        CellStyle title = wb.createCellStyle();
        title.setFont(titleFont);

        Font noteFont = wb.createFont();
        noteFont.setItalic(true);
        noteFont.setFontHeightInPoints((short) 9);
        noteFont.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
        CellStyle note = wb.createCellStyle();
        note.setFont(noteFont);
        note.setWrapText(true);

        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerFont.setFontHeightInPoints((short) 10);
        CellStyle header = wb.createCellStyle();
        header.setFont(headerFont);
        header.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        header.setAlignment(HorizontalAlignment.CENTER);
        header.setWrapText(true);
        applyBorders(header);

        CellStyle text = wb.createCellStyle();
        applyBorders(text);

        CellStyle textCenter = wb.createCellStyle();
        textCenter.setAlignment(HorizontalAlignment.CENTER);
        applyBorders(textCenter);

        CellStyle rupiahInput = wb.createCellStyle();
        rupiahInput.setDataFormat(wb.createDataFormat().getFormat("#,##0"));
        rupiahInput.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
        rupiahInput.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        rupiahInput.setAlignment(HorizontalAlignment.RIGHT);
        applyBorders(rupiahInput);

        Font mutedFont = wb.createFont();
        mutedFont.setItalic(true);
        mutedFont.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
        CellStyle muted = wb.createCellStyle();
        muted.setFont(mutedFont);
        applyBorders(muted);

        CellStyle rupiahMuted = wb.createCellStyle();
        rupiahMuted.setFont(mutedFont);
        rupiahMuted.setDataFormat(wb.createDataFormat().getFormat("#,##0"));
        rupiahMuted.setAlignment(HorizontalAlignment.RIGHT);
        applyBorders(rupiahMuted);

        return new Styles(title, note, header, text, textCenter, rupiahInput, muted, rupiahMuted);
    }

    private void applyBorders(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }

    private record Styles(
            CellStyle title,
            CellStyle note,
            CellStyle header,
            CellStyle text,
            CellStyle textCenter,
            CellStyle rupiahInput,
            CellStyle muted,
            CellStyle rupiahMuted
    ) {}
}
