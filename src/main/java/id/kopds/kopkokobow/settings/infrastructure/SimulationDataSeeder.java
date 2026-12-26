package id.kopds.kopkokobow.settings.infrastructure;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService.AttachmentUpload;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.funding.application.KomparadorService;
import id.kopds.kopkokobow.funding.application.KomparadorService.CreateLenderCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.PayChecklistCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.ReceiveCapitalCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.TranchePayInput;
import id.kopds.kopkokobow.funding.domain.KomparadorLender;
import id.kopds.kopkokobow.funding.domain.KomparadorRepository;
import id.kopds.kopkokobow.funding.domain.LenderType;
import id.kopds.kopkokobow.funding.domain.TrancheStatus;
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
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

/**
 * Opt-in balanced simulation seeder for Bendahara & Sekretaris UAT testing (Jan–Oct 2026).
 * Includes previous (carryover 2024/2025) member loans, carryover & new 2026 Pihak Ketiga (Komparador) tranches,
 * Jan–Oct batch Pihak Ketiga payments (including one completing LUNAS), and sample receipt proof attachments.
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
    private final KomparadorRepository komparadorRepository;
    private final TreasuryService treasuryService;
    private final TransactionAttachmentService attachmentService;

    public SimulationDataSeeder(
            JdbcClient jdbc,
            AccountingService accountingService,
            MembershipService membershipService,
            LoketCollectionService loketService,
            LendingService lendingService,
            KomparadorService komparadorService,
            KomparadorRepository komparadorRepository,
            TreasuryService treasuryService,
            TransactionAttachmentService attachmentService
    ) {
        this.jdbc = jdbc;
        this.accountingService = accountingService;
        this.membershipService = membershipService;
        this.loketService = loketService;
        this.lendingService = lendingService;
        this.komparadorService = komparadorService;
        this.komparadorRepository = komparadorRepository;
        this.treasuryService = treasuryService;
        this.attachmentService = attachmentService;
    }

    @Override
    public void run(ApplicationArguments args) {
        long existingMembers = jdbc.sql("SELECT COUNT(*) FROM members").query(Long.class).single();
        if (existingMembers > 0) {
            log.info("Schema sudah terisi ({} anggota), skip seed simulasi.", existingMembers);
            return;
        }

        log.info("Memulai seed data simulasi lengkap Koperasi DHS (Jan–Okt 2026)...");

        // 1. Balanced Opening Balance (2026-01-01):
        //    Aktiva:  Kas 150M + BRI 350M + Piutang SP Carryover 31M (12M + 10M + 9M) = 531M
        //    Pasiva:  Hutang P3 Carryover 102.5M (77.5M + 25M) + Dana Cadangan 428.5M = 531M
        accountingService.postJournal(JournalEntry.create(
                "OB-SIM-2026-001", LocalDate.of(FY, 1, 1), FY, "OPENING_BALANCE",
                "Saldo Awal Simulasi Koperasi DHS TA 2026 (termasuk pinjaman & modal P3 carryover)",
                "SIMULASI", "OPENING", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(150_000_000), null, "Saldo Awal Kas Tunai"),
                        JournalLine.debit(AccountCode.BANK_BRI.code(), Money.of(350_000_000), null, "Saldo Awal Bank BRI"),
                        JournalLine.debit(AccountCode.PIUTANG_SP.code(), Money.of(31_000_000), null, "Saldo Awal Piutang SP (3 PK 2024–2025)"),
                        JournalLine.credit(AccountCode.HUTANG_KOMPARADOR.code(), Money.of(102_500_000), null, "Saldo Awal Hutang Pihak ke-3 (2 Tranche 2025)"),
                        JournalLine.credit(AccountCode.DANA_CADANGAN.code(), Money.of(428_500_000), null, "Modal Awal / Dana Cadangan")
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

        // 3. Three Previous Loans (CARRYOVER_2025, total opening sisa = 12M + 10M + 9M = 31M)
        //    - PK-2025-001 (m2): normal Jan–Sep, early full payoff in Oct -> LUNAS (PK="L")
        //    - PK-2025-002 (m3): rapel payments (2x Feb, 3x May, 1x Aug), missing Sep–Oct -> unpaid markers
        //    - PK-2025-003 (m4): paid Jan–Jun, missed Jul–Oct -> matured Sep 2026 -> yellow JATUH TEMPO
        Long lCarry1 = insertCarryoverLoan("PK-2025-001", m2.id(), LocalDate.of(2025, 5, 15), 20, 20_000_000L, 12_000_000L);
        Long lCarry2 = insertCarryoverLoan("PK-2025-002", m3.id(), LocalDate.of(2024, 9, 10), 25, 25_000_000L, 10_000_000L);
        Long lCarry3 = insertCarryoverLoan("PK-2025-003", m4.id(), LocalDate.of(2025, 11, 5), 10, 10_000_000L, 9_000_000L);

        // 4. Realize New 2026 Loans 1–4 early in 2026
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

        // 5. Monthly Loket Collections (Jan–Oct 2026)
        // Member 1: dues Jan–Oct + new loan Feb–Oct (Lunas & Lancar!)
        for (int m = 1; m <= 10; m++) {
            List<LoanPaymentInput> lp = m >= 2
                    ? List.of(new LoanPaymentInput(l1.id(), Money.of(1_000_000), Money.of(300_000)))
                    : List.of();
            payLoket(m1.id(), LocalDate.of(FY, m, 6), List.of(m), lp);
        }

        // Member 2: dues Jan–Oct + carryover PK-2025-001 (Jan–Sep 1M+300k, Oct early full payoff 3M+300k -> LUNAS, PK="L")
        for (int m = 1; m <= 10; m++) {
            long payPokok = (m == 10) ? 3_000_000L : 1_000_000L;
            payLoket(m2.id(), LocalDate.of(FY, m, 7), List.of(m),
                    List.of(new LoanPaymentInput(lCarry1, Money.of(payPokok), Money.of(300_000))));
        }

        // Member 3: rapel dues + carryover PK-2025-002 rapel loan payments (2x Feb, 3x May, 1x Aug; missing Sep–Oct)
        payLoket(m3.id(), LocalDate.of(FY, 2, 10), List.of(1, 2),
                List.of(new LoanPaymentInput(lCarry2, Money.of(2_000_000), Money.of(750_000))));
        payLoket(m3.id(), LocalDate.of(FY, 5, 10), List.of(3, 4, 5),
                List.of(new LoanPaymentInput(lCarry2, Money.of(3_000_000), Money.of(1_125_000))));
        payLoket(m3.id(), LocalDate.of(FY, 8, 10), List.of(6, 7, 8),
                List.of(new LoanPaymentInput(lCarry2, Money.of(1_000_000), Money.of(375_000))));
        payDuesRapel(m3.id(), LocalDate.of(FY, 10, 8), List.of(9, 10));

        // Member 4: dues Jan–Oct + carryover PK-2025-003 (paid Jan–Jun 1M+150k, missed Jul–Oct -> JATUH TEMPO!)
        for (int m = 1; m <= 10; m++) {
            List<LoanPaymentInput> lp = m <= 6
                    ? List.of(new LoanPaymentInput(lCarry3, Money.of(1_000_000), Money.of(150_000)))
                    : List.of();
            payLoket(m4.id(), LocalDate.of(FY, m, 9), List.of(m), lp);
        }

        // Member 11: paid Jan–Oct cleanly
        payDuesMonthly(m11.id(), 1, 10, 11);

        // Member 5: paid Jan–Sep (missing Oct), loan paid Mar–Sep (missing Oct)
        for (int m = 1; m <= 9; m++) {
            List<LoanPaymentInput> lp = m >= 3
                    ? List.of(new LoanPaymentInput(l2.id(), Money.of(1_000_000), Money.of(225_000)))
                    : List.of();
            payLoket(m5.id(), LocalDate.of(FY, m, 10), List.of(m), lp);
        }

        // Member 6: paid Jan–Aug (missing Sep–Oct), loan paid Feb–Aug (missing Sep–Oct)
        for (int m = 1; m <= 8; m++) {
            List<LoanPaymentInput> lp = m >= 2
                    ? List.of(new LoanPaymentInput(l3.id(), Money.of(1_250_000), Money.of(750_000)))
                    : List.of();
            payLoket(m6.id(), LocalDate.of(FY, m, 12), List.of(m), lp);
        }

        // Member 7: paid Jan–Jul (missing Aug–Oct)
        payDuesMonthly(m7.id(), 1, 7, 14);
        // Member 8: paid Jan–Sep (missing Oct)
        payDuesMonthly(m8.id(), 1, 9, 15);
        // Member 9 (joined Jun 2026): paid Jun–Oct
        payDuesMonthly(m9.id(), 6, 10, 16);
        // Member 10 (joined Aug 2026): paid Aug–Sep (missing Oct)
        payDuesMonthly(m10.id(), 8, 9, 17);
        // Member 12 (joined Mar 2026): paid Mar–Oct
        payDuesMonthly(m12.id(), 3, 10, 18);

        // 6. October 2026 New Loans + 1 Pending Approval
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

        // 7. Five Pihak Ketiga / Komparador Tranches (2 Carryover 2025 + 3 New 2026)
        //    Carryover opening sisa = 77.5M + 25M = 102.5M (matches OB-SIM-2026-001 Cr 2102!)
        Long kCarry1 = insertCarryoverTranche(
                "I Wayan Suardana", LenderType.INDIVIDU, "Jl. Garuda No. 18, Sumbawa",
                "IWS-2500K-2025", 100_000_000L, 2_500_000L, 1_000_000L,
                9, 77_500_000L, 40, LocalDate.of(2025, 3, 10)
        );
        Long kCarry2 = insertCarryoverTranche(
                "KSP Sinar Bali Sumbawa", LenderType.KOPERASI, "Jl. Hasanuddin No. 7, Sumbawa",
                "KSP-5000K-2025", 50_000_000L, 5_000_000L, 500_000L,
                5, 25_000_000L, 10, LocalDate.of(2025, 7, 5)
        );

        var kNewMay = komparadorService.receiveCapital(new ReceiveCapitalCmd(
                null, "Ni Made Astuti", LenderType.INDIVIDU, "NMA-3000K-2026",
                Money.of(60_000_000), Money.of(3_000_000), Money.of(600_000), 20,
                LocalDate.of(FY, 5, 8), AccountCode.BANK_BRI.code(), "Kel. Brang Biji, Sumbawa"
        ), "bendahara");

        var kNewJul = komparadorService.receiveCapital(new ReceiveCapitalCmd(
                null, "Koperasi Bhinneka Warga", LenderType.KOPERASI, "KBW-5000K-2026",
                Money.of(50_000_000), Money.of(5_000_000), Money.of(750_000), 10,
                LocalDate.of(FY, 7, 5), AccountCode.BANK_BRI.code(), "Sumbawa Besar"
        ), "bendahara");

        komparadorService.receiveCapital(new ReceiveCapitalCmd(
                null, "Putu Maria Sumbawati", LenderType.INDIVIDU, "PMS-4000K-2026",
                Money.of(200_000_000), Money.of(4_000_000), Money.of(2_000_000), 50,
                LocalDate.of(FY, 10, 7), AccountCode.BANK_BRI.code(), "Kelurahan Uma Sima"
        ), "bendahara");

        // 8. Monthly Pihak Ketiga Batch Payments (Jan–Oct 2026, day 5 via Bank BRI)
        for (int m = 1; m <= 5; m++) {
            komparadorService.payMonthlyChecklist(new PayChecklistCmd(
                    LocalDate.of(FY, m, 5), AccountCode.BANK_BRI.code(),
                    List.of(
                            new TranchePayInput(kCarry1, Money.of(2_500_000), Money.of(1_000_000), false),
                            new TranchePayInput(kCarry2, Money.of(5_000_000), Money.of(500_000), m == 5)
                    )
            ), "bendahara");
        }
        for (int m = 6; m <= 7; m++) {
            komparadorService.payMonthlyChecklist(new PayChecklistCmd(
                    LocalDate.of(FY, m, 5), AccountCode.BANK_BRI.code(),
                    List.of(
                            new TranchePayInput(kCarry1, Money.of(2_500_000), Money.of(1_000_000), false),
                            new TranchePayInput(kNewMay.tranche().id(), Money.of(3_000_000), Money.of(600_000), false)
                    )
            ), "bendahara");
        }
        for (int m = 8; m <= 10; m++) {
            komparadorService.payMonthlyChecklist(new PayChecklistCmd(
                    LocalDate.of(FY, m, 5), AccountCode.BANK_BRI.code(),
                    List.of(
                            new TranchePayInput(kCarry1, Money.of(2_500_000), Money.of(1_000_000), false),
                            new TranchePayInput(kNewMay.tranche().id(), Money.of(3_000_000), Money.of(600_000), false),
                            new TranchePayInput(kNewJul.tranche().id(), Money.of(5_000_000), Money.of(750_000), false)
                    )
            ), "bendahara");
        }

        // 9. Treasury Transactions + Sample Receipt Proof Attachments (May & October 2026)
        var expMay = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                LocalDate.of(FY, 5, 14), AccountCode.BEBAN_BO_BU.code(), AccountCode.KAS_TUNAI.code(),
                Money.of(850_000), "Konsumsi & fotokopi rapat bulanan Mei 2026"
        ), "bendahara", UserRole.BENDAHARA);
        attachmentService.attach(expMay.journalId(), expMay.id(),
                new AttachmentUpload("nota-rapat-mei.png", "image/png",
                        generateSampleReceiptPng("NOTA WARUNG & FOTOKOPI", "14 Mei 2026", "Rp 850.000", "Konsumsi & fotokopi rapat bulanan KSP DHS")),
                "bendahara");

        treasuryService.transferKasBank(new TransferCmd(
                TransferDirection.SETOR_KE_BANK, Money.of(25_000_000), LocalDate.of(FY, 9, 20),
                "Setor tunai Kas Loket ke rekening Bank BRI"
        ), "bendahara");

        var expOct = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                LocalDate.of(FY, 10, 3), AccountCode.BEBAN_BO_BU.code(), AccountCode.KAS_TUNAI.code(),
                Money.of(1_250_000), "Pembelian ATK, kertas struk thermal 80mm & konsumsi rapat"
        ), "bendahara", UserRole.BENDAHARA);
        attachmentService.attach(expOct.journalId(), expOct.id(),
                new AttachmentUpload("nota-atk-oktober.png", "image/png",
                        generateSampleReceiptPng("NOTA TOKO ATK SUMBAWA", "03 Oktober 2026", "Rp 1.250.000", "ATK kantor, kertas struk thermal 80mm & konsumsi")),
                "bendahara");

        var transferOct = treasuryService.transferKasBank(new TransferCmd(
                TransferDirection.SETOR_KE_BANK, Money.of(20_000_000), LocalDate.of(FY, 10, 15),
                "Setor tunai loket Oktober ke Bank BRI"
        ), "bendahara");
        attachmentService.attach(transferOct.journalId(), null,
                new AttachmentUpload("slip-setor-bri-okt.png", "image/png",
                        generateSampleReceiptPng("SLIP SETORAN TUNAI BANK BRI", "15 Oktober 2026", "Rp 20.000.000", "Setoran kas loket ke rekening KSP DHS")),
                "bendahara");

        treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                LocalDate.of(FY, 10, 20), AccountCode.DANA_SOSIAL.code(), AccountCode.BANK_BRI.code(),
                Money.of(6_500_000), "Usulan bantuan sosial anggota (menunggu ACC pengurus)"
        ), "kasir", UserRole.KASIR);

        // 10. One voided/reversed Loket receipt for Monitor Transaksi
        var wrongReceipt = loketService.collectPayment(new CollectPaymentCmd(
                m11.id(), FY, LocalDate.of(FY, 10, 14), AccountCode.KAS_TUNAI.code(),
                List.of(), Money.ZERO, Money.ZERO, Money.of(250_000), List.of()
        ), "kasir");
        loketService.voidReceipt(wrongReceipt.journalId(), "Simulasi koreksi salah nominal input", "bendahara");

        var neraca = accountingService.getNeracaSnapshot(FY);
        log.info("Seed simulasi selesai! 12 anggota, 3 pinjaman carryover + 6 baru (+1 pending), 5 tranche Komparador (2 carryover + 3 baru, 10 batch pembayaran), 3 bukti lampiran. Neraca SEIMBANG={} (selisih={})",
                neraca.isBalanced(), neraca.selisih().formatRupiah());
    }

    private Long insertCarryoverLoan(String noPk, Long memberId, LocalDate tglRealisasi, int tenorBulan, long pokokAwal, long sisaAwal) {
        long atb = Math.round((double) pokokAwal / tenorBulan);
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                                   tenor_bulan, suku_bunga_persen, atb_bulanan, sisa_pokok_awal_tahun, sisa_pokok, status)
                VALUES (:noPk, :mid, 'REGULER', 'CARRYOVER_2025', :pokok, :tgl,
                        :tenor, 1.5, :atb, :sisaAwal, :sisaAwal, 'BERJALAN')
                """)
                .param("noPk", noPk)
                .param("mid", memberId)
                .param("pokok", pokokAwal)
                .param("tgl", tglRealisasi.toString())
                .param("tenor", tenorBulan)
                .param("atb", atb)
                .param("sisaAwal", sisaAwal)
                .update(kh, "id");
        return kh.getKey().longValue();
    }

    private Long insertCarryoverTranche(
            String lenderName, LenderType jenis, String alamat,
            String kodeTranche, long pokokAwal, long cicilanBulanan, long bungaBulanan,
            int angsuranKe, long sisaPokok, int tenorBulan, LocalDate tglMulai
    ) {
        KomparadorLender lender = komparadorService.createLender(new CreateLenderCmd(lenderName, jenis, alamat));
        return komparadorRepository.insertTranche(
                lender.id(),
                kodeTranche,
                Money.of(pokokAwal),
                Money.of(cicilanBulanan),
                Money.of(bungaBulanan),
                angsuranKe,
                Money.of(sisaPokok),
                tenorBulan,
                tglMulai,
                TrancheStatus.AKTIF
        );
    }

    private byte[] generateSampleReceiptPng(String title, String dateStr, String amountStr, String note) {
        BufferedImage img = new BufferedImage(900, 560, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(248, 250, 252));
            g.fillRect(0, 0, 900, 560);

            g.setColor(Color.WHITE);
            g.fillRect(40, 40, 820, 480);
            g.setColor(new Color(30, 58, 138));
            g.drawRect(40, 40, 820, 480);
            g.fillRect(40, 40, 820, 74);

            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
            g.drawString(title, 70, 86);

            g.setColor(new Color(15, 23, 42));
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 18));
            g.drawString("Koperasi Simpan Pinjam Dana Hidup Sejahtera (DHS)", 70, 165);
            g.drawString("Tanggal Transaksi : " + dateStr, 70, 215);
            g.drawString("Keterangan        : " + note, 70, 255);

            g.setColor(new Color(224, 231, 255));
            g.fillRect(70, 295, 760, 80);
            g.setColor(new Color(30, 58, 138));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 30));
            g.drawString("TOTAL : " + amountStr, 100, 346);

            g.setColor(new Color(100, 116, 139));
            g.setFont(new Font(Font.SANS_SERIF, Font.ITALIC, 15));
            g.drawString("BUKTI SIMULASI UAT — Ganti dengan foto nota asli pada transaksi operasional.", 70, 445);
            g.drawString("Status: TERBAYAR / DIVERIFIKASI", 70, 480);
        } finally {
            g.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Gagal membuat gambar bukti simulasi: " + e.getMessage(), e);
        }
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
