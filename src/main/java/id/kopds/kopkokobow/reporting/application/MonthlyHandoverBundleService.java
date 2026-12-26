package id.kopds.kopkokobow.reporting.application;

import com.lowagie.text.pdf.PdfReader;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.funding.application.KomparadorService;
import id.kopds.kopkokobow.funding.domain.KomparadorLender;
import id.kopds.kopkokobow.funding.domain.KomparadorTranche;
import id.kopds.kopkokobow.funding.domain.TrancheScheduleRow;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasReport;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamReport;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KomparadorAgreementData;
import id.kopds.kopkokobow.reporting.domain.MonthlyAttachmentItem;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundleOptions;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundlePreview;
import id.kopds.kopkokobow.reporting.domain.PeriodSnapshotSummary;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Assembles the monthly handover PDF packet (Cover + Cash Reports + Third-Party Agreements + Proof Attachments),
 * supporting both live ledger data and immutable frozen snapshot versions (v1, v2, ...).
 */
@Service
public class MonthlyHandoverBundleService {

    private final ReportingQueryService reportingService;
    private final KomparadorService komparadorService;
    private final TransactionAttachmentService attachmentService;
    private final PdfReportWriter pdfWriter;
    private final PeriodGovernanceService governanceService;

    public MonthlyHandoverBundleService(
            ReportingQueryService reportingService,
            KomparadorService komparadorService,
            TransactionAttachmentService attachmentService,
            PdfReportWriter pdfWriter,
            PeriodGovernanceService governanceService
    ) {
        this.reportingService = reportingService;
        this.komparadorService = komparadorService;
        this.attachmentService = attachmentService;
        this.pdfWriter = pdfWriter;
        this.governanceService = governanceService;
    }

    public MonthlyBundlePreview preview(int fiscalYear, int month) {
        return preview(fiscalYear, month, null);
    }

    public MonthlyBundlePreview preview(int fiscalYear, int month, Integer snapshotVersion) {
        PeriodSnapshotSummary snap = resolveSnapshot(fiscalYear, month, snapshotVersion);
        List<TabelarisRow> masukRows = snap != null
                ? governanceService.loadFrozenTabelaris(snap.id(), true)
                : reportingService.getTabelarisKasMasuk(fiscalYear, month);
        List<TabelarisRow> keluarRows = snap != null
                ? governanceService.loadFrozenTabelaris(snap.id(), false)
                : reportingService.getTabelarisKasKeluar(fiscalYear, month);

        long totalMasuk = snap != null
                ? snap.totalPenerimaan().rupiah()
                : masukRows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
        long totalKeluar = snap != null
                ? snap.totalPengeluaran().rupiah()
                : keluarRows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
        int masukTxCount = (int) masukRows.stream().filter(TabelarisRow::isMonetary).count();
        int keluarTxCount = (int) keluarRows.stream().filter(TabelarisRow::isMonetary).count();

        List<DaftarPeminjamRow> peminjamRows = reportingService.getDaftarPeminjamBulanan(fiscalYear, month);
        List<KomparadorTranche> tranches = komparadorService.listTranchesByMonth(fiscalYear, month);
        List<String> trancheSummaries = tranches.stream()
                .map(t -> t.kodeTranche() + " — " + t.lenderNama() + " (" + t.pokokAwal().formatRupiah() + ")")
                .toList();
        List<MonthlyAttachmentItem> attachments = reportingService.findAttachmentsForMonth(fiscalYear, month);

        return new MonthlyBundlePreview(
                fiscalYear,
                month,
                Money.of(totalMasuk),
                Money.of(totalKeluar),
                masukTxCount,
                keluarTxCount,
                peminjamRows.size(),
                tranches.size(),
                attachments.size(),
                trancheSummaries,
                attachments
        );
    }

    public byte[] generateCoverOnlyPdf(MonthlyBundleOptions opts) {
        return generateCoverOnlyPdf(opts, null);
    }

