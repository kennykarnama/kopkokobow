package id.kopds.kopkokobow.settings.infrastructure;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.funding.application.KomparadorService;
import id.kopds.kopkokobow.funding.application.KomparadorService.PayChecklistCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.ReceiveCapitalCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.TranchePayInput;
import id.kopds.kopkokobow.funding.domain.LenderType;
import id.kopds.kopkokobow.lending.application.LendingService;
import id.kopds.kopkokobow.lending.application.LendingService.SubmitLoanCmd;
import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.lending.domain.LoanType;
import id.kopds.kopkokobow.membership.application.LoketCollectionService;
import id.kopds.kopkokobow.membership.application.LoketCollectionService.CollectPaymentCmd;
import id.kopds.kopkokobow.membership.application.LoketCollectionService.LoanPaymentInput;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.treasury.application.TreasuryService;
import id.kopds.kopkokobow.treasury.application.TreasuryService.SubmitExpenseCmd;
import id.kopds.kopkokobow.treasury.application.TreasuryService.TransferCmd;
import id.kopds.kopkokobow.treasury.domain.TransferDirection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * Opt-in balanced simulation seeder for Bendahara & Sekretaris UAT testing (Jan–Oct 2026).
 * Only runs when launched explicitly with --kopkokobow.seed-simulation=true AND when the target schema is empty.
 */
