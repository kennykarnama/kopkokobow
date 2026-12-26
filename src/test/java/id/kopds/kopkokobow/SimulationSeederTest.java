package id.kopds.kopkokobow;

import com.lowagie.text.pdf.PdfReader;
import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.funding.application.KomparadorService;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.treasury.application.TreasuryService;
import id.kopds.kopkokobow.treasury.application.TreasuryService.SubmitExpenseCmd;
import id.kopds.kopkokobow.treasury.application.TreasuryService.TransferCmd;
import id.kopds.kopkokobow.treasury.domain.TransferDirection;
import id.kopds.kopkokobow.funding.domain.TrancheStatus;
import id.kopds.kopkokobow.reporting.application.MonthlyHandoverBundleService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundleOptions;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "kopkokobow.seed-simulation=true",
        "kopkokobow.jdbc-url=jdbc:h2:mem:kopkokobow_sim_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1"
})
class SimulationSeederTest {

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private ReportingQueryService reportingService;

    @Autowired
    private KomparadorService komparadorService;

    @Autowired
    private MonthlyHandoverBundleService bundleService;

    @Autowired
    private TreasuryService treasuryService;

    @Test
    void fullSimulationScenarioBalancesAndCoversCarryoverLoansKomparadorAndBundles() throws Exception {
        int fy = 2026;

        // 1. Neraca MUST balance to exact Rp 0
        var neraca = accountingService.getNeracaSnapshot(fy);
        assertTrue(neraca.isBalanced(), "Neraca simulasi tidak seimbang! Selisih=" + neraca.selisih());
        assertEquals(Money.ZERO, neraca.selisih());

        // 2. Nominatif Utang has BOTH carryover (2024/2025) & new 2026 loans, with PK-2025-001 marked "L" (LUNAS)
        var utang = reportingService.getNominatifUtang(fy);
        long carryoverCount = utang.stream().filter(r -> r.carryover()).count();
        long newCount = utang.stream().filter(r -> !r.carryover()).count();
        assertTrue(carryoverCount >= 3, "Expected >= 3 carryover loans, got " + carryoverCount);
        assertTrue(newCount >= 6, "Expected >= 6 new 2026 loans, got " + newCount);

        var pk1 = utang.stream().filter(r -> "PK-2025-001".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals("LUNAS", pk1.status());
        assertEquals("L", pk1.pkMarker());

        // Rapel payment on PK-2025-002 scaled ATB accurately (2M + 3M + 1M = 6M)
        var pk2 = utang.stream().filter(r -> "PK-2025-002".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals(Money.of(6_000_000), pk2.bayarPokokTahunIni());
        assertEquals(Money.of(6_000_000), pk2.bayarAtbTahunIni());
        assertEquals(Money.of(4_000_000), pk2.sisaPokok());

        // 3. Kontrol Hutang Oct 2026 flags PK-2025-003 as pastMaturity (JATUH TEMPO)
        var kontrolHutang = reportingService.getKontrolHutang(fy, 10, false);
        var kh3 = kontrolHutang.stream().filter(h -> "PK-2025-003".equals(h.noPk())).findFirst().orElseThrow();
        assertTrue(kh3.pastMaturity(), "PK-2025-003 matured Sep 2026 so must be JATUH TEMPO in Oct 2026");

        // 4. Pihak Ketiga / Komparador: 5 tranches (KSP-5000K-2025 completed LUNAS, others AKTIF)
        var allTranches = komparadorService.listTranches("", null);
        assertEquals(5, allTranches.size());
        var kspLunas = allTranches.stream().filter(t -> "KSP-5000K-2025".equals(t.kodeTranche())).findFirst().orElseThrow();
        assertEquals(TrancheStatus.LUNAS, kspLunas.status());
        assertEquals(10, kspLunas.angsuranKe());
        assertEquals(Money.ZERO, kspLunas.sisaPokok());

        assertEquals(1, komparadorService.listTranchesByMonth(fy, 5).size());
        assertEquals(1, komparadorService.listTranchesByMonth(fy, 10).size());

        // 5. Monthly handover bundles for May & October 2026 contain P3 agreements + proof photos
        for (int m : new int[]{5, 10}) {
            var prev = bundleService.preview(fy, m);
            assertTrue(prev.totalPenerimaan().isPositive());
            assertTrue(prev.totalPengeluaran().isPositive());
            assertTrue(prev.komparadorAgreementCount() >= 1);
            assertTrue(prev.attachmentCount() >= 1);

            byte[] pdf = bundleService.generateFullBundlePdf(new MonthlyBundleOptions(
                    fy, m, "UNTUK SEKRETARIS KSP DHS", "19 / Bend / X / 2026",
                    LocalDate.of(fy, m, 2), LocalDate.of(fy, m, 3),
                    "I Gede Suweca", "I Dewa Putu Ariyoga", "Sumbawa Besar",
                    true, true, true, true, true, true, true, true
            ));
            try (PdfReader reader = new PdfReader(pdf)) {
                assertTrue(reader.getNumberOfPages() >= 7, "Bundle month " + m + " too short: " + reader.getNumberOfPages());
            }
        }

        // 6. Verify exact original Tabelaris Kas Masuk wording & reconciliation for May & October 2026
        for (int m : new int[]{5, 10}) {
            var masukRows = reportingService.getTabelarisKasMasuk(fy, m);
            var descs = masukRows.stream().map(r -> r.description()).toList();
            assertTrue(descs.contains("Diterima pembayaran"), "Missing Group 1 header in month " + m + ": " + descs);
            assertTrue(descs.contains("Pokok hutang anggota"), "Missing Pokok hutang anggota in month " + m);
            assertTrue(descs.contains("Bunga pinjaman"), "Missing Bunga pinjaman in month " + m);
            assertTrue(descs.contains("Simpanan pokok"), "Missing Simpanan pokok in month " + m);
            assertTrue(descs.contains("Simpanan Wajib"), "Missing Simpanan Wajib in month " + m);
            assertTrue(descs.contains("APJAK"), "Missing APJAK in month " + m);
            assertTrue(descs.contains("Diterima modal dari Komparador"), "Missing Group 3 header in month " + m + ": " + descs);

            if (m == 5) {
                assertFalse(descs.contains("Diterima pembayaran simpanan"),
                        "Month 5 has no loan deductions (only 0% short-term loan), so Group 2 must be omitted");
            } else {
                assertTrue(descs.contains("Diterima pembayaran simpanan"), "Missing Group 2 header in month " + m + ": " + descs);
                assertTrue(descs.contains("atas nama:"), "Missing 'atas nama:' subheader in month " + m);
                assertTrue(descs.contains("SWK"), "Missing SWK in month " + m);
                assertTrue(descs.contains("Administrasi pinjam"), "Missing Administrasi pinjam in month " + m);
                assertTrue(descs.contains("CRPPU"), "Missing CRPPU in month " + m);
            }

            // Every ITEM row must reconcile: cashAmount == sum of columnsByAccount
            for (var r : masukRows) {
                if (r.isMonetary()) {
                    long colSum = r.columnsByAccount().values().stream().mapToLong(Money::rupiah).sum();
                    assertEquals(r.cashAmount().rupiah(), colSum,
                            "Mismatch between cashAmount and column sums on row '" + r.description() + "' in month " + m);
                }
            }
        }

        // Verify BANK_TRANSFER direction separation (Sep & Oct have SETOR_KE_BANK)
        for (int m : new int[]{9, 10}) {
            var mMasuk = reportingService.getTabelarisKasMasuk(fy, m);
            assertFalse(mMasuk.stream().anyMatch(r -> "BANK_TRANSFER".equals(r.journalType())),
                    "SETOR_KE_BANK in month " + m + " must NOT appear in Tabelaris Kas Masuk");
            var mKeluar = reportingService.getTabelarisKasKeluar(fy, m);
            assertTrue(mKeluar.stream().anyMatch(r -> "BANK_TRANSFER".equals(r.journalType())),
                    "SETOR_KE_BANK in month " + m + " must appear in Tabelaris Kas Keluar");
        }

        // Verify TARIK_DARI_BANK appears in Kas Masuk as "Diterima uang dari Bank BRI" and NOT in Kas Keluar
        treasuryService.transferKasBank(new TransferCmd(
                TransferDirection.TARIK_DARI_BANK, Money.of(5_000_000), LocalDate.of(fy, 11, 10), "Tarik tunai dari Bank BRI"
        ), "bendahara");
        var novMasuk = reportingService.getTabelarisKasMasuk(fy, 11);
        assertTrue(novMasuk.stream().anyMatch(r -> "BANK_TRANSFER".equals(r.journalType())
                        && "Diterima uang dari Bank BRI".equals(r.description())
                        && r.cashAmount().equals(Money.of(5_000_000))),
                "TARIK_DARI_BANK must appear in Tabelaris Kas Masuk as 'Diterima uang dari Bank BRI', got: " + novMasuk);
        var novKeluar = reportingService.getTabelarisKasKeluar(fy, 11);
        assertFalse(novKeluar.stream().anyMatch(r -> "BANK_TRANSFER".equals(r.journalType())),
                "TARIK_DARI_BANK must NOT appear in Tabelaris Kas Keluar");

        // 7. Verify exact original Tabelaris Kas Keluar grouped wording, even No. Kas (K), & reconciliation
        for (int m : new int[]{5, 10}) {
            var keluarRows = reportingService.getTabelarisKasKeluar(fy, m);
            var descs = keluarRows.stream().map(r -> r.description()).toList();
            String expectedNoKasK = String.valueOf(m * 2);

            assertTrue(descs.contains("Dikeluarkan uang kas untuk"), "Missing Group 1 header in Keluar month " + m + ": " + descs);
            assertTrue(descs.contains("pembayaran pokok pinjaman"), "Missing pokok subheader in Keluar month " + m);
            assertTrue(descs.contains("Pembayaran bunga pinjaman"), "Missing bunga subheader in Keluar month " + m);
            assertTrue(descs.contains("Dikeluarkan pinjaman anggota a/n:"), "Missing Group 2 loan header in Keluar month " + m + ": " + descs);
            assertTrue(descs.stream().anyMatch(d -> d.startsWith("BO + BU")), "Missing BO + BU in Keluar month " + m + ": " + descs);

            if (m == 5) {
                assertTrue(descs.stream().anyMatch(d -> d.contains("(10X) Lunas")),
                        "May must mark KSP-5000K-2025 payoff as '(10X) Lunas', got: " + descs);
            }
            if (m == 10) {
                assertTrue(descs.stream().anyMatch(d -> d.startsWith("Disetorkan ke Bank BRI")),
                        "October must include 'Disetorkan ke Bank BRI', got: " + descs);
                assertFalse(descs.stream().anyMatch(d -> d.startsWith("Dikeluarkan Dana Sosial")),
                        "Pending Dana Sosial request in October must NOT appear before approval");
            }

            for (var r : keluarRows) {
                if (r.isMonetary()) {
                    assertEquals(expectedNoKasK, r.voucherNo(), "Even No. Kas (K) mismatch in month " + m);
                    long colSum = r.columnsByAccount().values().stream().mapToLong(Money::rupiah).sum();
                    assertEquals(r.cashAmount().rupiah(), colSum,
                            "Mismatch between cashAmount and column sums on Keluar row '" + r.description() + "' in month " + m);
                }
            }
        }

        // Post an approved Dana Sosial disbursement in November and verify exact original wording
        treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                LocalDate.of(fy, 11, 12), AccountCode.DANA_SOSIAL.code(), AccountCode.KAS_TUNAI.code(),
                Money.of(2_000_000), "Santunan anggota sakit"
        ), "bendahara", UserRole.BENDAHARA);
        var novKeluarAfter = reportingService.getTabelarisKasKeluar(fy, 11);
        assertTrue(novKeluarAfter.stream().anyMatch(r -> r.isMonetary()
                        && r.description().startsWith("Dikeluarkan Dana Sosial")
                        && r.voucherNo().equals("22")
                        && r.cashAmount().equals(Money.of(2_000_000))),
                "Approved Dana Sosial must appear as 'Dikeluarkan Dana Sosial' with No. Kas (K) = 22, got: " + novKeluarAfter);

        // 8. Verify editable No. Kas (M) / (K) overrides persist and reset cleanly to defaults
        reportingService.saveNoKasOverride(fy, 10, true, "25A");
        reportingService.saveNoKasOverride(fy, 10, false, "26B");
        assertTrue(reportingService.hasNoKasOverride(fy, 10, true));
        assertTrue(reportingService.hasNoKasOverride(fy, 10, false));
        assertTrue(reportingService.getTabelarisKasMasuk(fy, 10).stream()
                .filter(r -> r.isMonetary())
                .allMatch(r -> "25A".equals(r.voucherNo())));
        assertTrue(reportingService.getTabelarisKasKeluar(fy, 10).stream()
                .filter(r -> r.isMonetary())
                .allMatch(r -> "26B".equals(r.voucherNo())));

        reportingService.saveNoKasOverride(fy, 10, true, "");
        reportingService.saveNoKasOverride(fy, 10, false, "");
        assertFalse(reportingService.hasNoKasOverride(fy, 10, true));
        assertFalse(reportingService.hasNoKasOverride(fy, 10, false));
        assertEquals("19", reportingService.getEffectiveNoKas(fy, 10, true));
        assertEquals("20", reportingService.getEffectiveNoKas(fy, 10, false));
    }
}
