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
import com.lowagie.text.pdf.PdfCopy;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.PdfWriter;
import com.lowagie.text.pdf.draw.DottedLineSeparator;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.accounting.application.AccountingService.AccountLine;
import id.kopds.kopkokobow.accounting.application.AccountingService.NeracaSnapshot;
import id.kopds.kopkokobow.accounting.application.AccountingService.PhuSnapshot;
import id.kopds.kopkokobow.accounting.domain.AuditLogEntry;
import id.kopds.kopkokobow.funding.domain.TrancheScheduleRow;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData.SettlementDirection;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData.SettledLoanLine;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasReport;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamReport;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KomparadorAgreementData;
import id.kopds.kopkokobow.reporting.domain.LoanApplicationFormData;
import id.kopds.kopkokobow.reporting.domain.KontrolHutangRow;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.KontrolWajibRow;
import id.kopds.kopkokobow.reporting.domain.LaporanPosisiKeuanganSnapshot;
import id.kopds.kopkokobow.reporting.domain.LaporanPosisiKeuanganSnapshot.LpkRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.domain.MonthlyAttachmentItem;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundleOptions;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundlePreview;
import id.kopds.kopkokobow.reporting.domain.NeracaLajurReport;
import id.kopds.kopkokobow.reporting.domain.NeracaLajurReport.NeracaLajurRow;
import id.kopds.kopkokobow.reporting.domain.NominatifKomparadorRow;
import id.kopds.kopkokobow.reporting.domain.PeriodSnapshotSummary;
import id.kopds.kopkokobow.reporting.domain.ThermalDisbursementReceiptData;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig;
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
        return exportPhuNeraca(fy, phu, neraca, null);
    }

    public byte[] exportPhuNeraca(int fy, PhuSnapshot phu, NeracaSnapshot neraca, LaporanPosisiKeuanganSnapshot lpk) {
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

            // Section 2: Laporan Posisi Keuangan (side-by-side comparative when LPK provided)
            if (lpk != null) {
                doc.setPageSize(PageSize.A4.rotate());
                doc.newPage();
                addLetterhead(doc, "Laporan Posisi Keuangan Koperasi Dana Hidup Sejahtera", "Tahun Buku " + fy);

                float[] widths = {0.45f, 2.85f, 1.35f, 1.35f, 0.45f, 3.15f, 1.35f, 1.35f};
                int[] aligns = {
                        Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT,
                        Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT
                };
                PdfPTable tbl = styledTable(widths);
                addHeaderRow(tbl, new String[]{
                        "No", "Aktiva", lpk.currentLabel(), lpk.priorLabel(),
                        "No", "Pasiva", lpk.currentLabel(), lpk.priorLabel()
                }, aligns, F_TH_XS);

                List<LpkRow> aktRows = lpk.aktivaRows();
                List<LpkRow> pasRows = lpk.pasivaRows();
                int maxRows = Math.max(aktRows.size(), pasRows.size());
                Font boldXs = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.0f, Color.BLACK);
                Font memoXs = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 5.8f, MUTED);
                for (int i = 0; i < maxRows; i++) {
                    LpkRow a = i < aktRows.size() ? aktRows.get(i) : null;
                    LpkRow p = i < pasRows.size() ? pasRows.get(i) : null;
                    addLpkHalfCells(tbl, a, boldXs, memoXs);
                    addLpkHalfCells(tbl, p, boldXs, memoXs);
                }

                addRowStyled(tbl, new String[]{
                        "", "Jumlah Total Aktiva", lpk.totalAktiva().formatPlain(), lpk.priorTotalAktiva().formatPlain(),
                        "", "Jumlah Total Pasiva", lpk.totalPasiva().formatPlain(), lpk.priorTotalPasiva().formatPlain()
                }, aligns, F_TOTAL_XS, TOTAL_BG);
                addRowStyled(tbl, new String[]{
                        "", "Nilai Penyusutan Barang", lpk.nilaiPenyusutanMemo().formatPlain(), lpk.nilaiPenyusutanMemo().formatPlain(),
                        "", "Nilai Penyusutan Barang", lpk.nilaiPenyusutanMemo().formatPlain(), lpk.nilaiPenyusutanMemo().formatPlain()
                }, aligns, memoXs, Color.WHITE);
                addRowStyled(tbl, new String[]{
                        "", "Jumlah", lpk.totalAktivaDenganPenyusutan().formatPlain(), lpk.priorTotalAktivaDenganPenyusutan().formatPlain(),
                        "", "Jumlah", lpk.totalPasivaDenganPenyusutan().formatPlain(), lpk.priorTotalPasivaDenganPenyusutan().formatPlain()
                }, aligns, F_TOTAL_XS, TOTAL_BG);
                doc.add(tbl);

                String balMsg = lpk.balanced()
                        ? "Status: SEIMBANG • Selisih Aktiva - Pasiva = " + lpk.selisih().formatRupiah()
                        : "Status: TIDAK SEIMBANG • Selisih Aktiva - Pasiva = " + lpk.selisih().formatRupiah();
                Paragraph chk = new Paragraph(balMsg, F_FOOTER);
                chk.setSpacingBefore(6);
                doc.add(chk);
            } else {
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
            }
        });
    }

    private void addLpkHalfCells(PdfPTable tbl, LpkRow row, Font boldXs, Font memoXs) {
        if (row == null) {
            for (int c = 0; c < 4; c++) {
                PdfPCell empty = new PdfPCell(new Phrase("", F_TD_XS));
                empty.setBorderColor(BORDER);
                empty.setBorderWidth(0.35f);
                tbl.addCell(empty);
            }
            return;
        }
        Color bg = row.isHeader() ? ZEBRA : (row.isSubtotal() ? TOTAL_BG : Color.WHITE);
        Font f = (row.isHeader() || row.isSubtotal()) ? boldXs : (row.isMemo() ? memoXs : F_TD_XS);
        String curStr = (row.isHeader() || row.isMemo()) ? "" : (row.currentYear().isZero() ? "-" : row.currentYear().formatPlain());
        String prevStr = (row.isHeader() || row.isMemo()) ? "" : (row.priorYear().isZero() ? "-" : row.priorYear().formatPlain());
        addMarkerCell(tbl, row.no() == null ? "" : row.no(), f, bg, Element.ALIGN_CENTER);
        addMarkerCell(tbl, row.label(), f, bg, Element.ALIGN_LEFT);
        addMarkerCell(tbl, curStr, f, bg, Element.ALIGN_RIGHT);
        addMarkerCell(tbl, prevStr, f, bg, Element.ALIGN_RIGHT);
    }

    public byte[] exportNeracaLajur(NeracaLajurReport report) {
        return render(PageSize.A4.rotate(), "Neraca Lajur (10 Kolom)", "Tahun Buku " + report.fiscalYear(), doc -> {
            float[] widths = {0.42f, 0.72f, 2.35f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f, 0.92f};
            Font thXs = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 4.7f, Color.WHITE);
            Font tdXs = FontFactory.getFont(FontFactory.HELVETICA, 4.5f, Color.BLACK);
            Font totXs = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 4.6f, NAVY);

            PdfPTable t = styledTable(widths);
            addMergedHdrCell(t, "No", 1, 2);
            addMergedHdrCell(t, "Kode", 1, 2);
            addMergedHdrCell(t, "Nama Perkiraan", 1, 2);
            String[] groups = {"N. Tahun Lalu", "N. Mutasi", "N. Percobaan", "N. Sisa", "N. Penyesuaian", "Stlh Disesuaikan", "Rugi / Laba", "N. Akhir"};
            for (String grp : groups) {
                addMergedHdrCell(t, grp, 2, 1);
            }
            for (int g = 0; g < 8; g++) {
                addMergedHdrCell(t, "D", 1, 1);
                addMergedHdrCell(t, "K", 1, 1);
            }

            int[] aligns = new int[19];
            aligns[0] = Element.ALIGN_CENTER;
            aligns[1] = Element.ALIGN_CENTER;
            aligns[2] = Element.ALIGN_LEFT;
            for (int c = 3; c < 19; c++) aligns[c] = Element.ALIGN_RIGHT;

            int idx = 0;
            for (NeracaLajurRow r : report.rows()) {
                addRow(t, new String[]{
                        String.valueOf(r.no()), r.accountCode(), r.accountName(),
                        fmtNl(r.laluD()), fmtNl(r.laluK()),
                        fmtNl(r.mutasiD()), fmtNl(r.mutasiK()),
                        fmtNl(r.percobaanD()), fmtNl(r.percobaanK()),
                        fmtNl(r.sisaD()), fmtNl(r.sisaK()),
                        fmtNl(r.penyesuaianD()), fmtNl(r.penyesuaianK()),
                        fmtNl(r.disesuaikanD()), fmtNl(r.disesuaikanK()),
                        fmtNl(r.rugiLabaD()), fmtNl(r.rugiLabaK()),
                        fmtNl(r.akhirD()), fmtNl(r.akhirK())
                }, aligns, tdXs, idx++ % 2 == 1);
            }

            var sub = report.subtotalBeforeShu();
            addRowStyled(t, new String[]{
                    "", "", "Jumlah",
                    fmtNl(sub.laluD()), fmtNl(sub.laluK()), fmtNl(sub.mutasiD()), fmtNl(sub.mutasiK()),
                    fmtNl(sub.percobaanD()), fmtNl(sub.percobaanK()), fmtNl(sub.sisaD()), fmtNl(sub.sisaK()),
                    fmtNl(sub.penyesuaianD()), fmtNl(sub.penyesuaianK()), fmtNl(sub.disesuaikanD()), fmtNl(sub.disesuaikanK()),
                    fmtNl(sub.rugiLabaD()), fmtNl(sub.rugiLabaK()), fmtNl(sub.akhirD()), fmtNl(sub.akhirK())
            }, aligns, totXs, ZEBRA);

            long shu = report.shuBersih().rupiah();
            addRowStyled(t, new String[]{
                    "", "", "SHU Bersih TA " + report.fiscalYear(),
                    "", "", "", "", "", "", "", "", "", "", "", "",
                    shu >= 0 ? fmtNl(report.shuBersih()) : "", shu < 0 ? fmtNl(report.shuBersih().abs()) : "",
                    shu < 0 ? fmtNl(report.shuBersih().abs()) : "", shu >= 0 ? fmtNl(report.shuBersih()) : ""
            }, aligns, totXs, Color.WHITE);

            var g = report.grandTotals();
            addRowStyled(t, new String[]{
                    "", "", "JUMLAH TOTAL",
                    fmtNl(g.laluD()), fmtNl(g.laluK()), fmtNl(g.mutasiD()), fmtNl(g.mutasiK()),
                    fmtNl(g.percobaanD()), fmtNl(g.percobaanK()), fmtNl(g.sisaD()), fmtNl(g.sisaK()),
                    fmtNl(g.penyesuaianD()), fmtNl(g.penyesuaianK()), fmtNl(g.disesuaikanD()), fmtNl(g.disesuaikanK()),
                    fmtNl(g.rugiLabaD()), fmtNl(g.rugiLabaK()), fmtNl(g.akhirD()), fmtNl(g.akhirK())
            }, aligns, totXs, TOTAL_BG);
            doc.add(t);

            Paragraph status = new Paragraph(
                    (report.isAllBalanced() ? "Status: SEMUA KOLOM SEIMBANG" : "Status: ADA KOLOM TIDAK SEIMBANG")
                            + " • SHU Bersih: " + report.shuBersih().formatRupiah(), F_FOOTER);
            status.setSpacingBefore(6);
            doc.add(status);
        });
    }

    private String fmtNl(Money m) {
        return (m == null || m.isZero()) ? "" : m.formatPlain();
    }

    public byte[] exportNominatifKomparador(int fy, List<NominatifKomparadorRow> rows) {
        return render(PageSize.A4.rotate(), "Nominatif Hutang Pihak III (Komparador)", "Tahun Buku " + fy, doc -> {
            float[] widths = {0.45f, 1.2f, 2.3f, 0.9f, 1.0f, 0.65f, 1.25f, 1.25f, 1.2f, 1.1f, 0.65f, 1.25f, 0.75f};
            int[] aligns = {
                    Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_CENTER,
                    Element.ALIGN_CENTER, Element.ALIGN_CENTER, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT,
                    Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_CENTER, Element.ALIGN_RIGHT, Element.ALIGN_CENTER
            };
            String[] hdrs = {
                    "No", "Kode", "Pemodal", "Jenis", "Tgl Mulai", "Tenor",
                    "Pokok Awal", "Sisa Des " + (fy - 1), "Byr Pokok", "Byr Bunga",
                    "Ke", "Sisa Des " + fy, "Status"
            };

            List<NominatifKomparadorRow> co = rows.stream().filter(NominatifKomparadorRow::carryover).toList();
            List<NominatifKomparadorRow> nw = rows.stream().filter(r -> !r.carryover()).toList();
            DateTimeFormatter df = DateTimeFormatter.ofPattern("dd/MM/yyyy");

            PdfPTable t = styledTable(widths);
            addHeaderRow(t, hdrs, aligns, F_TH_XS);

            long[] coSum = new long[5];
            if (!co.isEmpty()) {
                addSpanBannerRow(t, "I. Pinjaman Pihak III Carryover (sebelum TA " + fy + ")", 13, ZEBRA, F_TOTAL_XS);
                int idx = 0;
                for (NominatifKomparadorRow r : co) {
                    coSum[0] += r.pokokAwal().rupiah();
                    coSum[1] += r.sisaAwalTahun().rupiah();
                    coSum[2] += r.bayarPokokFy().rupiah();
                    coSum[3] += r.bayarBungaFy().rupiah();
                    coSum[4] += r.sisaPokokAkhir().rupiah();
                    addRow(t, new String[]{
                            String.valueOf(r.noUrut()), r.kodeTranche(), r.namaPemodal(), r.jenis(),
                            r.tglMulai() == null ? "-" : r.tglMulai().format(df), r.tenorBulan() + " bln",
                            r.pokokAwal().formatPlain(), r.sisaAwalTahun().formatPlain(),
                            r.bayarPokokFy().formatPlain(), r.bayarBungaFy().formatPlain(),
                            r.angsuranKe() + "X", r.sisaPokokAkhir().formatPlain(), r.status()
                    }, aligns, F_TD_XS, idx++ % 2 == 1);
                }
                addRowStyled(t, new String[]{
                        "", "", "Subtotal Carryover", "", "", "",
                        Money.of(coSum[0]).formatPlain(), Money.of(coSum[1]).formatPlain(),
                        Money.of(coSum[2]).formatPlain(), Money.of(coSum[3]).formatPlain(),
                        "", Money.of(coSum[4]).formatPlain(), ""
                }, aligns, F_TOTAL_XS, ZEBRA);
            }

            long[] nwSum = new long[5];
            if (!nw.isEmpty()) {
                addSpanBannerRow(t, "II. Pinjaman Pihak III Baru (TA " + fy + ")", 13, ZEBRA, F_TOTAL_XS);
                int idx = 0;
                for (NominatifKomparadorRow r : nw) {
                    nwSum[0] += r.pokokAwal().rupiah();
                    nwSum[1] += r.sisaAwalTahun().rupiah();
                    nwSum[2] += r.bayarPokokFy().rupiah();
                    nwSum[3] += r.bayarBungaFy().rupiah();
                    nwSum[4] += r.sisaPokokAkhir().rupiah();
                    addRow(t, new String[]{
                            String.valueOf(r.noUrut()), r.kodeTranche(), r.namaPemodal(), r.jenis(),
                            r.tglMulai() == null ? "-" : r.tglMulai().format(df), r.tenorBulan() + " bln",
                            r.pokokAwal().formatPlain(), "-",
                            r.bayarPokokFy().formatPlain(), r.bayarBungaFy().formatPlain(),
                            r.angsuranKe() + "X", r.sisaPokokAkhir().formatPlain(), r.status()
                    }, aligns, F_TD_XS, idx++ % 2 == 1);
                }
                addRowStyled(t, new String[]{
                        "", "", "Subtotal Baru TA " + fy, "", "", "",
                        Money.of(nwSum[0]).formatPlain(), "-",
                        Money.of(nwSum[2]).formatPlain(), Money.of(nwSum[3]).formatPlain(),
                        "", Money.of(nwSum[4]).formatPlain(), ""
                }, aligns, F_TOTAL_XS, ZEBRA);
            }

            addRowStyled(t, new String[]{
                    "", "", "JUMLAH SELURUHNYA (" + rows.size() + " tranche)", "", "", "",
                    Money.of(coSum[0] + nwSum[0]).formatPlain(), Money.of(coSum[1] + nwSum[1]).formatPlain(),
                    Money.of(coSum[2] + nwSum[2]).formatPlain(), Money.of(coSum[3] + nwSum[3]).formatPlain(),
                    "", Money.of(coSum[4] + nwSum[4]).formatPlain(), ""
            }, aligns, F_TOTAL_XS, TOTAL_BG);
            doc.add(t);
        });
    }

    private void addSpanBannerRow(PdfPTable t, String text, int colspan, Color bg, Font font) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setColspan(colspan);
        c.setBackgroundColor(bg);
        c.setPadding(3.5f);
        c.setBorderColor(BORDER);
        c.setBorderWidth(0.4f);
        t.addCell(c);
    }

    public byte[] exportTabelaris(int fy, Integer month, boolean masuk, List<TabelarisRow> rows) {
        return exportTabelaris(fy, month, masuk, rows, ReportingQueryService.TabelarisTotals.ZERO);
    }

    public byte[] exportTabelaris(int fy, Integer month, boolean masuk, List<TabelarisRow> rows,
                                  ReportingQueryService.TabelarisTotals priorTotals) {
        String title = masuk ? "Tabelaris Kas Masuk" : "Tabelaris Kas Keluar";
        String sub = "Tahun Buku " + fy + (month == null ? " • Semua Bulan" : " • Bulan " + MONTHS_FULL[month - 1]);
        String[] codes = masuk ? PoiExcelReportWriter.MASUK_COLS : PoiExcelReportWriter.KELUAR_COLS;
        String[] headers = masuk ? PoiExcelReportWriter.MASUK_HEADERS : PoiExcelReportWriter.KELUAR_HEADERS;
        ReportingQueryService.TabelarisTotals safePrior = priorTotals == null
                ? ReportingQueryService.TabelarisTotals.ZERO : priorTotals;
        Font thFont = masuk ? F_TH_XS : FontFactory.getFont(FontFactory.HELVETICA_BOLD, 4.9f, Color.WHITE);
        Font tdFont = masuk ? F_TD_XS : FontFactory.getFont(FontFactory.HELVETICA, 4.9f, Color.BLACK);
        Font tdBoldFont = masuk ? FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.0f, Color.BLACK)
                : FontFactory.getFont(FontFactory.HELVETICA_BOLD, 4.9f, Color.BLACK);
        Font tdItalicFont = masuk ? FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 6.0f, MUTED)
                : FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 4.9f, MUTED);
        Font totFont = masuk ? F_TOTAL_XS : FontFactory.getFont(FontFactory.HELVETICA_BOLD, 5.0f, NAVY);
        Color groupBg = new Color(241, 245, 249);

        return render(PageSize.A4.rotate(), title, sub, doc -> {
            int colCount = 5 + codes.length;
            float[] widths = new float[colCount];
            int[] aligns = new int[colCount];
            String[] hdrLabels = new String[colCount];

            widths[0] = 0.7f; hdrLabels[0] = "No"; aligns[0] = Element.ALIGN_CENTER;
            widths[1] = 2.8f; hdrLabels[1] = "Uraian"; aligns[1] = Element.ALIGN_LEFT;
            widths[2] = 1.25f; hdrLabels[2] = "Tanggal"; aligns[2] = Element.ALIGN_LEFT;
            widths[3] = 1.55f; hdrLabels[3] = masuk ? "Kas Masuk" : "Kas Keluar"; aligns[3] = Element.ALIGN_RIGHT;
            widths[4] = 1.65f; hdrLabels[4] = masuk ? "No. Kas (M)" : "No. Kas (K)"; aligns[4] = Element.ALIGN_LEFT;
            for (int i = 0; i < codes.length; i++) {
                widths[5 + i] = 1.15f;
                hdrLabels[5 + i] = headers[i];
                aligns[5 + i] = Element.ALIGN_RIGHT;
            }

            PdfPTable table = styledTable(widths);
            addHeaderRow(table, hdrLabels, aligns, thFont);

            long sumCash = 0L;
            long[] colSums = new long[codes.length];
            int itemCount = 0;
            for (TabelarisRow r : rows) {
                switch (r.rowKind()) {
                    case MONTH_HEADER -> {
                        PdfPCell mc = new PdfPCell(new Phrase(r.description(), totFont));
                        mc.setColspan(colCount);
                        mc.setBackgroundColor(TOTAL_BG);
                        mc.setHorizontalAlignment(Element.ALIGN_LEFT);
                        mc.setPadding(4f);
                        mc.setBorderColor(BORDER);
                        mc.setBorderWidth(0.5f);
                        table.addCell(mc);
                    }
                    case GROUP_HEADER -> {
                        String[] vals = new String[colCount];
                        vals[0] = r.noUrut() == null ? "" : String.valueOf(r.noUrut());
                        vals[1] = r.description();
                        addRowStyled(table, vals, aligns, tdBoldFont, groupBg);
                    }
                    case SUB_HEADER -> {
                        String lowerSub = r.description() == null ? "" : r.description().toLowerCase(Locale.ROOT);
                        boolean isItalicSub = "atas nama:".equals(lowerSub)
                                || "pembayaran pokok pinjaman".equals(lowerSub)
                                || "pembayaran bunga pinjaman".equals(lowerSub);
                        String[] vals = new String[colCount];
                        vals[1] = isItalicSub ? r.description() : "  " + r.description();
                        addRowStyled(table, vals, aligns, isItalicSub ? tdItalicFont : tdBoldFont, Color.WHITE);
                    }
                    case ITEM -> {
                        sumCash += r.cashAmount().rupiah();
                        String[] vals = new String[colCount];
                        vals[0] = r.noUrut() == null ? "" : String.valueOf(r.noUrut());
                        vals[1] = (r.noUrut() == null ? "    " : "") + r.description();
                        vals[2] = r.entryDate() == null ? "" : r.entryDate().format(DATE_FMT);
                        vals[3] = r.cashAmount().formatPlain();
                        vals[4] = r.voucherNo();
                        for (int i = 0; i < codes.length; i++) {
                            Money m = r.amountFor(codes[i]);
                            colSums[i] += m.rupiah();
                            vals[5 + i] = m.isPositive() ? m.formatPlain() : "";
                        }
                        addRow(table, vals, aligns, tdFont, itemCount++ % 2 == 1);
                    }
                }
            }

            if (month != null && month >= 1 && month <= 12) {
                String[] curVals = new String[colCount];
                curVals[1] = "Jumlah bulan ini";
                curVals[3] = Money.of(sumCash).formatPlain();
                for (int i = 0; i < codes.length; i++) {
                    curVals[5 + i] = colSums[i] > 0 ? Money.of(colSums[i]).formatPlain() : "";
                }
                addRowStyled(table, curVals, aligns, totFont, TOTAL_BG);

                long priorCash = safePrior.cashTotal().rupiah();
                long[] priorCols = new long[codes.length];
                String[] prevVals = new String[colCount];
                prevVals[1] = "Jumlah bulan lalu";
                prevVals[3] = Money.of(priorCash).formatPlain();
                for (int i = 0; i < codes.length; i++) {
                    priorCols[i] = safePrior.amountFor(codes[i]).rupiah();
                    prevVals[5 + i] = priorCols[i] > 0 ? Money.of(priorCols[i]).formatPlain() : "";
                }
                addRowStyled(table, prevVals, aligns, totFont, ZEBRA);

                String[] ytdVals = new String[colCount];
                ytdVals[1] = month == 12 ? "Jumlah Seluruhnya" : "Jumlah S/D Bulan " + MONTHS_FULL[month - 1];
                ytdVals[3] = Money.of(sumCash + priorCash).formatPlain();
                for (int i = 0; i < codes.length; i++) {
                    long ytd = colSums[i] + priorCols[i];
                    ytdVals[5 + i] = ytd > 0 ? Money.of(ytd).formatPlain() : "";
                }
                addRowStyled(table, ytdVals, aligns, totFont, TOTAL_BG);
            } else {
                String[] totalVals = new String[colCount];
                totalVals[1] = "JUMLAH";
                totalVals[3] = Money.of(sumCash).formatPlain();
                for (int i = 0; i < codes.length; i++) {
                    totalVals[5 + i] = colSums[i] > 0 ? Money.of(colSums[i]).formatPlain() : "";
                }
                addRowStyled(table, totalVals, aligns, totFont, TOTAL_BG);
            }
            doc.add(table);
        });
    }

    public byte[] exportNominatifSimpanan1771V(int fy, List<NominatifSimpananRow> rows) {
        return exportNominatifSimpanan1771V(fy, rows, 1, null);
    }

    public byte[] exportNominatifSimpanan1771V(int fy, List<NominatifSimpananRow> rows, int startPage) {
        return exportNominatifSimpanan1771V(fy, rows, startPage, null);
    }

    public byte[] exportNominatifSimpanan1771V(int fy, List<NominatifSimpananRow> rows, int startPage,
                                                 ReportingQueryService.UnallocatedDuesDrift drift) {
        final int PAGE1_ROWS = 23;
        final int CONT_ROWS = 22;
        final int prevFy = fy - 1;
        final float[] widths = {0.55f, 0.65f, 2.75f, 1.35f, 1.15f, 1.25f, 1.20f, 1.10f, 1.25f, 1.30f, 1.15f, 1.30f, 1.50f};
        final int[] aligns = {
                Element.ALIGN_CENTER, Element.ALIGN_CENTER, Element.ALIGN_LEFT,
                Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT,
                Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT,
                Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT,
                Element.ALIGN_RIGHT
        };

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 22, 22, 20, 24);
            PdfWriter.getInstance(doc, out);
            doc.open();

            List<List<NominatifSimpananRow>> pages = new ArrayList<>();
            int pos = 0;
            while (pos < rows.size() || pages.isEmpty()) {
                int cap = pages.isEmpty() ? PAGE1_ROWS : CONT_ROWS;
                int end = Math.min(rows.size(), pos + cap);
                pages.add(rows.subList(pos, end));
                pos = end;
                if (pos >= rows.size()) break;
            }

            long[] carried = new long[10]; // cols 3..12
            int basePage = Math.max(1, startPage);
            for (int p = 0; p < pages.size(); p++) {
                if (p > 0) doc.newPage();
                List<NominatifSimpananRow> slice = pages.get(p);
                boolean isFirst = (p == 0);
                boolean isLast = (p == pages.size() - 1);

                // Header bar matching Lampiran Formulir 1771-V
                PdfPTable top = new PdfPTable(new float[]{6.5f, 3.5f});
                top.setWidthPercentage(100);
                top.setSpacingAfter(4);
                PdfPCell left = new PdfPCell(new Phrase("DAFTAR NOMINATIF SIMPANAN ANGGOTA TAHUN BUKU " + fy, F_TITLE));
                left.setBorder(Rectangle.NO_BORDER);
                top.addCell(left);
                PdfPCell right = new PdfPCell(new Phrase("Lampiran Formulir 1771-V", F_SECTION));
                right.setBorder(Rectangle.NO_BORDER);
                right.setHorizontalAlignment(Element.ALIGN_RIGHT);
                top.addCell(right);
                doc.add(top);

                PdfPTable t = new PdfPTable(widths);
                t.setWidthPercentage(100);
                addSimpanan1771VHeader(t, fy, prevFy);

                if (!isFirst) {
                    addSimpananTotalRow(t, "Jumlah pindahan ...", carried, aligns, ZEBRA);
                }

                long[] pageSums = new long[10];
                int rIdx = 0;
                for (NominatifSimpananRow r : slice) {
                    long[] vals = {
                            r.crpjak().rupiah(), r.pokok().rupiah(), r.wajib().rupiah(),
                            r.swkPrev().rupiah(), r.swkFy().rupiah(), r.swk().rupiah(),
                            r.sukarelaPrev().rupiah(), r.sukarelaFy().rupiah(), r.sukarela().rupiah(),
                            r.total().rupiah()
                    };
                    for (int i = 0; i < 10; i++) pageSums[i] += vals[i];
                    String[] rowStr = new String[13];
                    rowStr[0] = String.valueOf(r.noUrut());
                    rowStr[1] = String.valueOf(r.noAnggota());
                    rowStr[2] = r.nama();
                    for (int i = 0; i < 10; i++) {
                        rowStr[3 + i] = vals[i] != 0 ? Money.of(vals[i]).formatPlain() : "";
                    }
                    addRow(t, rowStr, aligns, F_TD_XS, rIdx++ % 2 == 1);
                }

                addSimpananTotalRow(t, "Jumlah lembar ...", pageSums, aligns, ZEBRA);
                for (int i = 0; i < 10; i++) carried[i] += pageSums[i];
                if (isLast) {
                    addSimpananTotalRow(t, "Jumlah Seluruhnya", carried, aligns, TOTAL_BG);
                }
                doc.add(t);

                if (isLast && drift != null && drift.hasDrift()) {
                    long glWajib = carried[2] + drift.wajibDrift().rupiah();
                    long glCrp = carried[0] + drift.crpjakDrift().rupiah();
                    Paragraph note = new Paragraph(
                            "Rekonsiliasi Buku Besar (BKM-IUR-ADJ belum dialokasi ke anggota): "
                                    + "Wajib +" + drift.wajibDrift().formatRupiah() + " (Total GL: " + Money.of(glWajib).formatRupiah() + "), "
                                    + "CRPJAK +" + drift.crpjakDrift().formatRupiah() + " (Total GL: " + Money.of(glCrp).formatRupiah() + ").",
                            F_FOOTER);
                    note.setSpacingBefore(4);
                    doc.add(note);
                }

                Paragraph pg = new Paragraph("Halaman: " + (basePage + p), F_FOOTER);
                pg.setAlignment(Element.ALIGN_RIGHT);
                pg.setSpacingBefore(4);
                doc.add(pg);
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF Nominatif Simpanan: " + e.getMessage());
        }
    }

    private void addSimpanan1771VHeader(PdfPTable t, int fy, int prevFy) {
        addMergedHdrCell(t, "NO", 2, 1);
        addMergedHdrCell(t, "N A M A", 1, 4);
        addMergedHdrCell(t, "CRPJAK", 1, 3);
        addMergedHdrCell(t, "SIMPANAN", 8, 1);
        addMergedHdrCell(t, "Jumlah Simpanan Seluruhnya (5+6+9+12)", 1, 3);

        addMergedHdrCell(t, "URT", 1, 3);
        addMergedHdrCell(t, "AGT", 1, 3);
        addMergedHdrCell(t, "POKOK", 1, 2);
        addMergedHdrCell(t, "WAJIB", 1, 2);
        addMergedHdrCell(t, "WAJIB KHUSUS", 3, 1);
        addMergedHdrCell(t, "SUKARELA", 3, 1);

        addMergedHdrCell(t, String.valueOf(prevFy), 1, 1);
        addMergedHdrCell(t, String.valueOf(fy), 1, 1);
        addMergedHdrCell(t, fy + " (7+8)", 1, 1);
        addMergedHdrCell(t, String.valueOf(prevFy), 1, 1);
        addMergedHdrCell(t, String.valueOf(fy), 1, 1);
        addMergedHdrCell(t, fy + " (10+11)", 1, 1);

        for (int c = 3; c < 13; c++) addMergedHdrCell(t, "Rp", 1, 1);
        for (int c = 0; c < 13; c++) addMergedHdrCell(t, String.valueOf(c + 1), 1, 1);
    }

    private void addSimpananTotalRow(PdfPTable t, String label, long[] sums, int[] aligns, Color bg) {
        PdfPCell lbl = new PdfPCell(new Phrase(label, F_TOTAL_XS));
        lbl.setColspan(3);
        lbl.setBackgroundColor(bg);
        lbl.setHorizontalAlignment(Element.ALIGN_LEFT);
        lbl.setPadding(3f);
        lbl.setBorderColor(BORDER);
        lbl.setBorderWidth(0.4f);
        t.addCell(lbl);
        for (int i = 0; i < 10; i++) {
            addMarkerCell(t, sums[i] != 0 ? Money.of(sums[i]).formatPlain() : "-", F_TOTAL_XS, bg, aligns[3 + i]);
        }
    }

    public byte[] exportNominatifUtang(int fy, List<NominatifUtangRow> rows) {
        return exportNominatifUtang(fy, rows, 1);
    }

    public byte[] exportNominatifUtang(int fy, List<NominatifUtangRow> rows, int startPage) {
        final int ROWS_PER_PAGE = 22;
        final int prevFy = fy - 1;
        final float[] widths = {0.55f, 0.65f, 2.7f, 0.55f, 1.45f, 1.15f, 0.85f, 1.45f, 1.35f, 1.25f, 1.25f, 1.45f};
        final int[] aligns = {
                Element.ALIGN_CENTER, Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_CENTER,
                Element.ALIGN_RIGHT, Element.ALIGN_CENTER, Element.ALIGN_CENTER, Element.ALIGN_RIGHT,
                Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT
        };

        List<NominatifUtangRow> carryoverRows = rows.stream().filter(NominatifUtangRow::carryover).toList();
        List<NominatifUtangRow> newYearRows = rows.stream().filter(r -> !r.carryover()).toList();
        DateTimeFormatter dFmt = DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH);

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 22, 22, 20, 24);
            PdfWriter.getInstance(doc, out);
            doc.open();

            int[] pageCounter = {Math.max(1, startPage)};
            boolean hasCarryover = !carryoverRows.isEmpty();
            boolean hasNewYear = !newYearRows.isEmpty() || !hasCarryover;
            long[] carrySums = new long[6];
            long[] newSums = new long[6];

            if (hasCarryover) {
                carrySums = renderUtangSectionPdf(
                        doc,
                        "11. Daftar Nominatif Utang Anggota Koperasi Dana Hidup Sejahtera per 31 Desember " + prevFy
                                + " yang dibayar langsung oleh peminjam dari Januari s/d Desember " + fy,
                        "Jumlah sisa hutang anggota tahun buku " + prevFy,
                        carryoverRows, true, fy, prevFy, widths, aligns, dFmt, ROWS_PER_PAGE, pageCounter, true
                );
            }
            if (hasNewYear) {
                newSums = renderUtangSectionPdf(
                        doc,
                        "11. Daftar Nominatif Utang Anggota Koperasi Dana Hidup Sejahtera pencairan Januari - Desember " + fy,
                        "Jumlah seluruhnya pencairan thn buku " + fy,
                        newYearRows, false, fy, prevFy, widths, aligns, dFmt, ROWS_PER_PAGE, pageCounter, !hasCarryover
                );
            }

            // 3-line Grand Recap table only when both carryover and new-year sections exist
            if (hasCarryover && !newYearRows.isEmpty()) {
                PdfPTable recap = new PdfPTable(widths);
                recap.setWidthPercentage(100);
                recap.setSpacingBefore(8);
                addUtangTotalRow(recap, "Jumlah seluruhnya pencairan thn buku " + fy, newSums, aligns, ZEBRA);
                addUtangTotalRow(recap, "Jumlah sisa hutang anggota tahun buku " + prevFy, carrySums, aligns, ZEBRA);
                long[] grand = new long[6];
                for (int i = 0; i < 6; i++) grand[i] = newSums[i] + carrySums[i];
                addUtangTotalRow(recap, "Jumlah seluruhnya Th " + prevFy + " + Th " + fy, grand, aligns, TOTAL_BG);
                doc.add(recap);
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF Nominatif Utang: " + e.getMessage());
        }
    }

    private long[] renderUtangSectionPdf(
            Document doc, String title, String finalLabel, List<NominatifUtangRow> sectionRows,
            boolean isCarryover, int fy, int prevFy, float[] widths, int[] aligns,
            DateTimeFormatter dFmt, int rowsPerPage, int[] pageCounter, boolean firstSection
    ) throws Exception {
        long[] carried = new long[6]; // [pokokAwal, sisaAwal, byrPokok, byrBunga, byrAtb, sisaAkhir]
        List<List<NominatifUtangRow>> pages = new ArrayList<>();
        int pos = 0;
        while (pos < sectionRows.size() || pages.isEmpty()) {
            int end = Math.min(sectionRows.size(), pos + rowsPerPage);
            pages.add(sectionRows.subList(pos, end));
            pos = end;
            if (pos >= sectionRows.size()) break;
        }
        for (int p = 0; p < pages.size(); p++) {
            if (!firstSection || p > 0) doc.newPage();
            Paragraph hdr = new Paragraph(title, F_TITLE);
            hdr.setSpacingAfter(4);
            doc.add(hdr);

            PdfPTable t = new PdfPTable(widths);
            t.setWidthPercentage(100);
            addUtangHeader(t, fy, prevFy);

            if (p > 0) {
                addUtangTotalRow(t, "Jumlah pindahan ...", carried, aligns, ZEBRA);
            }

            long[] pageSums = new long[6];
            int idx = 0;
            for (NominatifUtangRow r : pages.get(p)) {
                long sisaAwal = isCarryover ? r.sisaPokokAwalTahun().rupiah() : 0L;
                long[] vals = {
                        r.pokokAwal().rupiah(), sisaAwal,
                        r.bayarPokokTahunIni().rupiah(), r.bayarBungaTahunIni().rupiah(),
                        r.bayarAtbTahunIni().rupiah(), r.sisaPokok().rupiah()
                };
                for (int i = 0; i < 6; i++) pageSums[i] += vals[i];
                addRow(t, new String[]{
                        String.valueOf(r.noUrut()),
                        String.valueOf(r.noAnggota()),
                        r.nama(),
                        r.pkMarker() == null ? "" : r.pkMarker(),
                        Money.of(vals[0]).formatPlain(),
                        r.tglRealisasi() == null ? "" : r.tglRealisasi().format(dFmt),
                        r.tenorBulan() + " X",
                        isCarryover && vals[1] != 0 ? Money.of(vals[1]).formatPlain() : "",
                        vals[2] != 0 ? Money.of(vals[2]).formatPlain() : "",
                        vals[3] != 0 ? Money.of(vals[3]).formatPlain() : "",
                        vals[4] != 0 ? Money.of(vals[4]).formatPlain() : "",
                        Money.of(vals[5]).formatPlain()
                }, aligns, F_TD_XS, idx++ % 2 == 1);
            }

            boolean isLast = (p == pages.size() - 1);
            addUtangTotalRow(t, "Jumlah lembar ...", pageSums, aligns, ZEBRA);
            for (int i = 0; i < 6; i++) carried[i] += pageSums[i];
            if (isLast) {
                addUtangTotalRow(t, finalLabel, carried, aligns, TOTAL_BG);
            }
            doc.add(t);

            Paragraph pg = new Paragraph("Halaman: " + pageCounter[0]++, F_FOOTER);
            pg.setAlignment(Element.ALIGN_RIGHT);
            pg.setSpacingBefore(4);
            doc.add(pg);
        }
        return carried;
    }

    private void addUtangHeader(PdfPTable t, int fy, int prevFy) {
        addMergedHdrCell(t, "No", 2, 2);
        addMergedHdrCell(t, "Nama", 1, 3);
        addMergedHdrCell(t, "PK", 1, 3);
        addMergedHdrCell(t, "Pokok Pinjaman Awal", 1, 3);
        addMergedHdrCell(t, "Th. Realisasi", 1, 3);
        addMergedHdrCell(t, "JK. Waktu", 1, 3);
        addMergedHdrCell(t, "Sisa Pinjaman Desember " + prevFy, 1, 3);
        addMergedHdrCell(t, "Terbayar Pada Tahun Buku " + fy, 3, 1);
        addMergedHdrCell(t, "Sisa Pinjaman Desember " + fy, 1, 3);

        addMergedHdrCell(t, "Pokok", 1, 1);
        addMergedHdrCell(t, "Bunga", 1, 1);
        addMergedHdrCell(t, "ATB", 1, 1);

        addMergedHdrCell(t, "Urt", 1, 1);
        addMergedHdrCell(t, "Agt", 1, 1);
        addMergedHdrCell(t, "(Rp)", 1, 1);
        addMergedHdrCell(t, "(Rp)", 1, 1);
        addMergedHdrCell(t, "(Rp)", 1, 1);

        for (int c = 0; c < 12; c++) addMergedHdrCell(t, String.valueOf(c + 1), 1, 1);
    }

    private void addUtangTotalRow(PdfPTable t, String label, long[] sums, int[] aligns, Color bg) {
        PdfPCell lbl = new PdfPCell(new Phrase(label, F_TOTAL_XS));
        lbl.setColspan(4);
        lbl.setBackgroundColor(bg);
        lbl.setHorizontalAlignment(Element.ALIGN_LEFT);
        lbl.setPadding(3f);
        lbl.setBorderColor(BORDER);
        lbl.setBorderWidth(0.4f);
        t.addCell(lbl);
        addMarkerCell(t, Money.of(sums[0]).formatPlain(), F_TOTAL_XS, bg, aligns[4]);
        addMarkerCell(t, "", F_TOTAL_XS, bg, aligns[5]);
        addMarkerCell(t, "", F_TOTAL_XS, bg, aligns[6]);
        addMarkerCell(t, sums[1] != 0 ? Money.of(sums[1]).formatPlain() : "-", F_TOTAL_XS, bg, aligns[7]);
        addMarkerCell(t, sums[2] != 0 ? Money.of(sums[2]).formatPlain() : "-", F_TOTAL_XS, bg, aligns[8]);
        addMarkerCell(t, sums[3] != 0 ? Money.of(sums[3]).formatPlain() : "-", F_TOTAL_XS, bg, aligns[9]);
        addMarkerCell(t, sums[4] != 0 ? Money.of(sums[4]).formatPlain() : "-", F_TOTAL_XS, bg, aligns[10]);
        addMarkerCell(t, Money.of(sums[5]).formatPlain(), F_TOTAL_XS, bg, aligns[11]);
    }

    private void addMergedHdrCell(PdfPTable t, String text, int colspan, int rowspan) {
        PdfPCell c = new PdfPCell(new Phrase(text, F_TH_XS));
        c.setColspan(colspan);
        c.setRowspan(rowspan);
        c.setBackgroundColor(NAVY);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(2.8f);
        c.setBorderColor(Color.WHITE);
        c.setBorderWidth(0.4f);
        t.addCell(c);
    }

    public byte[] exportKontrolIuran12Bulan(int fy, List<KontrolIuranRow> rows) {
        final int ROWS_PER_PAGE = 22;
        final float[] widths = {
                0.55f, 0.65f, 2.75f,
                1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f,
                1.35f
        };
        final int[] aligns = new int[16];
        aligns[0] = Element.ALIGN_CENTER;
        aligns[1] = Element.ALIGN_CENTER;
        aligns[2] = Element.ALIGN_LEFT;
        for (int c = 3; c < 16; c++) aligns[c] = Element.ALIGN_RIGHT;

        final Font fTitle = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Color.BLACK);
        final Font fTd = FontFactory.getFont(FontFactory.HELVETICA, 6.2f, Color.BLACK);
        final Font fTot = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.2f, NAVY);

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 22, 22, 20, 24);
            PdfWriter.getInstance(doc, out);
            doc.open();

            List<List<KontrolIuranRow>> pages = new ArrayList<>();
            int pos = 0;
            while (pos < rows.size() || pages.isEmpty()) {
                int end = Math.min(rows.size(), pos + ROWS_PER_PAGE);
                pages.add(rows.subList(pos, end));
                pos = end;
                if (pos >= rows.size()) break;
            }

            long[] carriedMonths = new long[12];
            long carriedGrand = 0L;
            String[] monthsExcel = {"Januari", "Pebruari", "Maret", "April", "Mei", "Juni",
                    "Juli", "Agustus", "September", "Oktober", "Nopember", "Desember"};

            for (int p = 0; p < pages.size(); p++) {
                if (p > 0) doc.newPage();
                boolean isFirst = (p == 0);
                boolean isLast = (p == pages.size() - 1);
                List<KontrolIuranRow> slice = pages.get(p);

                Paragraph title = new Paragraph(
                        "KONTROL PEMBAYARAN SIMPANAN WAJIB DAN APJAK ANGGOTA KOPERASI DANA HIDUP SEJAHTERA TAHUN BUKU " + fy,
                        fTitle
                );
                title.setAlignment(Element.ALIGN_CENTER);
                title.setSpacingAfter(6);
                doc.add(title);

                PdfPTable table = new PdfPTable(widths);
                table.setWidthPercentage(100);

                // Row 1 grouped headers
                addMergedHdrCell(table, "Nomor", 2, 1);
                addMergedHdrCell(table, "Nama", 1, 3);
                addMergedHdrCell(table, "BULAN PEMBAYARAN", 12, 1);
                addMergedHdrCell(table, "Jumlah", 1, 2);

                // Row 2 sub-headers
                addMergedHdrCell(table, "Urt", 1, 2);
                addMergedHdrCell(table, "Aggt", 1, 2);
                for (int m = 0; m < 12; m++) {
                    addMergedHdrCell(table, monthsExcel[m], 1, 1);
                }

                // Row 3 units
                for (int m = 0; m < 13; m++) {
                    addMergedHdrCell(table, "(Rp)", 1, 1);
                }

                // Row 4 column numbers 1..16
                for (int c = 1; c <= 16; c++) {
                    addMergedHdrCell(table, String.valueOf(c), 1, 1);
                }

                if (!isFirst) {
                    addKontrolIuran16TotalRow(table, "Jumlah pindahan ...", carriedMonths, carriedGrand, aligns, ZEBRA, fTot);
                }

                long[] pageMonths = new long[12];
                long pageGrand = 0L;
                int idx = 0;
                for (KontrolIuranRow r : slice) {
                    long rowSum = 0L;
                    String[] vals = new String[16];
                    vals[0] = String.format("%02d", r.noUrut());
                    vals[1] = String.format("%02d", r.noAnggota());
                    vals[2] = r.nama();
                    for (int m = 0; m < 12; m++) {
                        long mv = r.monthlyTotals()[m];
                        pageMonths[m] += mv;
                        rowSum += mv;
                        vals[3 + m] = mv > 0 ? Money.of(mv).formatPlain() : "";
                    }
                    pageGrand += rowSum;
                    vals[15] = rowSum > 0 ? Money.of(rowSum).formatPlain() : "";
                    addRow(table, vals, aligns, fTd, idx++ % 2 == 1);
                }

                addKontrolIuran16TotalRow(table, "Jumlah lembar ...", pageMonths, pageGrand, aligns, ZEBRA, fTot);
                for (int m = 0; m < 12; m++) carriedMonths[m] += pageMonths[m];
                carriedGrand += pageGrand;
                if (isLast) {
                    addKontrolIuran16TotalRow(table, "Jumlah Seluruhnya", carriedMonths, carriedGrand, aligns, TOTAL_BG, fTot);
                }
                doc.add(table);

                Paragraph pg = new Paragraph("Halaman " + (p + 1), F_FOOTER);
                pg.setAlignment(Element.ALIGN_RIGHT);
                pg.setSpacingBefore(4);
                doc.add(pg);
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF Kontrol Iuran: " + e.getMessage());
        }
    }

    private void addKontrolIuran16TotalRow(PdfPTable t, String label, long[] monthSums, long grandSum,
                                           int[] aligns, Color bg, Font font) {
        PdfPCell lbl = new PdfPCell(new Phrase(label, font));
        lbl.setColspan(3);
        lbl.setBackgroundColor(bg);
        lbl.setHorizontalAlignment(Element.ALIGN_LEFT);
        lbl.setPadding(3f);
        lbl.setBorderColor(BORDER);
        lbl.setBorderWidth(0.4f);
        t.addCell(lbl);
        for (int m = 0; m < 12; m++) {
            addMarkerCell(t, monthSums[m] > 0 ? Money.of(monthSums[m]).formatPlain() : "-", font, bg, aligns[3 + m]);
        }
        addMarkerCell(t, grandSum > 0 ? Money.of(grandSum).formatPlain() : "-", font, bg, aligns[15]);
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
                    "Penanda:  [X] = Belum Bayar Angsuran (s/d " + MONTHS_FULL[safeRef - 1]
                            + ")  •  Tgk = Total bln belum bayar sejak realisasi (termasuk thn sebelumnya)   |   "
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

    public byte[] exportMonthlyCoverPage(MonthlyBundleOptions opts, MonthlyBundlePreview preview) {
        return exportMonthlyCoverPage(opts, preview, null);
    }

    public byte[] exportMonthlyCoverPage(
            MonthlyBundleOptions opts,
            MonthlyBundlePreview preview,
            PeriodSnapshotSummary snapshot
    ) {
        String monthUpper = MONTHS_FULL[Math.max(1, Math.min(12, opts.month())) - 1].toUpperCase(Locale.ROOT);
        String recipient = (opts.recipientLabel() == null || opts.recipientLabel().isBlank())
                ? "UNTUK SEKRETARIS KSP DHS"
                : opts.recipientLabel().trim().toUpperCase(Locale.ROOT);
        String bendahara = (opts.namaBendahara() == null || opts.namaBendahara().isBlank())
                ? KomparadorAgreementData.DEFAULT_BENDAHARA
                : opts.namaBendahara().trim();

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 54, 54, 56, 48);
            PdfWriter.getInstance(doc, out);
            doc.open();

            // Subtle outer frame for clean formal handover look
            try (InputStream in = PdfReportWriter.class.getResourceAsStream("/META-INF/resources/images/koperasi-dhs-logo.png")) {
                if (in != null) {
                    Image logo = Image.getInstance(in.readAllBytes());
                    logo.scaleToFit(72, 72);
                    logo.setAlignment(Element.ALIGN_CENTER);
                    doc.add(logo);
                }
            }

            Paragraph pTitle = new Paragraph("LAPORAN", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 28, NAVY));
            pTitle.setAlignment(Element.ALIGN_CENTER);
            pTitle.setSpacingBefore(18);
            doc.add(pTitle);

            Paragraph pOrg = new Paragraph("KSP. DANA HIDUP SEJAHTERA", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 17, Color.BLACK));
            pOrg.setAlignment(Element.ALIGN_CENTER);
            pOrg.setSpacingBefore(6);
            doc.add(pOrg);

            Paragraph pPeriod = new Paragraph("BULAN : " + monthUpper + " - " + opts.fiscalYear(),
                    FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, Color.BLACK));
            pPeriod.setAlignment(Element.ALIGN_CENTER);
            pPeriod.setSpacingBefore(8);
            pPeriod.setSpacingAfter(snapshot != null && snapshot.version() > 0 ? 10 : 46);
            doc.add(pPeriod);

            if (snapshot != null && snapshot.version() > 0) {
                boolean isRevision = snapshot.version() > 1;
                String badgeText = isRevision
                        ? "REVISI " + snapshot.version() + "  •  Tgl: " + snapshot.createdAt()
                        : "ARSIP TERKUNCI v1  •  Tgl: " + snapshot.createdAt();
                PdfPTable vBox = new PdfPTable(1);
                vBox.setWidthPercentage(74);
                vBox.setHorizontalAlignment(Element.ALIGN_CENTER);
                vBox.setSpacingAfter(30);
                PdfPCell vc = new PdfPCell();
                vc.setHorizontalAlignment(Element.ALIGN_CENTER);
                vc.setBackgroundColor(isRevision ? WARN_BG : TOTAL_BG);
                vc.setBorderColor(isRevision ? WARN_FG : NAVY);
                vc.setBorderWidth(1.0f);
                vc.setPadding(6);
                Paragraph bp = new Paragraph(badgeText, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, isRevision ? WARN_FG : NAVY));
                bp.setAlignment(Element.ALIGN_CENTER);
                vc.addElement(bp);
                if (snapshot.revisionReason() != null && !snapshot.revisionReason().isBlank()) {
                    Paragraph rp = new Paragraph("Catatan: " + snapshot.revisionReason(),
                            FontFactory.getFont(FontFactory.HELVETICA, 7.5f, isRevision ? WARN_FG : MUTED));
                    rp.setAlignment(Element.ALIGN_CENTER);
                    rp.setSpacingBefore(2);
                    vc.addElement(rp);
                }
                vBox.addCell(vc);
                doc.add(vBox);
            }

            // Prominent bordered recipient box (matching Bendahara's handover cover photo)
            PdfPTable recBox = new PdfPTable(1);
            recBox.setWidthPercentage(88);
            recBox.setHorizontalAlignment(Element.ALIGN_CENTER);
            PdfPCell recCell = new PdfPCell(new Phrase(recipient,
                    FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, NAVY)));
            recCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            recCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            recCell.setPaddingTop(24);
            recCell.setPaddingBottom(24);
            recCell.setPaddingLeft(16);
            recCell.setPaddingRight(16);
            recCell.setBackgroundColor(ZEBRA);
            recCell.setBorderColor(NAVY);
            recCell.setBorderWidth(1.6f);
            recBox.addCell(recCell);
            doc.add(recBox);

            // 1). PENERIMAAN & 2). PENGELUARAN
            PdfPTable sumTbl = new PdfPTable(new float[]{3.8f, 0.4f, 4.8f});
            sumTbl.setWidthPercentage(86);
            sumTbl.setHorizontalAlignment(Element.ALIGN_CENTER);
            sumTbl.setSpacingBefore(44);
            Font fSum = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, Color.BLACK);
            addCoverSummaryRow(sumTbl, "1). PENERIMAAN", ": Rp. " + preview.totalPenerimaan().formatPlain() + ",-", fSum);
            addCoverSummaryRow(sumTbl, "2). PENGELUARAN", ": Rp. " + preview.totalPengeluaran().formatPlain() + ",-", fSum);
            doc.add(sumTbl);

            // Daftar Isi Bundel summary card
            PdfPTable toc = new PdfPTable(new float[]{7.2f, 2.8f});
            toc.setWidthPercentage(88);
            toc.setHorizontalAlignment(Element.ALIGN_CENTER);
            toc.setSpacingBefore(42);
            PdfPCell tocHdr = new PdfPCell(new Phrase("DAFTAR ISI BUNDEL LAPORAN", F_TH));
            tocHdr.setColspan(2);
            tocHdr.setBackgroundColor(NAVY);
            tocHdr.setPadding(6);
            tocHdr.setBorderColor(NAVY);
            toc.addCell(tocHdr);

            addTocRow(toc, "Bukti Penerimaan Uang Kas Bulanan", opts.includeBuktiPenerimaan() ? "Terlampir" : "Tidak disertakan");
            addTocRow(toc, "Daftar Pinjaman Uang Anggota", opts.includeDaftarPeminjam() ? preview.daftarPeminjamCount() + " peminjam" : "Tidak disertakan");
            addTocRow(toc, "Tabelaris Buku Kas Masuk", opts.includeTabelarisMasuk() ? preview.tabelarisMasukCount() + " transaksi" : "Tidak disertakan");
            addTocRow(toc, "Tabelaris Buku Kas Keluar", opts.includeTabelarisKeluar() ? preview.tabelarisKeluarCount() + " transaksi" : "Tidak disertakan");
            addTocRow(toc, "Surat Perjanjian Pihak Ketiga (Komparador)",
                    opts.includeKomparadorAgreements()
                            ? (preview.komparadorAgreementCount() > 0 ? preview.komparadorAgreementCount() + " perjanjian" : "Tidak ada bulan ini")
                            : "Tidak disertakan");
            addTocRow(toc, "Lampiran Nota & Bukti Pembayaran (1 foto/A4)",
                    opts.includeProofAttachments()
                            ? (preview.attachmentCount() > 0 ? preview.attachmentCount() + " lampiran" : "Tidak ada bulan ini")
                            : "Tidak disertakan");
            doc.add(toc);

            if (opts.includeHandoverSignature()) {
                String kota = (opts.kotaTtd() == null || opts.kotaTtd().isBlank())
                        ? KomparadorAgreementData.DEFAULT_KOTA : opts.kotaTtd().trim();
                LocalDate tgl = opts.tglPembukuan() != null ? opts.tglPembukuan() : LocalDate.now();
                Paragraph pDate = new Paragraph(kota + ", " + tgl.format(DATE_FMT),
                        FontFactory.getFont(FontFactory.HELVETICA, 9.5f, Color.BLACK));
                pDate.setAlignment(Element.ALIGN_RIGHT);
                pDate.setSpacingBefore(38);
                pDate.setIndentationRight(28);
                doc.add(pDate);

                PdfPTable sig = new PdfPTable(new float[]{1f, 1f});
                sig.setWidthPercentage(88);
                sig.setHorizontalAlignment(Element.ALIGN_CENTER);
                sig.setSpacingBefore(10);
                addSigBlock(sig, "Diserahkan oleh,\nBendahara KSP DHS", "( " + bendahara + " )");
                addSigBlock(sig, "Diterima oleh,\nPenerima Laporan", "( ........................................ )");
                doc.add(sig);
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat Cover Laporan Bulanan: " + e.getMessage());
        }
    }

    public byte[] exportSingleProofImagePage(MonthlyAttachmentItem att, int index, int total, byte[] imageBytes) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 28, 28, 28, 28);
            PdfWriter.getInstance(doc, out);
            doc.open();

            doc.add(buildProofCaptionTable(att, index, total));

            if (imageBytes == null || imageBytes.length == 0) {
                Paragraph p = new Paragraph("File gambar kosong atau tidak ditemukan.", F_SUB);
                p.setAlignment(Element.ALIGN_CENTER);
                p.setSpacingBefore(30);
                doc.add(p);
            } else {
                try {
                    Image img = Image.getInstance(imageBytes);
                    img.scaleToFit(535f, 640f);
                    img.setAlignment(Element.ALIGN_CENTER);
                    img.setSpacingBefore(14);
                    img.setBorder(Rectangle.BOX);
                    img.setBorderWidth(0.6f);
                    img.setBorderColor(BORDER);
                    doc.add(img);
                } catch (Exception imgEx) {
                    Paragraph p = new Paragraph("Preview gambar tidak didukung untuk format " + att.contentType()
                            + " (unduh file asli: " + att.fileName() + " melalui Monitor Transaksi).", F_SUB);
                    p.setAlignment(Element.ALIGN_CENTER);
                    p.setSpacingBefore(30);
                    doc.add(p);
                }
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat halaman lampiran gambar: " + e.getMessage());
        }
    }

    public byte[] exportProofPdfDividerPage(MonthlyAttachmentItem att, int index, int total, String note) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 28, 28, 28, 28);
            PdfWriter.getInstance(doc, out);
            doc.open();

            doc.add(buildProofCaptionTable(att, index, total));

            Paragraph p = new Paragraph(note == null ? "" : note,
                    FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 10, MUTED));
            p.setAlignment(Element.ALIGN_CENTER);
            p.setSpacingBefore(80);
            doc.add(p);

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat halaman pembatas lampiran PDF: " + e.getMessage());
        }
    }

    public byte[] mergePdfParts(List<byte[]> parts) {
        if (parts == null || parts.isEmpty()) {
            throw new DomainException("Tidak ada halaman PDF untuk digabungkan.");
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document();
            PdfCopy copy = new PdfCopy(doc, out);
            doc.open();
            for (byte[] part : parts) {
                if (part == null || part.length < 5) continue;
                PdfReader reader = null;
                try {
                    reader = new PdfReader(part);
                    int n = reader.getNumberOfPages();
                    for (int p = 1; p <= n; p++) {
                        copy.addPage(copy.getImportedPage(reader, p));
                    }
                    copy.freeReader(reader);
                } catch (Exception ignored) {
                    // Skip unreadable sub-PDF part without failing the whole handover bundle
                } finally {
                    if (reader != null) {
                        reader.close();
                    }
                }
            }
            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal menggabungkan bundel PDF: " + e.getMessage());
        }
    }

    private PdfPTable buildProofCaptionTable(MonthlyAttachmentItem att, int index, int total) {
        PdfPTable tbl = new PdfPTable(new float[]{2.1f, 3.9f, 2.0f, 2.0f});
        tbl.setWidthPercentage(100);

        PdfPCell hdr = new PdfPCell(new Phrase(
                "LAMPIRAN BUKTI TRANSAKSI  (" + index + " / " + total + ")", F_TH));
        hdr.setColspan(4);
        hdr.setBackgroundColor(NAVY);
        hdr.setPadding(5);
        hdr.setBorderColor(NAVY);
        tbl.addCell(hdr);

        addCaptionCell(tbl, "No. Bukti", F_TOTAL_XS, ZEBRA);
        addCaptionCell(tbl, att.voucherNo() == null ? "-" : att.voucherNo(), F_TD, Color.WHITE);
        addCaptionCell(tbl, "Tanggal", F_TOTAL_XS, ZEBRA);
        addCaptionCell(tbl, att.entryDate() == null ? "-" : att.entryDate().format(DATE_FMT), F_TD, Color.WHITE);

        addCaptionCell(tbl, "Jenis", F_TOTAL_XS, ZEBRA);
        addCaptionCell(tbl, ReportingQueryService.friendlyJournalType(att.journalType()), F_TD, Color.WHITE);
        addCaptionCell(tbl, "Nominal", F_TOTAL_XS, ZEBRA);
        addCaptionCell(tbl, att.nominal().formatRupiah(), F_TOTAL_XS, Color.WHITE);

        addCaptionCell(tbl, "Uraian", F_TOTAL_XS, ZEBRA);
        PdfPCell desc = new PdfPCell(new Phrase(att.description() == null ? "-" : att.description(), F_TD));
        desc.setColspan(3);
        desc.setPadding(3.5f);
        desc.setBorderColor(BORDER);
        desc.setBorderWidth(0.4f);
        tbl.addCell(desc);

        addCaptionCell(tbl, "File Bukti", F_TOTAL_XS, ZEBRA);
        PdfPCell fn = new PdfPCell(new Phrase(
                att.fileName() + " (" + att.formattedSize() + ")  •  diunggah oleh " + att.uploadedBy() + " (" + att.uploadedAt() + ")", F_TD_XS));
        fn.setColspan(3);
        fn.setPadding(3.5f);
        fn.setBorderColor(BORDER);
        fn.setBorderWidth(0.4f);
        tbl.addCell(fn);

        return tbl;
    }

    private void addCaptionCell(PdfPTable tbl, String text, Font font, Color bg) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBackgroundColor(bg);
        c.setPadding(3.5f);
        c.setBorderColor(BORDER);
        c.setBorderWidth(0.4f);
        tbl.addCell(c);
    }

    private void addCoverSummaryRow(PdfPTable tbl, String label, String value, Font font) {
        PdfPCell l = new PdfPCell(new Phrase(label, font));
        l.setBorder(Rectangle.NO_BORDER);
        l.setPaddingBottom(12);
        tbl.addCell(l);

        PdfPCell sp = new PdfPCell(new Phrase("", font));
        sp.setBorder(Rectangle.NO_BORDER);
        sp.setPaddingBottom(12);
        tbl.addCell(sp);

        PdfPCell v = new PdfPCell(new Phrase(value, font));
        v.setBorder(Rectangle.NO_BORDER);
        v.setPaddingBottom(12);
        tbl.addCell(v);
    }

    private void addTocRow(PdfPTable tbl, String label, String status) {
        PdfPCell l = new PdfPCell(new Phrase(label, FontFactory.getFont(FontFactory.HELVETICA, 9, Color.BLACK)));
        l.setPadding(5);
        l.setBorderColor(BORDER);
        l.setBorderWidth(0.4f);
        tbl.addCell(l);

        PdfPCell s = new PdfPCell(new Phrase(status, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.8f, NAVY)));
        s.setHorizontalAlignment(Element.ALIGN_RIGHT);
        s.setPadding(5);
        s.setBorderColor(BORDER);
        s.setBorderWidth(0.4f);
        tbl.addCell(s);
    }

    private void addSigBlock(PdfPTable tbl, String roleLabel, String nameLine) {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        Paragraph r = new Paragraph(roleLabel, FontFactory.getFont(FontFactory.HELVETICA, 9.5f, Color.BLACK));
        r.setAlignment(Element.ALIGN_CENTER);
        Paragraph n = new Paragraph(nameLine, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Color.BLACK));
        n.setAlignment(Element.ALIGN_CENTER);
        n.setSpacingBefore(48);
        c.addElement(r);
        c.addElement(n);
        tbl.addCell(c);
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

    public byte[] exportLoanApplicationForm(LoanApplicationFormData data) {
        final Font fKopBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12.2f, Color.BLACK);
        final Font fKop = FontFactory.getFont(FontFactory.HELVETICA, 9.2f, Color.BLACK);
        final Font fKopUnd = FontFactory.getFont(FontFactory.HELVETICA, 9.2f, Font.UNDERLINE, Color.BLACK);
        final Font fSec = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.4f, Color.BLACK);
        final Font fSecUnd = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.4f, Font.UNDERLINE, Color.BLACK);
        final Font fBody = FontFactory.getFont(FontFactory.HELVETICA, 9.0f, Color.BLACK);
        final Font fBodyBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.0f, Color.BLACK);
        final Font fSigName = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.0f, Color.BLACK);
        final Font fPageNum = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.8f, Color.BLACK);

        String kotaTtd = safeStr(data.kotaTtd()).isBlank()
                ? LoanApplicationFormData.DEFAULT_KOTA : data.kotaTtd().trim();
        String namaSekretaris = safeStr(data.namaSekretaris()).isBlank()
                ? LoanApplicationFormData.DEFAULT_SEKRETARIS : data.namaSekretaris().trim();
        String namaKetua = safeStr(data.namaKetua()).isBlank()
                ? LoanApplicationFormData.DEFAULT_KETUA : data.namaKetua().trim();
        String namaPemohon = safeStr(data.nama()).trim();
        Money jumlah = data.jumlahPinjaman() == null ? Money.ZERO : data.jumlahPinjaman();
        int tenor = Math.max(1, data.jangkaWaktuBulan());

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 42f, 42f, 24f, 34f);
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            writer.setPageEvent(new PdfPageEventHelper() {
                @Override
                public void onEndPage(PdfWriter w, Document d) {
                    ColumnText.showTextAligned(
                            w.getDirectContent(),
                            Element.ALIGN_RIGHT,
                            new Phrase("Halaman " + w.getPageNumber(), fPageNum),
                            d.right(),
                            d.bottom() - 14f,
                            0
                    );
                }
            });
            doc.open();

            // ==================== PAGE 1 ====================
            // 1. Official DHS Letterhead (matches printed form photo)
            PdfPTable kop = new PdfPTable(new float[]{1.85f, 8.15f});
            kop.setWidthPercentage(100);
            kop.setSpacingAfter(2f);

            PdfPCell logoCell = new PdfPCell();
            logoCell.setBorder(Rectangle.NO_BORDER);
            logoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            logoCell.setPadding(2f);
            try (InputStream in = PdfReportWriter.class.getResourceAsStream("/META-INF/resources/images/koperasi-dhs-logo.png")) {
                if (in != null) {
                    Image img = Image.getInstance(in.readAllBytes());
                    img.scaleToFit(58f, 58f);
                    img.setAlignment(Element.ALIGN_CENTER);
                    logoCell.addElement(img);
                }
            }
            kop.addCell(logoCell);

            PdfPCell infoCell = new PdfPCell();
            infoCell.setBorder(Rectangle.NO_BORDER);
            infoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            infoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            infoCell.setPaddingLeft(4f);
            infoCell.setPaddingRight(4f);

            Paragraph k1 = new Paragraph("Koperasi Simpan Pinjam Dana Hidup Sejahtera", fKopBold);
            k1.setAlignment(Element.ALIGN_CENTER);
            k1.setLeading(14.5f);
            Paragraph k2 = new Paragraph("Jalan Yos Sudarso No.25 RT/RW.17/05", fKop);
            k2.setAlignment(Element.ALIGN_CENTER);
            k2.setLeading(12f);
            Paragraph k3 = new Paragraph("Kel. Seketeng Balai Banjar Suka Duka Sumbawa", fKopUnd);
            k3.setAlignment(Element.ALIGN_CENTER);
            k3.setLeading(12f);
            Paragraph k4 = new Paragraph("Akta Pendirian KSP DHS. No.132, 30 Maret 2022", fKop);
            k4.setAlignment(Element.ALIGN_CENTER);
            k4.setLeading(12f);
            Paragraph k5 = new Paragraph("Badan Hukum No. AHU-0017042. AH.01.29,01-04-2022", fKop);
            k5.setAlignment(Element.ALIGN_CENTER);
            k5.setLeading(12f);
            Paragraph k6 = new Paragraph("NPWP Badan No. 63.931.691.8-913.000", fKop);
            k6.setAlignment(Element.ALIGN_CENTER);
            k6.setLeading(12f);

            infoCell.addElement(k1);
            infoCell.addElement(k2);
            infoCell.addElement(k3);
            infoCell.addElement(k4);
            infoCell.addElement(k5);
            infoCell.addElement(k6);
            kop.addCell(infoCell);
            doc.add(kop);

            PdfPTable rule = new PdfPTable(1);
            rule.setWidthPercentage(100);
            rule.setSpacingAfter(10f);
            PdfPCell rc = new PdfPCell(new Phrase(""));
            rc.setBorder(Rectangle.BOTTOM);
            rc.setBorderWidthBottom(1.4f);
            rc.setBorderColorBottom(Color.BLACK);
            rc.setFixedHeight(2f);
            rule.addCell(rc);
            doc.add(rule);

            // 2. Section I Heading
            addLoanFormSectionHeading(doc, "I.", "Permohonan Daftar Pinjaman Uang / Membeli Barang Atas Nama Di Bawah Ini:", fSec, fSec, 6f);

            // 3. 12 Numbered Form Fields with dotted fill-in lines
            PdfPTable fieldsTbl = new PdfPTable(new float[]{0.55f, 3.05f, 0.25f, 6.15f});
            fieldsTbl.setWidthPercentage(96);
            fieldsTbl.setHorizontalAlignment(Element.ALIGN_CENTER);
            fieldsTbl.setSpacingAfter(10f);

            String jumlahStr = jumlah.isPositive() ? "Rp. " + jumlah.formatPlain() + ",-" : "";
            String tenorStr = tenor + " Bulan (" + tenor + " X)";
            String tglPermStr = data.tanggalPermohonan() == null ? "" : formatTanggalIndonesia(data.tanggalPermohonan());
            String mulaiStr = data.mulaiMembayarAngsuran() == null ? "" : formatTanggalIndonesia(data.mulaiMembayarAngsuran());
            String jatuhStr = data.jatuhTempo() == null ? "" : formatTanggalIndonesia(data.jatuhTempo());

            addLoanFormFieldRow(fieldsTbl, "1.", "Nama", safeStr(data.nama()).trim(), fBody);
            addLoanFormFieldRow(fieldsTbl, "2.", "Alamat", safeStr(data.alamat()).trim(), fBody);
            addLoanFormFieldRow(fieldsTbl, "3.", "Pekerjaan", safeStr(data.pekerjaan()).trim(), fBody);
            addLoanFormFieldRow(fieldsTbl, "4.", "Jenis Kelamin", safeStr(data.jenisKelamin()).trim(), fBody);
            addLoanFormFieldRow(fieldsTbl, "5.", "No. Telp / HP", safeStr(data.noTelpHp()).trim(), fBody);
            addLoanFormFieldRow(fieldsTbl, "6.", "No. Urut Kartu Anggota", safeStr(data.noUrutKartuAnggota()).trim(), fBody);
            addLoanFormFieldRow(fieldsTbl, "7.", "No. Urut Daftar Pinjam", safeStr(data.noUrutDaftarPinjam()).trim(), fBody);
            addLoanFormFieldRow(fieldsTbl, "8.", "Tanggal Permohonan Pinj", tglPermStr, fBody);
            addLoanFormFieldRow(fieldsTbl, "9.", "Jumlah Pinjaman", jumlahStr, fBody);
            addLoanFormFieldRow(fieldsTbl, "10.", "Jangka Waktu Pinjaman", tenorStr, fBody);
            addLoanFormFieldRow(fieldsTbl, "11.", "Mulai Membayar Angsuran", mulaiStr, fBody);
            addLoanFormFieldRow(fieldsTbl, "12.", "Jatuh Tempo", jatuhStr, fBody);
            doc.add(fieldsTbl);

            // 4. Section II Heading + Clauses 1–7
            addLoanFormSectionHeading(doc, "II.", "Syarat Perjanjian Pinjaman Uang / Membeli Barang:", fSec, fSecUnd, 8f);

            PdfPTable sec2P1 = new PdfPTable(new float[]{0.55f, 9.45f});
            sec2P1.setWidthPercentage(94);
            sec2P1.setHorizontalAlignment(Element.ALIGN_CENTER);

            addLoanFormClauseRow(sec2P1, "1.", phrase(
                    new Chunk("Sanggup membayar angsuran pokok pinjaman + jasa/bunga dan kewajiban lainnya seperti Simpanan Wajib dengan Asuransi Perlindungan Jiwa Anggota Koperasi (APJAK) setiap bulan sampai lunas sesuai permohonan perjanjian pinjaman.", fBody)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec2P1, "2.", phrase(
                    new Chunk("Apabila pada bulan-bulan pembayaran berjalan, belum bisa membayar angsuran pokok pinjaman, ", fBody),
                    new Chunk("\"jasa / Bunga tetap dibayar\"", fBodyBold),
                    new Chunk(", maka masa perjanjian jatuh tempo otomatis bertambah.", fBody)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec2P1, "3.", phrase(
                    new Chunk("Bagi anggota koperasi yang ada pinjaman, pembayaran angsuran pokok pinjaman + jasa/bunga ", fBody),
                    new Chunk("belum mencapai \u00BD (setengah) dari jangka waktu perjanjian", fBodyBold),
                    new Chunk(", apabila mau melunaskan sisa pokok pinjaman, ", fBody),
                    new Chunk("tetap membayar jasa / bunga sampai mencapai \u00BD (setengah).", fBodyBold)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec2P1, "4.", phrase(
                    new Chunk("Bagi anggota koperasi yang ada pinjaman, pembayaran angsuran pokok pinjaman + jasa/bunga ", fBody),
                    new Chunk("sudah mencapai \u00BD (setengah) atau lebih", fBodyBold),
                    new Chunk(" dari jangka waktu perjanjian, apabila mau melunaskan sisa pokok pinjaman, ", fBody),
                    new Chunk("bisa membayar jasa /bunga 1 (satu) bulan.", fBodyBold)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec2P1, "5.", phrase(
                    new Chunk("Bagi anggota koperasi yang masih ada pinjaman, pembayaran angsuran pokok pinjaman + jasa/bunga belum dan/atau sudah mencapai \u00BD (setengah) dari perjanjian, bisa mengajukan permohonan permintaan daftar pinjaman dengan syarat:", fBody)
            ), fBody, 2.5f);

            // Sub-clauses 5.a - 5.d
            PdfPTable sub5 = new PdfPTable(new float[]{0.45f, 9.55f});
            sub5.setWidthPercentage(100);
            addLoanFormClauseRow(sub5, "a.", phrase(new Chunk("Mengutamakan lebih dulu, bagi anggota yang belum pernah meminjam", fBody)), fBody, 1.5f);
            addLoanFormClauseRow(sub5, "b.", phrase(new Chunk("Mendahulukan bagi anggota-anggota, yang sudah lunas pinjamannya.", fBody)), fBody, 1.5f);
            addLoanFormClauseRow(sub5, "c.", phrase(new Chunk("Ada uang tunai pada saldo kas dan atau bisa diambilkan dari cadangan rekening koperasi pada bank BRI", fBody)), fBody, 1.5f);
            addLoanFormClauseRow(sub5, "d.", phrase(new Chunk("Pengurus menganalisa kelayakan pemberian pinjaman berdasarkan rekam jejak / track record baru bisa dicairkan oleh bendahara Koperasi Dana Hidup Sejahtera.", fBody)), fBody, 1.5f);
            addLoanFormNestedTableRow(sec2P1, sub5, 6.5f);

            addLoanFormClauseRow(sec2P1, "6.", phrase(
                    new Chunk("Pinjaman ", fBody),
                    new Chunk("'tidak pakai jaminan'", fBodyBold),
                    new Chunk(" dengan bunga/jasa 1,5% per bulan dari jumlah Rp.1.000.000,- s/d Rp.10.000.000,- diangsur selama 10 X, 16 X, 20 X, 25 X, atau 36 X.", fBody)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec2P1, "7.", phrase(
                    new Chunk("Pinjaman ", fBody),
                    new Chunk("'Harus Pakai Jaminan'", fBodyBold),
                    new Chunk(" dengan bunga/jasa 1,5% per bulan dari jumlah Rp.10.100.000,- s/d Rp.200.000.000,- diangsur selama 10 X, 16 X, 20 X, 25 X, 36 X, 40 X.", fBody)
            ), fBody, 4f);

            doc.add(sec2P1);

            // ==================== PAGE 2 ====================
            doc.newPage();

            PdfPTable sec2P2 = new PdfPTable(new float[]{0.55f, 9.45f});
            sec2P2.setWidthPercentage(94);
            sec2P2.setHorizontalAlignment(Element.ALIGN_CENTER);
            sec2P2.setSpacingBefore(6f);

            addLoanFormClauseRow(sec2P2, "8.", phrase(
                    new Chunk("Pinjaman sementara ", fBody),
                    new Chunk("\"Tetap Pakai Jaminan, Tanpa Ada Potongan Lain-lain.\"", fBodyBold),
                    new Chunk(" Dengan perincian di bawah ini:", fBody)
            ), fBody, 2.5f);

            PdfPTable sub8 = new PdfPTable(new float[]{0.45f, 9.55f});
            sub8.setWidthPercentage(100);
            addLoanFormClauseRow(sub8, "a.", phrase(new Chunk("Pinjaman jangka waktu 1 (satu) bulan dikenakan jasa / bunga 3%", fBody)), fBody, 1.5f);
            addLoanFormClauseRow(sub8, "b.", phrase(new Chunk("Pinjaman jangka waktu 2 (dua) bulan dikenakan jasa / bunga 6%", fBody)), fBody, 1.5f);
            addLoanFormClauseRow(sub8, "c.", phrase(new Chunk("Pinjaman jangka waktu 3 (tiga) bulan dikenakan jasa / bunga 9%", fBody)), fBody, 4.5f);
            addLoanFormNestedTableRow(sec2P2, sub8, 3.0f);

            addLoanFormClauseRow(sec2P2, "", phrase(
                    new Chunk("Dari jumlah Rp.10.000.000,- s/d Rp.50.000.000,- dan terbayar lunas pokok pinjaman + jasa/bunga sesuai perjanjian pinjaman poin huruf a, b, dan c.", fBody)
            ), fBody, 7.5f);

            addLoanFormClauseRow(sec2P2, "9.", phrase(
                    new Chunk("Pembayaran angsuran pokok pinjaman + jasa/bunga + simpanan wajib dan asuransi perlindungan jiwa anggota koperasi (APJAK) dari tanggal 1 (satu) dan paling lambat tanggal 31 (tiga puluh satu) setiap bulan dan seterusnya kepada bendahara Koperasi Dana Hidup Sejahtera disetor oleh anggota koperasi masing-masing dan atau bisa juga dititipkan kepada pengurus Koperasi Dana Hidup Sejahtera.", fBody)
            ), fBody, 10f);

            doc.add(sec2P2);

            // Section III Heading + Clauses 1–6
            addLoanFormSectionHeading(doc, "III.", "Sanksi Bagi Anggota Koperasi Yang Tidak Membayar Pinjaman dan Kewajiban lainnya", fSec, fSec, 6f);

            PdfPTable sec3 = new PdfPTable(new float[]{0.55f, 9.45f});
            sec3.setWidthPercentage(94);
            sec3.setHorizontalAlignment(Element.ALIGN_CENTER);

            addLoanFormClauseRow(sec3, "1.", phrase(
                    new Chunk("Bagi anggota koperasi yang ada tunggakan 1 (satu) bulan akan ditagih oleh pengurus atau juru tagih ke rumah dan yang bersangkutan membayar dan diberikan buktinya.", fBody)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec3, "2.", phrase(
                    new Chunk("Bagi anggota koperasi yang tunggakannya 2 (dua) s/d 4 (empat) bulan akan diberikan 'Surat Pemberitahuan Pengakuan Utang' (SPPU) ke 1 (satu) segera dibayar.", fBody)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec3, "3.", phrase(
                    new Chunk("Bagi anggota koperasi yang tunggakannya 5 (lima) s/d 7 (tujuh) bulan akan diberikan 'Surat Peringatan Pengakuan Utang' (SPPU) ke 2 (dua) secepatnya dibayar.", fBody)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec3, "4.", phrase(
                    new Chunk("Bagi anggota koperasi yang tunggakannya 8 (delapan) s/d 10 (sepuluh) bulan akan diberikan 'Surat Teguran Pengakuan Utang' (STPU) ke 3 (tiga) hari ini dibayar.", fBody)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec3, "5.", phrase(
                    new Chunk("Bagi anggota koperasi yang tunggakannya 11 (sebelas) s/d 12 (dua belas) bulan akan diberikan Surat Paksa Pengakuan Utang (SPPU) ke 4 (empat) tetap menjadi anggota koperasi atau keluar dari anggota Koperasi Dana Hidup Sejahtera dengan batas waktu 7 (tujuh) hari.", fBody)
            ), fBody, 6.5f);

            addLoanFormClauseRow(sec3, "6.", phrase(
                    new Chunk("Bagi anggota koperasi yang sudah menerima Surat Paksa dengan batas waktu 7 (tujuh) hari belum juga membayar tunggakannya s/d 12 (dua belas) bulan 7 hari dikeluarkan dari anggota Koperasi Dana Hidup Sejahtera ", fBody),
                    new Chunk("'setelah melunasi utang-utangnya'", fBodyBold),
                    new Chunk(" dengan kompensasi dari sahamnya, jika masih kurang ditambah lagi oleh yang bersangkutan, dan jika jumlah sahamnya melebihi utangnya, sisanya akan dikembalikan.", fBody)
            ), fBody, 9f);

            doc.add(sec3);

            Paragraph closing = new Paragraph(
                    "Demikian sanksi bagi anggota Koperasi Dana Hidup Sejahtera agar mengerti hak dan kewajibannya bagi anggota koperasi lainnya.",
                    fBody
            );
            closing.setLeading(12.5f);
            closing.setIndentationLeft(16f);
            closing.setIndentationRight(12f);
            closing.setSpacingAfter(18f);
            doc.add(closing);

            // 2x2 Signature Block
            String dateBlank = ".......................................";
            String amtBlank = ".................................";
            String sigDate = data.prefillApprovalBlanks() && data.tanggalPermohonan() != null
                    ? formatTanggalIndonesia(data.tanggalPermohonan())
                    : dateBlank;
            String sigAmt = data.prefillApprovalBlanks() && jumlah.isPositive()
                    ? jumlah.formatPlain() + ",-"
                    : amtBlank;

            PdfPTable sigTbl = new PdfPTable(new float[]{6.0f, 4.0f});
            sigTbl.setWidthPercentage(94);
            sigTbl.setHorizontalAlignment(Element.ALIGN_CENTER);

            // Row 1 Left: Sekretaris
            PdfPCell sLeft1 = new PdfPCell();
            sLeft1.setBorder(Rectangle.NO_BORDER);
            sLeft1.setPadding(0f);
            sLeft1.setPaddingRight(10f);
            sLeft1.setPaddingBottom(16f);
            Paragraph sl1a = new Paragraph(kotaTtd + ", " + sigDate, fBody);
            sl1a.setLeading(12.5f);
            Paragraph sl1b = new Paragraph("Diberikan Pinjaman", fBody);
            sl1b.setLeading(12.5f);
            Paragraph sl1c = new Paragraph("Oleh Sekretaris Koperasi Dana Hidup Sejahtera Rp. " + sigAmt, fBody);
            sl1c.setLeading(12.5f);
            sl1c.setSpacingAfter(34f);
            Paragraph sl1n = new Paragraph(namaSekretaris, fSigName);
            sl1n.setIndentationLeft(30f);
            sLeft1.addElement(sl1a);
            sLeft1.addElement(sl1b);
            sLeft1.addElement(sl1c);
            sLeft1.addElement(sl1n);
            sigTbl.addCell(sLeft1);

            // Row 1 Right: Pemohon
            PdfPCell sRight1 = new PdfPCell();
            sRight1.setBorder(Rectangle.NO_BORDER);
            sRight1.setPadding(0f);
            sRight1.setPaddingTop(12f);
            sRight1.setPaddingBottom(16f);
            Paragraph sr1a = new Paragraph("Pemohon", fBody);
            sr1a.setAlignment(Element.ALIGN_CENTER);
            sr1a.setLeading(12.5f);
            sr1a.setSpacingAfter(46f);
            Paragraph sr1d = new Paragraph("..........................................", fBody);
            sr1d.setAlignment(Element.ALIGN_CENTER);
            sr1d.setLeading(10f);
            sRight1.addElement(sr1a);
            sRight1.addElement(sr1d);
            if (data.prefillApprovalBlanks() && !namaPemohon.isBlank()) {
                Paragraph sr1n = new Paragraph(namaPemohon, fSigName);
                sr1n.setAlignment(Element.ALIGN_CENTER);
                sr1n.setLeading(11.5f);
                sRight1.addElement(sr1n);
            }
            sigTbl.addCell(sRight1);

            // Row 2 Left: Ketua
            PdfPCell sLeft2 = new PdfPCell();
            sLeft2.setBorder(Rectangle.NO_BORDER);
            sLeft2.setPadding(0f);
            sLeft2.setPaddingRight(10f);
            sLeft2.setPaddingTop(6f);
            Paragraph sl2a = new Paragraph(kotaTtd + ", " + sigDate, fBody);
            sl2a.setLeading(12.5f);
            Paragraph sl2b = new Paragraph("Disetujui Pinjaman oleh", fBody);
            sl2b.setLeading(12.5f);
            Paragraph sl2c = new Paragraph("Ketua Koperasi Dana Hidup Sejahtera Rp. " + sigAmt, fBody);
            sl2c.setLeading(12.5f);
            sl2c.setSpacingAfter(34f);
            Paragraph sl2n = new Paragraph(namaKetua, fSigName);
            sl2n.setIndentationLeft(30f);
            sLeft2.addElement(sl2a);
            sLeft2.addElement(sl2b);
            sLeft2.addElement(sl2c);
            sLeft2.addElement(sl2n);
            sigTbl.addCell(sLeft2);

            // Row 2 Right: Mengetahui
            PdfPCell sRight2 = new PdfPCell();
            sRight2.setBorder(Rectangle.NO_BORDER);
            sRight2.setPadding(0f);
            sRight2.setPaddingTop(18f);
            Paragraph sr2a = new Paragraph("Mengetahui", fBody);
            sr2a.setAlignment(Element.ALIGN_CENTER);
            sr2a.setLeading(12.5f);
            Paragraph sr2b = new Paragraph("Suami / Istri / Anak", fBody);
            sr2b.setAlignment(Element.ALIGN_CENTER);
            sr2b.setLeading(12.5f);
            sr2b.setSpacingAfter(44f);
            Paragraph sr2d = new Paragraph("..........................................", fBody);
            sr2d.setAlignment(Element.ALIGN_CENTER);
            sr2d.setLeading(10f);
            sRight2.addElement(sr2a);
            sRight2.addElement(sr2b);
            sRight2.addElement(sr2d);
            sigTbl.addCell(sRight2);

            doc.add(sigTbl);

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF Formulir Permohonan Pinjaman: " + e.getMessage());
        }
    }

    private void addLoanFormSectionHeading(Document doc, String roman, String title, Font fRoman, Font fTitle, float spacingAfter) throws Exception {
        PdfPTable t = new PdfPTable(new float[]{0.65f, 9.35f});
        t.setWidthPercentage(100);
        t.setSpacingAfter(spacingAfter);

        PdfPCell c1 = new PdfPCell(new Phrase(roman, fRoman));
        c1.setBorder(Rectangle.NO_BORDER);
        c1.setPadding(0f);
        t.addCell(c1);

        PdfPCell c2 = new PdfPCell(new Phrase(title, fTitle));
        c2.setBorder(Rectangle.NO_BORDER);
        c2.setPadding(0f);
        t.addCell(c2);

        doc.add(t);
    }

    private void addLoanFormFieldRow(PdfPTable tbl, String num, String label, String value, Font font) {
        PdfPCell cNum = new PdfPCell(new Phrase(num, font));
        cNum.setBorder(Rectangle.NO_BORDER);
        cNum.setPadding(1.5f);
        cNum.setVerticalAlignment(Element.ALIGN_TOP);
        tbl.addCell(cNum);

        PdfPCell cLbl = new PdfPCell(new Phrase(label, font));
        cLbl.setBorder(Rectangle.NO_BORDER);
        cLbl.setPadding(1.5f);
        cLbl.setVerticalAlignment(Element.ALIGN_TOP);
        tbl.addCell(cLbl);

        PdfPCell cCol = new PdfPCell(new Phrase(":", font));
        cCol.setBorder(Rectangle.NO_BORDER);
        cCol.setPadding(1.5f);
        cCol.setHorizontalAlignment(Element.ALIGN_CENTER);
        cCol.setVerticalAlignment(Element.ALIGN_TOP);
        tbl.addCell(cCol);

        Paragraph pVal = new Paragraph(value == null ? "" : value.trim(), font);
        pVal.setLeading(12.2f);

        PdfPCell cVal = new PdfPCell();
        cVal.setBorder(Rectangle.NO_BORDER);
        cVal.setPadding(1.5f);
        cVal.setPaddingLeft(3f);
        cVal.setVerticalAlignment(Element.ALIGN_TOP);
        cVal.addElement(pVal);
        tbl.addCell(cVal);
    }

    private void addLoanFormClauseRow(PdfPTable tbl, String num, Phrase content, Font numFont, float padBottom) {
        PdfPCell cNum = new PdfPCell(new Phrase(num, numFont));
        cNum.setBorder(Rectangle.NO_BORDER);
        cNum.setPadding(0f);
        cNum.setPaddingBottom(padBottom);
        cNum.setVerticalAlignment(Element.ALIGN_TOP);
        tbl.addCell(cNum);

        Paragraph p = new Paragraph(content);
        p.setLeading(12.5f);
        p.setAlignment(Element.ALIGN_JUSTIFIED);

        PdfPCell cTxt = new PdfPCell();
        cTxt.setBorder(Rectangle.NO_BORDER);
        cTxt.setPadding(0f);
        cTxt.setPaddingBottom(padBottom);
        cTxt.setVerticalAlignment(Element.ALIGN_TOP);
        cTxt.addElement(p);
        tbl.addCell(cTxt);
    }

    private void addLoanFormNestedTableRow(PdfPTable parent, PdfPTable nested, float padBottom) {
        PdfPCell empty = new PdfPCell(new Phrase(""));
        empty.setBorder(Rectangle.NO_BORDER);
        empty.setPadding(0f);
        parent.addCell(empty);

        PdfPCell nestCell = new PdfPCell(nested);
        nestCell.setBorder(Rectangle.NO_BORDER);
        nestCell.setPadding(0f);
        nestCell.setPaddingBottom(padBottom);
        parent.addCell(nestCell);
    }

    private static Phrase phrase(Chunk... chunks) {
        Phrase p = new Phrase();
        for (Chunk c : chunks) {
            p.add(c);
        }
        return p;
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
        float heightPt = 560f;   // fits full 11-item MODEL: KM slip + stamped signature cleanly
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
                    String tn = data.tenorBulan() == null ? "-" : data.tenorBulan() + " bulan";
                    addThermalMeta(meta, "Realisasi / Jangka waktu", tr + " / " + tn, fSmall, fSmall);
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
                sigRole.setSpacingBefore(10);
                doc.add(sigRole);

                byte[] kmSigPng = ReceiptSignatureStampHelper.getKmSigStampPdfPng();
                if (kmSigPng.length > 0) {
                    Image sigImg = Image.getInstance(kmSigPng);
                    sigImg.scaleToFit(96f, 42f);
                    sigImg.setAlignment(Element.ALIGN_CENTER);
                    sigImg.setSpacingBefore(2f);
                    doc.add(sigImg);
                }

                String bendahara = (data.namaBendahara() == null || data.namaBendahara().isBlank())
                        ? ThermalPrinterConfig.DEFAULT_BENDAHARA : data.namaBendahara().trim();
                Paragraph sigName = new Paragraph(bendahara, fSmallBold);
                sigName.setAlignment(Element.ALIGN_CENTER);
                sigName.setSpacingBefore(kmSigPng.length > 0 ? 2f : 26f);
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

    public byte[] exportThermalDisbursement80mm(ThermalDisbursementReceiptData data, int copies) {
        int safeCopies = Math.max(1, Math.min(5, copies));
        float widthPt = 226.77f; // 80mm
        float heightPt = 610f;   // fits full MODEL: KK blanko + stamped signatures cleanly
        final Font fOrg = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.6f, Color.BLACK);
        final Font fAddr = FontFactory.getFont(FontFactory.HELVETICA, 6.2f, Color.BLACK);
        final Font fTitle = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.6f, Color.BLACK);
        final Font fSmall = FontFactory.getFont(FontFactory.HELVETICA, 6.6f, Color.BLACK);
        final Font fSmallBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.6f, Color.BLACK);
        final Font fTotal = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.8f, Color.BLACK);
        final Font fNote = FontFactory.getFont(FontFactory.HELVETICA, 5.9f, Color.BLACK);
        final DateTimeFormatter dDash = DateTimeFormatter.ofPattern("dd-MM-yyyy");

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(new Rectangle(widthPt, heightPt), 10f, 10f, 10f, 10f);
            PdfWriter.getInstance(doc, out);
            doc.open();

            String noSurat = safeStr(data.noSurat()).isBlank()
                    ? ThermalDisbursementReceiptData.formatDefaultNoSurat(data.noPk(), data.tglPembayaran())
                    : data.noSurat().trim();
            Money pokok = data.pokokPinjaman() == null ? Money.ZERO : data.pokokPinjaman();
            Money angsPokok = data.angsuranPokok() == null ? Money.ZERO : data.angsuranPokok();
            Money bunga = data.bungaBulanan() == null ? Money.ZERO : data.bungaBulanan();
            String bulanAcuan = safeStr(data.mulaiDiangsurBulan()).isBlank()
                    ? (data.pinjamanSementara()
                            ? ThermalDisbursementReceiptData.formatJatuhTempoBulan(data.tglPembayaran(), data.tenorBulan())
                            : ThermalDisbursementReceiptData.formatMulaiDiangsurBulan(data.tglPembayaran()))
                    : data.mulaiDiangsurBulan().trim();
            String pctStr = ThermalDisbursementReceiptData.formatPercentPlain(data.bungaPersen());
            String kota = safeStr(data.kotaTtd()).isBlank() ? "Sumbawa Besar" : data.kotaTtd().trim();
            String ketua = safeStr(data.namaKetua()).isBlank()
                    ? ThermalPrinterConfig.DEFAULT_KETUA : data.namaKetua().trim();
            String bendahara = safeStr(data.namaBendahara()).isBlank()
                    ? ThermalPrinterConfig.DEFAULT_BENDAHARA : data.namaBendahara().trim();
            String penerima = data.noAnggota() > 0
                    ? String.format("#%03d %s", data.noAnggota(), safeStr(data.namaAnggota()))
                    : safeStr(data.namaAnggota());
            byte[] kkSigPng = ReceiptSignatureStampHelper.getKkSigStampPdfPng();

            for (int copy = 1; copy <= safeCopies; copy++) {
                if (copy > 1) doc.newPage();

                // Authentic old blanko letterhead — NO top logo
                Paragraph org = new Paragraph("KOPERASI DHARMA SENTANA\nBANJAR SUKA DUKA", fOrg);
                org.setAlignment(Element.ALIGN_CENTER);
                org.setLeading(9.2f);
                doc.add(org);

                Paragraph addr = new Paragraph("RT.17/RW.05 Kel. Seketeng SUMBAWA BESAR", fAddr);
                addr.setAlignment(Element.ALIGN_CENTER);
                addr.setSpacingAfter(2f);
                doc.add(addr);

                Paragraph div1 = new Paragraph("=".repeat(46), fAddr);
                div1.setAlignment(Element.ALIGN_CENTER);
                doc.add(div1);

                Paragraph title = new Paragraph("BUKTI PENGELUARAN UANG KAS", fTitle);
                title.setAlignment(Element.ALIGN_CENTER);
                title.setSpacingBefore(2f);
                doc.add(title);

                Paragraph model = new Paragraph("MODEL : KK  •  NO. " + noSurat, fSmallBold);
                model.setAlignment(Element.ALIGN_CENTER);
                model.setSpacingAfter(3f);
                doc.add(model);

                PdfPTable meta = new PdfPTable(new float[]{4.3f, 5.7f});
                meta.setWidthPercentage(100);
                addThermalMeta(meta, "Tanggal Pembayaran", data.tglPembayaran() == null ? "-" : data.tglPembayaran().format(dDash), fSmall, fSmall);
                addThermalMeta(meta, "Tanggal Pembukuan", data.tglPembukuan() == null ? "-" : data.tglPembukuan().format(dDash), fSmall, fSmall);
                if (data.noPk() != null && !data.noPk().isBlank()) {
                    addThermalMeta(meta, "No. PK", data.noPk().trim(), fSmall, fSmallBold);
                }
                doc.add(meta);

                Paragraph div2 = new Paragraph("-".repeat(52), fAddr);
                div2.setAlignment(Element.ALIGN_CENTER);
                div2.setSpacingBefore(2f);
                div2.setSpacingAfter(2f);
                doc.add(div2);

                if (data.pinjamanSementara()) {
                    addKkLine(doc, "1. Diberikan Pinjaman Sementara Kepada:", fSmall, 0f, 1f);
                    addKkLine(doc, "   " + penerima, fSmallBold, 0f, 2f);

                    PdfPTable amtTbl = new PdfPTable(new float[]{4.5f, 5.5f});
                    amtTbl.setWidthPercentage(100);
                    addThermalMeta(amtTbl, "2. Banyaknya Uang", "Rp. " + pokok.formatPlain(), fSmall, fSmallBold);
                    addThermalMeta(amtTbl, "   Terbilang", data.terbilang(), fSmall, fSmall);
                    doc.add(amtTbl);

                    addKkLine(doc, "3. Untuk Pembayaran :", fSmall, 2f, 0.5f);
                    addKkLine(doc, "   Atas pinjaman uang dan atau membeli barang selama : " + data.tenorBulan() + " bulan", fSmall, 0f, 2f);
                    addKkLine(doc, "4. Terhitung dibayar lunas pokok pinjaman + bunga / jasa pinjaman pada bulan : " + bulanAcuan, fSmall, 0f, 2f);
                    addKkLine(doc, "5. Pokok pinjaman sementara ditambah bunganya tiap bulan " + pctStr + "% :", fSmall, 0f, 0.5f);
                    PdfPTable p5 = new PdfPTable(new float[]{5.8f, 4.2f});
                    p5.setWidthPercentage(100);
                    addThermalPair(p5, "   Pokok Pinjaman", "Rp. " + pokok.formatPlain(), fSmall, fSmallBold);
                    addThermalPair(p5, "   Bunga/Jasa (" + pctStr + "% x " + Math.max(1, data.tenorBulan()) + " bln)",
                            "Rp. " + data.totalBungaSementara().formatPlain(), fSmall, fSmallBold);
                    doc.add(p5);
                } else {
                    addKkLine(doc, "1. Diberikan Pinjaman Uang/Membeli Barang Kepada:", fSmall, 0f, 1f);
                    addKkLine(doc, "   " + penerima, fSmallBold, 0f, 2f);

                    PdfPTable amtTbl = new PdfPTable(new float[]{4.5f, 5.5f});
                    amtTbl.setWidthPercentage(100);
                    addThermalMeta(amtTbl, "2. Banyaknya Uang", "Rp. " + pokok.formatPlain(), fSmall, fSmallBold);
                    addThermalMeta(amtTbl, "   Terbilang", data.terbilang(), fSmall, fSmall);
                    doc.add(amtTbl);

                    addKkLine(doc, "3. Untuk Pembayaran :", fSmall, 2f, 0.5f);
                    addKkLine(doc, "   Atas pinjaman uang dan atau membeli barang selama : " + data.tenorBulan() + " bulan", fSmall, 0f, 2f);
                    addKkLine(doc, "4. Terhitung mulai diangsur Pokok Pinjaman + Bunga/Jasa Pinjaman Bulan : " + bulanAcuan, fSmall, 0f, 2f);
                    addKkLine(doc, "5. Pokok Pinjaman Uang Rp. " + pokok.formatPlain() + " dibagi " + data.tenorBulan() + " bulan,", fSmall, 0f, 0.5f);
                    PdfPTable p5 = new PdfPTable(new float[]{5.8f, 4.2f});
                    p5.setWidthPercentage(100);
                    addThermalPair(p5, "   Angsuran Pokok", "Rp. " + angsPokok.formatPlain(), fSmall, fSmallBold);
                    doc.add(p5);

                    addKkLine(doc, "6. Pokok Pinjaman Uang Rp. " + pokok.formatPlain() + " dikali " + pctStr + " per %,", fSmall, 2f, 0.5f);
                    PdfPTable p6 = new PdfPTable(new float[]{5.8f, 4.2f});
                    p6.setWidthPercentage(100);
                    addThermalPair(p6, "   Bunga/Jasa", "Rp. " + bunga.formatPlain(), fSmall, fSmallBold);
                    doc.add(p6);

                    Paragraph div3 = new Paragraph("-".repeat(52), fAddr);
                    div3.setAlignment(Element.ALIGN_CENTER);
                    div3.setSpacingBefore(2f);
                    div3.setSpacingAfter(2f);
                    doc.add(div3);

                    addKkLine(doc, "7. Jumlah yang harus dibayar setiap bulan sampai lunas :", fSmall, 0f, 2f);
                }

                Paragraph div4 = new Paragraph("=".repeat(46), fAddr);
                div4.setAlignment(Element.ALIGN_CENTER);
                div4.setSpacingAfter(2f);
                doc.add(div4);

                PdfPTable tot = new PdfPTable(new float[]{5.0f, 5.0f});
                tot.setWidthPercentage(100);
                if (data.pinjamanSementara()) {
                    addThermalPair(tot, "TOTAL", "Rp. " + data.totalPelunasanSementara().formatPlain(), fTotal, fTotal);
                } else {
                    addThermalPair(tot, "TOTAL / BULAN", "Rp. " + data.totalAngsuranBulanan().formatPlain(), fTotal, fTotal);
                }
                doc.add(tot);

                Paragraph div5 = new Paragraph("=".repeat(46), fAddr);
                div5.setAlignment(Element.ALIGN_CENTER);
                div5.setSpacingBefore(2f);
                div5.setSpacingAfter(4f);
                doc.add(div5);

                Paragraph cityDate = new Paragraph(
                        kota + ", " + ThermalDisbursementReceiptData.formatIndonesianDate(data.tglPembayaran()), fSmall
                );
                cityDate.setAlignment(Element.ALIGN_RIGHT);
                cityDate.setSpacingAfter(3f);
                doc.add(cityDate);

                PdfPTable sigRoles = new PdfPTable(new float[]{1f, 1f});
                sigRoles.setWidthPercentage(100);
                addKkSigCell(sigRoles, "Ketua,", fSmall);
                addKkSigCell(sigRoles, "Bendahara,", fSmall);
                doc.add(sigRoles);

                if (kkSigPng.length > 0) {
                    Image sigImg = Image.getInstance(kkSigPng);
                    sigImg.scaleToFit(196f, 54f);
                    sigImg.setAlignment(Element.ALIGN_CENTER);
                    sigImg.setSpacingBefore(1f);
                    sigImg.setSpacingAfter(1f);
                    doc.add(sigImg);
                } else {
                    Paragraph gap = new Paragraph(" ", fSmall);
                    gap.setSpacingAfter(26f);
                    doc.add(gap);
                }

                PdfPTable sigNames = new PdfPTable(new float[]{1f, 1f});
                sigNames.setWidthPercentage(100);
                addKkSigCell(sigNames, ketua, fSmallBold);
                addKkSigCell(sigNames, bendahara, fSmallBold);
                doc.add(sigNames);

                Paragraph penRole = new Paragraph("Penerima,", fSmall);
                penRole.setAlignment(Element.ALIGN_CENTER);
                penRole.setSpacingBefore(6f);
                doc.add(penRole);

                Paragraph penName = new Paragraph(safeStr(data.namaAnggota()).isBlank() ? "-" : data.namaAnggota().trim(), fSmallBold);
                penName.setAlignment(Element.ALIGN_CENTER);
                penName.setSpacingBefore(22f);
                doc.add(penName);

                Paragraph div6 = new Paragraph("-".repeat(52), fAddr);
                div6.setAlignment(Element.ALIGN_CENTER);
                div6.setSpacingBefore(5f);
                div6.setSpacingAfter(2f);
                doc.add(div6);

                Paragraph notes = new Paragraph(
                        "CATATAN :\n"
                                + "- Lembar 1 Penerima\n"
                                + "- Lembar 2 Bendahara\n"
                                + "- Lembar 3 Sekretaris\n"
                                + "- Lembar 4 Badan Pengawas\n"
                                + "- Lembar 5 Ketua Koperasi",
                        fNote
                );
                notes.setLeading(7.2f);
                doc.add(notes);

                Paragraph copyLbl = new Paragraph("[" + EscPosReceiptFormatter.kkCopyLabel(copy) + "]", fSmallBold);
                copyLbl.setAlignment(Element.ALIGN_CENTER);
                copyLbl.setSpacingBefore(5f);
                doc.add(copyLbl);
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF struk MODEL: KK 80mm: " + e.getMessage());
        }
    }

    private void addKkLine(Document doc, String text, Font font, float before, float after) throws Exception {
        Paragraph p = new Paragraph(text, font);
        p.setLeading(8.0f);
        p.setSpacingBefore(before);
        p.setSpacingAfter(after);
        doc.add(p);
    }

    private void addKkSigCell(PdfPTable tbl, String text, Font font) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setPadding(1f);
        tbl.addCell(c);
    }

    public byte[] exportMemberExitInvoice(MemberExitInvoiceData data) {
        final Font fKopBold = FontFactory.getFont(FontFactory.TIMES_BOLD, 11.2f, Color.BLACK);
        final Font fKop = FontFactory.getFont(FontFactory.TIMES_ROMAN, 8.8f, Color.BLACK);
        final Font fKopUnd = FontFactory.getFont(FontFactory.TIMES_ROMAN, 8.8f, Font.UNDERLINE, Color.BLACK);
        final Font fTitle = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12.0f, NAVY);
        final Font fSub = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.8f, Color.BLACK);
        final Font fSec = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.4f, NAVY);
        final Font fBody = FontFactory.getFont(FontFactory.HELVETICA, 8.8f, Color.BLACK);
        final Font fBodyBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.8f, Color.BLACK);
        final Font fTh = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.2f, Color.WHITE);
        final Font fNetLbl = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.8f, Color.BLACK);
        final Font fNetVal = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11.2f, Color.BLACK);
        final Font fSigName = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.8f, Font.UNDERLINE, Color.BLACK);
        final DateTimeFormatter dFmt = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.forLanguageTag("id-ID"));
        final DateTimeFormatter dDash = DateTimeFormatter.ofPattern("dd-MM-yyyy");

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 38f, 38f, 28f, 34f);
            PdfWriter.getInstance(doc, out).setPageEvent(new FooterPageEvent());
            doc.open();

            // 1. Boxed Letterhead + Logo
            PdfPTable kop = new PdfPTable(new float[]{1.8f, 8.2f});
            kop.setWidthPercentage(100);
            kop.setSpacingAfter(10f);
            PdfPCell logoCell = new PdfPCell();
            logoCell.setBorder(Rectangle.NO_BORDER);
            logoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            try (InputStream in = PdfReportWriter.class.getResourceAsStream("/META-INF/resources/images/koperasi-dhs-logo.png")) {
                if (in != null) {
                    Image img = Image.getInstance(in.readAllBytes());
                    img.scaleToFit(56f, 56f);
                    img.setAlignment(Element.ALIGN_CENTER);
                    logoCell.addElement(img);
                }
            }
            kop.addCell(logoCell);

            PdfPCell infoBox = new PdfPCell();
            infoBox.setBorder(Rectangle.BOX);
            infoBox.setBorderWidth(0.9f);
            infoBox.setBorderColor(Color.BLACK);
            infoBox.setPadding(6f);
            infoBox.setPaddingLeft(10f);
            infoBox.addElement(new Paragraph("Koperasi Simpan Pinjam Dana Hidup Sejahtera", fKopBold));
            infoBox.addElement(new Paragraph("Jalan Yos Sudarso No.25 RT/RW.17/05", fKop));
            infoBox.addElement(new Paragraph("Kel. Seketeng Balai Banjar Suka Duka Sumbawa", fKopUnd));
            infoBox.addElement(new Paragraph("Badan Hukum No. AHU-0017042.AH.01.29,01-04-2022  •  NPWP Badan No. 63.931.8-913-000", fKop));
            kop.addCell(infoBox);
            doc.add(kop);

            // 2. Title & Voucher Metadata
            Paragraph title = new Paragraph("BUKTI PENYELESAIAN & PENGUNDURAN DIRI ANGGOTA", fTitle);
            title.setAlignment(Element.ALIGN_CENTER);
            title.setSpacingAfter(2f);
            doc.add(title);

            String bkk = safeStr(data.bkkVoucherNo()).isBlank() ? "-" : data.bkkVoucherNo();
            String bkmPart = safeStr(data.bkmVoucherNo()).isBlank() ? "" : "   |   No. BKM Pelunasan: " + data.bkmVoucherNo();
            Paragraph refLine = new Paragraph("No. BKK: " + bkk + bkmPart, fSub);
            refLine.setAlignment(Element.ALIGN_CENTER);
            refLine.setSpacingAfter(10f);
            doc.add(refLine);

            // 3. Member Info Box
            PdfPTable mTable = new PdfPTable(new float[]{2.4f, 4.1f, 2.2f, 3.3f});
            mTable.setWidthPercentage(100);
            mTable.setSpacingAfter(10f);
            addInfoPair(mTable, "No. Anggota", String.format("#%03d", data.noAnggota()), fBody, fBodyBold);
            addInfoPair(mTable, "Tanggal Gabung", data.tglGabung() == null ? "-" : data.tglGabung().format(dDash), fBody, fBody);
            addInfoPair(mTable, "Nama Anggota", safeStr(data.nama()), fBody, fBodyBold);
            addInfoPair(mTable, "Tanggal Keluar", data.tglKeluar() == null ? "-" : data.tglKeluar().format(dDash), fBody, fBodyBold);
            addInfoPair(mTable, "No. HP", safeStr(data.noHp()).isBlank() ? "-" : data.noHp(), fBody, fBody);
            addInfoPair(mTable, "Metode Kas/Bank", safeStr(data.cashAccountLabel()).isBlank() ? "Kas Tunai" : data.cashAccountLabel(), fBody, fBody);
            addInfoPair(mTable, "Tempat Tinggal", safeStr(data.tempatTinggal()).isBlank() ? "-" : data.tempatTinggal(), fBody, fBody);
            addInfoPair(mTable, "Alasan Keluar", safeStr(data.alasan()).isBlank() ? "-" : data.alasan(), fBody, fBody);
            doc.add(mTable);

            // 4. Bagian A: Pengembalian Simpanan
            Paragraph secA = new Paragraph("A. RINCIAN PENGEMBALIAN SIMPANAN ANGGOTA", fSec);
            secA.setSpacingAfter(4f);
            doc.add(secA);
            PdfPTable tSav = new PdfPTable(new float[]{1.0f, 6.0f, 3.0f});
            tSav.setWidthPercentage(100);
            tSav.setHeaderRows(1);
            addHeaderRow(tSav, new String[]{"No", "Komponen Simpanan", "Jumlah (Rp)"},
                    new int[]{Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, fTh);
            int rowIdx = 0;
            addRow(tSav, new String[]{String.valueOf(++rowIdx), "Simpanan Pokok", data.simpananPokok().formatRupiah()},
                    new int[]{Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, fBody, rowIdx % 2 == 0);
            addRow(tSav, new String[]{String.valueOf(++rowIdx), "Simpanan Wajib", data.simpananWajib().formatRupiah()},
                    new int[]{Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, fBody, rowIdx % 2 == 0);
            addRow(tSav, new String[]{String.valueOf(++rowIdx), "Simpanan Wajib Khusus (SWK)", data.swk().formatRupiah()},
                    new int[]{Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, fBody, rowIdx % 2 == 0);
            addRow(tSav, new String[]{String.valueOf(++rowIdx), "Simpanan Sukarela", data.simpananSukarela().formatRupiah()},
                    new int[]{Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, fBody, rowIdx % 2 == 0);
            if (data.includeCrpjak()) {
                addRow(tSav, new String[]{String.valueOf(++rowIdx), "Asuransi Perlindungan Jiwa Anggota (APJAK / CRPJAK)", data.crpjakDauk().formatRupiah()},
                        new int[]{Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}, fBody, rowIdx % 2 == 0);
            }
            addTotalRow(tSav, "SUBTOTAL PENGEMBALIAN SIMPANAN (A)", data.totalSavingsRefunded().formatRupiah(), 2, fBodyBold);
            tSav.setSpacingAfter(10f);
            doc.add(tSav);

            // 5. Bagian B: Pelunasan Pinjaman Aktif (when applicable)
            if (data.totalLoanDue().isPositive() || !data.settledLoans().isEmpty()) {
                Paragraph secB = new Paragraph("B. RINCIAN PELUNASAN PINJAMAN AKTIF", fSec);
                secB.setSpacingAfter(4f);
                doc.add(secB);
                PdfPTable tLoan = new PdfPTable(new float[]{2.4f, 2.0f, 2.0f, 1.8f, 1.8f});
                tLoan.setWidthPercentage(100);
                tLoan.setHeaderRows(1);
                addHeaderRow(tLoan, new String[]{"No. PK", "Pokok Awal", "Sisa Pokok", "Bunga Pelunasan", "Subtotal (Rp)"},
                        new int[]{Element.ALIGN_LEFT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT}, fTh);
                int li = 0;
                for (SettledLoanLine l : data.settledLoans()) {
                    addRow(tLoan, new String[]{
                            l.noPk(),
                            l.pokokAwal().formatRupiah(),
                            l.sisaPokokDilunasi().formatRupiah(),
                            l.bungaPelunasan().formatRupiah(),
                            l.subtotal().formatRupiah()
                    }, new int[]{Element.ALIGN_LEFT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT}, fBody, (++li) % 2 == 0);
                }
                if (data.settledLoans().isEmpty()) {
                    addRow(tLoan, new String[]{
                            "-", "-",
                            data.totalLoanPrincipal().formatRupiah(),
                            data.totalLoanInterest().formatRupiah(),
                            data.totalLoanDue().formatRupiah()
                    }, new int[]{Element.ALIGN_LEFT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT}, fBody, false);
                }
                addTotalRow(tLoan, "SUBTOTAL PELUNASAN PINJAMAN (B)", data.totalLoanDue().formatRupiah(), 4, fBodyBold);
                tLoan.setSpacingAfter(10f);
                doc.add(tLoan);
            }

            // 6. Bagian C: Ringkasan Penyelesaian Akhir
            Paragraph secC = new Paragraph("C. RINGKASAN PENYELESAIAN AKHIR", fSec);
            secC.setSpacingAfter(4f);
            doc.add(secC);

            SettlementDirection dir = data.direction();
            Color boxBg = switch (dir) {
                case REFUND_TO_MEMBER -> new Color(236, 253, 245);
                case TOPUP_FROM_MEMBER -> new Color(255, 251, 235);
                case BREAK_EVEN -> new Color(241, 245, 249);
            };
            Color boxBorder = switch (dir) {
                case REFUND_TO_MEMBER -> new Color(16, 185, 129);
                case TOPUP_FROM_MEMBER -> new Color(245, 158, 11);
                case BREAK_EVEN -> new Color(148, 163, 184);
            };
            String finalLabel = switch (dir) {
                case REFUND_TO_MEMBER -> "DANA BERSIH DIBAYARKAN KOPERASI KE ANGGOTA (A - B)";
                case TOPUP_FROM_MEMBER -> "KEKURANGAN DIBAYAR ANGGOTA KE KOPERASI / TOP-UP (B - A)";
                case BREAK_EVEN -> "PENYELESAIAN AKHIR / IMPAS (A - B)";
            };

            PdfPTable sumBox = new PdfPTable(new float[]{6.8f, 3.2f});
            sumBox.setWidthPercentage(100);
            sumBox.setSpacingAfter(6f);
            PdfPCell sl1 = new PdfPCell(new Phrase("Total Pengembalian Simpanan (A)", fBody));
            sl1.setPadding(4.5f); sl1.setBorderColor(BORDER);
            PdfPCell sv1 = new PdfPCell(new Phrase(data.totalSavingsRefunded().formatRupiah(), fBodyBold));
            sv1.setPadding(4.5f); sv1.setHorizontalAlignment(Element.ALIGN_RIGHT); sv1.setBorderColor(BORDER);
            sumBox.addCell(sl1); sumBox.addCell(sv1);

            PdfPCell sl2 = new PdfPCell(new Phrase("Total Pelunasan Pinjaman + Bunga (B)", fBody));
            sl2.setPadding(4.5f); sl2.setBorderColor(BORDER);
            PdfPCell sv2 = new PdfPCell(new Phrase(data.totalLoanDue().formatRupiah(), fBodyBold));
            sv2.setPadding(4.5f); sv2.setHorizontalAlignment(Element.ALIGN_RIGHT); sv2.setBorderColor(BORDER);
            sumBox.addCell(sl2); sumBox.addCell(sv2);

            PdfPCell fnL = new PdfPCell(new Phrase(finalLabel, fNetLbl));
            fnL.setBackgroundColor(boxBg); fnL.setBorderColor(boxBorder); fnL.setBorderWidth(1.0f); fnL.setPadding(7f);
            PdfPCell fnV = new PdfPCell(new Phrase(data.netAbsoluteAmount().formatRupiah(), fNetVal));
            fnV.setBackgroundColor(boxBg); fnV.setBorderColor(boxBorder); fnV.setBorderWidth(1.0f); fnV.setPadding(7f);
            fnV.setHorizontalAlignment(Element.ALIGN_RIGHT);
            sumBox.addCell(fnL); sumBox.addCell(fnV);
            doc.add(sumBox);

            Paragraph terb = new Paragraph("Terbilang: " + data.terbilang(), fBodyBold);
            terb.setSpacingAfter(10f);
            doc.add(terb);

            Paragraph stmt = new Paragraph(
                    "Dengan ditandatanganinya bukti ini, hak dan kewajiban simpan pinjam antara anggota tersebut di atas dengan "
                            + "Koperasi Simpan Pinjam Dana Hidup Sejahtera (DHS) dinyatakan selesai sepenuhnya sejak tanggal pengunduran diri.",
                    fBody
            );
            stmt.setSpacingAfter(14f);
            doc.add(stmt);

            // 7. Signature Block (3 columns)
            LocalDate sigDate = data.tglKeluar() == null ? LocalDate.now() : data.tglKeluar();
            Paragraph cityDate = new Paragraph("Sumbawa Besar, " + sigDate.format(dFmt), fBody);
            cityDate.setAlignment(Element.ALIGN_RIGHT);
            cityDate.setSpacingAfter(8f);
            doc.add(cityDate);

            PdfPTable sig = new PdfPTable(new float[]{1f, 1f, 1f});
            sig.setWidthPercentage(100);
            String ketua = safeStr(data.namaKetua()).isBlank() ? "I Gede Suweca" : data.namaKetua().trim();
            String bendahara = safeStr(data.namaBendahara()).isBlank() ? "I Dewa Putu Ariyoga" : data.namaBendahara().trim();
            addExitSigCell(sig, "Ketua Koperasi DHS,", ketua, fBody, fSigName);
            addExitSigCell(sig, "Bendahara,", bendahara, fBody, fSigName);
            addExitSigCell(sig, "Anggota yang Keluar,", safeStr(data.nama()), fBody, fSigName);
            doc.add(sig);

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF Bukti Anggota Keluar: " + e.getMessage());
        }
    }

    public byte[] exportMemberExitThermal80mm(MemberExitInvoiceData data, int copies) {
        int safeCopies = Math.max(1, Math.min(3, copies));
        float widthPt = 226.77f;
        float heightPt = 540f;
        final Font fOrg = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.6f, Color.BLACK);
        final Font fAddr = FontFactory.getFont(FontFactory.HELVETICA, 6.2f, Color.BLACK);
        final Font fTitle = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.4f, Color.BLACK);
        final Font fSmall = FontFactory.getFont(FontFactory.HELVETICA, 6.7f, Color.BLACK);
        final Font fSmallBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.7f, Color.BLACK);
        final Font fTotal = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.8f, Color.BLACK);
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
                        img.scaleToFit(26, 26);
                        img.setAlignment(Element.ALIGN_CENTER);
                        doc.add(img);
                    }
                }
                Paragraph org = new Paragraph("KOPERASI SIMPAN PINJAM\nDANA HIDUP SEJAHTERA", fOrg);
                org.setAlignment(Element.ALIGN_CENTER);
                org.setLeading(9.0f);
                doc.add(org);

                Paragraph addr = new Paragraph("JL. YOS SUDARSO NO.25 RT/RW 17/05 SEKETENG\nBANJAR SUKA DUKA SUMBAWA", fAddr);
                addr.setAlignment(Element.ALIGN_CENTER);
                addr.setSpacingAfter(3);
                doc.add(addr);

                Paragraph div1 = new Paragraph("=".repeat(46), fAddr);
                div1.setAlignment(Element.ALIGN_CENTER);
                doc.add(div1);

                Paragraph title = new Paragraph("BUKTI ANGGOTA KELUAR", fTitle);
                title.setAlignment(Element.ALIGN_CENTER);
                title.setSpacingBefore(2);
                doc.add(title);

                String bkk = safeStr(data.bkkVoucherNo()).isBlank() ? "-" : data.bkkVoucherNo();
                String vText = "BKK: " + bkk + (safeStr(data.bkmVoucherNo()).isBlank() ? "" : "\nBKM: " + data.bkmVoucherNo());
                Paragraph model = new Paragraph(vText, fSmallBold);
                model.setAlignment(Element.ALIGN_CENTER);
                model.setSpacingAfter(3);
                doc.add(model);

                PdfPTable meta = new PdfPTable(new float[]{4.0f, 6.0f});
                meta.setWidthPercentage(100);
                addThermalMeta(meta, "No. / Nama", String.format("#%03d %s", data.noAnggota(), safeStr(data.nama())), fSmall, fSmallBold);
                addThermalMeta(meta, "Tgl Keluar", data.tglKeluar() == null ? "-" : data.tglKeluar().format(dDash), fSmall, fSmall);
                addThermalMeta(meta, "Metode", safeStr(data.cashAccountLabel()).isBlank() ? "Kas Tunai" : data.cashAccountLabel(), fSmall, fSmall);
                doc.add(meta);

                Paragraph div2 = new Paragraph("-".repeat(52), fAddr);
                div2.setAlignment(Element.ALIGN_CENTER);
                div2.setSpacingBefore(2);
                div2.setSpacingAfter(2);
                doc.add(div2);

                PdfPTable items = new PdfPTable(new float[]{6.4f, 3.6f});
                items.setWidthPercentage(100);
                addThermalPair(items, "A. PENGEMBALIAN SIMPANAN", "", fSmallBold, fSmallBold);
                addThermalMoneyRow(items, "Simpanan Pokok", data.simpananPokok(), "", false, fSmall);
                addThermalMoneyRow(items, "Simpanan Wajib", data.simpananWajib(), "", false, fSmall);
                addThermalMoneyRow(items, "SWK", data.swk(), "", false, fSmall);
                addThermalMoneyRow(items, "Simpanan Sukarela", data.simpananSukarela(), "", false, fSmall);
                if (data.includeCrpjak()) {
                    addThermalMoneyRow(items, "APJAK / CRPJAK", data.crpjakDauk(), "", false, fSmall);
                }
                addThermalPair(items, "Subtotal Simpanan", data.totalSavingsRefunded().formatPlain(), fSmallBold, fSmallBold);

                if (data.totalLoanDue().isPositive() || !data.settledLoans().isEmpty()) {
                    addThermalPair(items, "B. PELUNASAN PINJAMAN", "", fSmallBold, fSmallBold);
                    for (SettledLoanLine l : data.settledLoans()) {
                        addThermalPair(items, "PK " + l.noPk() + " (Pokok)", l.sisaPokokDilunasi().formatPlain(), fSmall, fSmall);
                        if (l.bungaPelunasan().isPositive()) {
                            addThermalPair(items, "  Bunga Pelunasan", l.bungaPelunasan().formatPlain(), fSmall, fSmall);
                        }
                    }
                    if (data.settledLoans().isEmpty()) {
                        addThermalPair(items, "Pokok Pinjaman", data.totalLoanPrincipal().formatPlain(), fSmall, fSmall);
                        if (data.totalLoanInterest().isPositive()) {
                            addThermalPair(items, "Bunga Pelunasan", data.totalLoanInterest().formatPlain(), fSmall, fSmall);
                        }
                    }
                    addThermalPair(items, "Subtotal Pinjaman", data.totalLoanDue().formatPlain(), fSmallBold, fSmallBold);
                }
                doc.add(items);

                Paragraph div3 = new Paragraph("=".repeat(46), fAddr);
                div3.setAlignment(Element.ALIGN_CENTER);
                div3.setSpacingBefore(3);
                div3.setSpacingAfter(2);
                doc.add(div3);

                String totLabel = switch (data.direction()) {
                    case REFUND_TO_MEMBER -> "DIBAYARKAN KE ANGGOTA";
                    case TOPUP_FROM_MEMBER -> "TOP-UP DARI ANGGOTA";
                    case BREAK_EVEN -> "PENYELESAIAN (IMPAS)";
                };
                PdfPTable tot = new PdfPTable(new float[]{5.5f, 4.5f});
                tot.setWidthPercentage(100);
                addThermalPair(tot, totLabel, data.netAbsoluteAmount().formatRupiah(), fTotal, fTotal);
                doc.add(tot);

                Paragraph terbLbl = new Paragraph("TERBILANG:", fSmallBold);
                terbLbl.setSpacingBefore(4);
                doc.add(terbLbl);
                doc.add(new Paragraph(data.terbilang(), fSmall));

                Paragraph sigRole = new Paragraph("Bendahara,", fSmall);
                sigRole.setAlignment(Element.ALIGN_CENTER);
                sigRole.setSpacingBefore(14);
                doc.add(sigRole);
                Paragraph sigName = new Paragraph(safeStr(data.namaBendahara()).isBlank() ? "I Dewa Putu Ariyoga" : data.namaBendahara(), fSmallBold);
                sigName.setAlignment(Element.ALIGN_CENTER);
                sigName.setSpacingBefore(24);
                doc.add(sigName);

                Paragraph copyLbl = new Paragraph("[" + EscPosReceiptFormatter.exitCopyLabel(copy) + "]", fSmallBold);
                copyLbl.setAlignment(Element.ALIGN_CENTER);
                copyLbl.setSpacingBefore(8);
                doc.add(copyLbl);
            }

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF struk keluar 80mm: " + e.getMessage());
        }
    }

    private void addInfoPair(PdfPTable t, String key, String val, Font kf, Font vf) {
        PdfPCell k = new PdfPCell(new Phrase(key, kf));
        k.setBackgroundColor(ZEBRA);
        k.setBorderColor(BORDER);
        k.setBorderWidth(0.4f);
        k.setPadding(4f);
        t.addCell(k);

        PdfPCell v = new PdfPCell(new Phrase(val == null ? "-" : val, vf));
        v.setBorderColor(BORDER);
        v.setBorderWidth(0.4f);
        v.setPadding(4f);
        t.addCell(v);
    }

    private void addExitSigCell(PdfPTable t, String role, String name, Font fRole, Font fName) {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setPaddingTop(4f);

        Paragraph pRole = new Paragraph(role, fRole);
        pRole.setAlignment(Element.ALIGN_CENTER);
        pRole.setSpacingAfter(46f);
        c.addElement(pRole);

        Paragraph pName = new Paragraph(name, fName);
        pName.setAlignment(Element.ALIGN_CENTER);
        c.addElement(pName);
        t.addCell(c);
    }

    public byte[] exportAuditTrail(
            int fiscalYear,
            String filterDesc,
            List<PeriodSnapshotSummary> snapshots,
            List<AuditLogEntry> logs
    ) {
        final String[] months = {
                "", "Januari", "Februari", "Maret", "April", "Mei", "Juni",
                "Juli", "Agustus", "September", "Oktober", "November", "Desember"
        };
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 28f, 28f, 28f, 34f);
            PdfWriter.getInstance(doc, out).setPageEvent(new FooterPageEvent());
            doc.open();

            Paragraph title = new Paragraph("KOPERASI SIMPAN PINJAM DANA HIDUP SEJAHTERA (DHS)", F_SUB);
            title.setAlignment(Element.ALIGN_CENTER);
            doc.add(title);
            Paragraph h = new Paragraph("AUDIT TRAIL & RIWAYAT KUNCI LAPORAN BULANAN — TA " + fiscalYear, F_TITLE);
            h.setAlignment(Element.ALIGN_CENTER);
            doc.add(h);
            Paragraph sub = new Paragraph(safeStr(filterDesc).isBlank() ? "Semua Data" : filterDesc, F_FOOTER);
            sub.setAlignment(Element.ALIGN_CENTER);
            sub.setSpacingAfter(10f);
            doc.add(sub);

            Paragraph s1 = new Paragraph("1. Riwayat Versi & Kunci Laporan Bulanan", F_SUB);
            s1.setSpacingAfter(4f);
            doc.add(s1);

            PdfPTable snapTbl = new PdfPTable(new float[]{1.2f, 0.8f, 1.5f, 1.5f, 2.2f, 2.8f, 1.2f, 1.8f});
            snapTbl.setWidthPercentage(100);
            snapTbl.setHeaderRows(1);
            addHeaderRow(snapTbl,
                    new String[]{"Bulan", "Versi", "Penerimaan", "Pengeluaran", "Delta vs Sebelumnya", "Alasan / Catatan", "Oleh", "Waktu"},
                    new int[]{Element.ALIGN_LEFT, Element.ALIGN_CENTER, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT},
                    F_TH);
            if (snapshots == null || snapshots.isEmpty()) {
                PdfPCell empty = new PdfPCell(new Phrase("Belum ada snapshot laporan yang dikunci untuk filter ini.", F_TD));
                empty.setColspan(8);
                empty.setPadding(6f);
                empty.setBorderColor(BORDER);
                snapTbl.addCell(empty);
            } else {
                int i = 0;
                for (PeriodSnapshotSummary s : snapshots) {
                    String mName = s.periodMonth() >= 1 && s.periodMonth() <= 12 ? months[s.periodMonth()] : String.valueOf(s.periodMonth());
                    String delta = s.version() == 1 ? "-"
                            : "Masuk " + s.deltaPenerimaan().formatRupiah() + " | Keluar " + s.deltaPengeluaran().formatRupiah();
                    addRow(snapTbl,
                            new String[]{
                                    mName, s.versionLabel(), s.totalPenerimaan().formatRupiah(),
                                    s.totalPengeluaran().formatRupiah(), delta, safeStr(s.revisionReason()),
                                    safeStr(s.createdBy()), safeStr(s.createdAt())
                            },
                            new int[]{Element.ALIGN_LEFT, Element.ALIGN_CENTER, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT},
                            F_TD, (++i) % 2 == 0);
                }
            }
            snapTbl.setSpacingAfter(12f);
            doc.add(snapTbl);

            Paragraph s2 = new Paragraph("2. Log Audit Aktivitas (Append-Only)", F_SUB);
            s2.setSpacingAfter(4f);
            doc.add(s2);

            PdfPTable logTbl = new PdfPTable(new float[]{1.8f, 1.2f, 2.2f, 1.3f, 5.5f});
            logTbl.setWidthPercentage(100);
            logTbl.setHeaderRows(1);
            addHeaderRow(logTbl,
                    new String[]{"Waktu", "Persona", "Aksi", "Periode / Ref", "Keterangan"},
                    new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT},
                    F_TH);
            if (logs == null || logs.isEmpty()) {
                PdfPCell empty = new PdfPCell(new Phrase("Tidak ada log audit yang cocok dengan filter.", F_TD));
                empty.setColspan(5);
                empty.setPadding(6f);
                empty.setBorderColor(BORDER);
                logTbl.addCell(empty);
            } else {
                int i = 0;
                for (AuditLogEntry e : logs) {
                    addRow(logTbl,
                            new String[]{
                                    safeStr(e.createdAt()), safeStr(e.actor()),
                                    AuditLogService.friendlyAction(e.action()),
                                    safeStr(e.entityId()), safeStr(e.details())
                            },
                            new int[]{Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT},
                            F_TD, (++i) % 2 == 0);
                }
            }
            doc.add(logTbl);

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DomainException("Gagal membuat PDF Audit Trail: " + e.getMessage());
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
