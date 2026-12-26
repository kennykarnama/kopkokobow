package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.accounting.application.AccountingService.AccountLine;
import id.kopds.kopkokobow.accounting.application.AccountingService.NeracaSnapshot;
import id.kopds.kopkokobow.accounting.application.AccountingService.PhuSnapshot;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasReport;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamReport;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KontrolHutangRow;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.KontrolWajibRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.domain.NominatifSimpananRow;
import id.kopds.kopkokobow.reporting.domain.NominatifUtangRow;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow;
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
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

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

    public byte[] exportBuktiPenerimaanKas(BuktiPenerimaanKasReport report) {
        DateTimeFormatter dShort = DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH);
        DateTimeFormatter dLong = DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH);
        DateTimeFormatter dDash = DateTimeFormatter.ofPattern("dd-MM-yyyy");
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Bukti Penerimaan Kas");

            int r = 0;
            titleRow(s, r++, "BUKTI PENERIMAAN UANG KAS KOPERASI DANA HIDUP SEJAHTERA", st);
            Row meta = s.createRow(r++);
            meta.createCell(0).setCellValue("No: " + (report.noBukti() == null ? "" : report.noBukti()));
            meta.createCell(9).setCellValue("Tgl Pembayaran: " + (report.tglPembayaran() == null ? "-" : report.tglPembayaran().format(dDash))
                    + "  |  Tgl Pembukuan: " + (report.tglPembukuan() == null ? "-" : report.tglPembukuan().format(dDash)));
            r++;

            int h1 = r++;
            int h2 = r++;
            int h3 = r++;
            Row row1 = s.createRow(h1);
            Row row2 = s.createRow(h2);
            Row row3 = s.createRow(h3);
            String[] g1 = {"No", "", "Nama", "Pokok Pinjaman", "Tanggal Realisasi", "Jangka waktu", "Bayar Simpanan", "", "", "Bayar Angsuran", "", "Jumlah Pembayaran", "Bayar Angs yg ke:", "Sisa Angs.Pok (4-10)", "Sisa Angs yg ke"};
            String[] g2 = {"Urt", "Aggt", "", "(Rp)", "", "Pinjm", "Pokok (Rp)", "Wajib (Rp)", "A.P.J. A. K (Rp)", "Pokok (Rp)", "Bunga (Rp)", "7+8+9+10+11 (Rp)", "", "(Rp)", "6-13"};
            for (int c = 0; c < 15; c++) {
                Cell c1 = row1.createCell(c); c1.setCellValue(g1[c]); c1.setCellStyle(st.header);
                Cell c2 = row2.createCell(c); c2.setCellValue(g2[c]); c2.setCellStyle(st.header);
                Cell c3 = row3.createCell(c); c3.setCellValue(c + 1); c3.setCellStyle(st.header);
            }
            s.addMergedRegion(new CellRangeAddress(h1, h1, 0, 1));
            s.addMergedRegion(new CellRangeAddress(h1, h2, 2, 2));
            s.addMergedRegion(new CellRangeAddress(h1, h2, 4, 4));
            s.addMergedRegion(new CellRangeAddress(h1, h1, 6, 8));
            s.addMergedRegion(new CellRangeAddress(h1, h1, 9, 10));
            s.addMergedRegion(new CellRangeAddress(h1, h2, 12, 12));

            long[] sums = new long[8];
            for (BuktiPenerimaanKasRow item : report.rows()) {
                Row dr = s.createRow(r++);
                long c4 = item.hasLoan() ? item.pokokPinjaman().rupiah() : 0L;
                long c7 = report.blankFormMode() ? 0L : item.bayarPokokSimpanan().rupiah();
                long c8 = report.blankFormMode() ? 0L : item.bayarWajib().rupiah();
                long c9 = report.blankFormMode() ? 0L : item.bayarApjak().rupiah();
                long c10 = report.blankFormMode() ? 0L : item.bayarAngsuranPokok().rupiah();
                long c11 = report.blankFormMode() ? 0L : item.bayarAngsuranBunga().rupiah();
                long c12 = c7 + c8 + c9 + c10 + c11;
                long c14 = item.hasLoan() ? item.sisaPokokPinjaman().rupiah() : 0L;

                sums[0] += c4; sums[1] += c7; sums[2] += c8; sums[3] += c9;
                sums[4] += c10; sums[5] += c11; sums[6] += c12; sums[7] += c14;

                if (item.noUrut() != null) dr.createCell(0).setCellValue(String.format("%02d", item.noUrut()));
                if (item.noAnggota() != null) dr.createCell(1).setCellValue(String.format("%02d", item.noAnggota()));
                dr.createCell(2).setCellValue(item.nama());
                if (c4 > 0) numCell(dr, 3, c4, st.money);
                if (item.hasLoan() && item.tglRealisasi() != null) dr.createCell(4).setCellValue(item.tglRealisasi().format(dShort));
                if (item.hasLoan() && item.jangkaWaktuBulan() != null) dr.createCell(5).setCellValue(item.jangkaWaktuBulan() + " X");
                if (c7 > 0) numCell(dr, 6, c7, st.money);
                if (c8 > 0) numCell(dr, 7, c8, st.money);
                if (c9 > 0) numCell(dr, 8, c9, st.money);
                if (c10 > 0) numCell(dr, 9, c10, st.money);
                if (c11 > 0) numCell(dr, 10, c11, st.money);
                if (c12 > 0) numCell(dr, 11, c12, st.money);
                if (item.hasLoan() && !report.blankFormMode()) {
                    dr.createCell(12).setCellValue(item.bayarAngsKe() != null && item.bayarAngsKe() > 0 ? item.bayarAngsKe() + " X" : "-");
                }
                if (item.hasLoan()) numCell(dr, 13, c14, st.money);
                if (item.hasLoan() && !report.blankFormMode() && item.sisaAngsKe() != null) {
                    dr.createCell(14).setCellValue(item.sisaAngsKe() + " X");
                }
            }

            Row tr = s.createRow(r++);
            Cell tl = tr.createCell(2);
            tl.setCellValue("Jumlah semuanya");
            tl.setCellStyle(st.totalLabel);
            numCell(tr, 3, sums[0], st.totalMoney);
            if (!report.blankFormMode()) {
                for (int i = 1; i <= 6; i++) numCell(tr, 5 + i, sums[i], st.totalMoney);
            }
            numCell(tr, 13, sums[7], st.totalMoney);

            r++;
            for (BuktiPenerimaanKasRow item : report.rows()) {
                if (item.hasLoan() && item.pinjamanSementara()) {
                    String aggt = item.noAnggota() == null ? "-" : String.format("%02d", item.noAnggota());
                    String tStart = item.tglRealisasi() == null ? "-" : item.tglRealisasi().format(dLong);
                    String tEnd = (item.tglRealisasi() == null || item.jangkaWaktuBulan() == null)
                            ? "-" : item.tglRealisasi().plusMonths(item.jangkaWaktuBulan()).format(dLong);
                    int tenor = item.jangkaWaktuBulan() == null ? 0 : item.jangkaWaktuBulan();
                    s.createRow(r++).createCell(0).setCellValue(
                            "NB. NOMOR ANGGOTA " + aggt + " PINJAMAN SEMENTARA DARI TGL " + tStart + " S/D TGL " + tEnd + " (" + tenor + " BULAN)"
                    );
                }
            }
            if (report.catatanTambahan() != null && !report.catatanTambahan().isBlank()) {
                s.createRow(r).createCell(0).setCellValue("NB. " + report.catatanTambahan().trim());
            }

            autoSize(s, 15);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Bukti Penerimaan Kas: " + e.getMessage());
        }
    }

    public byte[] exportDaftarPeminjam(DaftarPeminjamReport report) {
        DateTimeFormatter dDash = DateTimeFormatter.ofPattern("dd-MM-yyyy");
        String[] monthsUpper = {"", "JANUARI", "FEBRUARI", "MARET", "APRIL", "MEI", "JUNI", "JULI", "AGUSTUS", "SEPTEMBER", "OKTOBER", "NOVEMBER", "DESEMBER"};
        String[] monthsTitle = {"", "Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember"};
        String monthUpper = (report.month() >= 1 && report.month() <= 12) ? monthsUpper[report.month()] : String.valueOf(report.month());

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Daftar Peminjam");

            int r = 0;
            titleRow(s, r++, "DAFTAR PINJAMAN UANG ANGGOTA KOPERASI DANA HIDUP SEJAHTERA", st);
            s.createRow(r++).createCell(0).setCellValue("Bulan: " + monthUpper + " " + report.fiscalYear());
            r++;

            int h1 = r++;
            int h2 = r++;
            int h3 = r++;
            Row row1 = s.createRow(h1);
            Row row2 = s.createRow(h2);
            Row row3 = s.createRow(h3);
            String[] g1 = {"No", "", "Nama Peminjam", "Pokok Pinjaman", "Bulan realisasi tanggal", "Jangka Waktu (kali)", "Potongan Pinjaman Uang / membeli barang", "", "", "Jumlah persentase (%)", "Jumlah uang 7+8+9"};
            String[] g2 = {"Urt", "Aggt", "", "(Rp)", "", "", "ADM Pinj (1%)", "SWK (1%)", "Asuransi Perlind P.U.K (1-6%)", "7+8+9", "(Rp)"};
            for (int c = 0; c < 11; c++) {
                Cell c1 = row1.createCell(c); c1.setCellValue(g1[c]); c1.setCellStyle(st.header);
                Cell c2 = row2.createCell(c); c2.setCellValue(g2[c]); c2.setCellStyle(st.header);
                Cell c3 = row3.createCell(c); c3.setCellValue(c + 1); c3.setCellStyle(st.header);
            }
            s.addMergedRegion(new CellRangeAddress(h1, h1, 0, 1));
            s.addMergedRegion(new CellRangeAddress(h1, h2, 2, 2));
            s.addMergedRegion(new CellRangeAddress(h1, h2, 4, 4));
            s.addMergedRegion(new CellRangeAddress(h1, h2, 5, 5));
            s.addMergedRegion(new CellRangeAddress(h1, h1, 6, 8));

            long sPokok = 0, sAdm = 0, sSwk = 0, sAsuransi = 0, sTotal = 0;
            for (DaftarPeminjamRow item : report.rows()) {
                Row dr = s.createRow(r++);
                dr.createCell(0).setCellValue(item.noUrut());
                if (!report.blankFormMode()) {
                    dr.createCell(1).setCellValue(item.noAnggota());
                    dr.createCell(2).setCellValue(item.namaPeminjam());
                    numCell(dr, 3, item.pokokPinjaman().rupiah(), st.money);
                    if (item.tglRealisasi() != null) dr.createCell(4).setCellValue(item.tglRealisasi().format(dDash));
                    dr.createCell(5).setCellValue(item.tenorBulan() + " x");
                    if (item.potonganAdm().isPositive()) numCell(dr, 6, item.potonganAdm().rupiah(), st.money); else dr.createCell(6).setCellValue("-");
                    if (item.potonganSwk().isPositive()) numCell(dr, 7, item.potonganSwk().rupiah(), st.money); else dr.createCell(7).setCellValue("-");
                    if (item.potonganAsuransi().isPositive()) numCell(dr, 8, item.potonganAsuransi().rupiah(), st.money); else dr.createCell(8).setCellValue("-");
                    dr.createCell(9).setCellValue(item.formattedPersen());
                    if (item.jumlahPotongan().isPositive()) numCell(dr, 10, item.jumlahPotongan().rupiah(), st.money); else dr.createCell(10).setCellValue("-");

                    sPokok += item.pokokPinjaman().rupiah();
                    sAdm += item.potonganAdm().rupiah();
                    sSwk += item.potonganSwk().rupiah();
                    sAsuransi += item.potonganAsuransi().rupiah();
                    sTotal += item.jumlahPotongan().rupiah();
                }
            }

            Row tr = s.createRow(r++);
            Cell tl = tr.createCell(2);
            tl.setCellValue("Jumlah");
            tl.setCellStyle(st.totalLabel);
            if (!report.blankFormMode()) {
                numCell(tr, 3, sPokok, st.totalMoney);
                numCell(tr, 6, sAdm, st.totalMoney);
                numCell(tr, 7, sSwk, st.totalMoney);
                numCell(tr, 8, sAsuransi, st.totalMoney);
                numCell(tr, 10, sTotal, st.totalMoney);
            }

            r += 2;
            String city = (report.kotaTtd() == null || report.kotaTtd().isBlank()) ? "Sumbawa Besar" : report.kotaTtd().trim();
            java.time.LocalDate sigDate = report.tglTtd() == null ? java.time.LocalDate.of(report.fiscalYear(), report.month(), 2) : report.tglTtd();
            s.createRow(r++).createCell(8).setCellValue(city + ", " + String.format("%02d %s %d", sigDate.getDayOfMonth(), monthsTitle[sigDate.getMonthValue()], sigDate.getYear()));
            s.createRow(r++).createCell(8).setCellValue("Bendahara");
            r += 2;
            s.createRow(r).createCell(8).setCellValue(report.namaBendahara() == null || report.namaBendahara().isBlank() ? "I Dewa Putu Ariyoga" : report.namaBendahara().trim());

            autoSize(s, 11);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Daftar Peminjam: " + e.getMessage());
        }
    }

    public byte[] exportKontrolWajib(int fy, int refMonth, List<KontrolWajibRow> rows) {
        int safeRef = Math.max(1, Math.min(12, refMonth));
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Kontrol Simpanan Wajib");
            int r = 0;
            titleRow(s, r++, "KONTROL SIMPANAN WAJIB 12 BULAN — TA " + fy + " (s/d " + MONTHS_SHORT[safeRef - 1] + ")", st);
            r++;
            String[] headers = new String[21];
            headers[0] = "No. Urut";
            headers[1] = "No. Agt";
            headers[2] = "Nama Anggota";
            headers[3] = "No. HP";
            headers[4] = "Status";
            System.arraycopy(MONTHS_SHORT, 0, headers, 5, 12);
            headers[17] = "Bln Lunas";
            headers[18] = "Bln Tunggak";
            headers[19] = "Total Wajib";
            headers[20] = "Est. Tunggakan";
            headerRow(s, r++, headers, st);

            long[] sumM = new long[12];
            long sumWajib = 0L;
            long sumEstTgk = 0L;
            for (KontrolWajibRow item : rows) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(item.noUrut());
                row.createCell(1).setCellValue(item.noAnggota());
                row.createCell(2).setCellValue(item.nama());
                row.createCell(3).setCellValue(item.noHp() == null ? "" : item.noHp());
                Cell stCell = row.createCell(4);
                if (item.unpaidMonthsCount() > 0) {
                    stCell.setCellValue("BELUM (" + item.unpaidMonthsCount() + " bln)");
                    stCell.setCellStyle(st.unpaidCell);
                } else {
                    stCell.setCellValue("LUNAS");
                    stCell.setCellStyle(st.paidCell);
                }
                for (int m = 0; m < 12; m++) {
                    MonthPayStatus ms = item.monthStatuses()[m];
                    Cell c = row.createCell(5 + m);
                    if (ms == MonthPayStatus.UNPAID) {
                        c.setCellValue("X");
                        c.setCellStyle(st.unpaidCell);
                    } else if (ms == MonthPayStatus.PAID) {
                        c.setCellValue(item.wajibPerMonth()[m]);
                        c.setCellStyle(st.money);
                        sumM[m] += item.wajibPerMonth()[m];
                    } else {
                        c.setCellValue("-");
                    }
                }
                row.createCell(17).setCellValue(item.paidMonthsCount());
                row.createCell(18).setCellValue(item.unpaidMonthsCount());
                numCell(row, 19, item.totalWajibSetahun().rupiah(), st.money);
                numCell(row, 20, item.estimasiTunggakan().rupiah(), st.money);
                sumWajib += item.totalWajibSetahun().rupiah();
                sumEstTgk += item.estimasiTunggakan().rupiah();
            }

            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(2);
            lbl.setCellValue("JUMLAH TOTAL");
            lbl.setCellStyle(st.totalLabel);
            for (int m = 0; m < 12; m++) {
                numCell(tot, 5 + m, sumM[m], st.totalMoney);
            }
            numCell(tot, 19, sumWajib, st.totalMoney);
            numCell(tot, 20, sumEstTgk, st.totalMoney);
            autoSize(s, 21);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Kontrol Wajib: " + e.getMessage());
        }
    }

    public byte[] exportKontrolHutang(int fy, int refMonth, List<KontrolHutangRow> rows) {
        int safeRef = Math.max(1, Math.min(12, refMonth));
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Kontrol Hutang Pinjaman");
            int r = 0;
            titleRow(s, r++, "KONTROL HUTANG / ANGSURAN PINJAMAN 12 BULAN — TA " + fy + " (s/d " + MONTHS_SHORT[safeRef - 1] + ")", st);
            r++;
            String[] headers = new String[23];
            headers[0] = "No. Agt";
            headers[1] = "No. PK";
            headers[2] = "Nama Peminjam";
            headers[3] = "No. HP";
            headers[4] = "Jenis";
            headers[5] = "Tenor";
            headers[6] = "Sisa Pokok";
            headers[7] = "Status";
            System.arraycopy(MONTHS_SHORT, 0, headers, 8, 12);
            headers[20] = "Bln Bayar";
            headers[21] = "Bln Tunggak";
            headers[22] = "Total Bayar";
            headerRow(s, r++, headers, st);

            long sumSisa = 0L;
            long[] sumM = new long[12];
            long sumTotal = 0L;
            for (KontrolHutangRow item : rows) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(item.noAnggota());
                row.createCell(1).setCellValue(item.noPk());
                row.createCell(2).setCellValue(item.nama());
                row.createCell(3).setCellValue(item.noHp() == null ? "" : item.noHp());
                row.createCell(4).setCellValue("JANGKA_PENDEK".equals(item.loanType()) ? "Sementara" : "Reguler");
                row.createCell(5).setCellValue(item.tenorBulan() + "X");
                numCell(row, 6, item.sisaPokok().rupiah(), st.money);
                sumSisa += item.sisaPokok().rupiah();

                Cell stCell = row.createCell(7);
                if (item.pastMaturity()) {
                    stCell.setCellValue("JATUH TEMPO");
                    stCell.setCellStyle(st.warnCell);
                } else if (item.unpaidMonthsCount() > 0) {
                    stCell.setCellValue("BELUM (" + item.unpaidMonthsCount() + " bln)");
                    stCell.setCellStyle(st.unpaidCell);
                } else {
                    stCell.setCellValue("LUNAS".equals(item.loanStatus()) ? "LUNAS" : "LANCAR");
                    stCell.setCellStyle(st.paidCell);
                }

                for (int m = 0; m < 12; m++) {
                    MonthPayStatus ms = item.monthStatuses()[m];
                    Cell c = row.createCell(8 + m);
                    if (ms == MonthPayStatus.UNPAID) {
                        c.setCellValue("X");
                        c.setCellStyle(st.unpaidCell);
                    } else if (ms == MonthPayStatus.PAID) {
                        c.setCellValue(item.totalPerMonth()[m]);
                        c.setCellStyle(st.money);
                        sumM[m] += item.totalPerMonth()[m];
                    } else if (ms == MonthPayStatus.SETTLED) {
                        c.setCellValue("Lunas");
                    } else {
                        c.setCellValue("-");
                    }
                }
                row.createCell(20).setCellValue(item.paidMonthsCount());
                row.createCell(21).setCellValue(item.unpaidMonthsCount());
                numCell(row, 22, item.totalBayarSetahun().rupiah(), st.money);
                sumTotal += item.totalBayarSetahun().rupiah();
            }

            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(2);
            lbl.setCellValue("JUMLAH TOTAL");
            lbl.setCellStyle(st.totalLabel);
            numCell(tot, 6, sumSisa, st.totalMoney);
            for (int m = 0; m < 12; m++) {
                numCell(tot, 8 + m, sumM[m], st.totalMoney);
            }
            numCell(tot, 22, sumTotal, st.totalMoney);
            autoSize(s, 23);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Kontrol Hutang: " + e.getMessage());
        }
    }

    public byte[] exportTransactionMonitor(int fy, String filterDesc, List<TransactionMonitorRow> rows) {
        DateTimeFormatter dFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Monitor Transaksi");
            int r = 0;
            titleRow(s, r++, "MONITOR TRANSAKSI KOPERASI DHS — TA " + fy + (filterDesc == null || filterDesc.isBlank() ? "" : " (" + filterDesc + ")"), st);
            r++;
            headerRow(s, r++, new String[]{"Tanggal", "No. Bukti", "Jenis", "Anggota", "Uraian", "Petugas", "Nominal (Rp)", "Status"}, st);

            long sumPosted = 0L;
            for (TransactionMonitorRow item : rows) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(item.entryDate() == null ? "-" : item.entryDate().format(dFmt));
                row.createCell(1).setCellValue(item.voucherNo());
                row.createCell(2).setCellValue(ReportingQueryService.friendlyJournalType(item.journalType()));
                row.createCell(3).setCellValue(item.memberSummary());
                row.createCell(4).setCellValue(item.description());
                row.createCell(5).setCellValue(item.createdBy());
                numCell(row, 6, item.totalNominal().rupiah(), st.money);
                Cell stCell = row.createCell(7);
                if ("REVERSED".equals(item.status())) {
                    stCell.setCellValue("BATAL");
                    stCell.setCellStyle(st.unpaidCell);
                } else {
                    stCell.setCellValue("POSTED");
                    stCell.setCellStyle(st.paidCell);
                    sumPosted += item.totalNominal().rupiah();
                }
            }
            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(4);
            lbl.setCellValue("TOTAL TRANSAKSI AKTIF (POSTED)");
            lbl.setCellStyle(st.totalLabel);
            numCell(tot, 6, sumPosted, st.totalMoney);
            autoSize(s, 8);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Monitor Transaksi: " + e.getMessage());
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
        final CellStyle unpaidCell;
        final CellStyle warnCell;
        final CellStyle paidCell;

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

            Font unpaidFont = wb.createFont();
            unpaidFont.setBold(true);
            unpaidFont.setColor(IndexedColors.DARK_RED.getIndex());
            unpaidCell = wb.createCellStyle();
            unpaidCell.setFont(unpaidFont);
            unpaidCell.setFillForegroundColor(IndexedColors.ROSE.getIndex());
            unpaidCell.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            unpaidCell.setBorderBottom(BorderStyle.THIN);
            unpaidCell.setBorderTop(BorderStyle.THIN);
            unpaidCell.setBorderLeft(BorderStyle.THIN);
            unpaidCell.setBorderRight(BorderStyle.THIN);

            Font warnFont = wb.createFont();
            warnFont.setBold(true);
            warnFont.setColor(IndexedColors.BROWN.getIndex());
            warnCell = wb.createCellStyle();
            warnCell.setFont(warnFont);
            warnCell.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
            warnCell.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            warnCell.setBorderBottom(BorderStyle.THIN);
            warnCell.setBorderTop(BorderStyle.THIN);
            warnCell.setBorderLeft(BorderStyle.THIN);
            warnCell.setBorderRight(BorderStyle.THIN);

            Font paidFont = wb.createFont();
            paidFont.setBold(true);
            paidFont.setColor(IndexedColors.DARK_GREEN.getIndex());
            paidCell = wb.createCellStyle();
            paidCell.setFont(paidFont);
            paidCell.setFillForegroundColor(IndexedColors.LIGHT_GREEN.getIndex());
            paidCell.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
    }
}