@Component
@Order(100)
@ConditionalOnProperty(name = "kopkokobow.seed-simulation", havingValue = "true")
public class SimulationDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulationDataSeeder.class);
    private static final int FY = 2026;
    private static final Money WAJIB = Money.of(15_000);
    private static final Money APJAK = Money.of(15_000);
    private static final Money POKOK = Money.of(100_000);

    private final JdbcClient jdbc;
    private final AccountingService accountingService;
    private final MembershipService membershipService;
    private final LoketCollectionService loketService;
    private final LendingService lendingService;
    private final KomparadorService komparadorService;
    private final TreasuryService treasuryService;

    public SimulationDataSeeder(
            JdbcClient jdbc,
            AccountingService accountingService,
            MembershipService membershipService,
            LoketCollectionService loketService,
            LendingService lendingService,
            KomparadorService komparadorService,
            TreasuryService treasuryService
    ) {
        this.jdbc = jdbc;
        this.accountingService = accountingService;
        this.membershipService = membershipService;
        this.loketService = loketService;
        this.lendingService = lendingService;
        this.komparadorService = komparadorService;
        this.treasuryService = treasuryService;
    }

    @Override
    public void run(ApplicationArguments args) {
        long existingMembers = jdbc.sql("SELECT COUNT(*) FROM members").query(Long.class).single();
        if (existingMembers > 0) {
            log.info("Schema sudah terisi ({} anggota), skip seed simulasi.", existingMembers);
            return;
        }

        log.info("Memulai seed data simulasi Koperasi DHS (Jan–Okt 2026)...");

        // 1. Opening Liquidity (2026-01-01) -> Kas 150M + BRI 350M = Dana Cadangan 500M
        accountingService.postJournal(JournalEntry.create(
                "OB-SIM-2026-001", LocalDate.of(FY, 1, 1), FY, "OPENING_BALANCE",
                "Saldo Awal Simulasi Koperasi DHS TA 2026",
                "SIMULASI", "OPENING", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(150_000_000), null, "Saldo Awal Kas Tunai"),
                        JournalLine.debit(AccountCode.BANK_BRI.code(), Money.of(350_000_000), null, "Saldo Awal Bank BRI"),
                        JournalLine.credit(AccountCode.DANA_CADANGAN.code(), Money.of(500_000_000), null, "Modal Awal / Dana Cadangan")
                )
        ));

        // 2. Register 12 Members (with Sumbawa contacts)
        Member m1 = reg(1, "I Gede Suweca", "081236000101", "Jl. Yos Sudarso No. 12, Seketeng", LocalDate.of(FY, 1, 2), Money.ZERO, true);
        Member m2 = reg(2, "Komang Karmanta", "081236000102", "Kel. Brang Biji, Sumbawa", LocalDate.of(FY, 1, 2), Money.ZERO, true);
        Member m3 = reg(3, "Ni Luh Putu Sari", "081236000103", "Kel. Lempeh, Sumbawa", LocalDate.of(FY, 1, 2), Money.ZERO, true);
        Member m4 = reg(4, "I Ketut Budha, S.Pd", "081236000104", "Kel. Uma Sima, Sumbawa", LocalDate.of(FY, 1, 2), Money.ZERO, true);
        Member m5 = reg(5, "Made Wardana", "081236000105", "Kel. Bugis, Sumbawa", LocalDate.of(FY, 1, 2), Money.ZERO, true);
        Member m6 = reg(6, "I Wayan Sudarta", "081236000106", "Kel. Pekat, Sumbawa", LocalDate.of(FY, 1, 2), Money.ZERO, true);
        Member m7 = reg(7, "Gusti Ayu Putu Natih", "081236000107", "Kel. Samapuin, Sumbawa", LocalDate.of(FY, 1, 2), Money.ZERO, true);
        Member m8 = reg(8, "Dewa Gd. Anom Putra", "081236000108", "Kel. Seketeng, Sumbawa", LocalDate.of(FY, 1, 2), Money.ZERO, true);
        Member m9 = reg(9, "Kadek Budiariani", "081236000109", "Jl. Diponegoro No. 4, Sumbawa", LocalDate.of(FY, 6, 10), Money.ZERO, false);
        Member m10 = reg(10, "Ni Putu Eka Lestari", "081236000110", "Kel. Brang Bara, Sumbawa", LocalDate.of(FY, 8, 5), Money.ZERO, false);
        Member m11 = reg(11, "I Nyoman Sinta", "081236000111", "Kel. Uma Sima, Sumbawa", LocalDate.of(FY, 1, 2), Money.of(5_000_000), true);
        Member m12 = reg(12, "Luh De Widyani", "081236000112", "Kel. Lempeh, Sumbawa", LocalDate.of(FY, 3, 1), Money.ZERO, false);

        // 3. Realize Loans 1–4 early in 2026 so monthly installment tracking populates Jan–Oct
        LoanApplication l1 = lendingService.submitAndRealizeImmediately(new SubmitLoanCmd(
                m1.id(), LoanType.REGULER, Money.of(20_000_000), LocalDate.of(FY, 1, 10),
                20, 1.5, 1.0, 2.0, 0.0, 1.0, null, Money.ZERO,
                AccountCode.BANK_BRI.code(), "Modal usaha toko sembako"
        ), "bendahara");

        LoanApplication l2 = lendingService.submitAndRealizeImmediately(new SubmitLoanCmd(
                m5.id(), LoanType.REGULER, Money.of(15_000_000), LocalDate.of(FY, 2, 8),
                15, 1.5, 1.0, 1.5, 0.0, 1.0, null, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "Renovasi warung makan"
        ), "bendahara");

        LoanApplication l3 = lendingService.submitAndRealizeImmediately(new SubmitLoanCmd(
                m6.id(), LoanType.REGULER, Money.of(50_000_000), LocalDate.of(FY, 1, 15),
                40, 1.5, 1.0, 4.0, 0.0, 1.0, null, Money.ZERO,
                AccountCode.BANK_BRI.code(), "Pembelian kendaraan operasional"
        ), "bendahara");

        // Short-term loan (3X) disbursed May 10 -> past maturity Aug 10 in Oct 2026
        lendingService.submitAndRealizeImmediately(new SubmitLoanCmd(
                m7.id(), LoanType.JANGKA_PENDEK, Money.of(10_000_000), LocalDate.of(FY, 5, 10),
                3, 1.5, 0.0, 0.0, 0.0, 0.0, null, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "Pinjaman sementara modal panen"
        ), "bendahara");

        // 4. Monthly Loket Collections (Jan–Oct 2026) — mixes dues & loan installments cleanly!
        // Member 1: paid Jan–Oct + loan Feb–Oct (Lunas & Lancar!)
        for (int m = 1; m <= 10; m++) {
            List<LoanPaymentInput> lp = m >= 2
                    ? List.of(new LoanPaymentInput(l1.id(), Money.of(1_000_000), Money.of(300_000)))
                    : List.of();
            payLoket(m1.id(), LocalDate.of(FY, m, 6), List.of(m), lp);
        }
        // Members 2, 3, 4, 11: paid Jan–Oct cleanly
        payDuesMonthly(m2.id(), 1, 10, 7);
        payDuesRapel(m3.id(), LocalDate.of(FY, 3, 10), List.of(1, 2, 3));
        payDuesRapel(m3.id(), LocalDate.of(FY, 6, 10), List.of(4, 5, 6));
        payDuesRapel(m3.id(), LocalDate.of(FY, 10, 8), List.of(7, 8, 9, 10));
        payDuesMonthly(m4.id(), 1, 10, 9);
        payDuesMonthly(m11.id(), 1, 10, 11);

        // Member 5: paid Jan–Sep (missing Oct -> 1 month unpaid!), loan paid Mar–Sep (missing Oct!)
        for (int m = 1; m <= 9; m++) {
            List<LoanPaymentInput> lp = m >= 3
                    ? List.of(new LoanPaymentInput(l2.id(), Money.of(1_000_000), Money.of(225_000)))
                    : List.of();
            payLoket(m5.id(), LocalDate.of(FY, m, 10), List.of(m), lp);
        }

        // Member 6: paid Jan–Aug (missing Sep–Oct -> 2 months unpaid!), loan paid Feb–Aug (missing Sep–Oct!)
        for (int m = 1; m <= 8; m++) {
            List<LoanPaymentInput> lp = m >= 2
                    ? List.of(new LoanPaymentInput(l3.id(), Money.of(1_250_000), Money.of(750_000)))
                    : List.of();
            payLoket(m6.id(), LocalDate.of(FY, m, 12), List.of(m), lp);
        }

        // Member 7: paid Jan–Jul (missing Aug–Oct -> 3 months unpaid, great for 3-month rapel test!)
        payDuesMonthly(m7.id(), 1, 7, 14);

        // Member 8: paid Jan–Sep (missing Oct)
        payDuesMonthly(m8.id(), 1, 9, 15);

        // Member 9 (joined Jun 2026): paid Jun–Oct (Jan–May blank!)
        payDuesMonthly(m9.id(), 6, 10, 16);

        // Member 10 (joined Aug 2026): paid Aug–Sep (missing Oct; Jan–Jul blank!)
        payDuesMonthly(m10.id(), 8, 9, 17);

        // Member 12 (joined Mar 2026): paid Mar–Oct (Jan–Feb blank; no loan yet!)
        payDuesMonthly(m12.id(), 3, 10, 18);

        // 5. October 2026 New Loans (for Daftar Peminjam Oktober 2026 aggregation!) & 1 Pending Approval
        lendingService.submitAndRealizeImmediately(new SubmitLoanCmd(
                m8.id(), LoanType.REGULER, Money.of(10_000_000), LocalDate.of(FY, 10, 5),
                10, 1.5, 1.0, 1.0, 0.0, 1.0, null, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "Tambahan modal dagang Oktober"
        ), "bendahara");

        lendingService.submitAndRealizeImmediately(new SubmitLoanCmd(
                m2.id(), LoanType.REGULER, Money.of(30_000_000), LocalDate.of(FY, 10, 12),
                40, 1.5, 1.0, 4.0, 0.0, 1.0, null, Money.ZERO,
                AccountCode.BANK_BRI.code(), "Biaya pendidikan & renovasi rumah"
        ), "bendahara");

        lendingService.submitApplication(new SubmitLoanCmd(
                m9.id(), LoanType.REGULER, Money.of(25_000_000), LocalDate.of(FY, 10, 18),
                20, 1.5, 1.0, 2.0, 0.0, 1.0, null, Money.ZERO,
                AccountCode.BANK_BRI.code(), "Pengajuan menunggu persetujuan pengurus"
        ), "kasir");

        // 6. Two Pihak Ketiga / Komparador Tranches
        komparadorService.receiveCapital(new ReceiveCapitalCmd(
                null, "Putu Maria Sumbawati", LenderType.INDIVIDU, "PMS-4000K-2026",
                Money.of(200_000_000), Money.of(4_000_000), Money.of(2_000_000), 50,
                LocalDate.of(FY, 10, 7), AccountCode.BANK_BRI.code(), "Kelurahan Uma Sima"
        ), "bendahara");

        var k2 = komparadorService.receiveCapital(new ReceiveCapitalCmd(
                null, "Koperasi Bhinneka Warga", LenderType.KOPERASI, "KBW-5000K-2026",
                Money.of(50_000_000), Money.of(5_000_000), Money.of(750_000), 10,
                LocalDate.of(FY, 7, 5), AccountCode.BANK_BRI.code(), "Sumbawa Besar"
        ), "bendahara");

        komparadorService.payMonthlyChecklist(new PayChecklistCmd(
                LocalDate.of(FY, 8, 5), AccountCode.BANK_BRI.code(),
                List.of(new TranchePayInput(k2.tranche().id(), Money.of(5_000_000), Money.of(750_000), false))
        ), "bendahara");
        komparadorService.payMonthlyChecklist(new PayChecklistCmd(
                LocalDate.of(FY, 9, 5), AccountCode.BANK_BRI.code(),
                List.of(new TranchePayInput(k2.tranche().id(), Money.of(5_000_000), Money.of(750_000), false))
        ), "bendahara");

        // 7. Treasury: 1 Bank BRI transfer, 1 approved operational expense, 1 pending expense request
        treasuryService.transferKasBank(new TransferCmd(
                TransferDirection.SETOR_KE_BANK, Money.of(25_000_000), LocalDate.of(FY, 9, 20),
                "Setor tunai Kas Loket ke rekening Bank BRI"
        ), "bendahara");

        treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                LocalDate.of(FY, 10, 3), AccountCode.BEBAN_BO_BU.code(), AccountCode.KAS_TUNAI.code(),
                Money.of(1_250_000), "Pembelian ATK, kertas struk thermal 80mm & konsumsi rapat"
        ), "bendahara", UserRole.BENDAHARA);

        treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                LocalDate.of(FY, 10, 20), AccountCode.DANA_SOSIAL.code(), AccountCode.BANK_BRI.code(),
                Money.of(6_500_000), "Usulan bantuan sosial anggota (menunggu ACC pengurus)"
        ), "kasir", UserRole.KASIR);

        // 8. One voided/reversed Loket receipt so Sekretaris sees BOTH Tercatat & Dibatalkan in Monitor Transaksi
        var wrongReceipt = loketService.collectPayment(new CollectPaymentCmd(
                m11.id(), FY, LocalDate.of(FY, 10, 14), AccountCode.KAS_TUNAI.code(),
                List.of(), Money.ZERO, Money.ZERO, Money.of(250_000), List.of()
        ), "kasir");
        loketService.voidReceipt(wrongReceipt.journalId(), "Simulasi koreksi salah nominal input", "bendahara");

        var neraca = accountingService.getNeracaSnapshot(FY);
        log.info("Seed simulasi selesai! 12 anggota, 7 pinjaman, 2 tranche Komparador. Neraca SEIMBANG={} (selisih={})",
                neraca.isBalanced(), neraca.selisih().formatRupiah());
    }

    private Member reg(int no, String nama, String hp, String alamat, LocalDate joinDate, Money sukarela, boolean pre2026) {
        Member m = membershipService.registerMember(new RegisterMemberCmd(
                no, no, nama, hp, alamat, joinDate,
                POKOK, Money.ZERO, Money.ZERO, sukarela,
                AccountCode.KAS_TUNAI.code(), "Data simulasi UAT"
        ), "bendahara").member();
        if (pre2026) {
            jdbc.sql("UPDATE members SET tgl_gabung = '2024-06-01' WHERE id = :id").param("id", m.id()).update();
        }
        return m;
    }

    private void payDuesMonthly(Long memberId, int fromMonth, int toMonth, int day) {
        for (int m = fromMonth; m <= toMonth; m++) {
            payLoket(memberId, LocalDate.of(FY, m, Math.min(day, 28)), List.of(m), List.of());
        }
    }

    private void payDuesRapel(Long memberId, LocalDate date, List<Integer> months) {
        payLoket(memberId, date, months, List.of());
    }

    private void payLoket(Long memberId, LocalDate date, List<Integer> months, List<LoanPaymentInput> loans) {
        loketService.collectPayment(new CollectPaymentCmd(
                memberId, FY, date, AccountCode.KAS_TUNAI.code(),
                months, WAJIB, APJAK, Money.ZERO, loans
        ), "bendahara");
    }
}