    public byte[] generateCoverOnlyPdf(MonthlyBundleOptions opts, Integer snapshotVersion) {
        PeriodSnapshotSummary snap = resolveSnapshot(opts.fiscalYear(), opts.month(), snapshotVersion);
        MonthlyBundlePreview prev = preview(opts.fiscalYear(), opts.month(), snapshotVersion);
        return pdfWriter.exportMonthlyCoverPage(opts, prev, snap);
    }

    public byte[] generateFullBundlePdf(MonthlyBundleOptions opts) {
        return generateFullBundlePdf(opts, null);
    }

    public byte[] generateFullBundlePdf(MonthlyBundleOptions opts, Integer snapshotVersion) {
        int fy = opts.fiscalYear();
        int month = opts.month();
        PeriodSnapshotSummary snap = resolveSnapshot(fy, month, snapshotVersion);
        MonthlyBundlePreview prev = preview(fy, month, snapshotVersion);
        List<byte[]> parts = new ArrayList<>();

        // 1. Cover Page (A4 Portrait, stamps REVISI N when snapshot version > 1)
        parts.add(pdfWriter.exportMonthlyCoverPage(opts, prev, snap));

        // 2. Bukti Penerimaan Uang Kas Bulanan (A4 Landscape)
        if (opts.includeBuktiPenerimaan()) {
            List<BuktiPenerimaanKasRow> bpkRows = reportingService.getBuktiPenerimaanKasBulanan(fy, month);
            BuktiPenerimaanKasReport report = new BuktiPenerimaanKasReport(
                    opts.noBuktiPenerimaan(), fy, month,
                    opts.tglPembayaran(), opts.tglPembukuan(),
                    "", false, bpkRows
            );
            parts.add(pdfWriter.exportBuktiPenerimaanKas(report));
        }

        // 3. Daftar Pinjaman Uang Anggota Bulanan (A4 Landscape)
        if (opts.includeDaftarPeminjam()) {
            List<DaftarPeminjamRow> dpRows = reportingService.getDaftarPeminjamBulanan(fy, month);
            DaftarPeminjamReport dpRep = new DaftarPeminjamReport(
                    fy, month,
                    opts.kotaTtd() == null || opts.kotaTtd().isBlank() ? KomparadorAgreementData.DEFAULT_KOTA : opts.kotaTtd(),
                    opts.tglPembayaran() == null ? LocalDate.of(fy, month, 1) : opts.tglPembayaran(),
                    opts.namaBendahara() == null || opts.namaBendahara().isBlank() ? KomparadorAgreementData.DEFAULT_BENDAHARA : opts.namaBendahara(),
                    1, false, dpRows
            );
            parts.add(pdfWriter.exportDaftarPeminjam(dpRep));
        }

        // 4. Tabelaris Kas Masuk Bulanan (A4 Landscape — frozen snapshot if selected)
        if (opts.includeTabelarisMasuk()) {
            List<TabelarisRow> masukRows = snap != null
                    ? governanceService.loadFrozenTabelaris(snap.id(), true)
                    : reportingService.getTabelarisKasMasuk(fy, month);
            ReportingQueryService.TabelarisTotals priorMasuk = reportingService.getTabelarisPriorTotals(fy, month, true);
            parts.add(pdfWriter.exportTabelaris(fy, month, true, masukRows, priorMasuk));
        }

        // 5. Tabelaris Kas Keluar Bulanan (A4 Landscape — frozen snapshot if selected)
        if (opts.includeTabelarisKeluar()) {
            List<TabelarisRow> keluarRows = snap != null
                    ? governanceService.loadFrozenTabelaris(snap.id(), false)
                    : reportingService.getTabelarisKasKeluar(fy, month);
            ReportingQueryService.TabelarisTotals priorKeluar = reportingService.getTabelarisPriorTotals(fy, month, false);
            parts.add(pdfWriter.exportTabelaris(fy, month, false, keluarRows, priorKeluar));
        }

        // 6. Surat Perjanjian Pihak Ketiga / Komparador (if any started this month)
        if (opts.includeKomparadorAgreements()) {
            List<KomparadorTranche> tranches = komparadorService.listTranchesByMonth(fy, month);
            for (KomparadorTranche t : tranches) {
                KomparadorLender lender = komparadorService.findLenderById(t.lenderId()).orElse(null);
                String alamat = lender != null && lender.catatan() != null && !lender.catatan().isBlank()
                        ? lender.catatan() : "Sumbawa Besar";
                LocalDate tglPerj = t.tglMulai() == null ? LocalDate.of(fy, month, 1) : t.tglMulai();
                int tenor = Math.max(1, t.effectiveTenor());
                LocalDate tglMulaiBayar = tglPerj.plusMonths(1);
                LocalDate tglSelesaiBayar = tglMulaiBayar.plusMonths(Math.max(0, tenor - 1));
                List<TrancheScheduleRow> schedule = opts.includeKomparadorSchedule()
                        ? KomparadorAgreementData.buildFullAgreementSchedule(
                        t.pokokAwal(), t.cicilanPokokBulanan(), t.bungaBulanan(), tenor, tglMulaiBayar)
                        : List.of();
                KomparadorAgreementData data = new KomparadorAgreementData(
                        KomparadorAgreementData.defaultNoSurat(t.id(), tglPerj),
                        opts.namaKetua() == null || opts.namaKetua().isBlank() ? KomparadorAgreementData.DEFAULT_KETUA : opts.namaKetua(),
                        opts.namaBendahara() == null || opts.namaBendahara().isBlank() ? KomparadorAgreementData.DEFAULT_BENDAHARA : opts.namaBendahara(),
                        t.lenderNama(),
                        alamat,
                        t.pokokAwal(),
                        KomparadorAgreementData.computeDefaultBungaPersen(t.pokokAwal(), t.bungaBulanan()),
                        tenor,
                        t.cicilanPokokBulanan(),
                        t.bungaBulanan(),
                        tglMulaiBayar,
                        tglSelesaiBayar,
                        opts.kotaTtd() == null || opts.kotaTtd().isBlank() ? KomparadorAgreementData.DEFAULT_KOTA : opts.kotaTtd(),
                        tglPerj,
                        opts.includeKomparadorSchedule(),
                        schedule
                );
                parts.add(pdfWriter.exportKomparadorAgreement(data));
            }
        }

        // 7. Lampiran Nota & Bukti Transaksi (1 photo per A4 Portrait; PDFs merged with caption divider)
        if (opts.includeProofAttachments()) {
            List<MonthlyAttachmentItem> atts = prev.attachments();
            int total = atts.size();
            for (int i = 0; i < total; i++) {
                MonthlyAttachmentItem att = atts.get(i);
                byte[] content = attachmentService.loadContent(att.attachmentId()).orElse(new byte[0]);
                int idx = i + 1;
                if (att.isImage()) {
                    parts.add(pdfWriter.exportSingleProofImagePage(att, idx, total, content));
                } else if (att.isPdf()) {
                    boolean readable = isReadablePdf(content);
                    String note = readable
                            ? "Dokumen PDF asli dilampirkan pada halaman berikutnya."
                            : "Dokumen PDF lampiran tidak dapat dibaca otomatis oleh penggabung PDF (cek unduhan asli di Monitor Transaksi).";
                    parts.add(pdfWriter.exportProofPdfDividerPage(att, idx, total, note));
                    if (readable) {
                        parts.add(content);
                    }
                } else {
                    parts.add(pdfWriter.exportProofPdfDividerPage(att, idx, total,
                            "Lampiran bertipe " + att.contentType() + " tidak dapat dirender langsung di PDF."));
                }
            }
        }

        return pdfWriter.mergePdfParts(parts);
    }

    private PeriodSnapshotSummary resolveSnapshot(int fy, int month, Integer snapshotVersion) {
        if (snapshotVersion != null && snapshotVersion > 0) {
            return governanceService.findVersion(fy, month, snapshotVersion).orElse(null);
        }
        return null;
    }

    private boolean isReadablePdf(byte[] bytes) {
        if (bytes == null || bytes.length < 5) return false;
        try (PdfReader reader = new PdfReader(bytes)) {
            return reader.getNumberOfPages() > 0;
        } catch (Exception e) {
            return false;
        }
    }
}
