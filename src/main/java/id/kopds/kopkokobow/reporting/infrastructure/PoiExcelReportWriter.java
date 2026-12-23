package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.accounting.application.AccountingService.AccountLine;
import id.kopds.kopkokobow.accounting.application.AccountingService.NeracaSnapshot;
import id.kopds.kopkokobow.accounting.application.AccountingService.PhuSnapshot;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.NominatifSimpananRow;
import id.kopds.kopkokobow.reporting.domain.NominatifUtangRow;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.shared.domain.DomainException;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

@Component
public class PoiExcelReportWriter {

    private static final String[] MONTHS_SHORT = {"Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des"};

    public static final String[] MASUK_COLS = {"1201", "4101", "3101", "3102", "2201", "3103", "4102", "2202", "2101", "2102"};
    public static final String[] MASUK_HEADERS = {"Piutang SP", "Bunga SP", "Pokok", "Wajib", "APJAK", "SWK", "Adm SP", "CRPPU", "Sukarela", "Komparador"};

    public static final String[] KELUAR_COLS = {"1201", "2101", "2102", "5101", "5102", "5103", "2301", "2302", "2303", "2304", "2305", "2306", "3201"};
    public static final String[] KELUAR_HEADERS = {"Kredit SP", "Sukarela", "Hutang P3", "Bunga NA", "BO & BU", "PPh", "D.Pengurus", "D.Karyawan", "D.Pendidikan", "D.Sosial", "D.Daerah", "Insentif", "Cadangan"};

