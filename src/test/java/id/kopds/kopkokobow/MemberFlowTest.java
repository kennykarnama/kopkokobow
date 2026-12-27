package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.DeathClaimCmd;
import id.kopds.kopkokobow.membership.application.MembershipService.MemberActionResult;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.membership.application.MembershipService.ResignMemberCmd;
import id.kopds.kopkokobow.membership.application.MembershipService.WithdrawSukarelaCmd;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData.SettlementDirection;
import id.kopds.kopkokobow.membership.domain.MemberStatus;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.reporting.infrastructure.EscPosReceiptFormatter;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class MemberFlowTest {

    @Autowired
    private MembershipService membershipService;

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private ReportingQueryService reportingService;

    @Autowired
    private PdfReportWriter pdfWriter;

    @Autowired
    private EscPosReceiptFormatter escPosFormatter;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void registerEditWithdrawResignAndDeathClaimMaintainExactZeroBalance() {
        // 1. Register new member #901 with Pokok 100k + Wajib 15k + DAUK 15k + Sukarela 500k
        Money kasBefore = accountingService.getAccountBalances(2026).getOrDefault("1101", Money.ZERO);
        // Blank no_hp or tempat_tinggal must be rejected on registration
        assertThrows(DomainException.class, () -> membershipService.registerMember(new RegisterMemberCmd(
                901, 901, "Budi Uji", "", "Denpasar", LocalDate.of(2026, 3, 10),
                Money.of(100_000), Money.ZERO, Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), ""
        ), "bendahara"));
        assertThrows(DomainException.class, () -> membershipService.registerMember(new RegisterMemberCmd(
                901, 901, "Budi Uji", "081234567890", "  ", LocalDate.of(2026, 3, 10),
                Money.of(100_000), Money.ZERO, Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), ""
        ), "bendahara"));

        MemberActionResult reg = membershipService.registerMember(new RegisterMemberCmd(
                901, 901, "Budi Uji", " 081234567890 ", " Jl. Raya Puputan No. 10, Denpasar ", LocalDate.of(2026, 3, 10),
                Money.of(100_000), Money.of(15_000), Money.of(15_000), Money.of(500_000),
                AccountCode.KAS_TUNAI.code(), "Uji registrasi"
        ), "bendahara");

        Member m1 = reg.member();
        assertEquals("BUDI UJI", m1.nama());
        assertEquals("081234567890", m1.noHp());
        assertEquals("Jl. Raya Puputan No. 10, Denpasar", m1.tempatTinggal());
        assertEquals(Money.of(630_000), m1.savings().totalAll());
        Money kasAfterReg = accountingService.getAccountBalances(2026).getOrDefault("1101", Money.ZERO);
        assertEquals(kasBefore.plus(Money.of(630_000)), kasAfterReg);
        assertFalse(membershipService.getMemberHistory(m1.id()).isEmpty());
        assertBalanced();

        // 2. Duplicate no_anggota rejected
        assertThrows(DomainException.class, () -> membershipService.registerMember(new RegisterMemberCmd(
                901, 902, "Duplikat", "081200000000", "Denpasar", LocalDate.of(2026, 3, 10),
                Money.of(100_000), Money.ZERO, Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), ""
        ), "bendahara"));

        // 3. Edit profile
        Member edited = membershipService.updateProfile(
                m1.id(), "Budi Santoso Uji", "081987654321", "Jl. Sudirman No. 5, Denpasar",
                LocalDate.of(2026, 3, 1), "Alamat diperbarui"
        );
        assertEquals("BUDI SANTOSO UJI", edited.nama());
        assertEquals("081987654321", edited.noHp());
        assertEquals("Jl. Sudirman No. 5, Denpasar", edited.tempatTinggal());
        assertEquals("Alamat diperbarui", edited.catatan());

        // 4. Withdraw Sukarela leaving < minSaldoSukarela (50.000) MUST fail
        assertThrows(DomainException.class, () -> membershipService.withdrawSukarela(new WithdrawSukarelaCmd(
                m1.id(), Money.of(480_000), LocalDate.of(2026, 3, 12), AccountCode.KAS_TUNAI.code(), "Terlalu besar"
        ), "kasir"));

        // Valid withdrawal: 400.000 leaves 100.000 (>= 50.000)
        MemberActionResult wdr = membershipService.withdrawSukarela(new WithdrawSukarelaCmd(
                m1.id(), Money.of(400_000), LocalDate.of(2026, 3, 12), AccountCode.KAS_TUNAI.code(), "Tarik sebagian"
        ), "kasir");
        assertEquals(Money.of(100_000), wdr.member().savings().simpananSukarela());
        assertEquals(Money.of(400_000), wdr.netAmount());
        assertBalanced();

        // 5. Resignation with active loan: blocked without offset, succeeds with offset
        MemberActionResult reg2 = membershipService.registerMember(new RegisterMemberCmd(
                902, 902, "Sari Resign", "081200000902", "Denpasar", LocalDate.of(2026, 3, 15),
                Money.of(100_000), Money.of(2_400_000), Money.ZERO, Money.of(2_500_000),
                AccountCode.KAS_TUNAI.code(), ""
        ), "bendahara");
        Long m2Id = reg2.member().id();
        insertTestLoan("PK-TEST-902", m2Id, 2_000_000L);

        assertThrows(DomainException.class, () -> membershipService.processResignation(new ResignMemberCmd(
                m2Id, LocalDate.of(2026, 4, 1), false, false, AccountCode.KAS_TUNAI.code(), "Pindah kota"
        ), "bendahara"));

        long kasBeforeResign2 = accountingService.getAccountBalances(2026).getOrDefault("1101", Money.ZERO).rupiah();
        long tabMasukBefore2 = sumTabelaris(2026, 4, true);
        long tabKeluarBefore2 = sumTabelaris(2026, 4, false);

        MemberActionResult resigned = membershipService.processResignation(new ResignMemberCmd(
                m2Id, LocalDate.of(2026, 4, 1), true, false, AccountCode.KAS_TUNAI.code(), "Pindah kota"
        ), "bendahara");
        assertEquals(MemberStatus.KELUAR, resigned.member().status());
        assertEquals(902, resigned.member().noAnggota().value()); // archived, not deleted
        assertEquals(Money.ZERO, resigned.member().activeLoanPrincipal());
        assertEquals(Money.of(3_000_000), resigned.netAmount()); // 5.000.000 - 2.000.000 offset
        assertBalanced();

        long kasAfterResign2 = accountingService.getAccountBalances(2026).getOrDefault("1101", Money.ZERO).rupiah();
        long tabMasukAfter2 = sumTabelaris(2026, 4, true);
        long tabKeluarAfter2 = sumTabelaris(2026, 4, false);
        assertEquals(-3_000_000L, kasAfterResign2 - kasBeforeResign2);
        assertEquals(2_000_000L, tabMasukAfter2 - tabMasukBefore2);
        assertEquals(5_000_000L, tabKeluarAfter2 - tabKeluarBefore2);
        assertEquals(kasAfterResign2 - kasBeforeResign2, (tabMasukAfter2 - tabMasukBefore2) - (tabKeluarAfter2 - tabKeluarBefore2));
        List<TabelarisRow> keluarApr = reportingService.getTabelarisKasKeluar(2026, 4);
        assertTrue(keluarApr.stream().anyMatch(r -> r.description() != null && r.description().contains("Keluar anggota a/n: SARI RESIGN")));

        MemberExitInvoiceData inv2 = membershipService.getExitInvoiceData(m2Id, "I Dewa Putu Ariyoga").orElseThrow();
        assertEquals(SettlementDirection.REFUND_TO_MEMBER, inv2.direction());
        assertEquals(Money.of(5_000_000), inv2.totalSavingsRefunded());
        assertEquals(Money.of(2_000_000), inv2.totalLoanDue());
        assertEquals(Money.of(3_000_000), inv2.netCashToMember());
        assertNotNull(inv2.bkkVoucherNo());
        assertNotNull(inv2.bkmVoucherNo());
        assertValidPdf(pdfWriter.exportMemberExitInvoice(inv2));
        assertValidPdf(pdfWriter.exportMemberExitThermal80mm(inv2, 2));
        assertTrue(escPosFormatter.formatMemberExitBytes(inv2, 1, true).length > 100);
        assertTrue(escPosFormatter.formatMemberExitPreview(inv2, 1).contains("DIBAYARKAN KE ANGGOTA"));

        // 5b. Resignation with Savings < Loan + Bunga (member pays savings + extra top-up cash)
        MemberActionResult regTopUp = membershipService.registerMember(new RegisterMemberCmd(
                904, 904, "Wayan Topup", "081200000904", "Gianyar", LocalDate.of(2026, 3, 16),
                Money.of(100_000), Money.of(1_000_000), Money.of(200_000), Money.of(500_000),
                AccountCode.KAS_TUNAI.code(), ""
        ), "bendahara"); // total refundable with APJAK/CRPJAK = 1.800.000
        Long m4Id = regTopUp.member().id();
        insertTestLoan("PK-TEST-904", m4Id, 3_000_000L);
        Money bungaTopUp = Money.of(45_000); // total loan due = 3.045.000; shortfall = 1.245.000

        // Must fail without top-up or with wrong top-up
        assertThrows(DomainException.class, () -> membershipService.processResignation(new ResignMemberCmd(
                m4Id, LocalDate.of(2026, 4, 2), true, true, AccountCode.KAS_TUNAI.code(), "Tutup usaha", bungaTopUp, Money.ZERO
        ), "bendahara"));
        assertThrows(DomainException.class, () -> membershipService.processResignation(new ResignMemberCmd(
                m4Id, LocalDate.of(2026, 4, 2), true, true, AccountCode.KAS_TUNAI.code(), "Tutup usaha", bungaTopUp, Money.of(1_000_000)
        ), "bendahara"));

        long kasBefore4 = accountingService.getAccountBalances(2026).getOrDefault("1101", Money.ZERO).rupiah();
        long tabMasukBefore4 = sumTabelaris(2026, 4, true);
        long tabKeluarBefore4 = sumTabelaris(2026, 4, false);

        MemberActionResult topUpRes = membershipService.processResignation(new ResignMemberCmd(
                m4Id, LocalDate.of(2026, 4, 2), true, true, AccountCode.KAS_TUNAI.code(), "Tutup usaha",
                bungaTopUp, Money.of(1_245_000)
        ), "bendahara");
        assertEquals(MemberStatus.KELUAR, topUpRes.member().status());
        assertEquals(Money.ZERO, topUpRes.member().activeLoanPrincipal());
        assertEquals(Money.of(1_245_000), topUpRes.netAmount());
        assertBalanced();

        long kasAfter4 = accountingService.getAccountBalances(2026).getOrDefault("1101", Money.ZERO).rupiah();
        long tabMasukAfter4 = sumTabelaris(2026, 4, true);
        long tabKeluarAfter4 = sumTabelaris(2026, 4, false);
        assertEquals(1_245_000L, kasAfter4 - kasBefore4);
        assertEquals(3_045_000L, tabMasukAfter4 - tabMasukBefore4);
        assertEquals(1_800_000L, tabKeluarAfter4 - tabKeluarBefore4);
        assertEquals(kasAfter4 - kasBefore4, (tabMasukAfter4 - tabMasukBefore4) - (tabKeluarAfter4 - tabKeluarBefore4));

        MemberExitInvoiceData inv4 = membershipService.getExitInvoiceData(m4Id, "I Dewa Putu Ariyoga").orElseThrow();
        assertEquals(SettlementDirection.TOPUP_FROM_MEMBER, inv4.direction());
        assertTrue(inv4.includeCrpjak());
        assertEquals(Money.of(1_800_000), inv4.totalSavingsRefunded());
        assertEquals(Money.of(3_045_000), inv4.totalLoanDue());
        assertEquals(Money.of(1_245_000), inv4.memberTopUpCash());
        assertEquals(1, inv4.settledLoans().size());
        assertEquals(bungaTopUp, inv4.settledLoans().getFirst().bungaPelunasan());
        assertValidPdf(pdfWriter.exportMemberExitInvoice(inv4));
        assertValidPdf(pdfWriter.exportMemberExitThermal80mm(inv4, 1));
        assertTrue(escPosFormatter.formatMemberExitPreview(inv4, 1).contains("TOP-UP DARI ANGGOTA"));

        // 5c. Resignation break-even (Savings == Loan == 2.000.000): both Tabelaris sides still show gross 2.000.000
        MemberActionResult regEven = membershipService.registerMember(new RegisterMemberCmd(
                905, 905, "Kadek Impas", "081200000905", "Tabanan", LocalDate.of(2026, 3, 17),
                Money.of(100_000), Money.of(1_900_000), Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), ""
        ), "bendahara");
        Long m5Id = regEven.member().id();
        insertTestLoan("PK-TEST-905", m5Id, 2_000_000L);

        long kasBefore5 = accountingService.getAccountBalances(2026).getOrDefault("1101", Money.ZERO).rupiah();
        long tabMasukBefore5 = sumTabelaris(2026, 4, true);
        long tabKeluarBefore5 = sumTabelaris(2026, 4, false);

        MemberActionResult evenRes = membershipService.processResignation(new ResignMemberCmd(
                m5Id, LocalDate.of(2026, 4, 3), true, true, AccountCode.KAS_TUNAI.code(), "Impas"
        ), "bendahara");
        assertEquals(Money.ZERO, evenRes.netAmount());
        assertBalanced();

        assertEquals(0L, accountingService.getAccountBalances(2026).getOrDefault("1101", Money.ZERO).rupiah() - kasBefore5);
        assertEquals(2_000_000L, sumTabelaris(2026, 4, true) - tabMasukBefore5);
        assertEquals(2_000_000L, sumTabelaris(2026, 4, false) - tabKeluarBefore5);
        MemberExitInvoiceData inv5 = membershipService.getExitInvoiceData(m5Id, "I Dewa Putu Ariyoga").orElseThrow();
        assertEquals(SettlementDirection.BREAK_EVEN, inv5.direction());
        assertValidPdf(pdfWriter.exportMemberExitInvoice(inv5));

        // 6. Death claim with CRPPU loan cover + CRPJAK santunan
        MemberActionResult reg3 = membershipService.registerMember(new RegisterMemberCmd(
                903, 903, "Made Klaim", "081200000903", "Badung", LocalDate.of(2026, 3, 15),
                Money.of(100_000), Money.of(2_400_000), Money.of(500_000), Money.ZERO,
                AccountCode.KAS_TUNAI.code(), ""
        ), "bendahara");
        Long m3Id = reg3.member().id();
        insertTestLoan("PK-TEST-903", m3Id, 3_000_000L);

        MemberActionResult claim = membershipService.processDeathClaim(new DeathClaimCmd(
                m3Id, LocalDate.of(2026, 4, 5), Money.of(7_000_000), true,
                AccountCode.KAS_TUNAI.code(), "Putu Ahli Waris", "Santunan jiwa"
        ), "ketua");
        assertEquals(MemberStatus.MENINGGAL, claim.member().status());
        assertEquals(Money.ZERO, claim.member().activeLoanPrincipal());
        assertEquals(Money.of(9_500_000), claim.netAmount()); // 2.500.000 core savings + 7.000.000 santunan
        assertBalanced();

        // 7. Paginated search & status filter + exact NO_URUT match
        var activeOnly = membershipService.searchMembers("", MemberSearchBy.NAMA, MemberStatus.AKTIF, 1, 20);
        assertTrue(activeOnly.items().stream().allMatch(m -> m.status() == MemberStatus.AKTIF));

        var keluarExact = membershipService.searchMembers("902", MemberSearchBy.NO_URUT, MemberStatus.KELUAR, 1, 20);
        assertEquals(1L, keluarExact.totalItems());
        assertEquals(902, keluarExact.items().getFirst().noAnggota().value());

        var meninggals = membershipService.searchMembers("903", MemberSearchBy.NO_ANGGOTA, MemberStatus.MENINGGAL, 1, 20);
        assertEquals(1L, meninggals.totalItems());
        assertEquals(MemberStatus.MENINGGAL, meninggals.items().getFirst().status());
    }

    private void insertTestLoan(String noPk, Long memberId, long sisaPokok) {
        jdbc.sql("""
                INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                                   tenor_bulan, suku_bunga_persen, atb_bulanan, sisa_pokok_awal_tahun, sisa_pokok, status)
                VALUES (:noPk, :mid, 'REGULER', 'OPERATIONAL', :pokok, '2026-03-20', 20, 1.5, :atb, 0, :pokok, 'BERJALAN')
                """)
                .param("noPk", noPk)
                .param("mid", memberId)
                .param("pokok", sisaPokok)
                .param("atb", sisaPokok / 20)
                .update();
    }

    private long sumTabelaris(int fiscalYear, int month, boolean masuk) {
        List<TabelarisRow> rows = masuk
                ? reportingService.getTabelarisKasMasuk(fiscalYear, month)
                : reportingService.getTabelarisKasKeluar(fiscalYear, month);
        return rows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
    }

    private void assertValidPdf(byte[] bytes) {
        assertNotNull(bytes);
        assertTrue(bytes.length > 500, "PDF terlalu kecil: " + bytes.length);
        assertEquals("%PDF-", new String(bytes, 0, 5, StandardCharsets.US_ASCII));
    }

    private void assertBalanced() {
        AccountingService.NeracaSnapshot neraca = accountingService.getNeracaSnapshot(2026);
        assertTrue(neraca.isBalanced(), "Neraca tidak seimbang! Selisih = " + neraca.selisih().formatRupiah());
        assertEquals(Money.ZERO, neraca.selisih());
    }
}
