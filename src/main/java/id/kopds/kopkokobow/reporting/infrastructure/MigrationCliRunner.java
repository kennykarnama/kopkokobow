package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.accounting.domain.JournalRepository;
import id.kopds.kopkokobow.reporting.application.ExcelMigrationService;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.MigrationAnomaly;
import id.kopds.kopkokobow.reporting.domain.MigrationDryRunReport;
import id.kopds.kopkokobow.reporting.domain.MigrationExecutionResult;
import id.kopds.kopkokobow.reporting.domain.MigrationMode;
import id.kopds.kopkokobow.reporting.domain.MigrationVerificationReport.CheckResult;
import id.kopds.kopkokobow.reporting.domain.PeriodSnapshotSummary;
import id.kopds.kopkokobow.shared.domain.Money;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Headless CLI runner for the existing ExcelMigrationService pipeline.
 * Activated strictly when {@code --kopkokobow.migrate.dir=...},
 * {@code --kopkokobow.opening-balance.values=...},
 * {@code --kopkokobow.reclassify.voucher=...}, or
 * {@code --kopkokobow.reclassify-sukarela-shu.file=...} is supplied.
 */
@Component
@ConditionalOnExpression("!'${kopkokobow.migrate.dir:}'.isBlank() || !'${kopkokobow.opening-balance.values:}'.isBlank() || !'${kopkokobow.reclassify.voucher:}'.isBlank() || !'${kopkokobow.reclassify-sukarela-shu.file:}'.isBlank()")
public class MigrationCliRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MigrationCliRunner.class);

    private final ExcelMigrationService migrationService;
    private final AccountingService accountingService;
    private final JournalRepository journalRepository;
    private final PeriodGovernanceService periodGovernanceService;
    private final ReportingQueryService reportingService;
    private final AuditLogService auditLogService;
    private final JdbcClient jdbc;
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

    @Value("${kopkokobow.reclassify-sukarela-shu.file:}")
    private String reclassifySukarelaFile;

    @Value("${kopkokobow.reclassify-sukarela-shu.fy:2026}")
    private int reclassifySukarelaFy;

    public MigrationCliRunner(
            ExcelMigrationService migrationService,
            AccountingService accountingService,
            JournalRepository journalRepository,
            PeriodGovernanceService periodGovernanceService,
            ReportingQueryService reportingService,
            AuditLogService auditLogService,
            JdbcClient jdbc,
            ConfigurableApplicationContext context
    ) {
        this.migrationService = migrationService;
        this.accountingService = accountingService;
        this.journalRepository = journalRepository;
        this.periodGovernanceService = periodGovernanceService;
        this.reportingService = reportingService;
        this.auditLogService = auditLogService;
        this.jdbc = jdbc;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        int exitCode = 0;
        try {
            if (reclassifySukarelaFile != null && !reclassifySukarelaFile.isBlank()) {
                runReclassifySukarelaShu();
            } else if (reclassifyVoucher != null && !reclassifyVoucher.isBlank()) {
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

    private void runReclassifySukarelaShu() throws Exception {
        int fy = reclassifySukarelaFy;
        String capVoucher = "RAT-SHU-" + (fy - 1) + "-SUKARELA";
        String openVoucher = "SALDO-AWAL-" + fy;
        System.out.println("=== KOPERASI DHS SUKARELA SHU-" + (fy - 1) + " RECLASSIFICATION ===");

        if (journalRepository.findByVoucherNo(capVoucher).isPresent()) {
            System.out.println("Voucher " + capVoucher + " sudah ada — tidak ada perubahan (idempotent skip).");
            System.out.println("RESULT: SUKARELA_SHU_ALREADY_APPLIED");
            return;
        }

        Path xlsx = Path.of(reclassifySukarelaFile.trim());
        if (!Files.exists(xlsx)) {
            throw new IllegalArgumentException("File Excel tidak ditemukan: " + xlsx.toAbsolutePath());
        }

        record MemberRef(long id, int noAnggota, String nama) {}
        Map<Integer, MemberRef> memberByNo = new HashMap<>();
        Map<String, MemberRef> memberByNormName = new HashMap<>();
        jdbc.sql("SELECT id, no_anggota, nama FROM members").query((rs, rowNum) -> {
            MemberRef ref = new MemberRef(rs.getLong("id"), rs.getInt("no_anggota"), rs.getString("nama"));
            memberByNo.put(ref.noAnggota(), ref);
            String normNama = normalizeMemberName(ref.nama());
            if (!normNama.isEmpty()) {
                memberByNormName.put(normNama, ref);
            }
            return null;
        }).list();

        Map<Integer, Long> shuByNoAnggota = new LinkedHashMap<>();
        Map<Integer, Long> memberNoToId = new HashMap<>();
        long totalShu = 0L;
        try (InputStream in = Files.newInputStream(xlsx); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet("TA " + fy);
            if (sheet == null) {
                throw new IllegalArgumentException("Sheet 'TA " + fy + "' tidak ditemukan di " + xlsx);
            }
            for (int r = 6; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                Integer urt = readIntCell(row.getCell(0));
                Integer agt = readIntCell(row.getCell(1));
                String nama = readStringCell(row.getCell(2));
                if (urt == null || agt == null || nama.isBlank() || nama.matches("\\d+") || nama.toUpperCase().contains("JUMLAH")) {
                    continue;
                }
                long skrFy = Math.round(readDoubleCell(row.getCell(10)));
                if (skrFy > 0L) {
                    MemberRef ref = memberByNormName.get(normalizeMemberName(nama));
                    if (ref == null) {
                        ref = memberByNo.get(agt);
                    }
                    if (ref == null) {
                        throw new IllegalStateException("Anggota #" + agt + " (" + nama + ") tidak ditemukan di database!");
                    }
                    if (shuByNoAnggota.containsKey(ref.noAnggota())) {
                        throw new IllegalStateException("Duplikat anggota saat reklasifikasi Sukarela SHU: #"
                                + ref.noAnggota() + " (" + ref.nama() + ") dari baris Excel R" + (r + 1) + " ('" + nama + "')");
                    }
                    shuByNoAnggota.put(ref.noAnggota(), skrFy);
                    memberNoToId.put(ref.noAnggota(), ref.id());
                    totalShu += skrFy;
                }
            }
        }
        if (totalShu <= 0L) {
            throw new IllegalStateException("Tidak ditemukan nominal Sukarela SHU pada kolom K sheet 'TA " + fy + "'.");
        }
        System.out.println("Parsed " + shuByNoAnggota.size() + " members, total Sukarela SHU " + (fy - 1) + " = " + Money.of(totalShu).formatRupiah());

        JournalEntry opening = journalRepository.findByVoucherNo(openVoucher)
                .orElseThrow(() -> new IllegalStateException("Jurnal " + openVoucher + " tidak ditemukan."));
        long open2101Cr = opening.lines().stream()
                .filter(l -> AccountCode.SIMPANAN_SUKARELA.code().equals(l.accountCode()))
                .mapToLong(l -> l.credit().rupiah() - l.debit().rupiah())
                .sum();
        if (open2101Cr < totalShu) {
            throw new IllegalStateException("Saldo 2101 pada " + openVoucher + " (" + open2101Cr + ") lebih kecil dari total SHU (" + totalShu + ").");
        }

        // Update SALDO-AWAL-<fy>: shift totalShu from Cr 2101 to Cr 3301 (keeps total Dr == Cr exactly)
        List<JournalLine> newOpenLines = new ArrayList<>();
        boolean updated2101 = false;
        boolean updated3301 = false;
        for (JournalLine l : opening.lines()) {
            if (AccountCode.SIMPANAN_SUKARELA.code().equals(l.accountCode()) && !updated2101) {
                long rem = (l.credit().rupiah() - l.debit().rupiah()) - totalShu;
                updated2101 = true;
                if (rem > 0L) {
                    newOpenLines.add(JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), Money.of(rem), l.memberId(),
                            "Saldo Awal " + fy + " (excl. SHU " + (fy - 1) + ")"));
                }
            } else if (AccountCode.SHU_TAHUN_BERJALAN.code().equals(l.accountCode()) && !updated3301) {
                long next3301 = (l.credit().rupiah() - l.debit().rupiah()) + totalShu;
                updated3301 = true;
                newOpenLines.add(JournalLine.credit(AccountCode.SHU_TAHUN_BERJALAN.code(), Money.of(next3301), l.memberId(),
                        "SHU RAT " + (fy - 1) + " dialokasikan ke Simpanan Sukarela"));
            } else {
                newOpenLines.add(new JournalLine(null, l.accountCode(), l.debit(), l.credit(), l.memberId(), l.memo()));
            }
        }
        if (!updated3301) {
            newOpenLines.add(JournalLine.credit(AccountCode.SHU_TAHUN_BERJALAN.code(), Money.of(totalShu), null,
                    "SHU RAT " + (fy - 1) + " dialokasikan ke Simpanan Sukarela"));
        }

        String reason = "Pisah kapitalisasi SHU RAT " + (fy - 1) + " (" + Money.of(totalShu).formatRupiah()
                + ") dari SALDO-AWAL-" + fy + " ke jurnal " + capVoucher + " agar kolom Sukarela "
                + (fy - 1) + "/" + fy + " di Nominatif 1771-V akurat";
        boolean wasLocked = periodGovernanceService.getLockStatus(fy, 1).isLocked();
        if (wasLocked) {
            periodGovernanceService.unlockForRevision(fy, 1, reason, actor);
        }

        journalRepository.deleteByJournalTypeAndFiscalYear("OPENING_BALANCE", fy);
        accountingService.postJournal(JournalEntry.create(
                opening.voucherNo(), opening.entryDate(), opening.fiscalYear(), "OPENING_BALANCE",
                opening.description(), opening.referenceType(), opening.referenceId(), actor, newOpenLines
        ));

        List<JournalLine> capLines = new ArrayList<>();
        capLines.add(JournalLine.debit(AccountCode.SHU_TAHUN_BERJALAN.code(), Money.of(totalShu), null,
                "Kapitalisasi SHU RAT TA " + (fy - 1) + " ke Simpanan Sukarela"));
        for (Map.Entry<Integer, Long> e : shuByNoAnggota.entrySet()) {
            capLines.add(JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), Money.of(e.getValue()),
                    memberNoToId.get(e.getKey()),
                    "Kapitalisasi SHU " + (fy - 1) + " ke Sukarela #" + String.format("%03d", e.getKey())));
        }
        accountingService.postJournal(JournalEntry.create(
                capVoucher, LocalDate.of(fy, 1, 2), fy, "SHU_PRIOR_CAPITALIZATION",
                "Kapitalisasi SHU RAT TA " + (fy - 1) + " ke Simpanan Sukarela (Non-Tunai)",
                "SHU_PRIOR", String.valueOf(fy - 1), actor, capLines
        ));

        if (wasLocked) {
            periodGovernanceService.lockAndSnapshot(fy, 1, reason, actor);
        }
        auditLogService.record(actor, "SUKARELA_SHU_RECLASSIFIED", "JOURNAL", capVoucher, reason);

        var neraca = accountingService.getNeracaSnapshot(fy);
        var nom = reportingService.getNominatifSimpanan(fy);
        long sumPrev = nom.stream().mapToLong(r -> r.sukarelaPrev().rupiah()).sum();
        long sumFy = nom.stream().mapToLong(r -> r.sukarelaFy().rupiah()).sum();
        long sumTot = nom.stream().mapToLong(r -> r.sukarela().rupiah()).sum();
        System.out.println("Neraca Balanced=" + neraca.isBalanced() + " | Selisih=" + neraca.selisih().formatRupiah());
        System.out.println("Nominatif 1771-V: active=" + nom.size()
                + " | Sukarela " + (fy - 1) + "=" + Money.of(sumPrev).formatRupiah()
                + " | Sukarela " + fy + "=" + Money.of(sumFy).formatRupiah()
                + " | Total=" + Money.of(sumTot).formatRupiah());
        System.out.println("RESULT: SUKARELA_SHU_RECLASSIFIED");
    }

    private Integer readIntCell(Cell c) {
        if (c == null) return null;
        if (c.getCellType() == CellType.NUMERIC) return (int) Math.round(c.getNumericCellValue());
        if (c.getCellType() == CellType.STRING) {
            String s = c.getStringCellValue().trim();
            if (s.matches("\\d+")) return Integer.parseInt(s);
        }
        return null;
    }

    private double readDoubleCell(Cell c) {
        if (c == null) return 0.0;
        if (c.getCellType() == CellType.NUMERIC || c.getCellType() == CellType.FORMULA) {
            try { return c.getNumericCellValue(); } catch (Exception ignored) { return 0.0; }
        }
        if (c.getCellType() == CellType.STRING) {
            String s = c.getStringCellValue().replace(",", "").replace(" ", "").trim();
            try { return Double.parseDouble(s); } catch (Exception ignored) { return 0.0; }
        }
        return 0.0;
    }

    private String readStringCell(Cell c) {
        if (c == null) return "";
        if (c.getCellType() == CellType.STRING) return c.getStringCellValue().trim();
        if (c.getCellType() == CellType.NUMERIC) return String.valueOf((long) c.getNumericCellValue());
        return "";
    }

    private static String normalizeMemberName(String raw) {
        if (raw == null) return "";
        return raw.trim().replaceAll("\\s+", " ").toUpperCase(java.util.Locale.ROOT);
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
