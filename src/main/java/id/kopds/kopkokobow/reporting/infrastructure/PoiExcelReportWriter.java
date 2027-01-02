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
import id.kopds.kopkokobow.reporting.domain.LaporanPosisiKeuanganSnapshot;
import id.kopds.kopkokobow.reporting.domain.LaporanPosisiKeuanganSnapshot.LpkRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.domain.NeracaLajurReport;
import id.kopds.kopkokobow.reporting.domain.NeracaLajurReport.NeracaLajurRow;
import id.kopds.kopkokobow.reporting.domain.NominatifKomparadorRow;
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
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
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
    private static final String[] MONTHS_FULL = {
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final DateTimeFormatter TAB_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public static final String[] MASUK_COLS = {
            "1102", "1201", "4101", "3101", "3102", "2201", "3103", "4102", "2202", "2102", "2101", "2103"
    };
    public static final String[] MASUK_HEADERS = {
            "Bank", "Piutang SP", "Pendapatan Jasa SP", "Simpanan Pokok", "Simpanan Wajib",
            "APJAK", "SWK", "Pendapatan Adm. SP", "CRPPU", "Pinjaman Pihak Ketiga", "Simpanan Sukarela", "Pajak PPh"
    };

    public static final String[] KELUAR_COLS = {
            "1102", "1201", "3101", "3102", "2201", "3103", "2101",
            "5101", "2202", "2102", "5102", "2306", "2301", "2302", "2303", "2304", "2305", "3201", "5103", "2103"
    };
    public static final String[] KELUAR_HEADERS = {
            "Bank", "Kredit SP", "Simpanan Pokok", "Simpanan Wajib", "APJAK", "SWK", "Simpanan Sukarela",
            "Bunga Pinj. Non Anggota", "Cad Resiko", "Hutang Pihak ke 3", "BO & BU", "Sisa Penyisihan Insentif P & BP",
            "Dana Pengurus", "Dana Karyawan", "Dana Pendidikan", "Dana Sosial", "Dana Pemb. Daerah Kerja",
            "Dana Cadangan", "PPH Final", "Hutang PPh"
    };

    public byte[] exportPhuNeraca(int fy, PhuSnapshot phu, NeracaSnapshot neraca) {
        return exportPhuNeraca(fy, phu, neraca, null);
    }

    public byte[] exportPhuNeraca(int fy, PhuSnapshot phu, NeracaSnapshot neraca, LaporanPosisiKeuanganSnapshot lpk) {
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

            // Sheet 2: Neraca (official 8-column side-by-side comparative LPK when provided)
            Sheet sNer = wb.createSheet("Neraca");
            r = 0;
            if (lpk != null) {
                titleRow(sNer, r++, "Laporan Posisi Keuangan Koperasi Dana Hidup Sejahtera Tahun Buku " + fy, st);
                sNer.addMergedRegion(new CellRangeAddress(0, 0, 0, 7));
                r++;
                headerRow(sNer, r++, new String[]{
                        "No", "Aktiva", lpk.currentLabel(), lpk.priorLabel(),
                        "No", "Pasiva", lpk.currentLabel(), lpk.priorLabel()
                }, st);

                List<LpkRow> aktRows = lpk.aktivaRows();
                List<LpkRow> pasRows = lpk.pasivaRows();
                int maxRows = Math.max(aktRows.size(), pasRows.size());
                for (int i = 0; i < maxRows; i++) {
                    Row row = sNer.createRow(r++);
                    writeLpkHalfExcel(row, 0, i < aktRows.size() ? aktRows.get(i) : null, st);
                    writeLpkHalfExcel(row, 4, i < pasRows.size() ? pasRows.get(i) : null, st);
                }

                Row totRow = sNer.createRow(r++);
                int totExcelRow = r;
                Cell aTotLbl = totRow.createCell(1); aTotLbl.setCellValue("Jumlah Total Aktiva"); aTotLbl.setCellStyle(st.totalLabel);
                numCell(totRow, 2, lpk.totalAktiva().rupiah(), st.totalMoney);
                numCell(totRow, 3, lpk.priorTotalAktiva().rupiah(), st.totalMoney);
                Cell pTotLbl = totRow.createCell(5); pTotLbl.setCellValue("Jumlah Total Pasiva"); pTotLbl.setCellStyle(st.totalLabel);
                numCell(totRow, 6, lpk.totalPasiva().rupiah(), st.totalMoney);
                numCell(totRow, 7, lpk.priorTotalPasiva().rupiah(), st.totalMoney);

                Row memoRow = sNer.createRow(r++);
                int memoExcelRow = r;
                memoRow.createCell(1).setCellValue("Nilai Penyusutan Barang");
                numCell(memoRow, 2, lpk.nilaiPenyusutanMemo().rupiah(), st.money);
                numCell(memoRow, 3, lpk.nilaiPenyusutanMemo().rupiah(), st.money);
                memoRow.createCell(5).setCellValue("Nilai Penyusutan Barang");
                numCell(memoRow, 6, lpk.nilaiPenyusutanMemo().rupiah(), st.money);
                numCell(memoRow, 7, lpk.nilaiPenyusutanMemo().rupiah(), st.money);

                Row grRow = sNer.createRow(r);
                Cell aGrLbl = grRow.createCell(1); aGrLbl.setCellValue("Jumlah"); aGrLbl.setCellStyle(st.totalLabel);
                formulaCell(grRow, 2, "C" + totExcelRow + "+C" + memoExcelRow, st.totalMoney);
                formulaCell(grRow, 3, "D" + totExcelRow + "+D" + memoExcelRow, st.totalMoney);
                Cell pGrLbl = grRow.createCell(5); pGrLbl.setCellValue("Jumlah"); pGrLbl.setCellStyle(st.totalLabel);
                formulaCell(grRow, 6, "G" + totExcelRow + "+G" + memoExcelRow, st.totalMoney);
                formulaCell(grRow, 7, "H" + totExcelRow + "+H" + memoExcelRow, st.totalMoney);
                autoSize(sNer, 8);
            } else {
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
            }

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel PHU & Neraca: " + e.getMessage());
        }
    }

    private void writeLpkHalfExcel(Row row, int startCol, LpkRow item, Styles st) {
        if (item == null) return;
        Cell cNo = row.createCell(startCol);
        Cell cLbl = row.createCell(startCol + 1);
        cNo.setCellValue(item.no() == null ? "" : item.no());
        cLbl.setCellValue(item.label());
        if (item.isHeader()) {
            cNo.setCellStyle(st.groupHeaderCenter);
            cLbl.setCellStyle(st.groupHeader);
        } else if (item.isSubtotal()) {
            cLbl.setCellStyle(st.totalLabel);
            numCell(row, startCol + 2, item.currentYear().rupiah(), st.totalMoney);
            numCell(row, startCol + 3, item.priorYear().rupiah(), st.totalMoney);
        } else if (item.isMemo()) {
            cLbl.setCellStyle(st.subHeaderItalic);
        } else {
            numCell(row, startCol + 2, item.currentYear().rupiah(), st.money);
            numCell(row, startCol + 3, item.priorYear().rupiah(), st.money);
        }
    }

    public byte[] exportNeracaLajur(NeracaLajurReport report) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Neraca Lajur");
            int r = 0;
            titleRow(s, r++, "NERACA LAJUR KOPERASI DANA HIDUP SEJAHTERA — TA " + report.fiscalYear(), st);
            s.addMergedRegion(new CellRangeAddress(0, 0, 0, 18));
            Row h1 = s.createRow(r++);
            Row h2 = s.createRow(r++);
            for (int c = 0; c < 19; c++) {
                h1.createCell(c).setCellStyle(st.headerCenter);
                h2.createCell(c).setCellStyle(st.headerCenter);
            }
            h1.getCell(0).setCellValue("No");
            h1.getCell(1).setCellValue("Kode");
            h1.getCell(2).setCellValue("Nama Perkiraan");
            s.addMergedRegion(new CellRangeAddress(h1.getRowNum(), h2.getRowNum(), 0, 0));
            s.addMergedRegion(new CellRangeAddress(h1.getRowNum(), h2.getRowNum(), 1, 1));
            s.addMergedRegion(new CellRangeAddress(h1.getRowNum(), h2.getRowNum(), 2, 2));
            String[] groups = {"N. Tahun Lalu", "N. Mutasi", "N. Percobaan", "N. Sisa", "N. Penyesuaian", "N. Stlh Disesuaikan", "N. Rugi / Laba", "N. Akhir"};
            for (int g = 0; g < groups.length; g++) {
                int col = 3 + g * 2;
                h1.getCell(col).setCellValue(groups[g]);
                s.addMergedRegion(new CellRangeAddress(h1.getRowNum(), h1.getRowNum(), col, col + 1));
                h2.getCell(col).setCellValue("D");
                h2.getCell(col + 1).setCellValue("K");
            }

            int firstDataRow = r + 1;
            for (NeracaLajurRow item : report.rows()) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(item.no());
                row.createCell(1).setCellValue(item.accountCode());
                row.createCell(2).setCellValue(item.accountName());
                long[] vals = {
                        item.laluD().rupiah(), item.laluK().rupiah(),
                        item.mutasiD().rupiah(), item.mutasiK().rupiah(),
                        item.percobaanD().rupiah(), item.percobaanK().rupiah(),
                        item.sisaD().rupiah(), item.sisaK().rupiah(),
                        item.penyesuaianD().rupiah(), item.penyesuaianK().rupiah(),
                        item.disesuaikanD().rupiah(), item.disesuaikanK().rupiah(),
                        item.rugiLabaD().rupiah(), item.rugiLabaK().rupiah(),
                        item.akhirD().rupiah(), item.akhirK().rupiah()
                };
                for (int i = 0; i < vals.length; i++) {
                    if (vals[i] != 0L) numCell(row, 3 + i, vals[i], st.money);
                }
            }
            int lastDataRow = r;
            Row subRow = s.createRow(r++);
            int subExcelRow = r;
            Cell subLbl = subRow.createCell(2); subLbl.setCellValue("Jumlah"); subLbl.setCellStyle(st.totalLabel);
            for (int c = 3; c < 19; c++) {
                String col = CellReference.convertNumToColString(c);
                formulaCell(subRow, c, "SUM(" + col + firstDataRow + ":" + col + lastDataRow + ")", st.totalMoney);
            }
            Row shuRow = s.createRow(r++);
            int shuExcelRow = r;
            Cell shuLbl = shuRow.createCell(2); shuLbl.setCellValue("SHU Bersih TA " + report.fiscalYear()); shuLbl.setCellStyle(st.totalLabel);
            long shu = report.shuBersih().rupiah();
            if (shu >= 0L) {
                numCell(shuRow, 15, shu, st.money);
                numCell(shuRow, 18, shu, st.money);
            } else {
                numCell(shuRow, 16, -shu, st.money);
                numCell(shuRow, 17, -shu, st.money);
            }
            Row grRow = s.createRow(r);
            Cell grLbl = grRow.createCell(2); grLbl.setCellValue("JUMLAH TOTAL"); grLbl.setCellStyle(st.totalLabel);
            for (int c = 3; c < 19; c++) {
                String col = CellReference.convertNumToColString(c);
                if (c >= 15) {
                    formulaCell(grRow, c, col + subExcelRow + "+" + col + shuExcelRow, st.totalMoney);
                } else {
                    formulaCell(grRow, c, col + subExcelRow, st.totalMoney);
                }
            }
            autoSize(s, 19);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Neraca Lajur: " + e.getMessage());
        }
    }

    public byte[] exportNominatifKomparador(int fy, List<NominatifKomparadorRow> rows) {
        DateTimeFormatter df = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Nominatif Pihak III");
            int r = 0;
            titleRow(s, r++, "DAFTAR NOMINATIF HUTANG PIHAK III (KOMPARADOR) — TA " + fy, st);
            s.addMergedRegion(new CellRangeAddress(0, 0, 0, 12));
            r++;
            headerRow(s, r++, new String[]{
                    "No", "Kode Tranche", "Nama Pemodal", "Jenis", "Tgl Mulai", "Tenor",
                    "Pokok Awal", "Sisa Des " + (fy - 1), "Byr Pokok " + fy, "Byr Bunga " + fy,
                    "Angs. Ke", "Sisa Des " + fy, "Status"
            }, st);

            List<NominatifKomparadorRow> co = rows.stream().filter(NominatifKomparadorRow::carryover).toList();
            List<NominatifKomparadorRow> nw = rows.stream().filter(item -> !item.carryover()).toList();
            long[] coSum = new long[5];
            long[] nwSum = new long[5];

            if (!co.isEmpty()) {
                Row hdr = s.createRow(r++);
                Cell hc = hdr.createCell(0);
                hc.setCellValue("I. Pinjaman Carryover (sebelum TA " + fy + ")");
                hc.setCellStyle(st.sectionHeader);
                s.addMergedRegion(new CellRangeAddress(hdr.getRowNum(), hdr.getRowNum(), 0, 12));
                for (NominatifKomparadorRow item : co) {
                    writeKomparadorExcelRow(s.createRow(r++), item, df, st, coSum);
                }
                writeKomparadorTotalRow(s.createRow(r++), "Subtotal Carryover", coSum, st);
            }
            if (!nw.isEmpty()) {
                Row hdr = s.createRow(r++);
                Cell hc = hdr.createCell(0);
                hc.setCellValue("II. Pinjaman Baru (TA " + fy + ")");
                hc.setCellStyle(st.sectionHeader);
                s.addMergedRegion(new CellRangeAddress(hdr.getRowNum(), hdr.getRowNum(), 0, 12));
                for (NominatifKomparadorRow item : nw) {
                    writeKomparadorExcelRow(s.createRow(r++), item, df, st, nwSum);
                }
                writeKomparadorTotalRow(s.createRow(r++), "Subtotal Baru TA " + fy, nwSum, st);
            }
            long[] grand = new long[5];
            for (int i = 0; i < 5; i++) grand[i] = coSum[i] + nwSum[i];
            writeKomparadorTotalRow(s.createRow(r), "JUMLAH SELURUHNYA (" + rows.size() + " tranche)", grand, st);
            autoSize(s, 13);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Nominatif Pihak III: " + e.getMessage());
        }
    }

    private void writeKomparadorExcelRow(Row row, NominatifKomparadorRow item, DateTimeFormatter df, Styles st, long[] sums) {
        row.createCell(0).setCellValue(item.noUrut());
        row.createCell(1).setCellValue(item.kodeTranche());
        row.createCell(2).setCellValue(item.namaPemodal());
        row.createCell(3).setCellValue(item.jenis());
        row.createCell(4).setCellValue(item.tglMulai() == null ? "-" : item.tglMulai().format(df));
        row.createCell(5).setCellValue(item.tenorBulan() + " bln");
        numCell(row, 6, item.pokokAwal().rupiah(), st.money);
        if (item.carryover()) numCell(row, 7, item.sisaAwalTahun().rupiah(), st.money); else row.createCell(7).setCellValue("-");
        numCell(row, 8, item.bayarPokokFy().rupiah(), st.money);
        numCell(row, 9, item.bayarBungaFy().rupiah(), st.money);
        row.createCell(10).setCellValue(item.angsuranKe() + "X");
        numCell(row, 11, item.sisaPokokAkhir().rupiah(), st.money);
        row.createCell(12).setCellValue(item.status());
        sums[0] += item.pokokAwal().rupiah();
        sums[1] += item.sisaAwalTahun().rupiah();
        sums[2] += item.bayarPokokFy().rupiah();
        sums[3] += item.bayarBungaFy().rupiah();
        sums[4] += item.sisaPokokAkhir().rupiah();
    }

    private void writeKomparadorTotalRow(Row row, String label, long[] sums, Styles st) {
        Cell lbl = row.createCell(2);
        lbl.setCellValue(label);
        lbl.setCellStyle(st.totalLabel);
        numCell(row, 6, sums[0], st.totalMoney);
        numCell(row, 7, sums[1], st.totalMoney);
        numCell(row, 8, sums[2], st.totalMoney);
        numCell(row, 9, sums[3], st.totalMoney);
        numCell(row, 11, sums[4], st.totalMoney);
    }

    public byte[] exportTabelaris(int fy, Integer month, boolean isMasuk, List<TabelarisRow> rows) {
        return exportTabelaris(fy, month, isMasuk, rows, ReportingQueryService.TabelarisTotals.ZERO);
    }

    public byte[] exportTabelaris(int fy, Integer month, boolean isMasuk, List<TabelarisRow> rows,
                                  ReportingQueryService.TabelarisTotals priorTotals) {
        String[] codes = isMasuk ? MASUK_COLS : KELUAR_COLS;
        String[] labels = isMasuk ? MASUK_HEADERS : KELUAR_HEADERS;
        String sheetName = isMasuk ? "Tabelaris Kas Masuk" : "Tabelaris Kas Keluar";
        ReportingQueryService.TabelarisTotals safePrior = priorTotals == null
                ? ReportingQueryService.TabelarisTotals.ZERO : priorTotals;

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet(sheetName);
            int r = 0;
            String period = month == null ? "TA " + fy : MONTHS_FULL[month - 1] + " " + fy;
            titleRow(s, r++, sheetName.toUpperCase() + " — " + period, st);
            r++;

            int colCount = 5 + labels.length;
            String[] headers = new String[colCount];
            headers[0] = "No. Urut";
            headers[1] = "Uraian";
            headers[2] = "Tanggal";
            headers[3] = isMasuk ? "Kas Masuk" : "Kas Keluar";
            headers[4] = isMasuk ? "No. Kas (M)" : "No. Kas (K)";
            System.arraycopy(labels, 0, headers, 5, labels.length);
            headerRow(s, r++, headers, st);

            Row numRow = s.createRow(r++);
            for (int c = 0; c < colCount; c++) {
                Cell nc = numRow.createCell(c);
                nc.setCellValue(c + 1);
                nc.setCellStyle(st.headerCenter);
            }

            long sumCash = 0L;
            long[] sumCols = new long[codes.length];
            for (TabelarisRow tr : rows) {
                Row row = s.createRow(r++);
                switch (tr.rowKind()) {
                    case MONTH_HEADER -> {
                        Cell mc = row.createCell(0);
                        mc.setCellValue(tr.description());
                        mc.setCellStyle(st.monthHeader);
                        for (int c = 1; c < colCount; c++) {
                            row.createCell(c).setCellStyle(st.monthHeader);
                        }
                        s.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, colCount - 1));
                    }
                    case GROUP_HEADER -> {
                        if (tr.noUrut() != null) {
                            Cell nc = row.createCell(0);
                            nc.setCellValue(tr.noUrut());
                            nc.setCellStyle(st.groupHeaderCenter);
                        }
                        Cell uc = row.createCell(1);
                        uc.setCellValue(tr.description());
                        uc.setCellStyle(st.groupHeader);
                    }
                    case SUB_HEADER -> {
                        Cell uc = row.createCell(1);
                        uc.setCellValue(tr.description());
                        String lowerSub = tr.description() == null ? "" : tr.description().toLowerCase(Locale.ROOT);
                        boolean isItalicSub = "atas nama:".equals(lowerSub)
                                || "pembayaran pokok pinjaman".equals(lowerSub)
                                || "pembayaran bunga pinjaman".equals(lowerSub);
                        uc.setCellStyle(isItalicSub ? st.subHeaderItalic : st.subHeaderBold);
                    }
                    case ITEM -> {
                        if (tr.noUrut() != null) {
                            row.createCell(0).setCellValue(tr.noUrut());
                        }
                        Cell uc = row.createCell(1);
                        uc.setCellValue((tr.noUrut() == null ? "   " : "") + tr.description());
                        if (tr.noUrut() == null) {
                            uc.setCellStyle(st.itemIndented);
                        }
                        row.createCell(2).setCellValue(tr.entryDate() == null ? "" : TAB_DATE_FMT.format(tr.entryDate()));
                        numCell(row, 3, tr.cashAmount().rupiah(), st.money);
                        row.createCell(4).setCellValue(tr.voucherNo());
                        sumCash += tr.cashAmount().rupiah();
                        for (int i = 0; i < codes.length; i++) {
                            long val = tr.amountFor(codes[i]).rupiah();
                            if (val != 0) numCell(row, 5 + i, val, st.money);
                            else row.createCell(5 + i);
                            sumCols[i] += val;
                        }
                    }
                }
            }

            if (month != null && month >= 1 && month <= 12) {
                Row totCur = s.createRow(r++);
                Cell lblCur = totCur.createCell(1);
                lblCur.setCellValue("Jumlah bulan ini");
                lblCur.setCellStyle(st.totalLabel);
                numCell(totCur, 3, sumCash, st.totalMoney);
                for (int i = 0; i < codes.length; i++) {
                    numCell(totCur, 5 + i, sumCols[i], st.totalMoney);
                }

                Row totPrev = s.createRow(r++);
                Cell lblPrev = totPrev.createCell(1);
                lblPrev.setCellValue("Jumlah bulan lalu");
                lblPrev.setCellStyle(st.totalLabel);
                long priorCash = safePrior.cashTotal().rupiah();
                numCell(totPrev, 3, priorCash, st.totalMoney);
                long[] priorCols = new long[codes.length];
                for (int i = 0; i < codes.length; i++) {
                    priorCols[i] = safePrior.amountFor(codes[i]).rupiah();
                    numCell(totPrev, 5 + i, priorCols[i], st.totalMoney);
                }

                Row totYtd = s.createRow(r);
                Cell lblYtd = totYtd.createCell(1);
                lblYtd.setCellValue(month == 12 ? "Jumlah Seluruhnya" : "Jumlah S/D Bulan " + MONTHS_FULL[month - 1]);
                lblYtd.setCellStyle(st.totalLabel);
                numCell(totYtd, 3, sumCash + priorCash, st.totalMoney);
                for (int i = 0; i < codes.length; i++) {
                    numCell(totYtd, 5 + i, sumCols[i] + priorCols[i], st.totalMoney);
                }
            } else {
                Row tot = s.createRow(r);
                Cell lbl = tot.createCell(1);
                lbl.setCellValue("JUMLAH");
                lbl.setCellStyle(st.totalLabel);
                numCell(tot, 3, sumCash, st.totalMoney);
                for (int i = 0; i < codes.length; i++) {
                    numCell(tot, 5 + i, sumCols[i], st.totalMoney);
                }
            }
            autoSize(s, colCount);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Tabelaris: " + e.getMessage());
        }
    }

    public byte[] exportNominatifSimpanan1771V(int fy, List<NominatifSimpananRow> rows) {
        return exportNominatifSimpanan1771V(fy, rows, null);
    }

    public byte[] exportNominatifSimpanan1771V(int fy, List<NominatifSimpananRow> rows,
                                                 ReportingQueryService.UnallocatedDuesDrift drift) {
        int prevFy = fy - 1;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Nominatif 1771-V");

            // Row 0: Title + Lampiran Formulir 1771-V
            Row tRow = s.createRow(0);
            Cell tLeft = tRow.createCell(0);
            tLeft.setCellValue("DAFTAR NOMINATIF SIMPANAN ANGGOTA TAHUN BUKU " + fy);
            tLeft.setCellStyle(st.title);
            s.addMergedRegion(new CellRangeAddress(0, 0, 0, 6));
            Cell tRight = tRow.createCell(7);
            tRight.setCellValue("Lampiran Formulir 1771-V");
            tRight.setCellStyle(st.titleRight);
            s.addMergedRegion(new CellRangeAddress(0, 0, 7, 12));

            // Rows 1..5: Exact 5-row merged header matching original Excel template
            Row h1 = s.createRow(1);
            Row h2 = s.createRow(2);
            Row h3 = s.createRow(3);
            Row h4 = s.createRow(4);
            Row h5 = s.createRow(5);
            for (int c = 0; c < 13; c++) {
                h1.createCell(c).setCellStyle(st.headerCenter);
                h2.createCell(c).setCellStyle(st.headerCenter);
                h3.createCell(c).setCellStyle(st.headerCenter);
                h4.createCell(c).setCellStyle(st.headerCenter);
                Cell nc = h5.createCell(c);
                nc.setCellValue(c + 1);
                nc.setCellStyle(st.headerCenter);
            }
            h1.getCell(0).setCellValue("NO");
            h2.getCell(0).setCellValue("URT");
            h2.getCell(1).setCellValue("AGT");
            h1.getCell(2).setCellValue("N A M A");
            h1.getCell(3).setCellValue("CRPJAK");
            h1.getCell(4).setCellValue("SIMPANAN");
            h2.getCell(4).setCellValue("POKOK");
            h2.getCell(5).setCellValue("WAJIB");
            h2.getCell(6).setCellValue("WAJIB KHUSUS");
            h3.getCell(6).setCellValue(String.valueOf(prevFy));
            h3.getCell(7).setCellValue(String.valueOf(fy));
            h3.getCell(8).setCellValue(fy + " (7+8)");
            h2.getCell(9).setCellValue("SUKARELA");
            h3.getCell(9).setCellValue(String.valueOf(prevFy));
            h3.getCell(10).setCellValue(String.valueOf(fy));
            h3.getCell(11).setCellValue(fy + " (10+11)");
            h1.getCell(12).setCellValue("Jumlah Simpanan Seluruhnya (5+6+9+12)");
            for (int c = 3; c < 13; c++) {
                h4.getCell(c).setCellValue("Rp");
            }
            s.addMergedRegion(new CellRangeAddress(1, 1, 0, 1));
            s.addMergedRegion(new CellRangeAddress(2, 4, 0, 0));
            s.addMergedRegion(new CellRangeAddress(2, 4, 1, 1));
            s.addMergedRegion(new CellRangeAddress(1, 4, 2, 2));
            s.addMergedRegion(new CellRangeAddress(1, 3, 3, 3));
            s.addMergedRegion(new CellRangeAddress(1, 1, 4, 11));
            s.addMergedRegion(new CellRangeAddress(2, 3, 4, 4));
            s.addMergedRegion(new CellRangeAddress(2, 3, 5, 5));
            s.addMergedRegion(new CellRangeAddress(2, 2, 6, 8));
            s.addMergedRegion(new CellRangeAddress(2, 2, 9, 11));
            s.addMergedRegion(new CellRangeAddress(1, 3, 12, 12));

            int firstDataRow = 6;
            int r = firstDataRow;
            for (NominatifSimpananRow item : rows) {
                Row row = s.createRow(r++);
                int er = r; // 1-based Excel row number
                row.createCell(0).setCellValue(item.noUrut());
                row.createCell(1).setCellValue(item.noAnggota());
                row.createCell(2).setCellValue(item.nama());
                numCell(row, 3, item.crpjak().rupiah(), st.money);
                numCell(row, 4, item.pokok().rupiah(), st.money);
                numCell(row, 5, item.wajib().rupiah(), st.money);
                numCell(row, 6, item.swkPrev().rupiah(), st.money);
                numCell(row, 7, item.swkFy().rupiah(), st.money);
                formulaCell(row, 8, "G" + er + "+H" + er, st.money);
                numCell(row, 9, item.sukarelaPrev().rupiah(), st.money);
                numCell(row, 10, item.sukarelaFy().rupiah(), st.money);
                formulaCell(row, 11, "J" + er + "+K" + er, st.money);
                // Critical Form 1771-V rule: Col 13 (M) excludes Col 4 (D / CRPJAK)
                formulaCell(row, 12, "E" + er + "+F" + er + "+I" + er + "+L" + er, st.money);
            }
            int lastDataRow = r; // 1-based last data row (since r was incremented)

            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(0);
            lbl.setCellValue("Jumlah Seluruhnya");
            lbl.setCellStyle(st.totalLabel);
            s.addMergedRegion(new CellRangeAddress(r, r, 0, 2));
            for (int c = 3; c <= 12; c++) {
                String colLtr = CellReference.convertNumToColString(c);
                if (lastDataRow >= firstDataRow + 1) {
                    formulaCell(tot, c, "SUM(" + colLtr + (firstDataRow + 1) + ":" + colLtr + lastDataRow + ")", st.totalMoney);
                } else {
                    numCell(tot, c, 0L, st.totalMoney);
                }
            }
            if (drift != null && drift.hasDrift()) {
                int nr = r + 2;
                Row note = s.createRow(nr);
                long sumCrp = rows.stream().mapToLong(it -> it.crpjak().rupiah()).sum();
                long sumWaj = rows.stream().mapToLong(it -> it.wajib().rupiah()).sum();
                note.createCell(0).setCellValue("Rekonsiliasi Buku Besar (BKM-IUR-ADJ belum dialokasi ke anggota): "
                        + "CRPJAK +" + drift.crpjakDrift().formatRupiah()
                        + " (Total GL: " + id.kopds.kopkokobow.shared.domain.Money.of(sumCrp + drift.crpjakDrift().rupiah()).formatRupiah() + "), "
                        + "Wajib +" + drift.wajibDrift().formatRupiah()
                        + " (Total GL: " + id.kopds.kopkokobow.shared.domain.Money.of(sumWaj + drift.wajibDrift().rupiah()).formatRupiah() + ").");
                s.addMergedRegion(new CellRangeAddress(nr, nr, 0, 12));
            }
            autoSize(s, 13);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Nominatif Simpanan: " + e.getMessage());
        }
    }

    public byte[] exportNominatifUtang(int fy, List<NominatifUtangRow> rows) {
        int prevFy = fy - 1;
        DateTimeFormatter dFmt = DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH);
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Nominatif Utang");
            final int TOTAL_COLS = 49; // A..AW (0..48), col 12 (M) is blank separator

            List<NominatifUtangRow> carryoverRows = rows.stream().filter(NominatifUtangRow::carryover).toList();
            List<NominatifUtangRow> newYearRows = rows.stream().filter(item -> !item.carryover()).toList();
            boolean hasCarryover = !carryoverRows.isEmpty();
            boolean hasNewYear = !newYearRows.isEmpty() || !hasCarryover;

            int r = 0;
            int s1SubIdx = -1;
            int s2SubIdx = -1;

            // Section 1: Carryover (only rendered when carryover loans exist)
            if (hasCarryover) {
                String carryTitle = "11. Daftar Nominatif Utang Anggota Koperasi Dana Hidup Sejahtera per 31 Desember "
                        + prevFy + " yang dibayar langsung oleh peminjam dari Januari s/d Desember " + fy;
                r = writeUtangBlockHeader(s, r, carryTitle, fy, prevFy, st);
                int s1Start = r;
                for (NominatifUtangRow item : carryoverRows) {
                    writeUtangExcelRow(s.createRow(r++), r, item, true, dFmt, st);
                }
                int s1End = r;
                s1SubIdx = r++;
                writeUtangSectionSubtotal(s, s1SubIdx, "Jumlah sisa hutang anggota tahun buku " + prevFy, s1Start + 1, s1End, st);
                r++; // Blank spacer row between tables
            }

            // Section 2: New-Year disbursements (rendered if non-empty, or as the lone table when no carryover exists)
            if (hasNewYear) {
                String newTitle = "11. Daftar Nominatif Utang Anggota Koperasi Dana Hidup Sejahtera pencairan Januari - Desember " + fy;
                r = writeUtangBlockHeader(s, r, newTitle, fy, prevFy, st);
                int s2Start = r;
                for (NominatifUtangRow item : newYearRows) {
                    writeUtangExcelRow(s.createRow(r++), r, item, false, dFmt, st);
                }
                int s2End = r;
                s2SubIdx = r++;
                writeUtangSectionSubtotal(s, s2SubIdx, "Jumlah seluruhnya pencairan thn buku " + fy, s2Start + 1, s2End, st);
            }

            // 3-line Grand Recap only when BOTH carryover and new-year sections exist
            if (hasCarryover && !newYearRows.isEmpty()) {
                r++; // Spacer before 3-line Grand Recap
                int recap1 = r++;
                writeUtangRecapRefRow(s, recap1, "Jumlah seluruhnya pencairan thn buku " + fy, s2SubIdx + 1, st);
                int recap2 = r++;
                writeUtangRecapRefRow(s, recap2, "Jumlah sisa hutang anggota tahun buku " + prevFy, s1SubIdx + 1, st);
                int recap3 = r;
                Row gr = s.createRow(recap3);
                Cell grLbl = gr.createCell(0);
                grLbl.setCellValue("Jumlah seluruhnya Th " + prevFy + " + Th " + fy);
                grLbl.setCellStyle(st.totalLabel);
                s.addMergedRegion(new CellRangeAddress(recap3, recap3, 0, 3));
                for (int c : new int[]{4, 7, 8, 9, 10, 11}) {
                    String col = CellReference.convertNumToColString(c);
                    formulaCell(gr, c, col + (recap1 + 1) + "+" + col + (recap2 + 1), st.totalMoney);
                }
            }

            autoSize(s, 12);
            s.setColumnWidth(12, 600);
            for (int c = 13; c < TOTAL_COLS; c++) {
                s.setColumnWidth(c, 3200);
            }

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException("Gagal membuat Excel Nominatif Utang: " + e.getMessage());
        }
    }

    private int writeUtangBlockHeader(Sheet s, int startRow, String title, int fy, int prevFy, Styles st) {
        final int TOTAL_COLS = 49;
        Row tRow = s.createRow(startRow);
        Cell tCell = tRow.createCell(0);
        tCell.setCellValue(title);
        tCell.setCellStyle(st.title);
        s.addMergedRegion(new CellRangeAddress(startRow, startRow, 0, 11));

        int r1 = startRow + 1;
        int r2 = startRow + 2;
        int r3 = startRow + 3;
        int r4 = startRow + 4;
        Row h1 = s.createRow(r1);
        Row h2 = s.createRow(r2);
        Row h3 = s.createRow(r3);
        Row h4 = s.createRow(r4);
        for (int c = 0; c < TOTAL_COLS; c++) {
            if (c == 12) continue; // Blank column M
            h1.createCell(c).setCellStyle(st.headerCenter);
            h2.createCell(c).setCellStyle(st.headerCenter);
            h3.createCell(c).setCellStyle(st.headerCenter);
            h4.createCell(c).setCellStyle(st.headerCenter);
        }
        h1.getCell(0).setCellValue("No");
        h3.getCell(0).setCellValue("Urt");
        h3.getCell(1).setCellValue("Agt");
        h1.getCell(2).setCellValue("Nama");
        h1.getCell(3).setCellValue("PK");
        h1.getCell(4).setCellValue("Pokok Pinjaman Awal");
        h1.getCell(5).setCellValue("Th. Realisasi");
        h1.getCell(6).setCellValue("JK. Waktu");
        h1.getCell(7).setCellValue("Sisa Pinjaman Desember " + prevFy);
        h1.getCell(8).setCellValue("Terbayar Pada Tahun Buku " + fy);
        h2.getCell(8).setCellValue("Pokok");
        h2.getCell(9).setCellValue("Bunga");
        h2.getCell(10).setCellValue("ATB");
        h3.getCell(8).setCellValue("(Rp)");
        h3.getCell(9).setCellValue("(Rp)");
        h3.getCell(10).setCellValue("(Rp)");
        h1.getCell(11).setCellValue("Sisa Pinjaman Desember " + fy);
        for (int c = 0; c < 12; c++) {
            h4.getCell(c).setCellValue(c + 1);
        }

        h1.getCell(13).setCellValue("BULAN PEMBAYARAN");
        s.addMergedRegion(new CellRangeAddress(r1, r1, 13, 48));
        for (int m = 0; m < 12; m++) {
            int base = 13 + m * 3;
            h2.getCell(base).setCellValue(MONTHS_FULL[m]);
            s.addMergedRegion(new CellRangeAddress(r2, r2, base, base + 2));
            h3.getCell(base).setCellValue("Pokok");
            h3.getCell(base + 1).setCellValue("Bunga");
            h3.getCell(base + 2).setCellValue("ATB");
            h4.getCell(base).setCellValue(1);
            h4.getCell(base + 1).setCellValue(2);
            h4.getCell(base + 2).setCellValue(3);
        }
        s.addMergedRegion(new CellRangeAddress(r1, r2, 0, 1));
        s.addMergedRegion(new CellRangeAddress(r1, r3, 2, 2));
        s.addMergedRegion(new CellRangeAddress(r1, r3, 3, 3));
        s.addMergedRegion(new CellRangeAddress(r1, r3, 4, 4));
        s.addMergedRegion(new CellRangeAddress(r1, r3, 5, 5));
        s.addMergedRegion(new CellRangeAddress(r1, r3, 6, 6));
        s.addMergedRegion(new CellRangeAddress(r1, r3, 7, 7));
        s.addMergedRegion(new CellRangeAddress(r1, r1, 8, 10));
        s.addMergedRegion(new CellRangeAddress(r1, r3, 11, 11));
        return startRow + 5;
    }

    private void writeUtangExcelRow(Row row, int excelRowNum, NominatifUtangRow item, boolean isCarryover,
                                    DateTimeFormatter dFmt, Styles st) {
        row.createCell(0).setCellValue(item.noUrut());
        row.createCell(1).setCellValue(item.noAnggota());
        row.createCell(2).setCellValue(item.nama());
        row.createCell(3).setCellValue(item.pkMarker() == null ? "" : item.pkMarker());
        numCell(row, 4, item.pokokAwal().rupiah(), st.money);
        row.createCell(5).setCellValue(item.tglRealisasi() == null ? "" : item.tglRealisasi().format(dFmt));
        row.createCell(6).setCellValue(item.tenorBulan() + " X");
        if (isCarryover) {
            numCell(row, 7, item.sisaPokokAwalTahun().rupiah(), st.money);
        } else {
            row.createCell(7);
        }
        StringBuilder fPokok = new StringBuilder();
        StringBuilder fBunga = new StringBuilder();
        StringBuilder fAtb = new StringBuilder();
        for (int m = 0; m < 12; m++) {
            int base = 13 + m * 3;
            if (m > 0) { fPokok.append('+'); fBunga.append('+'); fAtb.append('+'); }
            fPokok.append(CellReference.convertNumToColString(base)).append(excelRowNum);
            fBunga.append(CellReference.convertNumToColString(base + 1)).append(excelRowNum);
            fAtb.append(CellReference.convertNumToColString(base + 2)).append(excelRowNum);
            if (item.monthlyPokok()[m] > 0) numCell(row, base, item.monthlyPokok()[m], st.money);
            if (item.monthlyBunga()[m] > 0) numCell(row, base + 1, item.monthlyBunga()[m], st.money);
            if (item.monthlyAtb()[m] > 0) numCell(row, base + 2, item.monthlyAtb()[m], st.money);
        }
        formulaCell(row, 8, fPokok.toString(), st.money);
        formulaCell(row, 9, fBunga.toString(), st.money);
        formulaCell(row, 10, fAtb.toString(), st.money);
        formulaCell(row, 11, (isCarryover ? "H" : "E") + excelRowNum + "-I" + excelRowNum, st.money);
    }

    private void writeUtangSectionSubtotal(Sheet s, int rowIdx, String label, int startExcelRow, int endExcelRow, Styles st) {
        Row row = s.createRow(rowIdx);
        Cell lbl = row.createCell(0);
        lbl.setCellValue(label);
        lbl.setCellStyle(st.totalLabel);
        s.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, 3));
        for (int c : new int[]{4, 7, 8, 9, 10, 11}) {
            String col = CellReference.convertNumToColString(c);
            if (endExcelRow >= startExcelRow) {
                formulaCell(row, c, "SUM(" + col + startExcelRow + ":" + col + endExcelRow + ")", st.totalMoney);
            } else {
                numCell(row, c, 0L, st.totalMoney);
            }
        }
    }

    private void writeUtangRecapRefRow(Sheet s, int rowIdx, String label, int refExcelRow, Styles st) {
        Row row = s.createRow(rowIdx);
        Cell lbl = row.createCell(0);
        lbl.setCellValue(label);
        lbl.setCellStyle(st.totalLabel);
        s.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, 3));
        for (int c : new int[]{4, 7, 8, 9, 10, 11}) {
            String col = CellReference.convertNumToColString(c);
            formulaCell(row, c, col + refExcelRow, st.totalMoney);
        }
    }

    public byte[] exportKontrolIuran12Bulan(int fy, List<KontrolIuranRow> rows) {
        int prevFy = fy - 1;
        String shortPrev = String.format("%02d", Math.abs(prevFy) % 100);
        String shortFy = String.format("%02d", Math.abs(fy) % 100);
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Kontrol Iuran 12 Bln");
            final int TOTAL_COLS = 33; // A..AG

            Row r0 = s.createRow(0);
            Row r1 = s.createRow(1);
            Row r2 = s.createRow(2);
            Row r3 = s.createRow(3);
            Row r4 = s.createRow(4);
            for (int c = 0; c < TOTAL_COLS; c++) {
                r0.createCell(c).setCellStyle(st.headerCenter);
                r1.createCell(c).setCellStyle(st.headerCenter);
                r2.createCell(c).setCellStyle(st.headerCenter);
                r3.createCell(c).setCellStyle(st.headerCenter);
                Cell nc = r4.createCell(c);
                nc.setCellValue(c + 1);
                nc.setCellStyle(st.headerCenter);
            }
            r0.getCell(0).setCellValue("NO");
            r1.getCell(0).setCellValue("URT");
            r1.getCell(1).setCellValue("AGT");
            r0.getCell(2).setCellValue("N A M A");
            r0.getCell(3).setCellValue("KONTROL PEMBAYARAN SIMPANAN WAJIB DAN APJAK ANGGOTA KOPERASI DANA HIDUP SEJAHTERA TAHUN BUKU " + fy);
            s.addMergedRegion(new CellRangeAddress(0, 0, 0, 1));
            s.addMergedRegion(new CellRangeAddress(1, 3, 0, 0));
            s.addMergedRegion(new CellRangeAddress(1, 3, 1, 1));
            s.addMergedRegion(new CellRangeAddress(0, 3, 2, 2));
            s.addMergedRegion(new CellRangeAddress(0, 1, 3, TOTAL_COLS - 1));

            r2.getCell(3).setCellValue("Wajib");
            s.addMergedRegion(new CellRangeAddress(2, 2, 3, 5));
            r3.getCell(3).setCellValue(String.valueOf(prevFy));
            r3.getCell(4).setCellValue(String.valueOf(fy));
            r3.getCell(5).setCellValue(shortPrev + " + " + shortFy);

            r2.getCell(6).setCellValue("Dauk");
            s.addMergedRegion(new CellRangeAddress(2, 2, 6, 8));
            r3.getCell(6).setCellValue(String.valueOf(prevFy));
            r3.getCell(7).setCellValue(String.valueOf(fy));
            r3.getCell(8).setCellValue(shortPrev + " + " + shortFy);

            for (int m = 0; m < 12; m++) {
                int base = 9 + m * 2;
                r2.getCell(base).setCellValue(MONTHS_FULL[m]);
                s.addMergedRegion(new CellRangeAddress(2, 2, base, base + 1));
                r3.getCell(base).setCellValue("Wajib");
                r3.getCell(base + 1).setCellValue("Dauk");
            }

            int firstDataRow = 5;
            int r = firstDataRow;
            for (KontrolIuranRow item : rows) {
                Row row = s.createRow(r++);
                int er = r;
                row.createCell(0).setCellValue(item.noUrut());
                row.createCell(1).setCellValue(item.noAnggota());
                row.createCell(2).setCellValue(item.nama());
                numCell(row, 3, item.wajibPrev().rupiah(), st.money);
                numCell(row, 6, item.daukPrev().rupiah(), st.money);

                StringBuilder fWajib = new StringBuilder();
                StringBuilder fDauk = new StringBuilder();
                for (int m = 0; m < 12; m++) {
                    int base = 9 + m * 2;
                    if (m > 0) { fWajib.append('+'); fDauk.append('+'); }
                    fWajib.append(CellReference.convertNumToColString(base)).append(er);
                    fDauk.append(CellReference.convertNumToColString(base + 1)).append(er);
                    if (item.wajibPerMonth()[m] > 0) numCell(row, base, item.wajibPerMonth()[m], st.money);
                    if (item.daukPerMonth()[m] > 0) numCell(row, base + 1, item.daukPerMonth()[m], st.money);
                }
                formulaCell(row, 4, fWajib.toString(), st.money);
                formulaCell(row, 5, "D" + er + "+E" + er, st.money);
                formulaCell(row, 7, fDauk.toString(), st.money);
                formulaCell(row, 8, "G" + er + "+H" + er, st.money);
            }
            int lastDataRow = r;

            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(0);
            lbl.setCellValue("Jumlah Seluruhnya");
            lbl.setCellStyle(st.totalLabel);
            s.addMergedRegion(new CellRangeAddress(r, r, 0, 2));
            for (int c = 3; c < TOTAL_COLS; c++) {
                String col = CellReference.convertNumToColString(c);
                if (lastDataRow >= firstDataRow + 1) {
                    formulaCell(tot, c, "SUM(" + col + (firstDataRow + 1) + ":" + col + lastDataRow + ")", st.totalMoney);
                } else {
                    numCell(tot, c, 0L, st.totalMoney);
                }
            }
            autoSize(s, 9);
            for (int c = 9; c < TOTAL_COLS; c++) {
                s.setColumnWidth(c, 3200);
            }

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
            meta.createCell(9).setCellValue("Tanggal pembayaran: " + (report.tglPembayaran() == null ? "-" : report.tglPembayaran().format(dDash)));
            Row narr1 = s.createRow(r++);
            narr1.createCell(0).setCellValue("Diterima dari: anggota Koperasi Dana Hidup Sejahtera: simp. Pokok, wajib, asuransi perlindungan jiwa anggota koperasi,");
            narr1.createCell(9).setCellValue("Tanggal pembukuan : " + (report.tglPembukuan() == null ? "-" : report.tglPembukuan().format(dDash)));
            Row narr2 = s.createRow(r++);
            narr2.createCell(0).setCellValue("angsuran pokok pinjaman, jasa / bunga pinjaman masing-masing di bawah ini:");
            narr2.createCell(9).setCellValue("Paraf                         : .......................");
            r++;

            int h1 = r++;
            int h2 = r++;
            int h3 = r++;
            int h4 = r++;
            Row row1 = s.createRow(h1);
            Row row2 = s.createRow(h2);
            Row row3 = s.createRow(h3);
            Row row4 = s.createRow(h4);
            String[] g1 = {"No", "", "Nama", "Pokok Pinjaman Uang Koperasi", "Tanggal Bulan Realisasi Pinjaman", "Jangka waktu Pinjm", "Bayar Simpanan", "", "", "Bayar Angsuran", "", "Jumlah Pembayaran", "Bayar Angs yg ke:", "Sisa Angs.Pok pinjaman 4-10", "Sisa Angs yg ke 6-13"};
            String[] g2 = {"Urt", "Aggt", "", "", "", "", "Pokok", "Wajib", "A.P.J. A. K", "Pokok", "Bunga", "7+8+9+10+11", "", "", ""};
            String[] g3 = {"", "", "", "(Rp)", "", "(kali)", "(Rp)", "(Rp)", "(Rp)", "(Rp)", "(Rp)", "(Rp)", "", "(Rp)", ""};
            for (int c = 0; c < 15; c++) {
                Cell c1 = row1.createCell(c); c1.setCellValue(g1[c]); c1.setCellStyle(st.headerCenter);
                Cell c2 = row2.createCell(c); c2.setCellValue(g2[c]); c2.setCellStyle(st.headerCenter);
                Cell c3 = row3.createCell(c); c3.setCellValue(g3[c]); c3.setCellStyle(st.headerCenter);
                Cell c4 = row4.createCell(c); c4.setCellValue(c + 1); c4.setCellStyle(st.headerCenter);
            }
            s.addMergedRegion(new CellRangeAddress(h1, h1, 0, 1));
            s.addMergedRegion(new CellRangeAddress(h2, h3, 0, 0));
            s.addMergedRegion(new CellRangeAddress(h2, h3, 1, 1));
            s.addMergedRegion(new CellRangeAddress(h1, h3, 2, 2));
            s.addMergedRegion(new CellRangeAddress(h1, h2, 3, 3));
            s.addMergedRegion(new CellRangeAddress(h1, h3, 4, 4));
            s.addMergedRegion(new CellRangeAddress(h1, h2, 5, 5));
            s.addMergedRegion(new CellRangeAddress(h1, h1, 6, 8));
            s.addMergedRegion(new CellRangeAddress(h1, h1, 9, 10));
            s.addMergedRegion(new CellRangeAddress(h1, h3, 12, 12));
            s.addMergedRegion(new CellRangeAddress(h1, h2, 13, 13));
            s.addMergedRegion(new CellRangeAddress(h1, h3, 14, 14));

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
            int h4 = r++;
            int h5 = r++;
            Row row1 = s.createRow(h1);
            Row row2 = s.createRow(h2);
            Row row3 = s.createRow(h3);
            Row row4 = s.createRow(h4);
            Row row5 = s.createRow(h5);
            String[] g1 = {"No", "", "Nama Peminjam", "Pokok Pinjaman", "Bulan realisasi pinjaman tanggal", "Jangka Waktu Pinjaman (kali)", "Potongan Pinjaman Uang / membeli barang", "", "", "Jumlah persentase (%)", "Jumlah uang 7+8+9"};
            String[] g2 = {"Urt", "Aggt", "", "", "", "", "ADM Pinj", "SWK", "Asuransi Perlind P.U.K", "", ""};
            String[] g3 = {"", "", "", "", "", "", "1%", "1%", "1-6%", "", ""};
            String[] g4 = {"", "", "", "(Rp)", "", "", "(Rp)", "(Rp)", "(Rp)", "7+8+9", "(Rp)"};
            for (int c = 0; c < 11; c++) {
                Cell c1 = row1.createCell(c); c1.setCellValue(g1[c]); c1.setCellStyle(st.headerCenter);
                Cell c2 = row2.createCell(c); c2.setCellValue(g2[c]); c2.setCellStyle(st.headerCenter);
                Cell c3 = row3.createCell(c); c3.setCellValue(g3[c]); c3.setCellStyle(st.headerCenter);
                Cell c4 = row4.createCell(c); c4.setCellValue(g4[c]); c4.setCellStyle(st.headerCenter);
                Cell c5 = row5.createCell(c); c5.setCellValue(c + 1); c5.setCellStyle(st.headerCenter);
            }
            s.addMergedRegion(new CellRangeAddress(h1, h1, 0, 1));
            s.addMergedRegion(new CellRangeAddress(h2, h4, 0, 0));
            s.addMergedRegion(new CellRangeAddress(h2, h4, 1, 1));
            s.addMergedRegion(new CellRangeAddress(h1, h4, 2, 2));
            s.addMergedRegion(new CellRangeAddress(h1, h3, 3, 3));
            s.addMergedRegion(new CellRangeAddress(h1, h4, 4, 4));
            s.addMergedRegion(new CellRangeAddress(h1, h4, 5, 5));
            s.addMergedRegion(new CellRangeAddress(h1, h1, 6, 8));
            s.addMergedRegion(new CellRangeAddress(h1, h3, 9, 9));
            s.addMergedRegion(new CellRangeAddress(h1, h3, 10, 10));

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
            String[] headers = new String[25];
            headers[0] = "No. Agt";
            headers[1] = "No. PK";
            headers[2] = "Nama Peminjam";
            headers[3] = "No. HP";
            headers[4] = "Jenis";
            headers[5] = "Tenor";
            headers[6] = "Tgl Realisasi";
            headers[7] = "Sisa Pokok";
            headers[8] = "Status";
            System.arraycopy(MONTHS_SHORT, 0, headers, 9, 12);
            headers[21] = "Bln Bayar";
            headers[22] = "Tgk <" + fy;
            headers[23] = "Bln Tunggak (Total)";
            headers[24] = "Total Bayar";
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
                row.createCell(6).setCellValue(item.tglRealisasi() == null ? "" : item.tglRealisasi().toString());
                numCell(row, 7, item.sisaPokok().rupiah(), st.money);
                sumSisa += item.sisaPokok().rupiah();

                Cell stCell = row.createCell(8);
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
                    Cell c = row.createCell(9 + m);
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
                row.createCell(21).setCellValue(item.paidMonthsCount());
                row.createCell(22).setCellValue(item.priorUnpaidMonthsCount());
                row.createCell(23).setCellValue(item.unpaidMonthsCount());
                numCell(row, 24, item.totalBayarSetahun().rupiah(), st.money);
                sumTotal += item.totalBayarSetahun().rupiah();
            }

            Row tot = s.createRow(r);
            Cell lbl = tot.createCell(2);
            lbl.setCellValue("JUMLAH TOTAL");
            lbl.setCellStyle(st.totalLabel);
            numCell(tot, 7, sumSisa, st.totalMoney);
            for (int m = 0; m < 12; m++) {
                numCell(tot, 9 + m, sumM[m], st.totalMoney);
            }
            numCell(tot, 24, sumTotal, st.totalMoney);
            autoSize(s, 25);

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

    private void formulaCell(Row row, int col, String formula, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellFormula(formula);
        c.setCellStyle(style);
    }

    private void autoSize(Sheet s, int cols) {
        for (int i = 0; i < cols; i++) {
            s.autoSizeColumn(i);
        }
    }

    private static final class Styles {
        final CellStyle title;
        final CellStyle titleRight;
        final CellStyle header;
        final CellStyle headerCenter;
        final CellStyle sectionHeader;
        final CellStyle monthHeader;
        final CellStyle groupHeader;
        final CellStyle groupHeaderCenter;
        final CellStyle subHeaderItalic;
        final CellStyle subHeaderBold;
        final CellStyle itemIndented;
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

            titleRight = wb.createCellStyle();
            titleRight.setFont(titleFont);
            titleRight.setAlignment(HorizontalAlignment.RIGHT);

            Font hdrFont = wb.createFont();
            hdrFont.setBold(true);
            hdrFont.setColor(IndexedColors.WHITE.getIndex());
            header = wb.createCellStyle();
            header.setFont(hdrFont);
            header.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setBorderBottom(BorderStyle.THIN);

            headerCenter = wb.createCellStyle();
            headerCenter.setFont(hdrFont);
            headerCenter.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerCenter.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerCenter.setAlignment(HorizontalAlignment.CENTER);
            headerCenter.setVerticalAlignment(VerticalAlignment.CENTER);
            headerCenter.setWrapText(true);
            headerCenter.setBorderTop(BorderStyle.THIN);
            headerCenter.setBorderBottom(BorderStyle.THIN);
            headerCenter.setBorderLeft(BorderStyle.THIN);
            headerCenter.setBorderRight(BorderStyle.THIN);

            Font secFont = wb.createFont();
            secFont.setBold(true);
            secFont.setColor(IndexedColors.DARK_BLUE.getIndex());
            sectionHeader = wb.createCellStyle();
            sectionHeader.setFont(secFont);
            sectionHeader.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            sectionHeader.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            sectionHeader.setBorderTop(BorderStyle.THIN);
            sectionHeader.setBorderBottom(BorderStyle.THIN);

            Font monthFont = wb.createFont();
            monthFont.setBold(true);
            monthFont.setColor(IndexedColors.DARK_BLUE.getIndex());
            monthHeader = wb.createCellStyle();
            monthHeader.setFont(monthFont);
            monthHeader.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
            monthHeader.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            monthHeader.setBorderTop(BorderStyle.THIN);
            monthHeader.setBorderBottom(BorderStyle.THIN);

            Font grpFont = wb.createFont();
            grpFont.setBold(true);
            groupHeader = wb.createCellStyle();
            groupHeader.setFont(grpFont);
            groupHeader.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            groupHeader.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            groupHeaderCenter = wb.createCellStyle();
            groupHeaderCenter.setFont(grpFont);
            groupHeaderCenter.setAlignment(HorizontalAlignment.CENTER);
            groupHeaderCenter.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            groupHeaderCenter.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            Font subItalicFont = wb.createFont();
            subItalicFont.setItalic(true);
            subHeaderItalic = wb.createCellStyle();
            subHeaderItalic.setFont(subItalicFont);

            Font subBoldFont = wb.createFont();
            subBoldFont.setBold(true);
            subHeaderBold = wb.createCellStyle();
            subHeaderBold.setFont(subBoldFont);
            subHeaderBold.setIndention((short) 1);

            itemIndented = wb.createCellStyle();
            itemIndented.setIndention((short) 2);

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
