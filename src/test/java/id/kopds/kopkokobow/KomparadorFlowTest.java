package id.kopds.kopkokobow;

import com.lowagie.text.pdf.PdfReader;
import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.funding.application.KomparadorService;
import id.kopds.kopkokobow.funding.application.KomparadorService.PayChecklistCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.PayChecklistResult;
import id.kopds.kopkokobow.funding.application.KomparadorService.ReceiveCapitalCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.ReceiveCapitalResult;
import id.kopds.kopkokobow.funding.application.KomparadorService.TranchePayInput;
import id.kopds.kopkokobow.funding.application.KomparadorService.UpdateTrancheCmd;
import id.kopds.kopkokobow.funding.domain.KomparadorRepository;
import id.kopds.kopkokobow.funding.domain.KomparadorTranche;
import id.kopds.kopkokobow.funding.domain.LenderType;
import id.kopds.kopkokobow.funding.domain.TrancheScheduleRow;
import id.kopds.kopkokobow.funding.domain.TrancheStatus;
import id.kopds.kopkokobow.reporting.domain.KomparadorAgreementData;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.shared.domain.IndonesianTerbilang;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class KomparadorFlowTest {

    @Autowired
    private KomparadorService komparadorService;

    @Autowired
    private KomparadorRepository komparadorRepository;

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private PdfReportWriter pdfWriter;

    @Test
    void multiTrancheReceiptChecklistPaymentHistoricalAndVoidFlow() {
        int fy = 2026;
        LocalDate today = LocalDate.of(2026, 7, 15);

        Map<String, Money> before = accountingService.getAccountBalances(fy);
        long briBefore = before.getOrDefault(AccountCode.BANK_BRI.code(), Money.ZERO).rupiah();
        long hutangBefore = before.getOrDefault(AccountCode.HUTANG_KOMPARADOR.code(), Money.ZERO).rupiah();
        long bungaNonAgtBefore = before.getOrDefault(AccountCode.BEBAN_BUNGA_NON_ANGGOTA.code(), Money.ZERO).rupiah();

        // 1. Same lender receives 2 simultaneous tranches
        ReceiveCapitalResult r1 = komparadorService.receiveCapital(new ReceiveCapitalCmd(
                null, "TEST KOMPARADOR BALI", LenderType.INDIVIDU, null,
                Money.of(20_000_000), Money.of(2_000_000), Money.of(400_000), 10,
                today, AccountCode.BANK_BRI.code(), "Tranche 1"
        ), "bendahara");

        ReceiveCapitalResult r2 = komparadorService.receiveCapital(new ReceiveCapitalCmd(
                r1.tranche().lenderId(), null, null, null,
                Money.of(10_000_000), Money.of(2_000_000), Money.of(200_000), 5,
                today, AccountCode.BANK_BRI.code(), "Tranche 2"
        ), "bendahara");

        assertNotEquals(r1.tranche().kodeTranche(), r2.tranche().kodeTranche());
        assertEquals(Money.of(20_000_000), r1.tranche().sisaPokok());
        assertEquals(10, r1.tranche().tenorBulan());
        assertEquals(10, r1.tranche().remainingInstallments());
        assertEquals(today.plusMonths(10), r1.tranche().estimatedFinishDate(today));
        var sched1 = komparadorService.buildRemainingSchedule(r1.tranche(), today);
        assertEquals(10, sched1.size());
        assertEquals(Money.ZERO, sched1.getLast().proyeksiSisaPokok());
        assertEquals(Money.of(10_000_000), r2.tranche().sisaPokok());
        assertEquals(5, r2.tranche().tenorBulan());

        Map<String, Money> afterReceipt = accountingService.getAccountBalances(fy);
        assertEquals(briBefore + 30_000_000L, afterReceipt.get(AccountCode.BANK_BRI.code()).rupiah());
        assertEquals(hutangBefore + 30_000_000L, afterReceipt.get(AccountCode.HUTANG_KOMPARADOR.code()).rupiah());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());

        // 2. Batch monthly checklist payment across both tranches (pay off tranche 2 completely -> auto LUNAS)
        PayChecklistResult payRes = komparadorService.payMonthlyChecklist(new PayChecklistCmd(
                today.plusDays(10),
                AccountCode.BANK_BRI.code(),
                List.of(
                        new TranchePayInput(r1.tranche().id(), Money.of(2_000_000), Money.of(400_000), false),
                        new TranchePayInput(r2.tranche().id(), Money.of(10_000_000), Money.of(200_000), false)
                )
        ), "bendahara");

        assertEquals(2, payRes.trancheCount());
        assertEquals(Money.of(12_000_000), payRes.totalPokok());
        assertEquals(Money.of(600_000), payRes.totalBunga());
        assertEquals(Money.of(12_600_000), payRes.grandTotal());

        KomparadorTranche t1After = komparadorRepository.findTrancheById(r1.tranche().id()).orElseThrow();
        KomparadorTranche t2After = komparadorRepository.findTrancheById(r2.tranche().id()).orElseThrow();
        assertEquals(1, t1After.angsuranKe());
        assertEquals(Money.of(18_000_000), t1After.sisaPokok());
        assertEquals(TrancheStatus.AKTIF, t1After.status());

        assertEquals(1, t2After.angsuranKe());
        assertEquals(Money.ZERO, t2After.sisaPokok());
        assertEquals(TrancheStatus.LUNAS, t2After.status());

        Map<String, Money> afterPay = accountingService.getAccountBalances(fy);
        assertEquals(briBefore + 17_400_000L, afterPay.get(AccountCode.BANK_BRI.code()).rupiah());
        assertEquals(hutangBefore + 18_000_000L, afterPay.get(AccountCode.HUTANG_KOMPARADOR.code()).rupiah());
        assertEquals(bungaNonAgtBefore + 600_000L, afterPay.get(AccountCode.BEBAN_BUNGA_NON_ANGGOTA.code()).rupiah());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());

        // 3. Void the batch payment journal -> restores angsuran_ke, sisa_pokok, and AKTIF status
        komparadorService.voidPaymentJournal(payRes.journalId(), "Test reversal", "bendahara");
        KomparadorTranche t1Void = komparadorRepository.findTrancheById(r1.tranche().id()).orElseThrow();
        KomparadorTranche t2Void = komparadorRepository.findTrancheById(r2.tranche().id()).orElseThrow();
        assertEquals(0, t1Void.angsuranKe());
        assertEquals(Money.of(20_000_000), t1Void.sisaPokok());
        assertEquals(TrancheStatus.AKTIF, t1Void.status());
        assertEquals(0, t2Void.angsuranKe());
        assertEquals(Money.of(10_000_000), t2Void.sisaPokok());
        assertEquals(TrancheStatus.AKTIF, t2Void.status());

        Map<String, Money> afterVoid = accountingService.getAccountBalances(fy);
        assertEquals(briBefore + 30_000_000L, afterVoid.get(AccountCode.BANK_BRI.code()).rupiah());
        assertEquals(hutangBefore + 30_000_000L, afterVoid.get(AccountCode.HUTANG_KOMPARADOR.code()).rupiah());
        assertEquals(bungaNonAgtBefore, afterVoid.getOrDefault(AccountCode.BEBAN_BUNGA_NON_ANGGOTA.code(), Money.ZERO).rupiah());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());

        // 4. Historical Excel-imported tranche (pokok_awal = 0, sisa_pokok = 0) with tenor=10 -> auto-LUNAS at 10X
        Long histId = komparadorRepository.insertTranche(
                r1.tranche().lenderId(), "HIST_TEST_4000K",
                Money.ZERO, Money.of(4_000_000), Money.of(1_000_000),
                9, Money.ZERO, 10, LocalDate.of(2026, 1, 1), TrancheStatus.AKTIF
        );
        komparadorService.payMonthlyChecklist(new PayChecklistCmd(
                today.plusDays(12), AccountCode.KAS_TUNAI.code(),
                List.of(new TranchePayInput(histId, Money.of(4_000_000), Money.of(1_000_000), false))
        ), "bendahara");
        KomparadorTranche histAfter = komparadorRepository.findTrancheById(histId).orElseThrow();
        assertEquals(10, histAfter.angsuranKe());
        assertEquals(TrancheStatus.LUNAS, histAfter.status());
        assertEquals(1, komparadorService.listPaymentsByTranche(histId).size());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());

        // 5. Update tranche terms cleanly
        KomparadorTranche edited = komparadorService.updateTrancheTerms(new UpdateTrancheCmd(
                t1Void.id(), Money.of(20_000_000), Money.of(18_000_000),
                Money.of(2_500_000), Money.of(450_000), 1, 8, TrancheStatus.AKTIF
        ));
        assertEquals(Money.of(2_500_000), edited.cicilanPokokBulanan());
        assertEquals(Money.of(450_000), edited.bungaBulanan());
        assertEquals(8, edited.tenorBulan());
        assertEquals(7, edited.remainingInstallments());
    }

    @Test
    void komparadorAgreementPdfGenerationAndTerbilang() throws Exception {
        assertEquals("Lima Puluh", IndonesianTerbilang.toWords(50));
        assertEquals("satu persen", IndonesianTerbilang.toPercentWords(1.0));
        assertEquals("satu koma lima persen", IndonesianTerbilang.toPercentWords(1.5));

        Money pokok = Money.of(200_000_000);
        Money cicilan = Money.of(4_000_000);
        Money bunga = Money.of(2_000_000);
        int tenor = 50;
        LocalDate tglPerjanjian = LocalDate.of(2026, 10, 7);
        LocalDate tglMulaiBayar = LocalDate.of(2026, 11, 7);
        LocalDate tglSelesaiBayar = LocalDate.of(2030, 12, 7);

        List<TrancheScheduleRow> schedule = KomparadorAgreementData.buildFullAgreementSchedule(
                pokok, cicilan, bunga, tenor, tglMulaiBayar
        );
        assertEquals(50, schedule.size());
        assertEquals(Money.ZERO, schedule.getLast().proyeksiSisaPokok());

        KomparadorAgreementData withoutAttachment = new KomparadorAgreementData(
                "20/X/KSP.DHS/Bend/2026",
                KomparadorAgreementData.DEFAULT_KETUA,
                KomparadorAgreementData.DEFAULT_BENDAHARA,
                "Putu Maria Sumbawati",
                "Kelurahan Uma Sima",
                pokok,
                KomparadorAgreementData.computeDefaultBungaPersen(pokok, bunga),
                tenor,
                cicilan,
                bunga,
                tglMulaiBayar,
                tglSelesaiBayar,
                KomparadorAgreementData.DEFAULT_KOTA,
                tglPerjanjian,
                false,
                schedule
        );

        byte[] pdfSingle = pdfWriter.exportKomparadorAgreement(withoutAttachment);
        assertTrue(pdfSingle.length > 500);
        assertEquals("%PDF-", new String(pdfSingle, 0, 5));
        try (PdfReader reader = new PdfReader(pdfSingle)) {
            assertEquals(1, reader.getNumberOfPages(), "Agreement without attachment must fit on 1 A4 page");
        }

        KomparadorAgreementData withAttachment = new KomparadorAgreementData(
                withoutAttachment.noSurat(),
                withoutAttachment.namaKetua(),
                withoutAttachment.namaBendahara(),
                withoutAttachment.namaPemodal(),
                withoutAttachment.alamatPemodal(),
                withoutAttachment.pokokPinjaman(),
                withoutAttachment.bungaPersen(),
                withoutAttachment.tenorBulan(),
                withoutAttachment.cicilanPokokBulanan(),
                withoutAttachment.bungaBulanan(),
                withoutAttachment.tglMulaiBayar(),
                withoutAttachment.tglSelesaiBayar(),
                withoutAttachment.kotaTtd(),
                withoutAttachment.tglPerjanjian(),
                true,
                schedule
        );

        byte[] pdfWithAtt = pdfWriter.exportKomparadorAgreement(withAttachment);
        assertTrue(pdfWithAtt.length > pdfSingle.length);
        assertEquals("%PDF-", new String(pdfWithAtt, 0, 5));
        try (PdfReader reader = new PdfReader(pdfWithAtt)) {
            assertTrue(reader.getNumberOfPages() >= 2, "Agreement with 50-row schedule attachment must have >= 2 pages");
        }
    }
}
