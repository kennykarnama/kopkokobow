package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.reporting.application.ExcelMigrationService;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.domain.MigrationAnomaly;
import id.kopds.kopkokobow.reporting.domain.MigrationDryRunReport;
import id.kopds.kopkokobow.reporting.domain.MigrationExecutionResult;
import id.kopds.kopkokobow.reporting.domain.MigrationMode;
import id.kopds.kopkokobow.reporting.domain.MigrationVerificationReport.CheckResult;
import id.kopds.kopkokobow.reporting.domain.PeriodSnapshotSummary;
import id.kopds.kopkokobow.shared.domain.Money;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Headless CLI runner for the existing ExcelMigrationService pipeline.
 * Activated strictly when {@code --kopkokobow.migrate.dir=...},
 * {@code --kopkokobow.opening-balance.values=...}, or
 * {@code --kopkokobow.reclassify.voucher=...} is supplied.
 */
@Component
@ConditionalOnExpression("!'${kopkokobow.migrate.dir:}'.isBlank() || !'${kopkokobow.opening-balance.values:}'.isBlank() || !'${kopkokobow.reclassify.voucher:}'.isBlank()")
public class MigrationCliRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MigrationCliRunner.class);

    private final ExcelMigrationService migrationService;
    private final AccountingService accountingService;
    private final PeriodGovernanceService periodGovernanceService;
    private final ConfigurableApplicationContext context;

    @Value("${kopkokobow.migrate.dir:}")
    private String migrateDir;

    @Value("${kopkokobow.migrate.mode:FULL_YTD_REPLAY}")
    private String modeName;

    @Value("${kopkokobow.migrate.fy:2026}")
    private int fiscalYear;

    @Value("${kopkokobow.migrate.cutover-month:9}")
    private int cutoverMonth;

    @Value("${kopkokobow.migrate.lock:true}")
    private boolean lockPeriods;

    @Value("${kopkokobow.migrate.dry-run:false}")
    private boolean dryRunOnly;

    @Value("${kopkokobow.migrate.report-out:}")
    private String reportOut;

    @Value("${kopkokobow.migrate.actor:migration-cli}")
    private String actor;

    @Value("${kopkokobow.opening-balance.values:}")
    private String openingBalanceValues;

    @Value("${kopkokobow.opening-balance.fy:2026}")
    private int openingBalanceFy;

    @Value("${kopkokobow.opening-balance.reason:}")
    private String openingBalanceReason;

    @Value("${kopkokobow.reclassify.voucher:}")
    private String reclassifyVoucher;

    @Value("${kopkokobow.reclassify.date:}")
    private String reclassifyDate;

    @Value("${kopkokobow.reclassify.ref-id:}")
    private String reclassifyRefId;

    @Value("${kopkokobow.reclassify.debit:}")
    private String reclassifyDebit;

    @Value("${kopkokobow.reclassify.credit:}")
    private String reclassifyCredit;

    @Value("${kopkokobow.reclassify.amount:0}")
    private long reclassifyAmount;

    @Value("${kopkokobow.reclassify.description:}")
    private String reclassifyDescription;

    @Value("${kopkokobow.reclassify.debit-memo:}")
    private String reclassifyDebitMemo;

    @Value("${kopkokobow.reclassify.credit-memo:}")
    private String reclassifyCreditMemo;

    @Value("${kopkokobow.reclassify.reason:}")
    private String reclassifyReason;

    public MigrationCliRunner(
            ExcelMigrationService migrationService,
            AccountingService accountingService,
            PeriodGovernanceService periodGovernanceService,
            ConfigurableApplicationContext context
    ) {
        this.migrationService = migrationService;
        this.accountingService = accountingService;
        this.periodGovernanceService = periodGovernanceService;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        int exitCode = 0;
        try {
            if (reclassifyVoucher != null && !reclassifyVoucher.isBlank()) {
                runReclassification();
            } else if (openingBalanceValues != null && !openingBalanceValues.isBlank()) {
                runOpeningBalanceAdjustment();
            } else {
                exitCode = runMigration();
            }
        } catch (Exception e) {
            log.error("Migration CLI failed: {}", e.getMessage(), e);
            System.out.println("RESULT: ERROR - " + e.getMessage());
            exitCode = 3;
        }
        int finalCode = exitCode;
        System.exit(SpringApplication.exit(context, () -> finalCode));
    }

    private void runReclassification() {
        System.out.println("=== KOPERASI DHS RECLASSIFICATION (REVISION WORKFLOW) ===");
        LocalDate date = LocalDate.parse(reclassifyDate.trim());
        int fy = date.getYear();
        int month = date.getMonthValue();
        String reason = reclassifyReason.trim();
        String desc = (reclassifyDescription == null || reclassifyDescription.isBlank()) ? reason : reclassifyDescription.trim();
        String drMemo = (reclassifyDebitMemo == null || reclassifyDebitMemo.isBlank()) ? desc : reclassifyDebitMemo.trim();
        String crMemo = (reclassifyCreditMemo == null || reclassifyCreditMemo.isBlank()) ? desc : reclassifyCreditMemo.trim();

        boolean wasLocked = periodGovernanceService.getLockStatus(fy, month).isLocked();
        if (wasLocked) {
            periodGovernanceService.unlockForRevision(fy, month, reason, actor);
        }
        JournalEntry saved = accountingService.postJournal(JournalEntry.create(
                reclassifyVoucher.trim(),
                date,
                fy,
                "ADJUSTMENT",
                desc,
                "RECLASSIFICATION",
                reclassifyRefId == null ? "" : reclassifyRefId.trim(),
                actor,
                List.of(
                        JournalLine.debit(reclassifyDebit.trim(), Money.of(reclassifyAmount), null, drMemo),
                        JournalLine.credit(reclassifyCredit.trim(), Money.of(reclassifyAmount), null, crMemo)
                )
        ));
        PeriodSnapshotSummary snap = null;
        if (wasLocked) {
            snap = periodGovernanceService.lockAndSnapshot(fy, month, reason, actor);
        }
        System.out.println("Posted=" + saved.voucherNo()
                + " | Date=" + saved.entryDate()
                + " | Amount=" + saved.totalDebit().formatRupiah()
                + (snap != null ? " | Relocked v" + snap.version() + " checksum=" + snap.checksumSha256() : ""));

        AccountingService.NeracaSnapshot neraca = accountingService.getNeracaSnapshot(fy);
        System.out.println("--- LIVE NERACA " + fy + " ---");
        System.out.println("Balanced=" + neraca.isBalanced()
                + " | Aktiva=" + neraca.totalAktiva().formatRupiah()
                + " | Kewajiban+Cad=" + neraca.totalKewajibanCadangan().formatRupiah()
                + " | Ekuitas=" + neraca.totalEkuitas().formatRupiah()
                + " | Selisih=" + neraca.selisih().formatRupiah());
        for (AccountingService.AccountLine l : neraca.liabilitiesAndReserves()) {
            if ("2103".equals(l.code())) {
                System.out.println("  [L] " + l.code() + " " + l.name() + " = " + l.balance().formatRupiah());
            }
        }
        for (AccountingService.AccountLine l : neraca.equities()) {
            if ("3301".equals(l.code())) {
                System.out.println("  [E] " + l.code() + " " + l.name() + " = " + l.balance().formatRupiah());
            }
        }
        AccountingService.PhuSnapshot phu = accountingService.getPhuSnapshot(fy);
        for (AccountingService.AccountLine l : phu.expenses()) {
            if ("5103".equals(l.code())) {
                System.out.println("  [X] " + l.code() + " " + l.name() + " = " + l.balance().formatRupiah());
            }
        }
        System.out.println("RESULT: RECLASSIFICATION_SUCCESS");
    }

    private void runOpeningBalanceAdjustment() {
        System.out.println("=== KOPERASI DHS OPENING BALANCE ADJUSTMENT ===");
        Map<String, Money> updates = new LinkedHashMap<>();
        for (String pair : openingBalanceValues.split(",")) {
            String trimmed = pair.trim();
            if (trimmed.isEmpty()) continue;
            String[] kv = trimmed.split("=");
            if (kv.length != 2) {
                throw new IllegalArgumentException("Invalid opening-balance entry: " + trimmed);
            }
            updates.put(kv[0].trim(), Money.of(Long.parseLong(kv[1].trim())));
        }
        String reason = (openingBalanceReason == null || openingBalanceReason.isBlank())
                ? "Penyesuaian saldo awal via CLI"
                : openingBalanceReason.trim();
        ExcelMigrationService.OpeningBalanceSnapshot after =
                migrationService.updateOpeningBalances(openingBalanceFy, updates, reason, actor);

        System.out.println("Voucher=" + after.voucherNo()
                + " | Provisional=" + after.provisional()
                + " | Opening Aktiva=" + after.totalAktiva().formatRupiah()
                + " | Opening Pasiva=" + after.totalPasiva().formatRupiah()
                + " | Selisih=" + after.selisih().formatRupiah());

        AccountingService.NeracaSnapshot neraca = accountingService.getNeracaSnapshot(openingBalanceFy);
        System.out.println("--- LIVE NERACA " + openingBalanceFy + " ---");
        System.out.println("Balanced=" + neraca.isBalanced()
                + " | Aktiva=" + neraca.totalAktiva().formatRupiah()
                + " | Kewajiban+Cad=" + neraca.totalKewajibanCadangan().formatRupiah()
                + " | Ekuitas=" + neraca.totalEkuitas().formatRupiah()
                + " | Selisih=" + neraca.selisih().formatRupiah());
        for (AccountingService.AccountLine l : neraca.assets()) {
            System.out.println("  [A] " + l.code() + " " + l.name() + " = " + l.balance().formatRupiah());
        }
        for (AccountingService.AccountLine l : neraca.liabilitiesAndReserves()) {
            System.out.println("  [L] " + l.code() + " " + l.name() + " = " + l.balance().formatRupiah());
        }
        for (AccountingService.AccountLine l : neraca.equities()) {
            System.out.println("  [E] " + l.code() + " " + l.name() + " = " + l.balance().formatRupiah());
        }
        System.out.println("RESULT: OPENING_BALANCE_UPDATED");
    }

    private int runMigration() throws Exception {
        Path dir = Path.of(migrateDir);
        MigrationMode mode = MigrationMode.valueOf(modeName.trim().toUpperCase());
        System.out.println("=== KOPERASI DHS MIGRATION PIPELINE ===");
        System.out.println("Dir=" + dir.toAbsolutePath() + " | Mode=" + mode + " | FY=" + fiscalYear
                + " | CutoverMonth=" + cutoverMonth + " | DryRun=" + dryRunOnly + " | Lock=" + lockPeriods);

        MigrationDryRunReport dry = migrationService.dryRun(dir, mode, fiscalYear, cutoverMonth);
        System.out.println("--- DRY RUN SUMMARY ---");
        System.out.println("Members=" + dry.memberCount()
                + " | Dues=" + dry.duesCount()
                + " | Loans(CO)=" + dry.carryoverLoanCount()
                + " | Loans(New)=" + dry.newYearLoanCount()
                + " | KomparadorTranches=" + dry.komparadorTrancheCount()
                + " | TabelarisMasukMonths=" + dry.tabelarisMasukMonthCount()
                + " | TabelarisKeluarMonths=" + dry.tabelarisKeluarMonthCount());
        System.out.println("Opening Neraca: Aktiva=" + dry.openingTotalAktiva().formatRupiah()
                + " | Kewajiban+Cad=" + dry.openingTotalKewajibanCadangan().formatRupiah()
                + " | Ekuitas=" + dry.openingTotalEkuitas().formatRupiah()
                + " | Selisih=" + dry.openingNeracaSelisih().formatRupiah());
        System.out.println("Anomalies: BLOCKING=" + dry.blockingErrorCount()
                + " | DRIFT/WARN=" + dry.formulaDriftCount()
                + " | AUTO_FIXED=" + dry.autoFixedCount());
        for (MigrationAnomaly a : dry.anomalies()) {
            System.out.println("  [" + a.severity() + "] " + a.code()
                    + " (" + a.fileName() + " R" + a.rowNumber() + "): " + a.message());
        }

        if (dry.hasBlockingErrors()) {
            System.out.println("RESULT: BLOCKED (" + dry.blockingErrorCount() + " blocking errors)");
            return 2;
        }
        if (dryRunOnly) {
            System.out.println("RESULT: DRY_RUN_OK (0 blocking errors)");
            return 0;
        }

        System.out.println("--- EXECUTING MIGRATION ---");
        MigrationExecutionResult res = migrationService.executeMigration(
                dir, mode, fiscalYear, cutoverMonth, lockPeriods, actor);
        System.out.println("Executed: rolledBack=" + res.rolledBack()
                + " | members=" + res.memberCount()
                + " | dues=" + res.duesCount()
                + " | loansCO=" + res.carryoverLoanCount()
                + " | loansNew=" + res.newYearLoanCount()
                + " | loanPayments=" + res.loanPaymentCount()
                + " | kompTranches=" + res.komparadorTrancheCount()
                + " | kompPayments=" + res.komparadorPaymentCount()
                + " | journals=" + res.journalCount()
                + " | lockedMonths=" + res.lockedMonthsCount());
        System.out.println("--- 7-CHECK PARITY VERIFICATION (" + res.verification().passedCount()
                + "/" + res.verification().applicableCount() + ") ---");
        for (CheckResult c : res.verification().checks()) {
            String tag = c.skipped() ? "SKIP" : (c.passed() ? "PASS" : "FAIL");
            System.out.println("  [" + tag + "] #" + c.checkNo() + " " + c.title() + " :: " + c.summary());
            for (String diff : c.discrepancies()) {
                System.out.println("         - " + diff);
            }
        }
        if (reportOut != null && !reportOut.isBlank()) {
            Path outPath = Path.of(reportOut);
            if (outPath.getParent() != null) {
                Files.createDirectories(outPath.getParent());
            }
            Files.writeString(outPath, res.verification().toHtmlReport(), StandardCharsets.UTF_8);
            System.out.println("HTML report written to: " + outPath.toAbsolutePath());
        }
        if (res.rolledBack() || !res.verification().allPassed()) {
            System.out.println("RESULT: FAILED_AND_ROLLED_BACK");
            return 1;
        }
        System.out.println("RESULT: MIGRATION_SUCCESS");
        return 0;
    }
}