    public byte[] exportPhuNeraca(int fy, PhuSnapshot phu, NeracaSnapshot neraca) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);

            // Sheet 1: PHU
            Sheet sPhu = wb.createSheet("PHU (Laba Rugi)");
            int r = 0;
            titleRow(sPhu, r++, "KOPERASI DANA HIDUP SEJAHTERA — PHU (LABA RUGI) TA " + fy, st);
            r++;
            headerRow(sPhu, r++, new String[]{"Kode", "Nama Akun", "Jumlah (Rp)"}, st);
            for (AccountLine l : phu.revenues()) {
                dataRow(sPhu, r++, l.code(), l.name(), l.balance().rupiah(), st);
            }
            totalRow(sPhu, r++, "Total Pendapatan", phu.totalPendapatan().rupiah(), 2, st);
            r++;
            for (AccountLine l : phu.expenses()) {
                dataRow(sPhu, r++, l.code(), l.name(), l.balance().rupiah(), st);
            }
            totalRow(sPhu, r++, "Total Beban", phu.totalBeban().rupiah(), 2, st);
            totalRow(sPhu, r, "SHU Tahun Berjalan", phu.shuBersih().rupiah(), 2, st);
            autoSize(sPhu, 3);

            // Sheet 2: Neraca
            Sheet sNer = wb.createSheet("Neraca");
            r = 0;
            titleRow(sNer, r++, "KOPERASI DANA HIDUP SEJAHTERA — NERACA TA " + fy, st);
            r++;
            headerRow(sNer, r++, new String[]{"Kode", "Nama Akun", "Saldo (Rp)"}, st);
            for (AccountLine l : neraca.assets()) {
                dataRow(sNer, r++, l.code(), l.name(), l.balance().rupiah(), st);
            }
            totalRow(sNer, r++, "TOTAL AKTIVA", neraca.totalAktiva().rupiah(), 2, st);
            r++;
            for (AccountLine l : neraca.liabilitiesAndReserves()) {
                dataRow(sNer, r++, l.code(), l.name(), l.balance().rupiah(), st);
            }
            for (AccountLine l : neraca.equities()) {
                dataRow(sNer, r++, l.code(), l.name(), l.balance().rupiah(), st);
            }
            totalRow(sNer, r++, "TOTAL PASIVA", neraca.totalPasiva().rupiah(), 2, st);
            totalRow(sNer, r, "SELISIH (AKTIVA - PASIVA)", neraca.selisih().rupiah(), 2, st);
            autoSize(sNer, 3);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel PHU & Neraca: " + e.getMessage());
        }
    }

    public byte[] exportTabelaris(int fy, Integer month, boolean isMasuk, List<TabelarisRow> rows) {
        String[] codes = isMasuk ? MASUK_COLS : KELUAR_COLS;
        String[] labels = isMasuk ? MASUK_HEADERS : KELUAR_HEADERS;
        String sheetName = isMasuk ? "Tabelaris Kas Masuk" : "Tabelaris Kas Keluar";

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet(sheetName);
            int r = 0;
            String period = month == null ? "TA " + fy : MONTHS_SHORT[month - 1] + " " + fy;
            titleRow(s, r++, sheetName.toUpperCase() + " — " + period, st);
            r++;

            String[] headers = new String[4 + labels.length];
            headers[0] = "No. Bukti";
            headers[1] = "Tanggal";
            headers[2] = "Uraian";
            headers[3] = isMasuk ? "Kas/Bank Masuk" : "Kas/Bank Keluar";
            System.arraycopy(labels, 0, headers, 4, labels.length);
            headerRow(s, r++, headers, st);

            long sumCash = 0L;
            long[] sumCols = new long[codes.length];
            for (TabelarisRow tr : rows) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(tr.voucherNo());
                row.createCell(1).setCellValue(tr.entryDate().toString());
                row.createCell(2).setCellValue(tr.description());
                numCell(row, 3, tr.cashAmount().rupiah(), st.money);
                sumCash += tr.cashAmount().rupiah();
                for (int i = 0; i < codes.length; i++) {
                    long val = tr.amountFor(codes[i]).rupiah();
                    numCell(row, 4 + i, val, st.money);
                    sumCols[i] += val;
                }
            }

            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(2);
            lbl.setCellValue("JUMLAH");
            lbl.setCellStyle(st.totalLabel);
            numCell(tot, 3, sumCash, st.totalMoney);
            for (int i = 0; i < codes.length; i++) {
                numCell(tot, 4 + i, sumCols[i], st.totalMoney);
            }
            autoSize(s, headers.length);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Tabelaris: " + e.getMessage());
        }
    }

    public byte[] exportNominatifSimpanan1771V(int fy, List<NominatifSimpananRow> rows) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Nominatif 1771-V");
            int r = 0;
            titleRow(s, r++, "DAFTAR NOMINATIF SIMPANAN ANGGOTA (LAMPIRAN 1771-V) — TA " + fy, st);
            r++;
            headerRow(s, r++, new String[]{"No. Urut", "No. Agt", "Nama Anggota", "Pokok", "Wajib", "SWK", "Sukarela", "CRPJAK/DAUK", "Total Simpanan"}, st);

            long sP = 0, sW = 0, sSwk = 0, sSkr = 0, sCrp = 0, sTot = 0;
            for (NominatifSimpananRow item : rows) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(item.noUrut());
                row.createCell(1).setCellValue(item.noAnggota());
                row.createCell(2).setCellValue(item.nama());
                numCell(row, 3, item.pokok().rupiah(), st.money);
                numCell(row, 4, item.wajib().rupiah(), st.money);
                numCell(row, 5, item.swk().rupiah(), st.money);
                numCell(row, 6, item.sukarela().rupiah(), st.money);
                numCell(row, 7, item.crpjak().rupiah(), st.money);
                numCell(row, 8, item.total().rupiah(), st.money);
                sP += item.pokok().rupiah();
                sW += item.wajib().rupiah();
                sSwk += item.swk().rupiah();
                sSkr += item.sukarela().rupiah();
                sCrp += item.crpjak().rupiah();
                sTot += item.total().rupiah();
            }
            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(2);
            lbl.setCellValue("JUMLAH TOTAL");
            lbl.setCellStyle(st.totalLabel);
            numCell(tot, 3, sP, st.totalMoney);
            numCell(tot, 4, sW, st.totalMoney);
            numCell(tot, 5, sSwk, st.totalMoney);
            numCell(tot, 6, sSkr, st.totalMoney);
            numCell(tot, 7, sCrp, st.totalMoney);
            numCell(tot, 8, sTot, st.totalMoney);
            autoSize(s, 9);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Nominatif Simpanan: " + e.getMessage());
        }
    }

    public byte[] exportNominatifUtang(int fy, List<NominatifUtangRow> rows) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Nominatif Utang");
            int r = 0;
            titleRow(s, r++, "DAFTAR NOMINATIF UTANG ANGGOTA — TA " + fy, st);
            r++;
            headerRow(s, r++, new String[]{"No. PK", "No. Agt", "Nama Peminjam", "Kategori", "Tgl Realisasi", "Tenor", "Pokok Awal", "Sisa Awal Thn", "Bayar Pokok", "Bayar Bunga", "Sisa Pokok", "Status"}, st);

            long sPokok = 0, sAwal = 0, sByrP = 0, sByrB = 0, sSisa = 0;
            for (NominatifUtangRow item : rows) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(item.noPk());
                row.createCell(1).setCellValue(item.noAnggota());
                row.createCell(2).setCellValue(item.nama());
                row.createCell(3).setCellValue(item.originCategory());
                row.createCell(4).setCellValue(item.tglRealisasi() == null ? "" : item.tglRealisasi().toString());
                row.createCell(5).setCellValue(item.tenorBulan() + "X");
                numCell(row, 6, item.pokokAwal().rupiah(), st.money);
                numCell(row, 7, item.sisaPokokAwalTahun().rupiah(), st.money);
                numCell(row, 8, item.bayarPokokTahunIni().rupiah(), st.money);
                numCell(row, 9, item.bayarBungaTahunIni().rupiah(), st.money);
                numCell(row, 10, item.sisaPokok().rupiah(), st.money);
                row.createCell(11).setCellValue(item.status());
                sPokok += item.pokokAwal().rupiah();
                sAwal += item.sisaPokokAwalTahun().rupiah();
                sByrP += item.bayarPokokTahunIni().rupiah();
                sByrB += item.bayarBungaTahunIni().rupiah();
                sSisa += item.sisaPokok().rupiah();
            }
            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(2);
            lbl.setCellValue("JUMLAH TOTAL");
            lbl.setCellStyle(st.totalLabel);
            numCell(tot, 6, sPokok, st.totalMoney);
            numCell(tot, 7, sAwal, st.totalMoney);
            numCell(tot, 8, sByrP, st.totalMoney);
            numCell(tot, 9, sByrB, st.totalMoney);
            numCell(tot, 10, sSisa, st.totalMoney);
            autoSize(s, 12);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Nominatif Utang: " + e.getMessage());
        }
    }

    public byte[] exportKontrolIuran12Bulan(int fy, List<KontrolIuranRow> rows) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Kontrol Iuran 12 Bln");
            int r = 0;
            titleRow(s, r++, "KONTROL IURAN WAJIB & APJAK 12 BULAN — TA " + fy, st);
            r++;
            String[] headers = new String[17];
            headers[0] = "No. Urut";
            headers[1] = "No. Agt";
            headers[2] = "Nama Anggota";
            System.arraycopy(MONTHS_SHORT, 0, headers, 3, 12);
            headers[15] = "Bln Lunas";
            headers[16] = "Total Setahun";
            headerRow(s, r++, headers, st);

            long[] sumM = new long[12];
            long sumAll = 0L;
            for (KontrolIuranRow item : rows) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(item.noUrut());
                row.createCell(1).setCellValue(item.noAnggota());
                row.createCell(2).setCellValue(item.nama());
                for (int m = 0; m < 12; m++) {
                    numCell(row, 3 + m, item.monthlyTotals()[m], st.money);
                    sumM[m] += item.monthlyTotals()[m];
                }
                row.createCell(15).setCellValue(item.paidMonthsCount());
                numCell(row, 16, item.totalSetahun().rupiah(), st.money);
                sumAll += item.totalSetahun().rupiah();
            }
            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(2);
            lbl.setCellValue("JUMLAH TOTAL");
            lbl.setCellStyle(st.totalLabel);
            for (int m = 0; m < 12; m++) {
                numCell(tot, 3 + m, sumM[m], st.totalMoney);
            }
            numCell(tot, 16, sumAll, st.totalMoney);
            autoSize(s, 17);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Kontrol Iuran: " + e.getMessage());
        }
    }

    private void titleRow(Sheet s, int rowIdx, String text, Styles st) {
        Row row = s.createRow(rowIdx);
        Cell c = row.createCell(0);
        c.setCellValue(text);
        c.setCellStyle(st.title);
    }

    private void headerRow(Sheet s, int rowIdx, String[] headers, Styles st) {
        Row row = s.createRow(rowIdx);
        for (int i = 0; i < headers.length; i++) {
            Cell c = row.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(st.header);
        }
    }

    private void dataRow(Sheet s, int rowIdx, String code, String name, long amount, Styles st) {
        Row row = s.createRow(rowIdx);
        row.createCell(0).setCellValue(code);
        row.createCell(1).setCellValue(name);
        numCell(row, 2, amount, st.money);
    }

    private void totalRow(Sheet s, int rowIdx, String label, long amount, int amountCol, Styles st) {
        Row row = s.createRow(rowIdx);
        Cell c = row.createCell(Math.max(0, amountCol - 1));
        c.setCellValue(label);
        c.setCellStyle(st.totalLabel);
        numCell(row, amountCol, amount, st.totalMoney);
    }

    private void numCell(Row row, int col, long value, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(value);
        c.setCellStyle(style);
    }

    private void autoSize(Sheet s, int cols) {
        for (int i = 0; i < cols; i++) {
            s.autoSizeColumn(i);
        }
    }

    private static final class Styles {
        final CellStyle title;
        final CellStyle header;
        final CellStyle money;
        final CellStyle totalLabel;
        final CellStyle totalMoney;

        Styles(Workbook wb) {
            DataFormat fmt = wb.createDataFormat();

            Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 12);
            title = wb.createCellStyle();
            title.setFont(titleFont);

            Font hdrFont = wb.createFont();
            hdrFont.setBold(true);
            hdrFont.setColor(IndexedColors.WHITE.getIndex());
            header = wb.createCellStyle();
            header.setFont(hdrFont);
            header.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setBorderBottom(BorderStyle.THIN);

            money = wb.createCellStyle();
            money.setDataFormat(fmt.getFormat("#,##0"));

            Font totFont = wb.createFont();
            totFont.setBold(true);
            totalLabel = wb.createCellStyle();
            totalLabel.setFont(totFont);
            totalLabel.setBorderTop(BorderStyle.THIN);

            totalMoney = wb.createCellStyle();
            totalMoney.setFont(totFont);
            totalMoney.setDataFormat(fmt.getFormat("#,##0"));
            totalMoney.setBorderTop(BorderStyle.THIN);
        }
    }
}
