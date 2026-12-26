package id.kopds.kopkokobow.reporting.infrastructure;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import com.lowagie.text.pdf.draw.DottedLineSeparator;
import id.kopds.kopkokobow.accounting.application.AccountingService.AccountLine;
import id.kopds.kopkokobow.accounting.application.AccountingService.NeracaSnapshot;
import id.kopds.kopkokobow.accounting.application.AccountingService.PhuSnapshot;
import id.kopds.kopkokobow.funding.domain.TrancheScheduleRow;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasReport;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamReport;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KomparadorAgreementData;
import id.kopds.kopkokobow.reporting.domain.KontrolHutangRow;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.KontrolWajibRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.reporting.domain.MemberShuShare;
import id.kopds.kopkokobow.reporting.domain.NominatifSimpananRow;
import id.kopds.kopkokobow.reporting.domain.NominatifUtangRow;
import id.kopds.kopkokobow.reporting.domain.ShuAllocationPlan;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.IndonesianTerbilang;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public class PdfReportWriter {

    private static final Color NAVY = new Color(30, 58, 138);
    private static final Color ZEBRA = new Color(248, 250, 252);
    private static final Color TOTAL_BG = new Color(224, 231, 255);
    private static final Color BORDER = new Color(203, 213, 225);
    private static final Color MUTED = new Color(100, 116, 139);
    private static final Color UNPAID_BG = new Color(254, 226, 226);
    private static final Color UNPAID_FG = new Color(185, 28, 28);
    private static final Color PAID_BG = new Color(236, 253, 245);
    private static final Color PAID_FG = new Color(5, 150, 105);
    private static final Color WARN_BG = new Color(254, 243, 199);
    private static final Color WARN_FG = new Color(180, 83, 9);
    private static final String[] MONTHS_SHORT = {"Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des"};
    private static final String[] MONTHS_FULL = {
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private static final Font F_ORG = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, NAVY);
    private static final Font F_TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.BLACK);
    private static final Font F_SUB = FontFactory.getFont(FontFactory.HELVETICA, 8, MUTED);
    private static final Font F_SECTION = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, NAVY);
    private static final Font F_TH = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.5f, Color.WHITE);
    private static final Font F_TH_XS = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.2f, Color.WHITE);
    private static final Font F_TD = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, Color.BLACK);
    private static final Font F_TD_XS = FontFactory.getFont(FontFactory.HELVETICA, 6.0f, Color.BLACK);
    private static final Font F_TOTAL = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.8f, NAVY);
    private static final Font F_TOTAL_XS = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.2f, NAVY);
    private static final Font F_FOOTER = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, MUTED);

    public byte[] exportPhuNeraca(int fy, PhuSnapshot phu, NeracaSnapshot neraca) {
        return render(PageSize.A4, "PHU (Perhitungan Hasil Usaha) & Neraca", "Tahun Buku " + fy, doc -> {
            // Section 1: PHU
            addSectionHeading(doc, "I. Perhitungan Hasil Usaha (Laba Rugi) — TA " + fy);

            PdfPTable revTable = styledTable(new float[]{1.2f, 5.2f, 2.6f});
            addHeaderRow(revTable, new String[]{"Kode", "Pendapatan", "Jumlah (Rp)"}, new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TH);
            int idx = 0;
            for (AccountLine l : phu.revenues()) {
                addRow(revTable, new String[]{l.code(), l.name(), l.balance().formatRupiah()},
                        new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TD, idx++ % 2 == 1);
            }
            addTotalRow(revTable, "Total Pendapatan", phu.totalPendapatan().formatRupiah(), 2, F_TOTAL);
            doc.add(revTable);

            PdfPTable expTable = styledTable(new float[]{1.2f, 5.2f, 2.6f});
            expTable.setSpacingBefore(8);
            addHeaderRow(expTable, new String[]{"Kode", "Beban & Pajak", "Jumlah (Rp)"}, new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TH);
            idx = 0;
            for (AccountLine l : phu.expenses()) {
                addRow(expTable, new String[]{l.code(), l.name(), l.balance().formatRupiah()},
                        new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TD, idx++ % 2 == 1);
            }
            addTotalRow(expTable, "Total Beban & Pajak", phu.totalBeban().formatRupiah(), 2, F_TOTAL);
            doc.add(expTable);

            PdfPTable shuStrip = styledTable(new float[]{6.4f, 2.6f});
            shuStrip.setSpacingBefore(8);
            addTotalRow(shuStrip, "SHU Tahun Berjalan (" + fy + ")", phu.shuBersih().formatRupiah(), 1, F_TOTAL);
            doc.add(shuStrip);

            // Section 2: Neraca on clean page
            doc.newPage();
            addLetterhead(doc, "Neraca Posisi Keuangan", "Tahun Buku " + fy);
            addSectionHeading(doc, "II. Neraca (Aktiva & Pasiva) — TA " + fy);

            PdfPTable aktTable = styledTable(new float[]{1.2f, 5.2f, 2.6f});
            addHeaderRow(aktTable, new String[]{"Kode", "Aktiva", "Saldo (Rp)"}, new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TH);
            idx = 0;
            for (AccountLine l : neraca.assets()) {
                addRow(aktTable, new String[]{l.code(), l.name(), l.balance().formatRupiah()},
                        new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TD, idx++ % 2 == 1);
            }
            addTotalRow(aktTable, "TOTAL AKTIVA", neraca.totalAktiva().formatRupiah(), 2, F_TOTAL);
            doc.add(aktTable);

            PdfPTable pasTable = styledTable(new float[]{1.2f, 5.2f, 2.6f});
            pasTable.setSpacingBefore(8);
            addHeaderRow(pasTable, new String[]{"Kode", "Pasiva (Kewajiban, Cadangan & Ekuitas)", "Saldo (Rp)"}, new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TH);
            idx = 0;
            for (AccountLine l : neraca.liabilitiesAndReserves()) {
                addRow(pasTable, new String[]{l.code(), l.name(), l.balance().formatRupiah()},
                        new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TD, idx++ % 2 == 1);
            }
            for (AccountLine l : neraca.equities()) {
                addRow(pasTable, new String[]{l.code(), l.name(), l.balance().formatRupiah()},
                        new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TD, idx++ % 2 == 1);
            }
            addTotalRow(pasTable, "TOTAL PASIVA", neraca.totalPasiva().formatRupiah(), 2, F_TOTAL);
            doc.add(pasTable);

            PdfPTable checkTable = styledTable(new float[]{6.4f, 2.6f});
            checkTable.setSpacingBefore(8);
            String balLabel = neraca.isBalanced() ? "SELISIH (AKTIVA - PASIVA) — SEIMBANG" : "SELISIH (AKTIVA - PASIVA) — TIDAK SEIMBANG";
            addTotalRow(checkTable, balLabel, neraca.selisih().formatRupiah(), 1, F_TOTAL);
            doc.add(checkTable);
        });
    }

    public byte[] exportTabelaris(int fy, Integer month, boolean masuk, List<TabelarisRow> rows) {
        String title = masuk ? "Tabelaris Kas Masuk" : "Tabelaris Kas Keluar";
        String sub = "Tahun Buku " + fy + (month == null ? " • Semua Bulan" : " • Bulan " + MONTHS_SHORT[month - 1]);
        String[] codes = masuk ? PoiExcelReportWriter.MASUK_COLS : PoiExcelReportWriter.KELUAR_COLS;
        String[] headers = masuk ? PoiExcelReportWriter.MASUK_HEADERS : PoiExcelReportWriter.KELUAR_HEADERS;

        return render(PageSize.A4.rotate(), title, sub, doc -> {
            int colCount = 4 + codes.length;
            float[] widths = new float[colCount];
            int[] aligns = new int[colCount];
            String[] hdrLabels = new String[colCount];

            widths[0] = 2.0f; hdrLabels[0] = "No. Bukti"; aligns[0] = Element.ALIGN_LEFT;
            widths[1] = 1.35f; hdrLabels[1] = "Tanggal"; aligns[1] = Element.ALIGN_LEFT;
            widths[2] = 3.0f; hdrLabels[2] = "Uraian"; aligns[2] = Element.ALIGN_LEFT;
            widths[3] = 1.65f; hdrLabels[3] = masuk ? "Kas/Bank Masuk" : "Kas/Bank Keluar"; aligns[3] = Element.ALIGN_RIGHT;
            for (int i = 0; i < codes.length; i++) {
                widths[4 + i] = 1.25f;
                hdrLabels[4 + i] = headers[i];
                aligns[4 + i] = Element.ALIGN_RIGHT;
            }

            PdfPTable table = styledTable(widths);
            addHeaderRow(table, hdrLabels, aligns, F_TH_XS);

            long sumCash = 0L;
            long[] colSums = new long[codes.length];
            int idx = 0;
            for (TabelarisRow r : rows) {
                sumCash += r.cashAmount().rupiah();
                String[] vals = new String[colCount];
                vals[0] = r.voucherNo();
                vals[1] = r.entryDate().toString();
                vals[2] = r.description();
                vals[3] = r.cashAmount().formatPlain();
                for (int i = 0; i < codes.length; i++) {
                    Money m = r.amountFor(codes[i]);
                    colSums[i] += m.rupiah();
                    vals[4 + i] = m.isPositive() ? m.formatPlain() : "";
                }
                addRow(table, vals, aligns, F_TD_XS, idx++ % 2 == 1);
            }

            String[] totalVals = new String[colCount];
            totalVals[0] = "TOTAL";
            totalVals[1] = "";
            totalVals[2] = rows.size() + " transaksi";
            totalVals[3] = Money.of(sumCash).formatPlain();
            for (int i = 0; i < codes.length; i++) {
                totalVals[4 + i] = colSums[i] > 0 ? Money.of(colSums[i]).formatPlain() : "";
            }
            addRowStyled(table, totalVals, aligns, F_TOTAL_XS, TOTAL_BG);
            doc.add(table);
        });
    }

    public byte[] exportNominatifSimpanan1771V(int fy, List<NominatifSimpananRow> rows) {
        return render(PageSize.A4.rotate(), "Nominatif Simpanan Anggota (Lampiran 1771-V)", "Tahun Buku " + fy, doc -> {
            float[] widths = {0.8f, 1.0f, 3.6f, 1.6f, 1.6f, 1.6f, 1.7f, 1.7f, 1.9f};
            int[] aligns = {
                    Element.ALIGN_CENTER, Element.ALIGN_CENTER, Element.ALIGN_LEFT,
                    Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT,
                    Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT
            };
            String[] hdrs = {"Urut", "No. Agt", "Nama Anggota", "Pokok", "Wajib", "SWK", "Sukarela", "CRPJAK/DAUK", "Total (Rp)"};

            PdfPTable table = styledTable(widths);
            addHeaderRow(table, hdrs, aligns, F_TH);

            long sPokok = 0, sWajib = 0, sSwk = 0, sSukarela = 0, sCrpjak = 0, sTotal = 0;
            int idx = 0;
            for (NominatifSimpananRow r : rows) {
                sPokok += r.pokok().rupiah();
                sWajib += r.wajib().rupiah();
                sSwk += r.swk().rupiah();
                sSukarela += r.sukarela().rupiah();
                sCrpjak += r.crpjak().rupiah();
                sTotal += r.total().rupiah();
                addRow(table, new String[]{
                        String.valueOf(r.noUrut()),
                        String.format("%03d", r.noAnggota()),
                        r.nama(),
                        r.pokok().formatPlain(),
                        r.wajib().formatPlain(),
                        r.swk().formatPlain(),
                        r.sukarela().formatPlain(),
                        r.crpjak().formatPlain(),
                        r.total().formatRupiah()
                }, aligns, F_TD, idx++ % 2 == 1);
            }
            addRowStyled(table, new String[]{
                    "", "", "TOTAL (" + rows.size() + " anggota aktif)",
                    Money.of(sPokok).formatPlain(),
                    Money.of(sWajib).formatPlain(),
                    Money.of(sSwk).formatPlain(),
                    Money.of(sSukarela).formatPlain(),
                    Money.of(sCrpjak).formatPlain(),
                    Money.of(sTotal).formatRupiah()
            }, aligns, F_TOTAL, TOTAL_BG);
            doc.add(table);
        });
    }

    public byte[] exportNominatifUtang(int fy, List<NominatifUtangRow> rows) {
        return render(PageSize.A4.rotate(), "Nominatif Utang / Pinjaman Anggota", "Tahun Buku " + fy, doc -> {
            float[] widths = {1.9f, 0.9f, 3.0f, 0.85f, 1.6f, 1.5f, 1.5f, 1.8f, 1.2f};
            int[] aligns = {
                    Element.ALIGN_LEFT, Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_CENTER,
                    Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_CENTER
            };
            String[] hdrs = {"No. PK", "No. Agt", "Nama Peminjam", "Tenor", "Pokok Awal", "Byr Pokok", "Byr Bunga", "Sisa Pokok (Rp)", "Status"};

            PdfPTable table = styledTable(widths);
            addHeaderRow(table, hdrs, aligns, F_TH);

            long sAwal = 0, sBPokok = 0, sBBunga = 0, sSisa = 0;
            int idx = 0;
            for (NominatifUtangRow r : rows) {
                sAwal += r.pokokAwal().rupiah();
                sBPokok += r.bayarPokokTahunIni().rupiah();
                sBBunga += r.bayarBungaTahunIni().rupiah();
                sSisa += r.sisaPokok().rupiah();
                addRow(table, new String[]{
                        r.noPk(),
                        String.format("%03d", r.noAnggota()),
                        r.nama(),
                        r.tenorBulan() + "X",
                        r.pokokAwal().formatPlain(),
                        r.bayarPokokTahunIni().formatPlain(),
                        r.bayarBungaTahunIni().formatPlain(),
                        r.sisaPokok().formatRupiah(),
                        r.status()
                }, aligns, F_TD, idx++ % 2 == 1);
            }
            addRowStyled(table, new String[]{
                    "TOTAL", "", rows.size() + " PK", "",
                    Money.of(sAwal).formatPlain(),
                    Money.of(sBPokok).formatPlain(),
                    Money.of(sBBunga).formatPlain(),
                    Money.of(sSisa).formatRupiah(),
                    ""
            }, aligns, F_TOTAL, TOTAL_BG);
            doc.add(table);
        });
    }

    public byte[] exportKontrolIuran12Bulan(int fy, List<KontrolIuranRow> rows) {
        return render(PageSize.A4.rotate(), "Kontrol Iuran Wajib & APJAK — 12 Bulan", "Tahun Buku " + fy, doc -> {
            float[] widths = new float[16];
            int[] aligns = new int[16];
            String[] hdrs = new String[16];
            widths[0] = 0.75f; hdrs[0] = "No."; aligns[0] = Element.ALIGN_CENTER;
            widths[1] = 2.8f; hdrs[1] = "Nama Anggota"; aligns[1] = Element.ALIGN_LEFT;
            for (int m = 0; m < 12; m++) {
                widths[2 + m] = 1.0f;
                hdrs[2 + m] = MONTHS_SHORT[m];
                aligns[2 + m] = Element.ALIGN_RIGHT;
            }
            widths[14] = 0.75f; hdrs[14] = "Bln"; aligns[14] = Element.ALIGN_CENTER;
            widths[15] = 1.55f; hdrs[15] = "Total (Rp)"; aligns[15] = Element.ALIGN_RIGHT;

            PdfPTable table = styledTable(widths);
            addHeaderRow(table, hdrs, aligns, F_TH_XS);

            long[] monthSums = new long[12];
            long grandTotal = 0L;
            int idx = 0;
            for (KontrolIuranRow r : rows) {
                grandTotal += r.totalSetahun().rupiah();
                String[] vals = new String[16];
                vals[0] = String.format("%03d", r.noAnggota());
                vals[1] = r.nama();
                for (int m = 0; m < 12; m++) {
                    long v = r.monthlyTotals()[m];
                    monthSums[m] += v;
                    vals[2 + m] = v > 0 ? Money.of(v).formatPlain() : "-";
                }
                vals[14] = r.paidMonthsCount() + "/12";
                vals[15] = r.totalSetahun().formatRupiah();
                addRow(table, vals, aligns, F_TD_XS, idx++ % 2 == 1);
            }

            String[] totalVals = new String[16];
            totalVals[0] = "";
            totalVals[1] = "TOTAL (" + rows.size() + " anggota)";
            for (int m = 0; m < 12; m++) {
                totalVals[2 + m] = monthSums[m] > 0 ? Money.of(monthSums[m]).formatPlain() : "-";
            }
            totalVals[14] = "";
            totalVals[15] = Money.of(grandTotal).formatRupiah();
            addRowStyled(table, totalVals, aligns, F_TOTAL_XS, TOTAL_BG);
            doc.add(table);
        });
    }

    public byte[] exportKontrolWajib(int fy, int refMonth, String filterLabel, List<KontrolWajibRow> rows) {
        int safeRef = Math.max(1, Math.min(12, refMonth));
        String subtitle = "Tahun Buku " + fy + "  •  Batas Kontrol s/d " + MONTHS_FULL[safeRef - 1]
                + "  •  Filter: " + (filterLabel == null || filterLabel.isBlank() ? "Semua" : filterLabel);
        return render(PageSize.A4.rotate(), "Kontrol Simpanan Wajib — 12 Bulan", subtitle, doc -> {
            long unpaidRefCount = rows.stream().filter(KontrolWajibRow::unpaidInRefMonth).count();
            long paidAllCount = rows.stream().filter(r -> r.unpaidMonthsCount() == 0).count();
            Paragraph legend = new Paragraph(
                    "Penanda:  [X] = Belum Bayar Simpanan Wajib (s/d " + MONTHS_FULL[safeRef - 1] + ")   |   "
                            + "Total Baris: " + rows.size() + "   •   Lunas: " + paidAllCount
                            + "   •   Belum Bayar " + MONTHS_FULL[safeRef - 1] + ": " + unpaidRefCount,
                    FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.2f, UNPAID_FG)
            );
            legend.setSpacingAfter(5f);
            doc.add(legend);

            float[] widths = new float[19];
            int[] aligns = new int[19];
            String[] hdrs = new String[19];
            widths[0] = 0.65f; hdrs[0] = "No."; aligns[0] = Element.ALIGN_CENTER;
            widths[1] = 2.5f; hdrs[1] = "Nama Anggota"; aligns[1] = Element.ALIGN_LEFT;
            widths[2] = 1.45f; hdrs[2] = "No. HP"; aligns[2] = Element.ALIGN_LEFT;
            widths[3] = 1.3f; hdrs[3] = "Status"; aligns[3] = Element.ALIGN_CENTER;
            for (int m = 0; m < 12; m++) {
                widths[4 + m] = 0.9f;
                hdrs[4 + m] = MONTHS_SHORT[m];
                aligns[4 + m] = Element.ALIGN_CENTER;
            }
            widths[16] = 0.72f; hdrs[16] = "Tgk"; aligns[16] = Element.ALIGN_CENTER;
            widths[17] = 1.35f; hdrs[17] = "Total Wajib"; aligns[17] = Element.ALIGN_RIGHT;
            widths[18] = 1.3f; hdrs[18] = "Est. Tgk"; aligns[18] = Element.ALIGN_RIGHT;

            Font fUnpaid = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 5.6f, UNPAID_FG);
            Font fPaid = FontFactory.getFont(FontFactory.HELVETICA, 5.6f, PAID_FG);
            Font fMuted = FontFactory.getFont(FontFactory.HELVETICA, 5.6f, MUTED);

            PdfPTable table = styledTable(widths);
            addHeaderRow(table, hdrs, aligns, F_TH_XS);

            long[] mSums = new long[12];
            long sumWajib = 0L;
            long sumEstTgk = 0L;
            int idx = 0;
            for (KontrolWajibRow r : rows) {
                Color rowBg = r.unpaidInRefMonth() ? new Color(255, 245, 245) : (idx++ % 2 == 1 ? ZEBRA : Color.WHITE);
                addMarkerCell(table, String.format("%03d", r.noAnggota()), F_TD_XS, rowBg, Element.ALIGN_CENTER);
                addMarkerCell(table, r.nama(), F_TD_XS, rowBg, Element.ALIGN_LEFT);
                addMarkerCell(table, r.noHp(), F_TD_XS, rowBg, Element.ALIGN_LEFT);
                if (r.unpaidMonthsCount() > 0) {
                    addMarkerCell(table, "BELUM (" + r.unpaidMonthsCount() + ")", fUnpaid, UNPAID_BG, Element.ALIGN_CENTER);
                } else {
                    addMarkerCell(table, "LUNAS", fPaid, PAID_BG, Element.ALIGN_CENTER);
                }
                for (int m = 0; m < 12; m++) {
                    MonthPayStatus st = r.monthStatuses()[m];
                    long val = r.wajibPerMonth()[m];
                    mSums[m] += val;
                    if (st == MonthPayStatus.UNPAID) {
                        addMarkerCell(table, "X", fUnpaid, UNPAID_BG, Element.ALIGN_CENTER);
                    } else if (st == MonthPayStatus.PAID) {
                        addMarkerCell(table, Money.of(val).formatPlain(), fPaid, rowBg, Element.ALIGN_RIGHT);
                    } else {
                        addMarkerCell(table, "-", fMuted, rowBg, Element.ALIGN_CENTER);
                    }
                }
                addMarkerCell(table, r.unpaidMonthsCount() > 0 ? r.unpaidMonthsCount() + " bln" : "-",
                        r.unpaidMonthsCount() > 0 ? fUnpaid : fMuted, rowBg, Element.ALIGN_CENTER);
                addMarkerCell(table, r.totalWajibSetahun().formatPlain(), F_TD_XS, rowBg, Element.ALIGN_RIGHT);
                addMarkerCell(table, r.estimasiTunggakan().isPositive() ? r.estimasiTunggakan().formatPlain() : "-",
                        r.estimasiTunggakan().isPositive() ? fUnpaid : fMuted, rowBg, Element.ALIGN_RIGHT);
                sumWajib += r.totalWajibSetahun().rupiah();
                sumEstTgk += r.estimasiTunggakan().rupiah();
            }

            // Total row
            addMarkerCell(table, "", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_CENTER);
            addMarkerCell(table, "TOTAL (" + rows.size() + " anggota)", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_LEFT);
            addMarkerCell(table, "", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_LEFT);
            addMarkerCell(table, "", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_CENTER);
            for (int m = 0; m < 12; m++) {
                addMarkerCell(table, mSums[m] > 0 ? Money.of(mSums[m]).formatPlain() : "-", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_RIGHT);
            }
            addMarkerCell(table, "", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_CENTER);
            addMarkerCell(table, Money.of(sumWajib).formatPlain(), F_TOTAL_XS, TOTAL_BG, Element.ALIGN_RIGHT);
            addMarkerCell(table, Money.of(sumEstTgk).formatPlain(), F_TOTAL_XS, TOTAL_BG, Element.ALIGN_RIGHT);
            doc.add(table);
        });
    }

    public byte[] exportKontrolHutang(int fy, int refMonth, String filterLabel, List<KontrolHutangRow> rows) {
        int safeRef = Math.max(1, Math.min(12, refMonth));
        String subtitle = "Tahun Buku " + fy + "  •  Batas Kontrol s/d " + MONTHS_FULL[safeRef - 1]
                + "  •  Filter: " + (filterLabel == null || filterLabel.isBlank() ? "Semua" : filterLabel);
        return render(PageSize.A4.rotate(), "Kontrol Hutang / Angsuran Pinjaman — 12 Bulan", subtitle, doc -> {
            long unpaidRefCount = rows.stream().filter(KontrolHutangRow::unpaidInRefMonth).count();
            long overdueCount = rows.stream().filter(KontrolHutangRow::pastMaturity).count();
            Paragraph legend = new Paragraph(
                    "Penanda:  [X] = Belum Bayar Angsuran (s/d " + MONTHS_FULL[safeRef - 1] + ")   |   "
                            + "Total Pinjaman: " + rows.size()
                            + "   •   Belum Bayar " + MONTHS_FULL[safeRef - 1] + ": " + unpaidRefCount
                            + "   •   Jatuh Tempo: " + overdueCount,
                    FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.2f, UNPAID_FG)
            );
            legend.setSpacingAfter(5f);
            doc.add(legend);

            float[] widths = new float[19];
            int[] aligns = new int[19];
            String[] hdrs = new String[19];
            widths[0] = 0.65f; hdrs[0] = "No."; aligns[0] = Element.ALIGN_CENTER;
            widths[1] = 2.4f; hdrs[1] = "Nama Peminjam"; aligns[1] = Element.ALIGN_LEFT;
            widths[2] = 0.9f; hdrs[2] = "Tipe/Tnr"; aligns[2] = Element.ALIGN_CENTER;
            widths[3] = 1.25f; hdrs[3] = "Sisa Pokok"; aligns[3] = Element.ALIGN_RIGHT;
            widths[4] = 1.4f; hdrs[4] = "Status"; aligns[4] = Element.ALIGN_CENTER;
            for (int m = 0; m < 12; m++) {
                widths[5 + m] = 0.88f;
                hdrs[5 + m] = MONTHS_SHORT[m];
                aligns[5 + m] = Element.ALIGN_CENTER;
            }
            widths[17] = 0.65f; hdrs[17] = "Tgk"; aligns[17] = Element.ALIGN_CENTER;
            widths[18] = 1.25f; hdrs[18] = "No. HP"; aligns[18] = Element.ALIGN_LEFT;

            Font fUnpaid = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 5.5f, UNPAID_FG);
            Font fWarn = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 5.5f, WARN_FG);
            Font fPaid = FontFactory.getFont(FontFactory.HELVETICA, 5.5f, PAID_FG);
            Font fMuted = FontFactory.getFont(FontFactory.HELVETICA, 5.5f, MUTED);

            PdfPTable table = styledTable(widths);
            addHeaderRow(table, hdrs, aligns, F_TH_XS);

            long sumSisa = 0L;
            long[] mSums = new long[12];
            int idx = 0;
            for (KontrolHutangRow r : rows) {
                boolean alertRow = r.unpaidInRefMonth() || r.pastMaturity();
                Color rowBg = alertRow ? new Color(255, 245, 245) : (idx++ % 2 == 1 ? ZEBRA : Color.WHITE);
                addMarkerCell(table, String.format("%03d", r.noAnggota()), F_TD_XS, rowBg, Element.ALIGN_CENTER);
                addMarkerCell(table, r.nama(), F_TD_XS, rowBg, Element.ALIGN_LEFT);
                String tipe = "JANGKA_PENDEK".equals(r.loanType()) ? "Sem " + r.tenorBulan() + "X" : "Reg " + r.tenorBulan() + "X";
                addMarkerCell(table, tipe, F_TD_XS, rowBg, Element.ALIGN_CENTER);
                addMarkerCell(table, r.sisaPokok().formatPlain(), F_TD_XS, rowBg, Element.ALIGN_RIGHT);
                sumSisa += r.sisaPokok().rupiah();

                if (r.pastMaturity()) {
                    addMarkerCell(table, "JATUH TEMPO", fWarn, WARN_BG, Element.ALIGN_CENTER);
                } else if (r.unpaidMonthsCount() > 0) {
                    addMarkerCell(table, "BELUM (" + r.unpaidMonthsCount() + ")", fUnpaid, UNPAID_BG, Element.ALIGN_CENTER);
                } else {
                    addMarkerCell(table, "LUNAS".equals(r.loanStatus()) ? "LUNAS" : "LANCAR", fPaid, PAID_BG, Element.ALIGN_CENTER);
                }

                for (int m = 0; m < 12; m++) {
                    MonthPayStatus st = r.monthStatuses()[m];
                    long val = r.totalPerMonth()[m];
                    mSums[m] += val;
                    if (st == MonthPayStatus.UNPAID) {
                        addMarkerCell(table, "X", fUnpaid, UNPAID_BG, Element.ALIGN_CENTER);
                    } else if (st == MonthPayStatus.PAID) {
                        addMarkerCell(table, Money.of(val).formatPlain(), fPaid, rowBg, Element.ALIGN_RIGHT);
                    } else if (st == MonthPayStatus.SETTLED) {
                        addMarkerCell(table, "Lunas", fMuted, rowBg, Element.ALIGN_CENTER);
                    } else {
                        addMarkerCell(table, "-", fMuted, rowBg, Element.ALIGN_CENTER);
                    }
                }
                addMarkerCell(table, r.unpaidMonthsCount() > 0 ? r.unpaidMonthsCount() + "x" : "-",
                        r.unpaidMonthsCount() > 0 ? fUnpaid : fMuted, rowBg, Element.ALIGN_CENTER);
                addMarkerCell(table, r.noHp(), F_TD_XS, rowBg, Element.ALIGN_LEFT);
            }

            addMarkerCell(table, "", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_CENTER);
            addMarkerCell(table, "TOTAL (" + rows.size() + " pinjaman)", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_LEFT);
            addMarkerCell(table, "", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_CENTER);
            addMarkerCell(table, Money.of(sumSisa).formatPlain(), F_TOTAL_XS, TOTAL_BG, Element.ALIGN_RIGHT);
            addMarkerCell(table, "", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_CENTER);
            for (int m = 0; m < 12; m++) {
                addMarkerCell(table, mSums[m] > 0 ? Money.of(mSums[m]).formatPlain() : "-", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_RIGHT);
            }
            addMarkerCell(table, "", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_CENTER);
            addMarkerCell(table, "", F_TOTAL_XS, TOTAL_BG, Element.ALIGN_LEFT);
            doc.add(table);
        });
    }

    public byte[] exportTransactionMonitor(int fy, String filterDesc, List<TransactionMonitorRow> rows) {
        String subtitle = "Tahun Buku " + fy + (filterDesc == null || filterDesc.isBlank() ? "" : "  •  " + filterDesc);
        return render(PageSize.A4.rotate(), "Monitor Jurnal & Transaksi Koperasi", subtitle, doc -> {
            float[] widths = {1.1f, 1.85f, 1.55f, 1.9f, 3.3f, 1.15f, 1.45f, 1.0f};
            int[] aligns = {
                    Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT,
                    Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT, Element.ALIGN_CENTER
            };
            String[] hdrs = {"Tanggal", "No. Bukti", "Jenis", "Anggota", "Uraian", "Petugas", "Nominal (Rp)", "Status"};
            PdfPTable table = styledTable(widths);
            addHeaderRow(table, hdrs, aligns, F_TH);

            long sumPosted = 0L;
            int idx = 0;
            for (TransactionMonitorRow r : rows) {
                boolean isRev = "REVERSED".equals(r.status());
                if (!isRev) sumPosted += r.totalNominal().rupiah();
                addRowStyled(table, new String[]{
                        r.entryDate() == null ? "-" : r.entryDate().format(DATE_FMT),
                        r.voucherNo(),
                        ReportingQueryService.friendlyJournalType(r.journalType()),
                        r.memberSummary(),
                        r.description(),
                        r.createdBy(),
                        r.totalNominal().formatPlain(),
                        isRev ? "BATAL" : "POSTED"
                }, aligns, F_TD, isRev ? UNPAID_BG : (idx++ % 2 == 1 ? ZEBRA : Color.WHITE));
            }
            addRowStyled(table, new String[]{
                    "TOTAL", rows.size() + " trx", "", "", "Total transaksi aktif (POSTED)", "",
                    Money.of(sumPosted).formatRupiah(), ""
            }, aligns, F_TOTAL, TOTAL_BG);
            doc.add(table);
        });
    }

    private void addMarkerCell(PdfPTable table, String text, Font font, Color bg, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text == null ? "" : text, font));
        c.setBackgroundColor(bg);
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(2.2f);
        c.setBorderColor(BORDER);
        c.setBorderWidth(0.35f);
        table.addCell(c);
    }

    public byte[] exportShuRat(ShuAllocationPlan plan) {
        String status = plan.fiscalYearClosed() ? "Tahun Buku Ditutup"
                : plan.alreadyPosted() ? "SHU Sudah Dikapitalisasi"
                : plan.shuBersih().isPositive() ? "Simulasi — Siap Diposting (Non-Tunai)" : "SHU Belum Positif";
        return render(PageSize.A4, "Simulasi & Alokasi SHU RAT", "Tahun Buku " + plan.fiscalYear() + " • " + status, doc -> {
            addSectionHeading(doc, "I. Ringkasan Alokasi SHU Bersih — TA " + plan.fiscalYear());
            PdfPTable alloc = styledTable(new float[]{6.4f, 2.6f});
            addHeaderRow(alloc, new String[]{"Komponen Alokasi SHU", "Jumlah (Rp)"}, new int[]{Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TH);
            String[][] items = {
                    {"SHU Bersih Tahun Buku " + plan.fiscalYear(), plan.shuBersih().formatRupiah()},
                    {"Jasa Modal (Anggota)", plan.jasaModal().formatRupiah()},
                    {"Jasa Anggota (Pinjaman)", plan.jasaAnggota().formatRupiah()},
                    {"Dana Cadangan (3201)", plan.danaCadangan().formatRupiah()},
                    {"Dana Pengurus (2301)", plan.danaPengurus().formatRupiah()},
                    {"Dana Karyawan (2302)", plan.danaKaryawan().formatRupiah()},
                    {"Dana Pendidikan (2303)", plan.danaPendidikan().formatRupiah()},
                    {"Dana Sosial (2304)", plan.danaSosial().formatRupiah()},
                    {"Dana Pemb. Daerah Kerja (2305)", plan.danaPembDaerah().formatRupiah()},
                    {"Penyisihan Insentif (2306)", plan.penyisihanInsentif().formatRupiah()}
            };
            for (int i = 0; i < items.length; i++) {
                addRow(alloc, items[i], new int[]{Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, F_TD, i % 2 == 1);
            }
            addTotalRow(alloc, "Total Alokasi 9 Komponen SHU", plan.totalAllocated().formatRupiah(), 1, F_TOTAL);
            doc.add(alloc);

            addSectionHeading(doc, "II. Rincian Jasa Modal & Jasa Anggota per Anggota");
            float[] widths = {0.9f, 3.0f, 1.5f, 1.5f, 1.4f, 1.4f, 1.7f};
            int[] aligns = {
                    Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT,
                    Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT
            };
            PdfPTable members = styledTable(widths);
            addHeaderRow(members, new String[]{"No. Agt", "Nama Anggota", "Basis Simpanan", "Basis Pinjaman", "Jasa Modal", "Jasa Anggota", "Masuk Sukarela"}, aligns, F_TH);
            long sJm = 0, sJa = 0, sTot = 0;
            int idx = 0;
            for (MemberShuShare s : plan.memberShares()) {
                sJm += s.jasaModal().rupiah();
                sJa += s.jasaAnggota().rupiah();
                sTot += s.totalShare().rupiah();
                addRow(members, new String[]{
                        String.format("%03d", s.noAnggota()),
                        s.nama(),
                        s.modalBasis().formatPlain(),
                        s.jasaBasis().formatPlain(),
                        s.jasaModal().formatPlain(),
                        s.jasaAnggota().formatPlain(),
                        s.totalShare().formatRupiah()
                }, aligns, F_TD, idx++ % 2 == 1);
            }
            addRowStyled(members, new String[]{
                    "", "TOTAL (" + plan.memberShares().size() + " anggota)", "", "",
                    Money.of(sJm).formatPlain(),
                    Money.of(sJa).formatPlain(),
                    Money.of(sTot).formatRupiah()
            }, aligns, F_TOTAL, TOTAL_BG);
            doc.add(members);
        });
    }

    public byte[] exportBuktiPenerimaanKas(BuktiPenerimaanKasReport report) {
        final int PAGE1_ROWS = 15;
        final int CONT_ROWS = 18;
        final Color HDR_BG = new Color(226, 232, 240);
        final Color NUM_BG = new Color(203, 213, 225);
        final Color SUB_BG = new Color(241, 245, 249);
        final float[] WIDTHS = {0.55f, 0.65f, 3.0f, 1.55f, 1.35f, 0.85f, 1.25f, 1.25f, 1.25f, 1.45f, 1.30f, 1.55f, 0.90f, 1.60f, 0.85f};
        final Font fTitle = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11f, Color.BLACK);
        final Font fMeta = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8f, Color.BLACK);
        final Font fNarr = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.2f, Color.BLACK);
        final Font fHdr = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.2f, Color.BLACK);
        final Font fNum = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.3f, Color.BLACK);
        final Font fCell = FontFactory.getFont(FontFactory.HELVETICA, 6.8f, Color.BLACK);
        final Font fTot = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.8f, Color.BLACK);
        final Font fNb = FontFactory.getFont(FontFactory.HELVETICA, 6.8f, Color.BLACK);
        final DateTimeFormatter dShort = DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH);
        final DateTimeFormatter dLong = DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH);
        final DateTimeFormatter dDash = DateTimeFormatter.ofPattern("dd-MM-yyyy");

        List<BuktiPenerimaanKasRow> allRows = report.rows() == null ? List.of() : report.rows();
        List<List<BuktiPenerimaanKasRow>> pages = new ArrayList<>();
        if (allRows.isEmpty()) {
            pages.add(List.of());
        } else {
            int offset = 0;
            int firstEnd = Math.min(allRows.size(), PAGE1_ROWS);
            pages.add(allRows.subList(0, firstEnd));
            offset = firstEnd;
            while (offset < allRows.size()) {
                int end = Math.min(allRows.size(), offset + CONT_ROWS);
                pages.add(allRows.subList(offset, end));
                offset = end;
            }
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 20, 20, 16, 22);
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            writer.setPageEvent(new LedgerPageFooterEvent());
            doc.open();

            // Running totals: [0]=Col4, [1]=Col7, [2]=Col8, [3]=Col9, [4]=Col10, [5]=Col11, [6]=Col12, [7]=Col14
            long[] running = new long[8];
            int totalPages = pages.size();

            for (int pIdx = 0; pIdx < totalPages; pIdx++) {
                if (pIdx > 0) doc.newPage();
                boolean isFirst = (pIdx == 0);
                boolean isLast = (pIdx == totalPages - 1);
                List<BuktiPenerimaanKasRow> slice = pages.get(pIdx);
                int slotCount = isFirst ? PAGE1_ROWS : CONT_ROWS;

                if (isFirst) {
                    PdfPTable top = new PdfPTable(new float[]{6.5f, 3.5f});
                    top.setWidthPercentage(100);
                    top.setSpacingAfter(2);

                    PdfPCell left = new PdfPCell();
                    left.setBorder(Rectangle.NO_BORDER);
                    left.setPadding(0);
                    Paragraph pTitle = new Paragraph("BUKTI PENERIMAAN UANG KAS KOPERASI DANA HIDUP SEJAHTERA", fTitle);
                    pTitle.setAlignment(Element.ALIGN_CENTER);
                    Paragraph pNo = new Paragraph("No: " + safeStr(report.noBukti()), fMeta);
                    pNo.setAlignment(Element.ALIGN_CENTER);
                    pNo.setSpacingBefore(2);
                    left.addElement(pTitle);
                    left.addElement(pNo);
                    top.addCell(left);

                    PdfPCell right = new PdfPCell();
                    right.setBorder(Rectangle.NO_BORDER);
                    right.setPadding(0);
                    right.setPaddingLeft(12);
                    String tglByr = report.tglPembayaran() == null ? "........................" : report.tglPembayaran().format(dDash);
                    String tglBuk = report.tglPembukuan() == null ? "........................" : report.tglPembukuan().format(dDash);
                    right.addElement(new Paragraph("Tanggal pembayaran : " + tglByr, fMeta));
                    right.addElement(new Paragraph("Tanggal pembukuan  : " + tglBuk, fMeta));
                    right.addElement(new Paragraph("Paraf              : ............................", fMeta));
                    top.addCell(right);
                    doc.add(top);

                    Paragraph narr = new Paragraph(
                            "Diterima dari: anggota Koperasi Dana Hidup Sejahtera: simp. Pokok, wajib, asuransi perlindungan jiwa anggota koperasi, angsuran pokok pinjaman, jasa / bunga pinjaman masing-masing di bawah ini:",
                            fNarr
                    );
                    narr.setSpacingBefore(2);
                    narr.setSpacingAfter(4);
                    doc.add(narr);
                }

                PdfPTable table = new PdfPTable(WIDTHS);
                table.setWidthPercentage(100);

                // Row 1 grouped headers
                table.addCell(ledgerHeaderCell("No", 2, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Nama", 1, 2, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Pokok Pinjaman\nUang Koperasi", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Tanggal\nBulan\nRealisasi\nPinjaman", 1, 2, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Jangka\nwaktu\nPinjm", 1, 2, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Bayar Simpanan", 3, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Bayar Angsuran", 2, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Jumlah\nPembayaran", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Bayar\nAngs\nyg ke:", 1, 2, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Sisa Angs.Pok\npinjaman\n4-10", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Sisa\nAngs\nyg ke\n6-13", 1, 2, fHdr, HDR_BG));

                // Row 2 sub-headers
                table.addCell(ledgerHeaderCell("Urt", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Aggt", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("(Rp)", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Pokok\n(Rp)", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Wajib\n(Rp)", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("A.P.J. A. K\n(Rp)", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Pokok\n(Rp)", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Bunga\n(Rp)", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("7+8+9+10+11\n(Rp)", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("(Rp)", 1, 1, fHdr, HDR_BG));

                // Row 3 column numbers 1..15
                for (int c = 1; c <= 15; c++) {
                    PdfPCell nc = ledgerCell(String.valueOf(c), Element.ALIGN_CENTER, fNum, NUM_BG, 13f);
                    nc.setPadding(1.5f);
                    table.addCell(nc);
                }

                // Continuation top carry-forward row ("Jumlah pindahan")
                if (!isFirst) {
                    addLedgerTotalRow(table, "Jumlah pindahan ........................", running, fTot, SUB_BG, report.blankFormMode(), false, false);
                }

                long[] pageSum = new long[8];
                float rowHeight = isFirst ? 18.5f : 19f;
                for (int i = 0; i < slotCount; i++) {
                    if (i < slice.size()) {
                        BuktiPenerimaanKasRow r = slice.get(i);
                        long c4 = r.hasLoan() ? r.pokokPinjaman().rupiah() : 0L;
                        long c7 = report.blankFormMode() ? 0L : r.bayarPokokSimpanan().rupiah();
                        long c8 = report.blankFormMode() ? 0L : r.bayarWajib().rupiah();
                        long c9 = report.blankFormMode() ? 0L : r.bayarApjak().rupiah();
                        long c10 = report.blankFormMode() ? 0L : r.bayarAngsuranPokok().rupiah();
                        long c11 = report.blankFormMode() ? 0L : r.bayarAngsuranBunga().rupiah();
                        long c12 = c7 + c8 + c9 + c10 + c11;
                        long c14 = r.hasLoan() ? r.sisaPokokPinjaman().rupiah() : 0L;

                        pageSum[0] += c4;
                        pageSum[1] += c7;
                        pageSum[2] += c8;
                        pageSum[3] += c9;
                        pageSum[4] += c10;
                        pageSum[5] += c11;
                        pageSum[6] += c12;
                        pageSum[7] += c14;

                        table.addCell(ledgerCell(r.noUrut() == null ? "" : String.format("%02d", r.noUrut()), Element.ALIGN_CENTER, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(r.noAnggota() == null ? "" : String.format("%02d", r.noAnggota()), Element.ALIGN_CENTER, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(r.nama(), Element.ALIGN_LEFT, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(c4 > 0 ? Money.of(c4).formatPlain() : "", Element.ALIGN_RIGHT, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(r.hasLoan() && r.tglRealisasi() != null ? r.tglRealisasi().format(dShort) : "", Element.ALIGN_CENTER, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(r.hasLoan() && r.jangkaWaktuBulan() != null ? r.jangkaWaktuBulan() + " X" : "", Element.ALIGN_CENTER, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(c7 > 0 ? Money.of(c7).formatPlain() : "", Element.ALIGN_RIGHT, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(c8 > 0 ? Money.of(c8).formatPlain() : "", Element.ALIGN_RIGHT, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(c9 > 0 ? Money.of(c9).formatPlain() : "", Element.ALIGN_RIGHT, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(c10 > 0 ? Money.of(c10).formatPlain() : "", Element.ALIGN_RIGHT, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(c11 > 0 ? Money.of(c11).formatPlain() : "", Element.ALIGN_RIGHT, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(c12 > 0 ? Money.of(c12).formatPlain() : "", Element.ALIGN_RIGHT, fCell, Color.WHITE, rowHeight));
                        String col13 = (!r.hasLoan() || report.blankFormMode()) ? ""
                                : (r.bayarAngsKe() != null && r.bayarAngsKe() > 0 ? r.bayarAngsKe() + " X" : "-");
                        table.addCell(ledgerCell(col13, Element.ALIGN_CENTER, fCell, Color.WHITE, rowHeight));
                        table.addCell(ledgerCell(r.hasLoan() ? Money.of(c14).formatPlain() : "", Element.ALIGN_RIGHT, fCell, Color.WHITE, rowHeight));
                        String col15 = !r.hasLoan() ? ""
                                : (report.blankFormMode() && r.jangkaWaktuBulan() != null ? ""
                                : (r.sisaAngsKe() != null ? r.sisaAngsKe() + " X" : ""));
                        table.addCell(ledgerCell(col15, Element.ALIGN_CENTER, fCell, Color.WHITE, rowHeight));
                    } else {
                        for (int col = 0; col < 15; col++) {
                            table.addCell(ledgerCell("", Element.ALIGN_LEFT, fCell, Color.WHITE, rowHeight));
                        }
                    }
                }

                for (int k = 0; k < 8; k++) running[k] += pageSum[k];

                // Bottom subtotal rows
                addLedgerTotalRow(table, "Jumlah lembar ........................", pageSum, fTot, SUB_BG, report.blankFormMode(), isLast, false);
                if (!isFirst && !isLast) {
                    addLedgerTotalRow(table, "Jumlah pindahan ........................", running, fTot, HDR_BG, report.blankFormMode(), false, true);
                } else if (isLast) {
                    addLedgerTotalRow(table, "Jumlah semuanya ........................", running, fTot, HDR_BG, report.blankFormMode(), true, true);
                }

                doc.add(table);

                // Per-page NB notes for short-term loans (JANGKA_PENDEK)
                for (BuktiPenerimaanKasRow r : slice) {
                    if (r.hasLoan() && r.pinjamanSementara()) {
                        String aggt = r.noAnggota() == null ? "-" : String.format("%02d", r.noAnggota());
                        String tStart = r.tglRealisasi() == null ? "-" : r.tglRealisasi().format(dLong);
                        String tEnd = (r.tglRealisasi() == null || r.jangkaWaktuBulan() == null)
                                ? "-" : r.tglRealisasi().plusMonths(r.jangkaWaktuBulan()).format(dLong);
                        int tenor = r.jangkaWaktuBulan() == null ? 0 : r.jangkaWaktuBulan();
                        Paragraph nb = new Paragraph(
                                "NB. NOMOR ANGGOTA " + aggt + " PINJAMAN SEMENTARA DARI TGL " + tStart + " S/D TGL " + tEnd + " (" + tenor + " BULAN)",
                                fNb
                        );
                        nb.setLeading(8.5f);
                        nb.setSpacingBefore(1.5f);
                        doc.add(nb);
                    }
                }
                if (isLast && report.catatanTambahan() != null && !report.catatanTambahan().isBlank()) {
                    Paragraph extra = new Paragraph("NB. " + report.catatanTambahan().trim(), fNb);
                    extra.setLeading(8.5f);
                    extra.setSpacingBefore(2f);
                    doc.add(extra);
                }
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF Bukti Penerimaan Kas: " + e.getMessage());
        }
    }

    private PdfPCell ledgerHeaderCell(String text, int colspan, int rowspan, Font font, Color bg) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setColspan(colspan);
        c.setRowspan(rowspan);
        c.setBackgroundColor(bg);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setBorderColor(Color.BLACK);
        c.setBorderWidth(0.5f);
        c.setPadding(2.2f);
        return c;
    }

    private PdfPCell ledgerCell(String text, int align, Font font, Color bg, float minHeight) {
        PdfPCell c = new PdfPCell(new Phrase(text == null ? "" : text, font));
        c.setBackgroundColor(bg);
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setBorderColor(Color.BLACK);
        c.setBorderWidth(0.45f);
        c.setPadding(2f);
        c.setMinimumHeight(minHeight);
        return c;
    }

    private void addLedgerTotalRow(
            PdfPTable table, String label, long[] sums, Font font, Color bg,
            boolean blankMode, boolean dashZero, boolean thickBottom
    ) {
        PdfPCell lbl = new PdfPCell(new Phrase(label, font));
        lbl.setColspan(3);
        lbl.setBackgroundColor(bg);
        lbl.setHorizontalAlignment(Element.ALIGN_LEFT);
        lbl.setVerticalAlignment(Element.ALIGN_MIDDLE);
        lbl.setBorderColor(Color.BLACK);
        lbl.setBorderWidth(0.5f);
        if (thickBottom) lbl.setBorderWidthBottom(1.1f);
        lbl.setMinimumHeight(17f);
        lbl.setPadding(2.2f);
        table.addCell(lbl);

        // Col 4 (sums[0]), Col 5, Col 6, Col 7..12 (sums[1..6]), Col 13, Col 14 (sums[7]), Col 15
        table.addCell(ledgerTotalVal(sums[0], font, bg, dashZero, thickBottom));
        table.addCell(ledgerTotalEmpty(bg, thickBottom));
        table.addCell(ledgerTotalEmpty(bg, thickBottom));
        for (int i = 1; i <= 6; i++) {
            if (blankMode) table.addCell(ledgerTotalEmpty(bg, thickBottom));
            else table.addCell(ledgerTotalVal(sums[i], font, bg, dashZero, thickBottom));
        }
        table.addCell(ledgerTotalEmpty(bg, thickBottom));
        table.addCell(ledgerTotalVal(sums[7], font, bg, dashZero, thickBottom));
        table.addCell(ledgerTotalEmpty(bg, thickBottom));
    }

    private PdfPCell ledgerTotalVal(long val, Font font, Color bg, boolean dashZero, boolean thickBottom) {
        String txt = val > 0 ? Money.of(val).formatPlain() : (dashZero ? "-" : "");
        int align = val > 0 ? Element.ALIGN_RIGHT : Element.ALIGN_CENTER;
        PdfPCell c = ledgerCell(txt, align, font, bg, 17f);
        c.setBorderWidth(0.5f);
        if (thickBottom) c.setBorderWidthBottom(1.1f);
        return c;
    }

    private PdfPCell ledgerTotalEmpty(Color bg, boolean thickBottom) {
        PdfPCell c = ledgerCell("", Element.ALIGN_CENTER, F_TD_XS, bg, 17f);
        c.setBorderWidth(0.5f);
        if (thickBottom) c.setBorderWidthBottom(1.1f);
        return c;
    }

    private String safeStr(String s) {
        return s == null ? "" : s;
    }

    private static final class LedgerPageFooterEvent extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            ColumnText.showTextAligned(
                    writer.getDirectContent(),
                    Element.ALIGN_RIGHT,
                    new Phrase("halaman " + writer.getPageNumber(), F_FOOTER),
                    document.right(),
                    document.bottom() - 12,
                    0
            );
        }
    }

    public byte[] exportDaftarPeminjam(DaftarPeminjamReport report) {
        final int ROWS_PER_PAGE = 15;
        final Color HDR_BG = new Color(226, 232, 240);
        final Color NUM_BG = new Color(203, 213, 225);
        final Color SUB_BG = new Color(241, 245, 249);
        final float[] WIDTHS = {0.55f, 0.75f, 3.0f, 1.8f, 1.55f, 1.15f, 1.4f, 1.4f, 1.55f, 1.15f, 1.65f};
        final Font fTitle = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11.5f, Color.BLACK);
        final Font fSub = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Color.BLACK);
        final Font fHdr = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.0f, Color.BLACK);
        final Font fRate = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.8f, Color.BLACK);
        final Font fNum = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.8f, Color.BLACK);
        final Font fCell = FontFactory.getFont(FontFactory.HELVETICA, 7.8f, Color.BLACK);
        final Font fTot = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.8f, Color.BLACK);
        final Font fSig = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, Color.BLACK);
        final Font fSigBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, Color.BLACK);
        final DateTimeFormatter dDash = DateTimeFormatter.ofPattern("dd-MM-yyyy");
        final String[] monthsUpper = {"", "JANUARI", "FEBRUARI", "MARET", "APRIL", "MEI", "JUNI", "JULI", "AGUSTUS", "SEPTEMBER", "OKTOBER", "NOVEMBER", "DESEMBER"};
        final String[] monthsTitle = {"", "Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember"};

        List<DaftarPeminjamRow> allRows = report.rows() == null ? List.of() : report.rows();
        List<List<DaftarPeminjamRow>> pages = new ArrayList<>();
        if (allRows.isEmpty()) {
            pages.add(List.of());
        } else {
            for (int off = 0; off < allRows.size(); off += ROWS_PER_PAGE) {
                pages.add(allRows.subList(off, Math.min(allRows.size(), off + ROWS_PER_PAGE)));
            }
        }

        int startPage = Math.max(1, report.startPageNumber());
        String monthUpper = (report.month() >= 1 && report.month() <= 12) ? monthsUpper[report.month()] : String.valueOf(report.month());

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 28, 28, 18, 22);
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            writer.setPageEvent(new OffsetPageFooterEvent(startPage));
            doc.open();

            // Running totals: [0]=Col4 Pokok, [1]=Col7 ADM, [2]=Col8 SWK, [3]=Col9 Asuransi, [4]=Col11 Total
            long[] running = new long[5];
            int totalPages = pages.size();

            for (int pIdx = 0; pIdx < totalPages; pIdx++) {
                if (pIdx > 0) doc.newPage();
                boolean isFirst = (pIdx == 0);
                boolean isLast = (pIdx == totalPages - 1);
                List<DaftarPeminjamRow> slice = pages.get(pIdx);

                Paragraph pTitle = new Paragraph("DAFTAR PINJAMAN UANG ANGGOTA KOPERASI DANA HIDUP SEJAHTERA", fTitle);
                pTitle.setAlignment(Element.ALIGN_CENTER);
                Paragraph pMonth = new Paragraph("Bulan: " + monthUpper + " " + report.fiscalYear(), fSub);
                pMonth.setAlignment(Element.ALIGN_CENTER);
                pMonth.setSpacingBefore(2);
                pMonth.setSpacingAfter(5);
                doc.add(pTitle);
                doc.add(pMonth);

                PdfPTable table = new PdfPTable(WIDTHS);
                table.setWidthPercentage(100);

                // Row 1 grouped header (4-row header matching binder photo)
                table.addCell(ledgerHeaderCell("No", 2, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Nama Peminjam", 1, 4, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Pokok\nPinjaman", 1, 3, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Bulan realisasi\npinjaman\ntanggal", 1, 4, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Jangka\nWaktu\nPinjaman\n(kali)", 1, 4, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Potongan Pinjaman Uang / membeli\nbarang", 3, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Jumlah\npersentase\n(%)", 1, 3, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Jumlah uang\n7+8+9", 1, 3, fHdr, HDR_BG));

                // Row 2
                table.addCell(ledgerHeaderCell("Urt", 1, 3, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Aggt", 1, 3, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("ADM Pinj", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("SWK", 1, 1, fHdr, HDR_BG));
                table.addCell(ledgerHeaderCell("Asuransi\nPerlind P.U.K", 1, 1, fHdr, HDR_BG));

                // Row 3 (rate row)
                table.addCell(ledgerHeaderCell("1%", 1, 1, fRate, HDR_BG));
                table.addCell(ledgerHeaderCell("1%", 1, 1, fRate, HDR_BG));
                table.addCell(ledgerHeaderCell("1-6%", 1, 1, fRate, HDR_BG));

                // Row 4 (unit / formula row)
                table.addCell(ledgerHeaderCell("(Rp)", 1, 1, fRate, HDR_BG));
                table.addCell(ledgerHeaderCell("(Rp)", 1, 1, fRate, HDR_BG));
                table.addCell(ledgerHeaderCell("(Rp)", 1, 1, fRate, HDR_BG));
                table.addCell(ledgerHeaderCell("(Rp)", 1, 1, fRate, HDR_BG));
                table.addCell(ledgerHeaderCell("7+8+9", 1, 1, fRate, HDR_BG));
                table.addCell(ledgerHeaderCell("(Rp)", 1, 1, fRate, HDR_BG));

                // Row 5 (column numbers 1..11)
                for (int c = 1; c <= 11; c++) {
                    PdfPCell nc = ledgerCell(String.valueOf(c), Element.ALIGN_CENTER, fNum, NUM_BG, 14f);
                    nc.setPadding(1.5f);
                    table.addCell(nc);
                }

                // Continuation top carry-forward row
                if (!isFirst) {
                    addLoanListTotalRow(table, "Jumlah pindahan ........................", running, fTot, SUB_BG, report.blankFormMode(), false);
                }

                long[] pageSum = new long[5];
                float rowH = 17.0f;
                for (int i = 0; i < ROWS_PER_PAGE; i++) {
                    int rowNum = pIdx * ROWS_PER_PAGE + i + 1;
                    if (i < slice.size() && !report.blankFormMode()) {
                        DaftarPeminjamRow r = slice.get(i);
                        long c4 = r.pokokPinjaman().rupiah();
                        long c7 = r.potonganAdm().rupiah();
                        long c8 = r.potonganSwk().rupiah();
                        long c9 = r.potonganAsuransi().rupiah();
                        long c11 = c7 + c8 + c9;
                        pageSum[0] += c4; pageSum[1] += c7; pageSum[2] += c8; pageSum[3] += c9; pageSum[4] += c11;

                        table.addCell(ledgerCell(String.valueOf(rowNum), Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(String.valueOf(r.noAnggota()), Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(r.namaPeminjam(), Element.ALIGN_LEFT, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(c4 > 0 ? Money.of(c4).formatPlain() : "-", Element.ALIGN_RIGHT, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(r.tglRealisasi() == null ? "" : r.tglRealisasi().format(dDash), Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(r.tenorBulan() + " x", Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(c7 > 0 ? Money.of(c7).formatPlain() : "-", c7 > 0 ? Element.ALIGN_RIGHT : Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(c8 > 0 ? Money.of(c8).formatPlain() : "-", c8 > 0 ? Element.ALIGN_RIGHT : Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(c9 > 0 ? Money.of(c9).formatPlain() : "-", c9 > 0 ? Element.ALIGN_RIGHT : Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(r.formattedPersen(), Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                        table.addCell(ledgerCell(c11 > 0 ? Money.of(c11).formatPlain() : "-", c11 > 0 ? Element.ALIGN_RIGHT : Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                    } else {
                        table.addCell(ledgerCell(String.valueOf(rowNum), Element.ALIGN_CENTER, fCell, Color.WHITE, rowH));
                        for (int col = 1; col < 11; col++) {
                            table.addCell(ledgerCell("", Element.ALIGN_LEFT, fCell, Color.WHITE, rowH));
                        }
                    }
                }

                for (int k = 0; k < 5; k++) running[k] += pageSum[k];

                if (totalPages == 1) {
                    addLoanListTotalRow(table, "Jumlah ..............................", pageSum, fTot, SUB_BG, report.blankFormMode(), true);
                } else if (!isLast) {
                    addLoanListTotalRow(table, "Jumlah lembar ........................", pageSum, fTot, SUB_BG, report.blankFormMode(), false);
                    addLoanListTotalRow(table, "Jumlah pindahan ........................", running, fTot, HDR_BG, report.blankFormMode(), true);
                } else {
                    addLoanListTotalRow(table, "Jumlah lembar ........................", pageSum, fTot, SUB_BG, report.blankFormMode(), false);
                    addLoanListTotalRow(table, "Jumlah semuanya ........................", running, fTot, HDR_BG, report.blankFormMode(), true);
                }

                doc.add(table);

                if (isLast) {
                    String city = (report.kotaTtd() == null || report.kotaTtd().isBlank()) ? "Sumbawa Besar" : report.kotaTtd().trim();
                    LocalDate sigDate = report.tglTtd() == null ? LocalDate.of(report.fiscalYear(), report.month(), 2) : report.tglTtd();
                    String sigDateStr = String.format("%02d %s %d", sigDate.getDayOfMonth(), monthsTitle[sigDate.getMonthValue()], sigDate.getYear());
                    String bendahara = (report.namaBendahara() == null || report.namaBendahara().isBlank())
                            ? "I Dewa Putu Ariyoga" : report.namaBendahara().trim();

                    PdfPTable sig = new PdfPTable(new float[]{6.8f, 3.2f});
                    sig.setWidthPercentage(100);
                    sig.setSpacingBefore(8);
                    PdfPCell empty = new PdfPCell(new Phrase(""));
                    empty.setBorder(Rectangle.NO_BORDER);
                    sig.addCell(empty);

                    PdfPCell rightSig = new PdfPCell();
                    rightSig.setBorder(Rectangle.NO_BORDER);
                    rightSig.setHorizontalAlignment(Element.ALIGN_CENTER);
                    Paragraph pDate = new Paragraph(city + ", " + sigDateStr, fSig);
                    pDate.setAlignment(Element.ALIGN_CENTER);
                    Paragraph pRole = new Paragraph("Bendahara", fSig);
                    pRole.setAlignment(Element.ALIGN_CENTER);
                    pRole.setSpacingBefore(2);
                    Paragraph pName = new Paragraph(bendahara, fSigBold);
                    pName.setAlignment(Element.ALIGN_CENTER);
                    pName.setSpacingBefore(28);
                    rightSig.addElement(pDate);
                    rightSig.addElement(pRole);
                    rightSig.addElement(pName);
                    sig.addCell(rightSig);
                    doc.add(sig);
                }
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF Daftar Peminjam: " + e.getMessage());
        }
    }

    private void addLoanListTotalRow(
            PdfPTable table, String label, long[] sums, Font font, Color bg, boolean blankMode, boolean thickBottom
    ) {
        PdfPCell lbl = new PdfPCell(new Phrase(label, font));
        lbl.setColspan(3);
        lbl.setBackgroundColor(bg);
        lbl.setHorizontalAlignment(Element.ALIGN_LEFT);
        lbl.setVerticalAlignment(Element.ALIGN_MIDDLE);
        lbl.setBorderColor(Color.BLACK);
        lbl.setBorderWidth(0.5f);
        if (thickBottom) lbl.setBorderWidthBottom(1.1f);
        lbl.setMinimumHeight(18f);
        lbl.setPadding(2.5f);
        table.addCell(lbl);

        // Col 4, Col 5, Col 6, Col 7, Col 8, Col 9, Col 10, Col 11
        if (blankMode) {
            for (int i = 0; i < 8; i++) table.addCell(ledgerTotalEmpty(bg, thickBottom));
        } else {
            table.addCell(ledgerTotalVal(sums[0], font, bg, true, thickBottom));
            table.addCell(ledgerTotalEmpty(bg, thickBottom));
            table.addCell(ledgerTotalEmpty(bg, thickBottom));
            table.addCell(ledgerTotalVal(sums[1], font, bg, true, thickBottom));
            table.addCell(ledgerTotalVal(sums[2], font, bg, true, thickBottom));
            table.addCell(ledgerTotalVal(sums[3], font, bg, true, thickBottom));
            table.addCell(ledgerTotalEmpty(bg, thickBottom));
            table.addCell(ledgerTotalVal(sums[4], font, bg, true, thickBottom));
        }
    }

    private static final class OffsetPageFooterEvent extends PdfPageEventHelper {
        private final int startPage;

        OffsetPageFooterEvent(int startPage) {
            this.startPage = startPage;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            ColumnText.showTextAligned(
                    writer.getDirectContent(),
                    Element.ALIGN_RIGHT,
                    new Phrase("Halaman " + (startPage + writer.getPageNumber() - 1), F_FOOTER),
                    document.right(),
                    document.bottom() - 14,
                    0
            );
        }
    }

    public byte[] exportKomparadorAgreement(KomparadorAgreementData data) {
        final Font fKopBold = FontFactory.getFont(FontFactory.TIMES_BOLD, 11.2f, Color.BLACK);
        final Font fKop = FontFactory.getFont(FontFactory.TIMES_ROMAN, 9.0f, Color.BLACK);
        final Font fKopUnd = FontFactory.getFont(FontFactory.TIMES_ROMAN, 9.0f, Font.UNDERLINE, Color.BLACK);
        final Font fNo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10.2f, Color.BLACK);
        final Font fBody = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, Color.BLACK);
        final Font fBodyBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Color.BLACK);
        final Font fBodyBoldUnd = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Font.UNDERLINE, Color.BLACK);
        final Font fSigName = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Font.UNDERLINE, Color.BLACK);

        String noSurat = safeStr(data.noSurat()).isBlank() ? "-" : data.noSurat().trim();
        String namaKetua = safeStr(data.namaKetua()).isBlank()
                ? KomparadorAgreementData.DEFAULT_KETUA : data.namaKetua().trim();
        String namaBendahara = safeStr(data.namaBendahara()).isBlank()
                ? KomparadorAgreementData.DEFAULT_BENDAHARA : data.namaBendahara().trim();
        String namaPemodal = safeStr(data.namaPemodal()).isBlank() ? "-" : data.namaPemodal().trim();
        String alamatPemodal = safeStr(data.alamatPemodal()).isBlank()
                ? ".................................." : data.alamatPemodal().trim();
        String kotaTtd = safeStr(data.kotaTtd()).isBlank()
                ? KomparadorAgreementData.DEFAULT_KOTA : data.kotaTtd().trim();
        Money pokok = data.pokokPinjaman() == null ? Money.ZERO : data.pokokPinjaman();
        Money cicilan = data.cicilanPokokBulanan() == null ? Money.ZERO : data.cicilanPokokBulanan();
        Money bunga = data.bungaBulanan() == null ? Money.ZERO : data.bungaBulanan();

        DottedLineSeparator dotted = new DottedLineSeparator();
        dotted.setGap(2.2f);
        dotted.setLineWidth(0.6f);
        dotted.setLineColor(Color.BLACK);
        dotted.setOffset(0f);

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 44f, 44f, 30f, 34f);
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            writer.setPageEvent(new KomparadorWatermarkEvent(noSurat));
            doc.open();

            // 1. Boxed Letterhead + Logo
            PdfPTable kop = new PdfPTable(new float[]{1.9f, 8.1f});
            kop.setWidthPercentage(100);
            kop.setSpacingAfter(8f);

            PdfPCell logoCell = new PdfPCell();
            logoCell.setBorder(Rectangle.NO_BORDER);
            logoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            logoCell.setPadding(2f);
            try (InputStream in = PdfReportWriter.class.getResourceAsStream("/META-INF/resources/images/koperasi-dhs-logo.png")) {
                if (in != null) {
                    Image img = Image.getInstance(in.readAllBytes());
                    img.scaleToFit(60f, 60f);
                    img.setAlignment(Element.ALIGN_CENTER);
                    logoCell.addElement(img);
                }
            }
            kop.addCell(logoCell);

            PdfPCell infoBox = new PdfPCell();
            infoBox.setBorder(Rectangle.BOX);
            infoBox.setBorderWidth(0.9f);
            infoBox.setBorderColor(Color.BLACK);
            infoBox.setPaddingTop(6f);
            infoBox.setPaddingBottom(6f);
            infoBox.setPaddingLeft(10f);
            infoBox.setPaddingRight(10f);
            infoBox.setVerticalAlignment(Element.ALIGN_MIDDLE);

            Paragraph pKop1 = new Paragraph("Koperasi Simpan Pinjam Dana Hidup Sejahtera", fKopBold);
            pKop1.setLeading(13.5f);
            Paragraph pKop2 = new Paragraph("Jalan Yos Sudarso No.25 RT/RW.17/05", fKop);
            pKop2.setLeading(11.5f);
            Paragraph pKop3 = new Paragraph("Kel. Seketeng Balai Banjar Suka Duka Sumbawa", fKopUnd);
            pKop3.setLeading(11.5f);
            Paragraph pKop4 = new Paragraph("Akta Pendirian KSP DHS. No.132, 30 Maret 2022", fKop);
            pKop4.setLeading(11.5f);
            Paragraph pKop5 = new Paragraph("Badan Hukum No. AHU-0017042.AH.01.29,01-04-2022", fKop);
            pKop5.setLeading(11.5f);
            Paragraph pKop6 = new Paragraph("NPWP Badan No.63.931.8-913-000", fKop);
            pKop6.setLeading(11.5f);

            infoBox.addElement(pKop1);
            infoBox.addElement(pKop2);
            infoBox.addElement(pKop3);
            infoBox.addElement(pKop4);
            infoBox.addElement(pKop5);
            infoBox.addElement(pKop6);
            kop.addCell(infoBox);
            doc.add(kop);

            PdfPTable rule = new PdfPTable(1);
            rule.setWidthPercentage(100);
            rule.setSpacingAfter(14f);
            PdfPCell rc = new PdfPCell(new Phrase(""));
            rc.setBorder(Rectangle.BOTTOM);
            rc.setBorderWidthBottom(1.2f);
            rc.setBorderColorBottom(Color.BLACK);
            rc.setFixedHeight(2f);
            rule.addCell(rc);
            doc.add(rule);

            // 2. Document Number
            Paragraph docNo = new Paragraph("No: " + noSurat, fNo);
            docNo.setAlignment(Element.ALIGN_CENTER);
            docNo.setSpacingAfter(14f);
            doc.add(docNo);

            // 3. Parties Block
            Paragraph openLine = new Paragraph("Yang bertanda tangan dibawah ini:", fBody);
            openLine.setSpacingAfter(10f);
            doc.add(openLine);

            Paragraph p1Name = new Paragraph(14f);
            p1Name.add(new Chunk(namaKetua + " ", fBodyBold));
            p1Name.add(new Chunk(dotted));
            p1Name.setSpacingAfter(2f);
            doc.add(p1Name);

            Paragraph p1Role = new Paragraph(14f);
            p1Role.add(new Chunk("Ketua Koperasi Dana Hidup Sejahtera Sumbawa ", fBody));
            p1Role.add(new Chunk(dotted));
            p1Role.setSpacingAfter(3f);
            doc.add(p1Role);

            Paragraph p1Desc = new Paragraph(
                    "Koperasi Dana Hidup Sejahtera, dalam hal ini bertindak dalam jabatannya tersebut, "
                            + "dengan demikian berwenang bertindak untuk dan atas nama Koperasi Dana Hidup Sejahtera "
                            + "berkedudukan dan berkantor pusat di Sumbawa Besar, dengan alamat RT 17 Kelurahan Seketeng "
                            + "Banjar Suka Duka Kecamatan Sumbawa untuk selanjutnya disebut:",
                    fBody
            );
            p1Desc.setAlignment(Element.ALIGN_JUSTIFIED);
            p1Desc.setLeading(13.5f);
            p1Desc.setSpacingAfter(4f);
            doc.add(p1Desc);

            Paragraph p1Tag = new Paragraph();
            p1Tag.setAlignment(Element.ALIGN_CENTER);
            p1Tag.add(new Chunk(".................................................. ", fBody));
            p1Tag.add(new Chunk("Koperasi", fBodyBold));
            p1Tag.add(new Chunk(" ..................................................", fBody));
            p1Tag.setSpacingAfter(12f);
            doc.add(p1Tag);

            Paragraph p2Name = new Paragraph(14f);
            p2Name.add(new Chunk(namaPemodal + " ", fBodyBold));
            p2Name.add(new Chunk(dotted));
            p2Name.setSpacingAfter(3f);
            doc.add(p2Name);

            Paragraph p2Desc = new Paragraph(
                    "Sebagaimana bukti diri memberikan pinjaman tambahan modal kepada Koperasi Dana Hidup Sejahtera, "
                            + "bertempat tinggal di " + alamatPemodal
                            + " ini bertindak untuk dan atas nama diri sendiri dan selanjutnya disebut:",
                    fBody
            );
            p2Desc.setAlignment(Element.ALIGN_JUSTIFIED);
            p2Desc.setLeading(13.5f);
            p2Desc.setSpacingAfter(4f);
            doc.add(p2Desc);

            Paragraph p2Tag = new Paragraph();
            p2Tag.setAlignment(Element.ALIGN_CENTER);
            p2Tag.add(new Chunk(".................................................. ", fBody));
            p2Tag.add(new Chunk("Pemodal", fBodyBold));
            p2Tag.add(new Chunk(" ..................................................", fBody));
            p2Tag.setSpacingAfter(12f);
            doc.add(p2Tag);

            // 4. Intro & 4 Numbered Clauses
            Paragraph intro = new Paragraph(
                    "Kedua belah pihak masing-masing bertindak sebagaimana tersebut di atas, "
                            + "terlebih dahulu menerangkan hal-hal sebagai berikut:",
                    fBody
            );
            intro.setAlignment(Element.ALIGN_JUSTIFIED);
            intro.setLeading(13.5f);
            intro.setSpacingAfter(8f);
            doc.add(intro);

            PdfPTable clauses = new PdfPTable(new float[]{0.5f, 9.5f});
            clauses.setWidthPercentage(100);

            // Clause 1
            Paragraph c1 = new Paragraph(14.0f);
            c1.setAlignment(Element.ALIGN_JUSTIFIED);
            c1.add(new Chunk("Bahwa Koperasi Dana Hidup Sejahtera diberikan pinjaman sebesar ", fBody));
            c1.add(new Chunk(formatRupiahKoma(pokok), fBodyBoldUnd));
            c1.add(new Chunk(" (" + IndonesianTerbilang.toRupiahWords(pokok) + ")", fBodyBold));
            c1.add(new Chunk(" dengan bunga / jasa sebesar ", fBody));
            c1.add(new Chunk(formatPercent(data.bungaPersen()) + " (" + IndonesianTerbilang.toPercentWords(data.bungaPersen()) + ")", fBodyBold));
            c1.add(new Chunk(" dengan jangka waktu ", fBody));
            c1.add(new Chunk(data.tenorBulan() + " (" + IndonesianTerbilang.toWords(data.tenorBulan()).toLowerCase(Locale.ROOT) + ") bulan.", fBodyBold));
            addClauseRow(clauses, "1.", c1, fBody, 9f);

            // Clause 2
            PdfPCell c2Num = noBorderCell(new Phrase("2.", fBody), 0f, 9f);
            clauses.addCell(c2Num);

            PdfPCell c2Body = new PdfPCell();
            c2Body.setBorder(Rectangle.NO_BORDER);
            c2Body.setPadding(0f);
            c2Body.setPaddingBottom(9f);
            Paragraph c2p = new Paragraph("Bahwa pemberi pinjaman sepakat angsuran pokok dan bunga pinjaman diangsur setiap bulan.", fBody);
            c2p.setLeading(13.5f);
            c2p.setSpacingAfter(5f);
            c2Body.addElement(c2p);

            PdfPTable instTbl = new PdfPTable(new float[]{3.2f, 1.3f, 5.5f});
            instTbl.setWidthPercentage(82);
            instTbl.setHorizontalAlignment(Element.ALIGN_LEFT);
            addAgreementArrowRow(instTbl, "Pokok Pinjaman", formatRupiahKoma(cicilan), fBodyBold, fBody);
            addAgreementArrowRow(instTbl, "Bunga Pinjaman", formatRupiahKoma(bunga), fBodyBold, fBody);
            c2Body.addElement(instTbl);
            clauses.addCell(c2Body);

            // Clause 3
            Paragraph c3 = new Paragraph(14.0f);
            c3.setAlignment(Element.ALIGN_JUSTIFIED);
            c3.add(new Chunk(
                    "Pembayaran pokok dan bunga pinjaman mulai dibayar dari tanggal "
                            + formatTanggalIndonesia(data.tglMulaiBayar())
                            + " sampai dengan "
                            + formatTanggalIndonesia(data.tglSelesaiBayar()),
                    fBodyBold
            ));
            addClauseRow(clauses, "3.", c3, fBody, 9f);

            // Clause 4
            PdfPCell c4Num = noBorderCell(new Phrase("4.", fBody), 0f, 4f);
            clauses.addCell(c4Num);
            PdfPCell c4Body = new PdfPCell();
            c4Body.setBorder(Rectangle.NO_BORDER);
            c4Body.setPadding(0f);
            Paragraph c4Line1 = new Paragraph("Pembayaran angsuran pokok dan bunga/jasa dibayarkan langsung kepada Pemodal,", fBody);
            c4Line1.setLeading(13.5f);
            c4Line1.setSpacingAfter(5f);
            Paragraph c4Line2 = new Paragraph(13.5f);
            c4Line2.add(new Chunk(namaPemodal, fBodyBold));
            c4Line2.add(new Chunk(" dengan perincian terlampir.", fBody));
            c4Body.addElement(c4Line1);
            c4Body.addElement(c4Line2);
            clauses.addCell(c4Body);

            doc.add(clauses);

            Paragraph closing = new Paragraph(
                    "Demikian perjanjian ini para pihak setuju, mudah-mudahan berjalan baik sebagaimana mestinya.",
                    fBody
            );
            closing.setLeading(13.5f);
            closing.setSpacingBefore(14f);
            closing.setSpacingAfter(26f);
            doc.add(closing);

            // 5. Signature Block (3 columns)
            Paragraph dateLine = new Paragraph(kotaTtd + ", " + formatTanggalIndonesia(data.tglPerjanjian()), fBody);
            dateLine.setAlignment(Element.ALIGN_RIGHT);
            dateLine.setSpacingAfter(8f);
            doc.add(dateLine);

            PdfPTable sig = new PdfPTable(new float[]{3.6f, 3.0f, 3.4f});
            sig.setWidthPercentage(100);
            sig.addCell(sigCell("Ketua Koperasi Dana Hidup Sejahtera,", fBody, 2f, Element.ALIGN_BOTTOM));
            sig.addCell(sigCell("Pemodal,", fBody, 2f, Element.ALIGN_BOTTOM));
            sig.addCell(sigCell("Bendahara\nKoperasi Dana Hidup Sejahtera,", fBody, 2f, Element.ALIGN_BOTTOM));

            for (int i = 0; i < 3; i++) {
                PdfPCell sp = new PdfPCell(new Phrase(" "));
                sp.setBorder(Rectangle.NO_BORDER);
                sp.setFixedHeight(50f);
                sig.addCell(sp);
            }

            sig.addCell(sigCell(namaKetua, fSigName, 2f, Element.ALIGN_TOP));
            sig.addCell(sigCell(namaPemodal, fSigName, 2f, Element.ALIGN_TOP));
            sig.addCell(sigCell(namaBendahara, fSigName, 2f, Element.ALIGN_TOP));
            doc.add(sig);

            // 6. Optional Page 2+: Lampiran Jadwal Angsuran
            List<TrancheScheduleRow> rows = data.scheduleRows();
            if (data.includeScheduleAttachment() && rows != null && !rows.isEmpty()) {
                doc.newPage();

                Paragraph attTitle = new Paragraph("LAMPIRAN PERJANJIAN PINJAMAN TAMBAHAN MODAL", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10.5f, NAVY));
                attTitle.setAlignment(Element.ALIGN_CENTER);
                doc.add(attTitle);

                Paragraph attSub = new Paragraph("Perincian Jadwal Angsuran Pokok & Bunga — No: " + noSurat, F_SUB);
                attSub.setAlignment(Element.ALIGN_CENTER);
                attSub.setSpacingAfter(10f);
                doc.add(attSub);

                PdfPTable meta = new PdfPTable(new float[]{2.1f, 3.2f, 2.1f, 2.6f});
                meta.setWidthPercentage(100);
                meta.setSpacingAfter(8f);
                addAttachmentMetaCell(meta, "Pemodal", namaPemodal, F_TD);
                addAttachmentMetaCell(meta, "Pokok Pinjaman", formatRupiahKoma(pokok), F_TD);
                addAttachmentMetaCell(meta, "Bunga / Jasa", formatPercent(data.bungaPersen()) + " / bulan", F_TD);
                addAttachmentMetaCell(meta, "Tenor", data.tenorBulan() + " bulan", F_TD);
                addAttachmentMetaCell(meta, "Periode", formatTanggalIndonesia(data.tglMulaiBayar()) + " s/d " + formatTanggalIndonesia(data.tglSelesaiBayar()), F_TD);
                addAttachmentMetaCell(meta, "Tanggal Perjanjian", formatTanggalIndonesia(data.tglPerjanjian()), F_TD);
                doc.add(meta);

                PdfPTable sched = new PdfPTable(new float[]{0.8f, 1.9f, 1.9f, 1.8f, 1.9f, 1.9f});
                sched.setWidthPercentage(100);
                sched.setHeaderRows(1);
                String[] hdr = {"Ke", "Tanggal Jatuh Tempo", "Pokok (Rp)", "Bunga / Jasa (Rp)", "Total Bayar (Rp)", "Sisa Pokok (Rp)"};
                int[] alg = {Element.ALIGN_CENTER, Element.ALIGN_CENTER, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT};
                addHeaderRow(sched, hdr, alg, F_TH);

                Font fRow = FontFactory.getFont(FontFactory.HELVETICA, 7.2f, Color.BLACK);
                Font fRowTot = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.4f, NAVY);
                long sumPokok = 0L;
                long sumBunga = 0L;
                long sumTotal = 0L;
                int idx = 0;
                for (TrancheScheduleRow r : rows) {
                    sumPokok += r.pokok().rupiah();
                    sumBunga += r.bunga().rupiah();
                    sumTotal += r.totalBayar().rupiah();
                    String[] vals = {
                            String.valueOf(r.angsuranKe()),
                            r.estimasiTanggal() == null ? "-" : formatTanggalIndonesia(r.estimasiTanggal()),
                            r.pokok().formatPlain(),
                            r.bunga().formatPlain(),
                            r.totalBayar().formatPlain(),
                            r.proyeksiSisaPokok().formatPlain()
                    };
                    Color bg = (idx++ % 2 == 1) ? ZEBRA : Color.WHITE;
                    for (int i = 0; i < vals.length; i++) {
                        PdfPCell c = new PdfPCell(new Phrase(vals[i], fRow));
                        c.setBackgroundColor(bg);
                        c.setHorizontalAlignment(alg[i]);
                        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
                        c.setPadding(2.5f);
                        c.setBorderColor(BORDER);
                        c.setBorderWidth(0.4f);
                        sched.addCell(c);
                    }
                }

                // Total row
                PdfPCell totLbl = new PdfPCell(new Phrase("TOTAL", fRowTot));
                totLbl.setColspan(2);
                totLbl.setBackgroundColor(TOTAL_BG);
                totLbl.setHorizontalAlignment(Element.ALIGN_CENTER);
                totLbl.setPadding(3.2f);
                totLbl.setBorderColor(BORDER);
                sched.addCell(totLbl);

                String[] totVals = {
                        Money.of(sumPokok).formatPlain(),
                        Money.of(sumBunga).formatPlain(),
                        Money.of(sumTotal).formatPlain(),
                        "0"
                };
                for (String tv : totVals) {
                    PdfPCell tc = new PdfPCell(new Phrase(tv, fRowTot));
                    tc.setBackgroundColor(TOTAL_BG);
                    tc.setHorizontalAlignment(Element.ALIGN_RIGHT);
                    tc.setPadding(3.2f);
                    tc.setBorderColor(BORDER);
                    sched.addCell(tc);
                }
                doc.add(sched);
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF Surat Perjanjian Komparador: " + e.getMessage());
        }
    }

    private void addClauseRow(PdfPTable table, String num, Paragraph body, Font numFont, float padBottom) {
        table.addCell(noBorderCell(new Phrase(num, numFont), 0f, padBottom));
        PdfPCell bc = new PdfPCell();
        bc.setBorder(Rectangle.NO_BORDER);
        bc.setPadding(0f);
        bc.setPaddingBottom(padBottom);
        bc.addElement(body);
        table.addCell(bc);
    }

    private PdfPCell noBorderCell(Phrase p, float padTop, float padBottom) {
        PdfPCell c = new PdfPCell(p);
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(0f);
        c.setPaddingTop(padTop);
        c.setPaddingBottom(padBottom);
        return c;
    }

    private void addAgreementArrowRow(PdfPTable t, String label, String amount, Font boldFont, Font bodyFont) {
        PdfPCell c1 = new PdfPCell(new Phrase(label, boldFont));
        c1.setBorder(Rectangle.NO_BORDER);
        c1.setPaddingTop(2f);
        c1.setPaddingBottom(3f);
        c1.setPaddingLeft(12f);
        t.addCell(c1);

        PdfPCell c2 = new PdfPCell(new Phrase("--->", bodyFont));
        c2.setBorder(Rectangle.NO_BORDER);
        c2.setHorizontalAlignment(Element.ALIGN_CENTER);
        c2.setPaddingTop(2f);
        c2.setPaddingBottom(3f);
        t.addCell(c2);

        PdfPCell c3 = new PdfPCell(new Phrase(amount, boldFont));
        c3.setBorder(Rectangle.NO_BORDER);
        c3.setPaddingTop(2f);
        c3.setPaddingBottom(3f);
        t.addCell(c3);
    }

    private PdfPCell sigCell(String text, Font font, float pad, int vAlign) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setVerticalAlignment(vAlign);
        c.setLeading(12.5f, 0f);
        c.setPadding(pad);
        return c;
    }

    private void addAttachmentMetaCell(PdfPTable meta, String key, String val, Font font) {
        PdfPCell k = new PdfPCell(new Phrase(key, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.5f, NAVY)));
        k.setBackgroundColor(ZEBRA);
        k.setBorderColor(BORDER);
        k.setBorderWidth(0.4f);
        k.setPadding(3f);
        meta.addCell(k);

        PdfPCell v = new PdfPCell(new Phrase(safeStr(val), font));
        v.setBorderColor(BORDER);
        v.setBorderWidth(0.4f);
        v.setPadding(3f);
        meta.addCell(v);
    }

    static String formatRupiahKoma(Money m) {
        Money safe = m == null ? Money.ZERO : m;
        return "Rp " + safe.formatPlain() + ",00";
    }

    static String formatTanggalIndonesia(LocalDate d) {
        if (d == null) {
            return "-";
        }
        return String.format("%02d %s %d", d.getDayOfMonth(), MONTHS_FULL[d.getMonthValue() - 1], d.getYear());
    }

    static String formatPercent(double pct) {
        double rounded = Math.round(pct * 100.0) / 100.0;
        if (Math.abs(rounded - Math.rint(rounded)) < 1e-6) {
            return ((long) Math.rint(rounded)) + "%";
        }
        String formatted = String.format(Locale.ROOT, "%.2f", rounded);
        while (formatted.endsWith("0")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        if (formatted.endsWith(".")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        return formatted.replace('.', ',') + "%";
    }

    private static final class KomparadorWatermarkEvent extends PdfPageEventHelper {
        private final String noSurat;

        KomparadorWatermarkEvent(String noSurat) {
            this.noSurat = noSurat;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            if (writer.getPageNumber() == 1) {
                try {
                    BaseFont bf = BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, false);
                    PdfContentByte under = writer.getDirectContentUnder();
                    under.saveState();
                    under.beginText();
                    under.setFontAndSize(bf, 34f);
                    under.setColorFill(new Color(216, 221, 228));
                    float cx = (document.getPageSize().getLeft() + document.getPageSize().getRight()) / 2f;
                    float cy = document.getPageSize().getHeight() * 0.48f;
                    under.showTextAligned(Element.ALIGN_CENTER, "KSP Dana Hidup Sejahtera", cx, cy, 42f);
                    under.endText();
                    under.restoreState();
                } catch (Exception ignored) {
                    // Non-fatal watermark fallback
                }
            } else {
                ColumnText.showTextAligned(
                        writer.getDirectContent(),
                        Element.ALIGN_RIGHT,
                        new Phrase("Lampiran No: " + noSurat + " — Halaman " + writer.getPageNumber(), F_FOOTER),
                        document.right(),
                        document.bottom() - 14,
                        0
                );
            }
        }
    }

    public byte[] exportThermalReceipt80mm(ThermalReceiptData data, int copies, boolean showAll11Items) {
        int safeCopies = Math.max(1, Math.min(3, copies));
        float widthPt = 226.77f; // 80mm
        float heightPt = 520f;   // fits full 11-item MODEL: KM slip cleanly
        final Font fOrg = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.6f, Color.BLACK);
        final Font fAddr = FontFactory.getFont(FontFactory.HELVETICA, 6.2f, Color.BLACK);
        final Font fTitle = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.6f, Color.BLACK);
        final Font fSmall = FontFactory.getFont(FontFactory.HELVETICA, 6.8f, Color.BLACK);
        final Font fSmallBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.8f, Color.BLACK);
        final Font fTotal = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.0f, Color.BLACK);
        final DateTimeFormatter dDash = DateTimeFormatter.ofPattern("dd-MM-yyyy");

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(new Rectangle(widthPt, heightPt), 10f, 10f, 10f, 10f);
            PdfWriter.getInstance(doc, out);
            doc.open();

            for (int copy = 1; copy <= safeCopies; copy++) {
                if (copy > 1) doc.newPage();

                try (InputStream in = PdfReportWriter.class.getResourceAsStream("/META-INF/resources/images/koperasi-dhs-logo.png")) {
                    if (in != null) {
                        Image img = Image.getInstance(in.readAllBytes());
                        img.scaleToFit(28, 28);
                        img.setAlignment(Element.ALIGN_CENTER);
                        doc.add(img);
                    }
                }

                Paragraph org = new Paragraph("KOPERASI SIMPAN PINJAM\nDANA HIDUP SEJAHTERA", fOrg);
                org.setAlignment(Element.ALIGN_CENTER);
                org.setLeading(9.2f);
                doc.add(org);

                Paragraph addr = new Paragraph(
                        "JL. YOS SUDARSO NO.25 RT/RW 17/05 SEKETENG\nBANJAR SUKA DUKA SUMBAWA\nBH NO. AHU-0017042.AH.01.29.01-04-2022",
                        fAddr
                );
                addr.setAlignment(Element.ALIGN_CENTER);
                addr.setLeading(7.6f);
                addr.setSpacingAfter(3);
                doc.add(addr);

                Paragraph div1 = new Paragraph("=".repeat(46), fAddr);
                div1.setAlignment(Element.ALIGN_CENTER);
                doc.add(div1);

                Paragraph title = new Paragraph("BUKTI PENERIMAAN UANG KAS", fTitle);
                title.setAlignment(Element.ALIGN_CENTER);
                title.setSpacingBefore(2);
                doc.add(title);

                Paragraph model = new Paragraph("MODEL: KM  •  NO. " + safeStr(data.voucherNo()), fSmallBold);
                model.setAlignment(Element.ALIGN_CENTER);
                model.setSpacingAfter(3);
                doc.add(model);

                PdfPTable meta = new PdfPTable(new float[]{4.2f, 5.8f});
                meta.setWidthPercentage(100);
                addThermalMeta(meta, "No. Anggota / Nama", String.format("#%03d %s", data.noAnggota(), safeStr(data.namaAnggota())), fSmall, fSmallBold);
                addThermalMeta(meta, "Tanggal Pembayaran", data.tglPembayaran() == null ? "-" : data.tglPembayaran().format(dDash), fSmall, fSmall);
                addThermalMeta(meta, "Tanggal Pembukuan", data.tglPembukuan() == null ? "-" : data.tglPembukuan().format(dDash), fSmall, fSmall);
                addThermalMeta(meta, "Diterima Via", safeStr(data.metodeBayar()), fSmall, fSmall);
                if (data.keteranganBulan() != null && !data.keteranganBulan().isBlank()) {
                    addThermalMeta(meta, "Bulan Iuran", data.keteranganBulan(), fSmall, fSmall);
                }
                if (data.hasLoanInfo()) {
                    Money pk = data.pokokPinjaman() == null ? Money.ZERO : data.pokokPinjaman();
                    addThermalMeta(meta, "Pokok Pinjaman", pk.formatRupiah(), fSmall, fSmall);
                    String tr = data.tglRealisasiPinjaman() == null ? "-" : data.tglRealisasiPinjaman().format(dDash);
                    String tn = data.tenorBulan() == null ? "-" : data.tenorBulan() + "x";
                    addThermalMeta(meta, "Realisasi / Lama", tr + " / " + tn, fSmall, fSmall);
                }
                doc.add(meta);

                Paragraph div2 = new Paragraph("-".repeat(52), fAddr);
                div2.setAlignment(Element.ALIGN_CENTER);
                div2.setSpacingBefore(2);
                div2.setSpacingAfter(2);
                doc.add(div2);

                PdfPTable items = new PdfPTable(new float[]{6.4f, 3.6f});
                items.setWidthPercentage(100);
                addThermalMoneyRow(items, "1. Simpanan Pokok", data.simpananPokok(), "", showAll11Items, fSmall);
                addThermalMoneyRow(items, "2. Simpanan Wajib", data.simpananWajib(), "", showAll11Items, fSmall);
                addThermalMoneyRow(items, "3. Asuransi Jiwa / APJAK", data.apjak(), "", showAll11Items, fSmall);
                addThermalMoneyRow(items, "4. Angsuran Pokok Pinj.", data.angsuranPokok(), "", showAll11Items, fSmall);
                addThermalMoneyRow(items, "5. Bunga / Jasa Pinj.", data.angsuranBunga(), "", showAll11Items, fSmall);
                addThermalMoneyRow(items, "6. Pot. Adm Pinjaman", data.potonganAdm(), EscPosReceiptFormatter.fmtPct(data.admPersen()), showAll11Items, fSmall);
                addThermalMoneyRow(items, "7. Pot. SWK", data.potonganSwk(), EscPosReceiptFormatter.fmtPct(data.swkPersen()), showAll11Items, fSmall);
                addThermalMoneyRow(items, "8. Pot. Asuransi Pinj.", data.potonganAsuransi(), EscPosReceiptFormatter.fmtPct(data.asuransiPersen()), showAll11Items, fSmall);
                addThermalMoneyRow(items, "9. Simpanan Sukarela", data.simpananSukarela(), "", showAll11Items, fSmall);
                String ke10 = (data.angsuranKeText() == null || data.angsuranKeText().isBlank()) ? "-" : data.angsuranKeText();
                if (showAll11Items || !"-".equals(ke10)) {
                    addThermalPair(items, "10. Angs. Pokok+Bunga ke", ke10, fSmall, fSmall);
                }
                String sisa11 = (data.sisaAngsuranText() == null || data.sisaAngsuranText().isBlank()) ? "-" : data.sisaAngsuranText();
                if (showAll11Items || !"-".equals(sisa11)) {
                    addThermalPair(items, "11. Sisa Angs. belum byr", sisa11, fSmall, fSmall);
                }
                doc.add(items);

                Paragraph div3 = new Paragraph("=".repeat(46), fAddr);
                div3.setAlignment(Element.ALIGN_CENTER);
                div3.setSpacingBefore(3);
                div3.setSpacingAfter(2);
                doc.add(div3);

                PdfPTable tot = new PdfPTable(new float[]{5.0f, 5.0f});
                tot.setWidthPercentage(100);
                addThermalPair(tot, "TOTAL DITERIMA", data.totalDiterima().formatRupiah(), fTotal, fTotal);
                doc.add(tot);

                Paragraph terbilangLbl = new Paragraph("TERBILANG:", fSmallBold);
                terbilangLbl.setSpacingBefore(4);
                doc.add(terbilangLbl);
                Paragraph terbilangVal = new Paragraph(data.terbilang(), fSmall);
                terbilangVal.setLeading(8.5f);
                doc.add(terbilangVal);

                Paragraph sigRole = new Paragraph("Bendahara,", fSmall);
                sigRole.setAlignment(Element.ALIGN_CENTER);
                sigRole.setSpacingBefore(14);
                doc.add(sigRole);

                String bendahara = (data.namaBendahara() == null || data.namaBendahara().isBlank())
                        ? "I Dewa Putu Ariyoga" : data.namaBendahara().trim();
                Paragraph sigName = new Paragraph(bendahara, fSmallBold);
                sigName.setAlignment(Element.ALIGN_CENTER);
                sigName.setSpacingBefore(26);
                doc.add(sigName);

                Paragraph copyLbl = new Paragraph("[" + EscPosReceiptFormatter.copyLabel(copy) + "]", fSmallBold);
                copyLbl.setAlignment(Element.ALIGN_CENTER);
                copyLbl.setSpacingBefore(8);
                doc.add(copyLbl);
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF struk thermal 80mm: " + e.getMessage());
        }
    }

    private void addThermalMeta(PdfPTable t, String key, String val, Font kf, Font vf) {
        PdfPCell k = new PdfPCell(new Phrase(key, kf));
        k.setBorder(Rectangle.NO_BORDER);
        k.setPadding(1.0f);
        t.addCell(k);

        PdfPCell v = new PdfPCell(new Phrase(": " + (val == null ? "-" : val), vf));
        v.setBorder(Rectangle.NO_BORDER);
        v.setPadding(1.0f);
        t.addCell(v);
    }

    private void addThermalMoneyRow(PdfPTable t, String label, Money amount, String pct, boolean showZero, Font font) {
        Money safe = amount == null ? Money.ZERO : amount;
        if (!showZero && !safe.isPositive()) return;
        String right = safe.isPositive() ? (safe.formatPlain() + (pct.isEmpty() ? "" : " " + pct)) : "-";
        addThermalPair(t, label, right, font, font);
    }

    private void addThermalPair(PdfPTable t, String left, String right, Font lf, Font rf) {
        PdfPCell l = new PdfPCell(new Phrase(left, lf));
        l.setBorder(Rectangle.NO_BORDER);
        l.setPadding(1.3f);
        t.addCell(l);

        PdfPCell r = new PdfPCell(new Phrase(right, rf));
        r.setBorder(Rectangle.NO_BORDER);
        r.setHorizontalAlignment(Element.ALIGN_RIGHT);
        r.setPadding(1.3f);
        t.addCell(r);
    }

    @FunctionalInterface
    private interface PdfBody {
        void write(Document doc) throws Exception;
    }

    private byte[] render(Rectangle pageSize, String title, String subtitle, PdfBody body) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(pageSize, 26, 26, 24, 30);
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            writer.setPageEvent(new FooterPageEvent());
            doc.open();
            addLetterhead(doc, title, subtitle);
            body.write(doc);
            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat file PDF: " + e.getMessage());
        }
    }

    private void addLetterhead(Document doc, String title, String subtitle) throws Exception {
        PdfPTable header = new PdfPTable(new float[]{1f, 9f});
        header.setWidthPercentage(100);
        header.setSpacingAfter(8);

        PdfPCell logoCell = new PdfPCell();
        logoCell.setBorder(Rectangle.BOTTOM);
        logoCell.setBorderWidthBottom(1.5f);
        logoCell.setBorderColorBottom(NAVY);
        logoCell.setPaddingBottom(6);
        logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        try (InputStream in = PdfReportWriter.class.getResourceAsStream("/META-INF/resources/images/koperasi-dhs-logo.png")) {
            if (in != null) {
                Image img = Image.getInstance(in.readAllBytes());
                img.scaleToFit(38, 38);
                logoCell.addElement(img);
            }
        }
        header.addCell(logoCell);

        PdfPCell textCell = new PdfPCell();
        textCell.setBorder(Rectangle.BOTTOM);
        textCell.setBorderWidthBottom(1.5f);
        textCell.setBorderColorBottom(NAVY);
        textCell.setPaddingBottom(6);
        textCell.setPaddingLeft(8);
        textCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        textCell.addElement(new Paragraph("KOPERASI DANA HIDUP SEJAHTERA (DHS)", F_ORG));
        textCell.addElement(new Paragraph(title, F_TITLE));
        textCell.addElement(new Paragraph(subtitle + "  •  Dicetak: " + LocalDate.now().format(DATE_FMT), F_SUB));
        header.addCell(textCell);

        doc.add(header);
    }

    private void addSectionHeading(Document doc, String text) throws Exception {
        Paragraph p = new Paragraph(text, F_SECTION);
        p.setSpacingBefore(6);
        p.setSpacingAfter(4);
        doc.add(p);
    }

    private PdfPTable styledTable(float[] widths) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        return table;
    }

    private void addHeaderRow(PdfPTable table, String[] labels, int[] aligns, Font font) {
        for (int i = 0; i < labels.length; i++) {
            PdfPCell c = new PdfPCell(new Phrase(labels[i], font));
            c.setBackgroundColor(NAVY);
            c.setHorizontalAlignment(aligns[i]);
            c.setVerticalAlignment(Element.ALIGN_MIDDLE);
            c.setPadding(4f);
            c.setBorderColor(NAVY);
            table.addCell(c);
        }
    }

    private void addRow(PdfPTable table, String[] values, int[] aligns, Font font, boolean zebra) {
        addRowStyled(table, values, aligns, font, zebra ? ZEBRA : Color.WHITE);
    }

    private void addRowStyled(PdfPTable table, String[] values, int[] aligns, Font font, Color bg) {
        for (int i = 0; i < values.length; i++) {
            PdfPCell c = new PdfPCell(new Phrase(values[i] == null ? "" : values[i], font));
            c.setBackgroundColor(bg);
            c.setHorizontalAlignment(aligns[i]);
            c.setVerticalAlignment(Element.ALIGN_MIDDLE);
            c.setPadding(3.5f);
            c.setBorderColor(BORDER);
            c.setBorderWidth(0.4f);
            table.addCell(c);
        }
    }

    private void addTotalRow(PdfPTable table, String label, String amount, int colspan, Font font) {
        PdfPCell l = new PdfPCell(new Phrase(label, font));
        l.setColspan(colspan);
        l.setBackgroundColor(TOTAL_BG);
        l.setHorizontalAlignment(Element.ALIGN_LEFT);
        l.setPadding(4.5f);
        l.setBorderColor(BORDER);
        table.addCell(l);

        PdfPCell v = new PdfPCell(new Phrase(amount, font));
        v.setBackgroundColor(TOTAL_BG);
        v.setHorizontalAlignment(Element.ALIGN_RIGHT);
        v.setPadding(4.5f);
        v.setBorderColor(BORDER);
        table.addCell(v);
    }

    private static final class FooterPageEvent extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            float y = document.bottom() - 16;
            ColumnText.showTextAligned(
                    writer.getDirectContent(),
                    Element.ALIGN_LEFT,
                    new Phrase("Koperasi Dana Hidup Sejahtera (DHS)", F_FOOTER),
                    document.left(), y, 0
            );
            ColumnText.showTextAligned(
                    writer.getDirectContent(),
                    Element.ALIGN_RIGHT,
                    new Phrase("Halaman " + writer.getPageNumber(), F_FOOTER),
                    document.right(), y, 0
            );
        }
    }
}
