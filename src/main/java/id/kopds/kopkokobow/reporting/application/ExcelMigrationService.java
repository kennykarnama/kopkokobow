package id.kopds.kopkokobow.reporting.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.accounting.domain.JournalRepository;
import id.kopds.kopkokobow.reporting.domain.DuesCoverageAllocator;
import id.kopds.kopkokobow.reporting.domain.DuesCoverageAllocator.AllocatedDuesSlot;
import id.kopds.kopkokobow.reporting.domain.DuesCoverageAllocator.CashDuesPayment;
import id.kopds.kopkokobow.reporting.domain.ExcelImportPreview;
import id.kopds.kopkokobow.reporting.domain.ExcelImportResult;
import id.kopds.kopkokobow.reporting.domain.ImportedDuesEntry;
import id.kopds.kopkokobow.reporting.domain.ImportedKomparador;
import id.kopds.kopkokobow.reporting.domain.ImportedLoan;
import id.kopds.kopkokobow.reporting.domain.ImportedMember;
import id.kopds.kopkokobow.reporting.domain.MigrationAnomaly;
import id.kopds.kopkokobow.reporting.domain.MigrationAnomaly.Severity;
import id.kopds.kopkokobow.reporting.domain.MigrationDryRunReport;
import id.kopds.kopkokobow.reporting.domain.MigrationDryRunReport.MonthFlowPreview;
import id.kopds.kopkokobow.reporting.domain.MigrationExecutionResult;
import id.kopds.kopkokobow.reporting.domain.MigrationMode;
import id.kopds.kopkokobow.reporting.domain.MigrationVerificationReport;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.LoanWithMonthlyPayments;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.MemberSnapshot;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.SupplementKomparadorTranche;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.TabelarisExcelLine;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.TabelarisMonthBlock;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelWorkbookParser;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ExcelMigrationService {

    private static final Pattern TRANCHE_PATTERN = Pattern.compile("^(.*?)\\((\\d+)\\s*[xX](?:\\s*lunas)?\\)(.*)$", Pattern.CASE_INSENSITIVE);
    public static final Set<String> SUBLEDGER_OPENING_ACCOUNTS = Set.of("1201", "3101", "3102", "3103", "2101", "2201", "2102");
    public static final List<String> EDITABLE_OPENING_ACCOUNTS = List.of(
            "1101", "1102", "2202", "2103", "2301", "2302", "2303", "2304", "2305", "2306", "3201"
    );

    private final PoiExcelWorkbookParser parser;
    private final JdbcClient jdbc;
    private final JournalRepository journalRepository;
    private final AccountingService accountingService;
    private final ReportingQueryService reportingService;
    private final PeriodGovernanceService periodGovernanceService;
    private final AuditLogService auditLogService;
    private final ExcelMigrationVerifier verifier;

    public ExcelMigrationService(
            PoiExcelWorkbookParser parser,
            JdbcClient jdbc,
            JournalRepository journalRepository,
            AccountingService accountingService,
            ReportingQueryService reportingService,
            PeriodGovernanceService periodGovernanceService,
            AuditLogService auditLogService,
            ExcelMigrationVerifier verifier
    ) {
        this.parser = parser;
        this.jdbc = jdbc;
        this.journalRepository = journalRepository;
        this.accountingService = accountingService;
        this.reportingService = reportingService;
        this.periodGovernanceService = periodGovernanceService;
        this.auditLogService = auditLogService;
        this.verifier = verifier;
    }

    public boolean canRunMigration() {
        return journalRepository.countNonOpeningJournals() == 0;
    }

    // ==================== V2 GROUND-TRUTH MIGRATION PIPELINE ====================

    public MigrationDryRunReport dryRun(Path dir, MigrationMode mode, int fiscalYear, int cutoverMonth) {
        ParsedMigrationBundle bundle = parser.parseMigrationBundle(dir, fiscalYear, cutoverMonth, mode);
        List<MigrationAnomaly> anomalies = new ArrayList<>(bundle.anomalies());

        Map<String, Money> openingAccounts = computeOpeningAccounts(bundle);
        long aktiva = sumAccounts(openingAccounts, "1101", "1102", "1201");
        long kewajibanCadangan = sumAccounts(openingAccounts,
                "2101", "2102", "2103", "2201", "2202",
                "2301", "2302", "2303", "2304", "2305", "2306");
        long ekuitas = sumAccounts(openingAccounts, "3101", "3102", "3103", "3201", "3301");
        long selisih = aktiva - (kewajibanCadangan + ekuitas);

        if (bundle.hasSupplementFile() && selisih != 0L) {
            anomalies.add(new MigrationAnomaly(
                    Severity.BLOCKING_ERROR,
                    "Cutover_Supplement_Template.xlsx",
                    "Neraca_Saldo_Awal",
                    0,
                    "NERACA_UNBALANCED",
                    "Neraca Saldo Awal tidak seimbang! Aktiva = " + Money.of(aktiva).formatRupiah()
                            + ", Kewajiban+Cadangan = " + Money.of(kewajibanCadangan).formatRupiah()
                            + ", Ekuitas = " + Money.of(ekuitas).formatRupiah()
                            + ", Selisih = " + Money.of(selisih).formatRupiah() + ".",
                    "Sesuaikan saldo Kas Tunai (1101), Bank BRI (1102), Cadangan/Dana (2202, 2301–2306, 3201), atau sisa pokok Komparador_Aktif agar selisih tepat Rp 0."
            ));
        }

        List<MonthFlowPreview> monthPreviews = buildMonthPreviews(bundle);

        return new MigrationDryRunReport(
                bundle.fiscalYear(),
                bundle.cutoverMonth(),
                bundle.mode(),
                bundle.sourceLabel(),
                bundle.hasSupplementFile(),
                bundle.members().size(),
                bundle.duesEntries().size(),
                bundle.carryoverLoans().size(),
                bundle.newYearLoans().size(),
                bundle.komparadorTranches().size(),
                bundle.tabelarisMasukMonths().size(),
                bundle.tabelarisKeluarMonths().size(),
                Money.of(aktiva),
                Money.of(kewajibanCadangan),
                Money.of(ekuitas),
                Money.of(selisih),
                openingAccounts,
                monthPreviews,
                anomalies
        );
    }

    @Transactional
    public MigrationExecutionResult executeMigration(
            Path dir,
            MigrationMode mode,
            int fiscalYear,
            int cutoverMonth,
            boolean lockMigratedMonths,
            String actor
    ) {
        if (!canRunMigration()) {
            throw new DomainException("Migrasi ditolak: schema database ini sudah memiliki transaksi operasional. Gunakan schema kosong/staging baru terlebih dahulu.");
        }

        ParsedMigrationBundle rawBundle = parser.parseMigrationBundle(dir, fiscalYear, cutoverMonth, mode);
        MigrationDryRunReport dryRunCheck = dryRun(dir, mode, fiscalYear, cutoverMonth);
        if (dryRunCheck.hasBlockingErrors()) {
            throw new DomainException("Migrasi diblokir karena ditemukan " + dryRunCheck.blockingErrorCount()
                    + " error pemblokir pada tahap Dry-Run. Perbaiki terlebih dahulu sebelum eksekusi.");
        }

        ParsedMigrationBundle bundle = new ParsedMigrationBundle(
                rawBundle.fiscalYear(), rawBundle.cutoverMonth(), rawBundle.mode(), rawBundle.sourceLabel(),
                rawBundle.members(), rawBundle.duesEntries(), rawBundle.carryoverLoans(), rawBundle.newYearLoans(),
                rawBundle.komparadorTranches(), rawBundle.supplementOpeningBalances(),
                rawBundle.hasSupplementFile(), rawBundle.hasKontrolFile(), rawBundle.hasUtangFile(),
                rawBundle.hasTabelarisMasukFile(), rawBundle.hasTabelarisKeluarFile(),
                rawBundle.tabelarisMasukMonths(), rawBundle.tabelarisKeluarMonths(),
                dryRunCheck.anomalies()
        );

        String safeActor = (actor == null || actor.isBlank()) ? "system" : actor.trim();
        ensureFiscalYearExists(fiscalYear);
        clearPreviousMigrationState(fiscalYear);

        MigrationCounts counts = (mode == MigrationMode.FULL_YTD_REPLAY)
                ? executeModeAFullYtdReplay(bundle, dryRunCheck.openingAccountPreview(), safeActor)
                : executeModeBBalanceSnapshot(bundle, dryRunCheck.openingAccountPreview(), safeActor);

        MigrationVerificationReport verification = verifier.verify(bundle, safeActor, 0);
        int lockedCount = 0;

        if (!verification.allPassed()) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return new MigrationExecutionResult(
                    counts.memberCount, counts.duesCount, counts.carryoverLoanCount, counts.newYearLoanCount,
                    counts.loanPaymentCount, counts.komparadorTrancheCount, counts.komparadorPaymentCount,
                    counts.journalCount, counts.openingVoucherNo, 0, true, verification
            );
        }

        if (mode == MigrationMode.FULL_YTD_REPLAY && lockMigratedMonths) {
            for (int m = 1; m <= bundle.cutoverMonth(); m++) {
                periodGovernanceService.lockAndSnapshot(fiscalYear, m, "Migrasi Ground Truth dari Excel", safeActor);
                lockedCount++;
            }
            verification = verification.withLockedMonthsCount(lockedCount);
        }

        auditLogService.record(
                safeActor,
                "EXCEL_MIGRATION_EXECUTED",
                "MIGRATION",
                fiscalYear + "-M" + bundle.cutoverMonth(),
                "Mode=" + mode.name()
                        + " • Anggota=" + counts.memberCount
                        + " • Pinjaman=" + (counts.carryoverLoanCount + counts.newYearLoanCount)
                        + " • Jurnal=" + counts.journalCount
                        + " • Verifikasi=" + verification.passedCount() + "/" + verification.applicableCount() + " PASS"
                        + (lockedCount > 0 ? " • Terkunci=" + lockedCount + " bln" : "")
        );

        return new MigrationExecutionResult(
                counts.memberCount, counts.duesCount, counts.carryoverLoanCount, counts.newYearLoanCount,
                counts.loanPaymentCount, counts.komparadorTrancheCount, counts.komparadorPaymentCount,
                counts.journalCount, counts.openingVoucherNo, lockedCount, false, verification
        );
    }

    private static class MigrationCounts {
        int memberCount;
        int duesCount;
        int carryoverLoanCount;
        int newYearLoanCount;
        int loanPaymentCount;
        int komparadorTrancheCount;
        int komparadorPaymentCount;
        int journalCount;
        String openingVoucherNo;
    }

    private MigrationCounts executeModeBBalanceSnapshot(
            ParsedMigrationBundle bundle,
            Map<String, Money> openingAccounts,
            String actor
    ) {
        int fy = bundle.fiscalYear();
        String now = Instant.now().toString();
        String openingDate = (fy - 1) + "-12-31";
        MigrationCounts counts = new MigrationCounts();
        Map<Integer, Long> memberIdByNo = new HashMap<>();

        // 1. Insert members & closing savings
        for (MemberSnapshot m : bundle.members()) {
            long mid = insertMember(m, openingDate);
            memberIdByNo.put(m.noAnggota(), mid);
            jdbc.sql("""
                    INSERT INTO member_savings (member_id, simpanan_pokok, simpanan_wajib, swk, simpanan_sukarela, crpjak_dauk, updated_at)
                    VALUES (:mid, :pokok, :wajib, :swk, :sukarela, :crpjak, :now)
                    """)
                    .param("mid", mid)
                    .param("pokok", m.pokok())
                    .param("wajib", m.wajibClosing())
                    .param("swk", m.swkClosing())
                    .param("sukarela", m.sukarelaClosing())
                    .param("crpjak", m.crpjakClosing())
                    .param("now", now)
                    .update();
            counts.memberCount++;
        }

        // 2. Insert dues coverage slots (no operational journals)
        long[] duesRates = resolveMonthlyDuesRates();
        Map<Long, List<CashDuesPayment>> snapshotDuesByMember = new LinkedHashMap<>();
        Set<String> seenDues = new HashSet<>();
        for (ImportedDuesEntry d : bundle.duesEntries()) {
            Long mid = memberIdByNo.get(d.noAnggota());
            if (mid == null || !seenDues.add(mid + ":" + d.fiscalYear() + ":" + d.month())) continue;
            LocalDate pDate = LocalDate.of(d.fiscalYear(), d.month(), 1);
            snapshotDuesByMember.computeIfAbsent(mid, k -> new ArrayList<>())
                    .add(new CashDuesPayment(
                            d.month(),
                            d.wajibAmount(),
                            d.daukAmount(),
                            pDate.withDayOfMonth(pDate.lengthOfMonth()).toString(),
                            null
                    ));
        }
        for (Map.Entry<Long, List<CashDuesPayment>> entry : snapshotDuesByMember.entrySet()) {
            Long mid = entry.getKey();
            List<AllocatedDuesSlot> slots = DuesCoverageAllocator.allocateForMember(
                    entry.getValue(), duesRates[0], duesRates[1]
            );
            for (AllocatedDuesSlot s : slots) {
                jdbc.sql("""
                        INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, status)
                        VALUES (:mid, :fy, :month, :wajib, :dauk, :paidDate, 'POSTED')
                        """)
                        .param("mid", mid)
                        .param("fy", fy)
                        .param("month", s.periodMonth())
                        .param("wajib", s.wajibAmount())
                        .param("dauk", s.daukAmount())
                        .param("paidDate", s.paidDate())
                        .update();
                counts.duesCount++;
            }
        }

        // 3. Insert carryover & new loans at exact cutover sisa_pokok (plus historical loan_payments with journal_id = NULL)
        for (LoanWithMonthlyPayments l : bundle.carryoverLoans()) {
            long lid = insertLoanWithDeductions(l, memberIdByNo, true, bundle.cutoverMonth());
            if (lid > 0) {
                counts.carryoverLoanCount++;
                counts.loanPaymentCount += insertSnapshotLoanPayments(lid, l, fy, bundle.cutoverMonth());
            }
        }
        for (LoanWithMonthlyPayments l : bundle.newYearLoans()) {
            long lid = insertLoanWithDeductions(l, memberIdByNo, false, bundle.cutoverMonth());
            if (lid > 0) {
                counts.newYearLoanCount++;
                counts.loanPaymentCount += insertSnapshotLoanPayments(lid, l, fy, bundle.cutoverMonth());
            }
        }

        // 4. Insert Komparador lenders & tranches from supplement
        Map<String, Long> lenderIdByNorm = new HashMap<>();
        for (SupplementKomparadorTranche t : bundle.komparadorTranches()) {
            long lid = ensureKomparadorLender(t.lenderName(), t.jenis(), lenderIdByNorm);
            jdbc.sql("""
                    INSERT INTO komparador_tranches (
                        lender_id, kode_tranche, pokok_awal, tenor_bulan, cicilan_pokok_bulanan,
                        bunga_bulanan, angsuran_ke, sisa_pokok, tgl_mulai, status
                    ) VALUES (
                        :lid, :kode, :pokokAwal, :tenor, :cicilan, :bunga, :angsKe, :sisa, :tglMulai, :status
                    )
                    """)
                    .param("lid", lid)
                    .param("kode", t.kodeTranche())
                    .param("pokokAwal", t.pokokAwal())
                    .param("tenor", t.tenorBulan())
                    .param("cicilan", t.cicilanPokokBulanan())
                    .param("bunga", t.bungaBulanan())
                    .param("angsKe", t.angsuranKeAwal())
                    .param("sisa", t.sisaPokokAwal())
                    .param("tglMulai", t.tglMulai())
                    .param("status", t.status())
                    .update();
            counts.komparadorTrancheCount++;
        }

        // 5. Post ONE balanced SALDO-AWAL-<FY> journal
        String voucherNo = "SALDO-AWAL-" + fy;
        postOpeningJournal(fy, voucherNo, openingAccounts, bundle.sourceLabel(), actor);
        counts.openingVoucherNo = voucherNo;
        counts.journalCount = 1;
        return counts;
    }

    private MigrationCounts executeModeAFullYtdReplay(
            ParsedMigrationBundle bundle,
            Map<String, Money> openingAccounts,
            String actor
    ) {
        int fy = bundle.fiscalYear();
        String now = Instant.now().toString();
        String openingDate = (fy - 1) + "-12-31";
        LocalDate fyStart = LocalDate.of(fy, 1, 1);
        MigrationCounts counts = new MigrationCounts();

        Map<Integer, Long> memberIdByNo = new HashMap<>();
        Map<String, Long> memberIdByNormName = new HashMap<>();
        int[] voucherSeq = {0};

        // 1. Insert Members & Opening Savings (as of 31 Des <FY-1>)
        for (MemberSnapshot m : bundle.members()) {
            boolean isNew = m.isNewInFiscalYear();
            String joinDate = isNew ? LocalDate.of(fy, m.joinMonth(), 1).toString() : openingDate;
            long mid = insertMember(m, joinDate);
            memberIdByNo.put(m.noAnggota(), mid);
            memberIdByNormName.putIfAbsent(PoiExcelWorkbookParser.normalizeName(m.nama()), mid);
            long openPokok = isNew ? 0L : m.pokokOpening();
            long openWajib = isNew ? 0L : m.wajibOpening();
            long openSwk = isNew ? 0L : m.swkOpening();
            long openSkr = isNew ? 0L : m.sukarelaOpening();
            long openCrp = isNew ? 0L : m.crpjakOpening();
            jdbc.sql("""
                    INSERT INTO member_savings (member_id, simpanan_pokok, simpanan_wajib, swk, simpanan_sukarela, crpjak_dauk, updated_at)
                    VALUES (:mid, :pokok, :wajib, :swk, :sukarela, :crpjak, :now)
                    """)
                    .param("mid", mid)
                    .param("pokok", openPokok)
                    .param("wajib", openWajib)
                    .param("swk", openSwk)
                    .param("sukarela", openSkr)
                    .param("crpjak", openCrp)
                    .param("now", now)
                    .update();
            counts.memberCount++;
        }

        // 2. Insert Carryover Loans at opening sisa_pokok_awal_tahun
        record LiveLoanState(long id, long memberId, LoanWithMonthlyPayments spec) {}
        List<LiveLoanState> allLiveLoans = new ArrayList<>();
        for (LoanWithMonthlyPayments l : bundle.carryoverLoans()) {
            Long mid = memberIdByNo.get(l.loan().noAnggota());
            if (mid == null) continue;
            long lid = insertLoanOpening(l, mid, true);
            allLiveLoans.add(new LiveLoanState(lid, mid, l));
            counts.carryoverLoanCount++;
        }

        // 3. Insert Opening Komparador Lenders & Tranches (tglMulai < <FY>-01-01)
        record LiveTrancheState(long id, String kodeTranche, String lenderName, String normLender,
                                long cicilanPokok, long bungaBulanan, int tenor, int[] angsKe, long[] sisaPokok, String[] status) {}
        Map<String, Long> lenderIdByNorm = new HashMap<>();
        List<LiveTrancheState> liveTranches = new ArrayList<>();
        List<SupplementKomparadorTranche> futureNewTranches = new ArrayList<>();
        for (SupplementKomparadorTranche t : bundle.komparadorTranches()) {
            LocalDate start = parseDateSafe(t.tglMulai());
            boolean isOpening = (start == null || start.isBefore(fyStart));
            String canon = PoiExcelWorkbookParser.canonicalKomparadorLender(t.lenderName());
            if (isOpening) {
                long lenderId = ensureKomparadorLender(canon, t.jenis(), lenderIdByNorm);
                long tid = insertKomparadorTranche(lenderId, t, t.angsuranKeAwal(), t.sisaPokokAwal(), t.status());
                liveTranches.add(new LiveTrancheState(
                        tid, t.kodeTranche(), canon, PoiExcelWorkbookParser.normalizeName(canon),
                        t.cicilanPokokBulanan(), t.bungaBulanan(), t.tenorBulan(),
                        new int[]{t.angsuranKeAwal()}, new long[]{t.sisaPokokAwal()}, new String[]{t.status()}
                ));
                counts.komparadorTrancheCount++;
            } else {
                futureNewTranches.add(t);
            }
        }

        // 4. Post ONE balanced Opening Balance Journal
        String openingVoucher = "SALDO-AWAL-" + fy;
        postOpeningJournal(fy, openingVoucher, openingAccounts, bundle.sourceLabel(), actor);
        counts.openingVoucherNo = openingVoucher;
        counts.journalCount++;

        // 4b. Post prior-year SHU -> Simpanan Sukarela capitalization separately so Nominatif 1771-V splits (FY-1) vs (FY) accurately
        List<JournalLine> priorShuLines = new ArrayList<>();
        long totalPriorShuSkr = 0L;
        for (MemberSnapshot m : bundle.members()) {
            if (m.isNewInFiscalYear() || m.sukarelaYtd() <= 0L) continue;
            Long mid = memberIdByNo.get(m.noAnggota());
            if (mid == null) continue;
            totalPriorShuSkr += m.sukarelaYtd();
            priorShuLines.add(JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), Money.of(m.sukarelaYtd()), mid,
                    "Kapitalisasi SHU " + (fy - 1) + " ke Sukarela #" + String.format("%03d", m.noAnggota())));
        }
        if (totalPriorShuSkr > 0L) {
            List<JournalLine> capLines = new ArrayList<>();
            capLines.add(JournalLine.debit(AccountCode.SHU_TAHUN_BERJALAN.code(), Money.of(totalPriorShuSkr), null,
                    "Kapitalisasi SHU RAT TA " + (fy - 1) + " ke Simpanan Sukarela"));
            capLines.addAll(priorShuLines);
            String capVoucher = "RAT-SHU-" + (fy - 1) + "-SUKARELA";
            accountingService.postJournal(JournalEntry.create(
                    capVoucher, LocalDate.of(fy, 1, 1), fy, "SHU_PRIOR_CAPITALIZATION",
                    "Kapitalisasi SHU RAT TA " + (fy - 1) + " ke Simpanan Sukarela (Non-Tunai)",
                    "SHU_PRIOR", String.valueOf(fy - 1), actor, capLines
            ));
            counts.journalCount++;
            for (MemberSnapshot m : bundle.members()) {
                if (m.isNewInFiscalYear() || m.sukarelaYtd() <= 0L) continue;
                Long mid = memberIdByNo.get(m.noAnggota());
                if (mid == null) continue;
                jdbc.sql("UPDATE member_savings SET simpanan_sukarela = simpanan_sukarela + :delta, updated_at = :now WHERE member_id = :mid")
                        .param("delta", m.sukarelaYtd())
                        .param("now", now)
                        .param("mid", mid)
                        .update();
            }
        }

        // Index Tabelaris months
        Map<Integer, TabelarisMonthBlock> masukByMonth = new HashMap<>();
        for (TabelarisMonthBlock b : bundle.tabelarisMasukMonths()) masukByMonth.put(b.month(), b);
        Map<Integer, TabelarisMonthBlock> keluarByMonth = new HashMap<>();
        for (TabelarisMonthBlock b : bundle.tabelarisKeluarMonths()) keluarByMonth.put(b.month(), b);

        // 5. Replay Months 1..cutoverMonth chronologically
        long[] replayDuesRates = resolveMonthlyDuesRates();
        Map<Long, List<CashDuesPayment>> replayDuesByMember = new LinkedHashMap<>();
        for (int m = 1; m <= bundle.cutoverMonth(); m++) {
            final int month = m;
            LocalDate monthStart = LocalDate.of(fy, month, 1);
            LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());

            TabelarisMonthBlock masukBlock = masukByMonth.get(month);
            TabelarisMonthBlock keluarBlock = keluarByMonth.get(month);

            if (masukBlock != null && masukBlock.noKas() != null && !masukBlock.noKas().isBlank()) {
                reportingService.saveNoKasOverride(fy, month, true, masukBlock.noKas());
            }
            if (keluarBlock != null && keluarBlock.noKas() != null && !keluarBlock.noKas().isBlank()) {
                reportingService.saveNoKasOverride(fy, month, false, keluarBlock.noKas());
            }

            // 5a0. Replay New-Member Simpanan Pokok in join month
            long replayedPokokForMonth = 0L;
            for (MemberSnapshot newMem : bundle.members()) {
                if (newMem.joinMonth() != month || newMem.pokok() <= 0L) continue;
                Long mid = memberIdByNo.get(newMem.noAnggota());
                if (mid == null) continue;
                String vNo = nextVoucher(fy, month, "BKM-PKK", ++voucherSeq[0]);
                accountingService.postJournal(JournalEntry.create(
                        vNo, monthEnd, fy, "SAVINGS_DEPOSIT",
                        "Simpanan pokok anggota baru #" + newMem.noAnggota() + " — " + newMem.nama(),
                        "MEMBER_JOIN", String.valueOf(newMem.noAnggota()), actor,
                        List.of(
                                JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(newMem.pokok()), mid, "Simpanan Pokok"),
                                JournalLine.credit(AccountCode.SIMPANAN_POKOK.code(), Money.of(newMem.pokok()), mid, newMem.nama())
                        )
                ));
                counts.journalCount++;
                jdbc.sql("UPDATE member_savings SET simpanan_pokok = simpanan_pokok + :p, updated_at = :now WHERE member_id = :mid")
                        .param("p", newMem.pokok()).param("now", now).param("mid", mid).update();
                replayedPokokForMonth += newMem.pokok();
            }

            // 5a. Replay Dues (Kontrol)
            long replayedWajib = 0L;
            long replayedDauk = 0L;
            for (ImportedDuesEntry d : bundle.duesEntries()) {
                if (d.month() != month) continue;
                Long mid = memberIdByNo.get(d.noAnggota());
                if (mid == null || (d.wajibAmount() <= 0 && d.daukAmount() <= 0)) continue;
                long total = d.wajibAmount() + d.daukAmount();
                replayedWajib += d.wajibAmount();
                replayedDauk += d.daukAmount();
                List<JournalLine> lines = new ArrayList<>();
                lines.add(JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(total), mid, "Iuran Wajib/APJAK Bln " + month));
                if (d.wajibAmount() > 0) {
                    lines.add(JournalLine.credit(AccountCode.SIMPANAN_WAJIB.code(), Money.of(d.wajibAmount()), mid, "Simpanan Wajib"));
                }
                if (d.daukAmount() > 0) {
                    lines.add(JournalLine.credit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), Money.of(d.daukAmount()), mid, "APJAK/DAUK"));
                }
                String vNo = nextVoucher(fy, month, "BKM-IUR", ++voucherSeq[0]);
                JournalEntry saved = accountingService.postJournal(JournalEntry.create(
                        vNo, monthEnd, fy, "LOKET_COLLECTION",
                        "Iuran anggota #" + d.noAnggota() + " (Bln " + month + ")",
                        "DUES", d.noAnggota() + ":" + month, actor, lines
                ));
                counts.journalCount++;

                replayDuesByMember.computeIfAbsent(mid, k -> new ArrayList<>())
                        .add(new CashDuesPayment(
                                month,
                                d.wajibAmount(),
                                d.daukAmount(),
                                monthEnd.toString(),
                                saved.id()
                        ));
                jdbc.sql("""
                        UPDATE member_savings
                        SET simpanan_wajib = simpanan_wajib + :w, crpjak_dauk = crpjak_dauk + :d, updated_at = :now
                        WHERE member_id = :mid
                        """)
                        .param("w", d.wajibAmount())
                        .param("d", d.daukAmount())
                        .param("now", now)
                        .param("mid", mid)
                        .update();
            }

            // 5a2. Reconcile any Kontrol vs Tabelaris Kas Masuk residual using Tabelaris as ground truth
            if (masukBlock != null) {
                long kmWajib = 0L, kmApjak = 0L;
                for (TabelarisExcelLine line : masukBlock.lines()) {
                    kmWajib += line.accountAmounts().getOrDefault("3102", 0L);
                    kmApjak += line.accountAmounts().getOrDefault("2201", 0L);
                }
                long diffW = kmWajib - replayedWajib;
                long diffD = kmApjak - replayedDauk;
                if (diffW > 0L || diffD > 0L) {
                    long adjTot = Math.max(0L, diffW) + Math.max(0L, diffD);
                    List<JournalLine> adjLines = new ArrayList<>();
                    adjLines.add(JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(adjTot), null,
                            "Penyesuaian selisih Kontrol vs Tabelaris Kas Masuk Bln " + month));
                    if (diffW > 0L) {
                        adjLines.add(JournalLine.credit(AccountCode.SIMPANAN_WAJIB.code(), Money.of(diffW), null,
                                "Selisih Simpanan Wajib Kontrol vs Tabelaris Bln " + month));
                    }
                    if (diffD > 0L) {
                        adjLines.add(JournalLine.credit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), Money.of(diffD), null,
                                "Selisih APJAK/DAUK Kontrol vs Tabelaris Bln " + month));
                    }
                    String adjVNo = nextVoucher(fy, month, "BKM-IUR-ADJ", ++voucherSeq[0]);
                    accountingService.postJournal(JournalEntry.create(
                            adjVNo, monthEnd, fy, "LOKET_COLLECTION",
                            "Penyesuaian selisih Kontrol vs Tabelaris Kas Masuk (ground truth) Bln " + month + " — perlu alokasi ke anggota",
                            "DUES_DRIFT_ADJ", fy + "-" + month, actor, adjLines
                    ));
                    counts.journalCount++;
                }
            }

            // 5b. Replay New Loans Disbursed in Month m
            for (LoanWithMonthlyPayments l : bundle.newYearLoans()) {
                LocalDate tgl = parseDateSafe(l.loan().tglRealisasi());
                if (tgl == null || tgl.getYear() != fy || tgl.getMonthValue() != month) continue;
                Long mid = memberIdByNo.get(l.loan().noAnggota());
                if (mid == null) continue;
                long lid = insertLoanOpening(l, mid, false);

                // Disbursement journal: Dr 1201, Cr 1101
                String disbVNo = nextVoucher(fy, month, "BKK-PNJ", ++voucherSeq[0]);
                JournalEntry disbJ = accountingService.postJournal(JournalEntry.create(
                        disbVNo, tgl, fy, "LOAN_DISBURSEMENT",
                        "Pencairan pinjaman " + l.loan().noPk() + " — " + l.loan().nama(),
                        "LOAN", String.valueOf(lid), actor,
                        List.of(
                                JournalLine.debit(AccountCode.PIUTANG_SP.code(), Money.of(l.loan().pokokAwal()), mid, l.loan().nama()),
                                JournalLine.credit(AccountCode.KAS_TUNAI.code(), Money.of(l.loan().pokokAwal()), null, "Kas keluar pencairan")
                        )
                ));
                counts.journalCount++;

                Long dedJournalId = null;
                long totalDed = l.potonganSwk() + l.potonganAdm() + l.potonganCrppu() + l.potonganSukarela();
                if (totalDed > 0) {
                    List<JournalLine> dLines = new ArrayList<>();
                    dLines.add(JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(totalDed), null, "Potongan pinjaman " + l.loan().nama()));
                    if (l.potonganSwk() > 0) dLines.add(JournalLine.credit(AccountCode.SIMPANAN_SWK.code(), Money.of(l.potonganSwk()), mid, "SWK"));
                    if (l.potonganAdm() > 0) dLines.add(JournalLine.credit(AccountCode.PENDAPATAN_ADM_SP.code(), Money.of(l.potonganAdm()), mid, "Administrasi pinjam"));
                    if (l.potonganCrppu() > 0) dLines.add(JournalLine.credit(AccountCode.CADANGAN_CRPPU.code(), Money.of(l.potonganCrppu()), mid, "CRPPU"));
                    if (l.potonganSukarela() > 0) dLines.add(JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), Money.of(l.potonganSukarela()), mid, "Simpanan sukarela"));
                    String dedVNo = nextVoucher(fy, month, "BKM-POT", ++voucherSeq[0]);
                    JournalEntry dedJ = accountingService.postJournal(JournalEntry.create(
                            dedVNo, tgl, fy, "LOAN_DEDUCTION",
                            "Potongan pinjaman " + l.loan().noPk() + " — " + l.loan().nama(),
                            "LOAN", String.valueOf(lid), actor, dLines
                    ));
                    dedJournalId = dedJ.id();
                    counts.journalCount++;

                    if (l.potonganSwk() > 0 || l.potonganSukarela() > 0) {
                        jdbc.sql("""
                                UPDATE member_savings
                                SET swk = swk + :swk, simpanan_sukarela = simpanan_sukarela + :skr, updated_at = :now
                                WHERE member_id = :mid
                                """)
                                .param("swk", l.potonganSwk())
                                .param("skr", l.potonganSukarela())
                                .param("now", now)
                                .param("mid", mid)
                                .update();
                    }
                }

                jdbc.sql("""
                        UPDATE loans SET disbursement_journal_id = :dj, deduction_journal_id = :ddj WHERE id = :lid
                        """)
                        .param("dj", disbJ.id())
                        .param("ddj", dedJournalId)
                        .param("lid", lid)
                        .update();

                allLiveLoans.add(new LiveLoanState(lid, mid, l));
                counts.newYearLoanCount++;
            }

            // 5c. Replay Loan Repayments in Month m (from Nominatif Utang Cols 13..48)
            for (LiveLoanState ls : allLiveLoans) {
                long pokok = ls.spec().monthlyPokok()[month - 1];
                long bunga = ls.spec().monthlyBunga()[month - 1];
                long atb = ls.spec().monthlyAtb()[month - 1];
                if (pokok <= 0 && bunga <= 0) continue;
                long total = pokok + bunga;

                List<JournalLine> pLines = new ArrayList<>();
                pLines.add(JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(total), ls.memberId(), "Angsuran " + ls.spec().loan().noPk()));
                if (pokok > 0) pLines.add(JournalLine.credit(AccountCode.PIUTANG_SP.code(), Money.of(pokok), ls.memberId(), "Pokok pinjaman"));
                if (bunga > 0) pLines.add(JournalLine.credit(AccountCode.PENDAPATAN_BUNGA_SP.code(), Money.of(bunga), ls.memberId(), "Bunga pinjaman"));

                String pVNo = nextVoucher(fy, month, "BKM-ANG", ++voucherSeq[0]);
                JournalEntry pJ = accountingService.postJournal(JournalEntry.create(
                        pVNo, monthEnd, fy, "LOAN_PAYMENT",
                        "Angsuran " + ls.spec().loan().noPk() + " — " + ls.spec().loan().nama(),
                        "LOAN", String.valueOf(ls.id()), actor, pLines
                ));
                counts.journalCount++;

                long curSisa = jdbc.sql("SELECT sisa_pokok FROM loans WHERE id = :id").param("id", ls.id()).query(Long.class).single();
                long newSisa = Math.max(0L, curSisa - pokok);
                boolean lunas = newSisa == 0L;
                jdbc.sql("UPDATE loans SET sisa_pokok = :sisa, status = :st WHERE id = :id")
                        .param("sisa", newSisa)
                        .param("st", lunas ? "LUNAS" : "BERJALAN")
                        .param("id", ls.id())
                        .update();

                jdbc.sql("""
                        INSERT INTO loan_payments (
                            loan_id, journal_id, tgl_bayar, fiscal_year, period_month,
                            bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, is_pelunasan, status
                        ) VALUES (
                            :lid, :jid, :tgl, :fy, :month,
                            :pokok, :bunga, :atb, :sisa, :pel, 'POSTED'
                        )
                        """)
                        .param("lid", ls.id())
                        .param("jid", pJ.id())
                        .param("tgl", monthEnd.toString())
                        .param("fy", fy)
                        .param("month", month)
                        .param("pokok", pokok)
                        .param("bunga", bunga)
                        .param("atb", atb)
                        .param("sisa", newSisa)
                        .param("pel", lunas ? 1 : 0)
                        .update();
                counts.loanPaymentCount++;
            }

            // 5d. Replay Komparador Receipts & Repayments + Other Tabelaris Kas Masuk lines
            if (masukBlock != null) {
                for (TabelarisExcelLine line : masukBlock.lines()) {
                    // Already replayed by 5a/5b/5c
                    boolean onlyDeductionAccts = !line.accountAmounts().isEmpty()
                            && line.accountAmounts().keySet().stream()
                            .allMatch(c -> c.equals("3103") || c.equals("4102") || c.equals("2202") || c.equals("2101"));
                    if (line.sectionHint().startsWith("LOAN_DEDUCTION:") && onlyDeductionAccts) continue;
                    boolean onlyLoket = !line.accountAmounts().isEmpty()
                            && line.accountAmounts().keySet().stream()
                            .allMatch(c -> c.equals("1201") || c.equals("4101") || c.equals("3101") || c.equals("3102") || c.equals("2201"));
                    if ("LOKET_SUMMARY".equals(line.sectionHint()) && onlyLoket) continue;
                    if (onlyLoket && (line.uraian().toLowerCase(Locale.ROOT).contains("pokok hutang")
                            || line.uraian().toLowerCase(Locale.ROOT).contains("bunga pinjaman")
                            || line.uraian().toLowerCase(Locale.ROOT).contains("simpanan pokok")
                            || line.uraian().toLowerCase(Locale.ROOT).contains("simpanan wajib")
                            || line.uraian().toLowerCase(Locale.ROOT).contains("apjak"))) {
                        continue;
                    }

                    // Komparador capital receipt (Cr 2102)
                    if (line.accountAmounts().containsKey("2102")) {
                        long amt = line.accountAmounts().get("2102");
                        String canonReceipt = PoiExcelWorkbookParser.canonicalKomparadorLender(line.uraian());
                        String normLender = PoiExcelWorkbookParser.normalizeName(canonReceipt);
                        final int recMonth = month;
                        SupplementKomparadorTranche matchedSpec = futureNewTranches.stream()
                                .filter(t -> PoiExcelWorkbookParser.normalizeName(PoiExcelWorkbookParser.canonicalKomparadorLender(t.lenderName())).equals(normLender)
                                        && t.pokokAwal() == amt)
                                .findFirst()
                                .orElseGet(() -> futureNewTranches.stream()
                                        .filter(t -> t.pokokAwal() == amt)
                                        .filter(t -> {
                                            LocalDate td = parseDateSafe(t.tglMulai());
                                            return td != null && Math.abs(td.getMonthValue() - recMonth) <= 1;
                                        })
                                        .findFirst()
                                        .orElse(null));
                        if (matchedSpec != null) futureNewTranches.remove(matchedSpec);

                        String kodeTranche;
                        String lenderDisplay = matchedSpec != null
                                ? PoiExcelWorkbookParser.canonicalKomparadorLender(matchedSpec.lenderName())
                                : canonReceipt;
                        String normDisplay = PoiExcelWorkbookParser.normalizeName(lenderDisplay);
                        String jenis = lenderDisplay.toLowerCase(Locale.ROOT).contains("koperasi") ? "KOPERASI" : "INDIVIDU";
                        if (matchedSpec != null) {
                            kodeTranche = matchedSpec.kodeTranche();
                            jenis = matchedSpec.jenis();
                        } else {
                            kodeTranche = normDisplay.replaceAll("[^A-Z0-9]+", "_") + "_" + fy + "M" + month + "_" + (amt / 1000) + "K";
                        }
                        long lenderId = ensureKomparadorLender(lenderDisplay, jenis, lenderIdByNorm);
                        int tenor = matchedSpec != null ? matchedSpec.tenorBulan() : 0;
                        long cicilan = matchedSpec != null ? matchedSpec.cicilanPokokBulanan() : 0L;
                        long bunga = matchedSpec != null ? matchedSpec.bungaBulanan() : 0L;
                        long tid = insertKomparadorTrancheRaw(lenderId, kodeTranche, amt, tenor, cicilan, bunga, 0, amt,
                                line.date() != null ? line.date().toString() : monthEnd.toString(), "AKTIF");
                        liveTranches.add(new LiveTrancheState(
                                tid, kodeTranche, lenderDisplay, normDisplay,
                                cicilan, bunga, tenor, new int[]{0}, new long[]{amt}, new String[]{"AKTIF"}
                        ));
                        counts.komparadorTrancheCount++;

                        String vNo = nextVoucher(fy, month, "BKM-KMP", ++voucherSeq[0]);
                        accountingService.postJournal(JournalEntry.create(
                                vNo, line.date() != null ? line.date() : monthEnd, fy, "KOMPARADOR_RECEIPT",
                                "Diterima modal dari Komparador — " + lenderDisplay,
                                "KOMPARADOR", kodeTranche, actor,
                                List.of(
                                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(amt), null, lenderDisplay),
                                        JournalLine.credit(AccountCode.HUTANG_KOMPARADOR.code(), Money.of(amt), null, kodeTranche)
                                )
                        ));
                        counts.journalCount++;
                        continue;
                    }

                    // Bank BRI withdrawal (Dr 1101, Cr 1102)
                    if (line.accountAmounts().containsKey("1102") && line.accountAmounts().size() == 1) {
                        long amt = line.accountAmounts().get("1102");
                        String vNo = nextVoucher(fy, month, "BKM-BNK", ++voucherSeq[0]);
                        accountingService.postJournal(JournalEntry.create(
                                vNo, line.date() != null ? line.date() : monthEnd, fy, "BANK_TRANSFER",
                                line.uraian(), "BANK", "BRI", actor,
                                List.of(
                                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(amt), null, line.uraian()),
                                        JournalLine.credit(AccountCode.BANK_BRI.code(), Money.of(amt), null, line.uraian())
                                )
                        ));
                        counts.journalCount++;
                        continue;
                    }

                    // Generic Kas Masuk line
                    if (!line.accountAmounts().isEmpty()) {
                        long total = line.accountAmounts().values().stream().mapToLong(Long::longValue).sum();
                        List<JournalLine> jLines = new ArrayList<>();
                        jLines.add(JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(total), null, line.uraian()));
                        for (Map.Entry<String, Long> e : line.accountAmounts().entrySet()) {
                            jLines.add(JournalLine.credit(e.getKey(), Money.of(e.getValue()), null, line.uraian()));
                        }
                        String vNo = nextVoucher(fy, month, "BKM-MSC", ++voucherSeq[0]);
                        accountingService.postJournal(JournalEntry.create(
                                vNo, line.date() != null ? line.date() : monthEnd, fy, "SAVINGS_DEPOSIT",
                                line.uraian(), "TABELARIS_MASUK", "M" + month + "-R" + line.rowNumber(), actor, jLines
                        ));
                        counts.journalCount++;
                    }
                }
            }

            // 5e. Replay Tabelaris Kas Keluar lines (Komparador repayments, Bank deposits, Expenses, Funds, Member exits)
            if (keluarBlock != null) {
                Map<String, Long> kompBungaByKey = new LinkedHashMap<>();
                for (TabelarisExcelLine line : keluarBlock.lines()) {
                    if (line.accountAmounts().containsKey("5101")) {
                        String key = normalizeTrancheKey(line.uraian());
                        kompBungaByKey.merge(key, line.accountAmounts().get("5101"), Long::sum);
                    }
                }

                for (TabelarisExcelLine line : keluarBlock.lines()) {
                    // Loan disbursements already replayed in 5b (strictly match account 1201 so trailing BO+BU/PPh rows are never skipped!)
                    if (line.accountAmounts().containsKey("1201") && line.accountAmounts().size() == 1) {
                        continue;
                    }
                    // Bunga Komparador paired with Pokok below
                    if (line.accountAmounts().containsKey("5101") && line.accountAmounts().size() == 1) {
                        continue;
                    }

                    // Komparador principal (+ paired interest)
                    if (line.accountAmounts().containsKey("2102")) {
                        long bp = line.accountAmounts().get("2102");
                        String key = normalizeTrancheKey(line.uraian());
                        long bb = kompBungaByKey.getOrDefault(key, 0L);
                        kompBungaByKey.remove(key);

                        Matcher tm = TRANCHE_PATTERN.matcher(line.uraian());
                        String lenderRaw = line.uraian();
                        Integer parsedAngsKe = null;
                        boolean isLunas = line.uraian().toLowerCase(Locale.ROOT).contains("lunas");
                        if (tm.matches()) {
                            lenderRaw = tm.group(1).trim();
                            parsedAngsKe = Integer.parseInt(tm.group(2));
                        }
                        String canonLender = PoiExcelWorkbookParser.canonicalKomparadorLender(lenderRaw);
                        String normLender = PoiExcelWorkbookParser.normalizeName(canonLender);
                        final Integer fParsed = parsedAngsKe;
                        final long fBb = bb;

                        LiveTrancheState matched = null;
                        if (isLunas) {
                            matched = liveTranches.stream()
                                    .filter(t -> t.normLender.equals(normLender) && t.sisaPokok[0] == bp)
                                    .findFirst().orElse(null);
                        }
                        if (matched == null && fParsed != null) {
                            matched = liveTranches.stream()
                                    .filter(t -> t.normLender.equals(normLender)
                                            && t.angsKe[0] + 1 == fParsed
                                            && (t.cicilanPokok == 0 || t.cicilanPokok == bp)
                                            && (fBb == 0 || t.bungaBulanan == 0 || t.bungaBulanan == fBb)
                                            && t.sisaPokok[0] >= bp)
                                    .findFirst().orElse(null);
                        }
                        if (matched == null) {
                            matched = liveTranches.stream()
                                    .filter(t -> t.normLender.equals(normLender)
                                            && (t.cicilanPokok == 0 || t.cicilanPokok == bp)
                                            && (fBb == 0 || t.bungaBulanan == 0 || t.bungaBulanan == fBb)
                                            && t.sisaPokok[0] >= bp)
                                    .findFirst().orElse(null);
                        }
                        if (matched == null) {
                            matched = liveTranches.stream()
                                    .filter(t -> t.normLender.equals(normLender)
                                            && (t.cicilanPokok == 0 || t.cicilanPokok == bp)
                                            && t.sisaPokok[0] >= bp)
                                    .findFirst().orElse(null);
                        }
                        if (matched == null) {
                            matched = liveTranches.stream()
                                    .filter(t -> t.normLender.equals(normLender) && t.sisaPokok[0] >= bp)
                                    .findFirst().orElse(null);
                        }

                        final int angsKe;
                        if (matched == null) {
                            angsKe = (fParsed != null) ? fParsed : 1;
                            String jenis = canonLender.toLowerCase(Locale.ROOT).contains("koperasi") ? "KOPERASI" : "INDIVIDU";
                            long lenderId = ensureKomparadorLender(canonLender, jenis, lenderIdByNorm);
                            String kode = normLender.replaceAll("[^A-Z0-9]+", "_") + "_" + (bp / 1000) + "K_" + (liveTranches.size() + 1);
                            long tid = insertKomparadorTrancheRaw(lenderId, kode, bp, angsKe, bp, bb, angsKe - 1, bp,
                                    (fy - 1) + "-01-01", "AKTIF");
                            matched = new LiveTrancheState(tid, kode, canonLender, normLender, bp, bb, angsKe,
                                    new int[]{angsKe - 1}, new long[]{bp}, new String[]{"AKTIF"});
                            liveTranches.add(matched);
                            counts.komparadorTrancheCount++;
                        } else {
                            angsKe = (fParsed != null && fParsed >= matched.angsKe[0]) ? fParsed : (matched.angsKe[0] + 1);
                        }

                        long totalOut = bp + bb;
                        List<JournalLine> kLines = new ArrayList<>();
                        kLines.add(JournalLine.debit(AccountCode.HUTANG_KOMPARADOR.code(), Money.of(bp), null, line.uraian()));
                        if (bb > 0) {
                            kLines.add(JournalLine.debit(AccountCode.BEBAN_BUNGA_NON_ANGGOTA.code(), Money.of(bb), null, line.uraian()));
                        }
                        kLines.add(JournalLine.credit(AccountCode.KAS_TUNAI.code(), Money.of(totalOut), null, "Pembayaran Komparador"));
                        String vNo = nextVoucher(fy, month, "BKK-KMP", ++voucherSeq[0]);
                        JournalEntry kj = accountingService.postJournal(JournalEntry.create(
                                vNo, line.date() != null ? line.date() : monthEnd, fy, "KOMPARADOR_PAYMENT",
                                "Pembayaran Komparador — " + line.uraian(),
                                "KOMPARADOR", matched.kodeTranche, actor, kLines
                        ));
                        counts.journalCount++;

                        matched.angsKe[0] = angsKe;
                        matched.sisaPokok[0] = Math.max(0L, matched.sisaPokok[0] - bp);
                        if (matched.sisaPokok[0] == 0L) matched.status[0] = "LUNAS";
                        jdbc.sql("""
                                UPDATE komparador_tranches SET angsuran_ke = :ak, sisa_pokok = :sisa, status = :st WHERE id = :tid
                                """)
                                .param("ak", matched.angsKe[0])
                                .param("sisa", matched.sisaPokok[0])
                                .param("st", matched.status[0])
                                .param("tid", matched.id)
                                .update();

                        jdbc.sql("""
                                INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
                                VALUES (:tid, :jid, :tgl, :ak, :bp, :bb, 'POSTED')
                                """)
                                .param("tid", matched.id)
                                .param("jid", kj.id())
                                .param("tgl", (line.date() != null ? line.date() : monthEnd).toString())
                                .param("ak", angsKe)
                                .param("bp", bp)
                                .param("bb", bb)
                                .update();
                        counts.komparadorPaymentCount++;
                        continue;
                    }

                    // Bank BRI deposit (Dr 1102, Cr 1101)
                    if (line.accountAmounts().containsKey("1102") && line.accountAmounts().size() == 1) {
                        long amt = line.accountAmounts().get("1102");
                        String vNo = nextVoucher(fy, month, "BKK-BNK", ++voucherSeq[0]);
                        accountingService.postJournal(JournalEntry.create(
                                vNo, line.date() != null ? line.date() : monthEnd, fy, "BANK_TRANSFER",
                                line.uraian(), "BANK", "BRI", actor,
                                List.of(
                                        JournalLine.debit(AccountCode.BANK_BRI.code(), Money.of(amt), null, line.uraian()),
                                        JournalLine.credit(AccountCode.KAS_TUNAI.code(), Money.of(amt), null, line.uraian())
                                )
                        ));
                        counts.journalCount++;
                        continue;
                    }

                    // Generic Kas Keluar (BO+BU, PPh, Funds, Sukarela withdrawal, Member exit)
                    if (!line.accountAmounts().isEmpty()) {
                        long total = line.accountAmounts().values().stream().mapToLong(Long::longValue).sum();
                        String jType = classifyKeluarJournalType(line);
                        String exitHintName = line.sectionHint().startsWith("MEMBER_EXIT:")
                                ? line.sectionHint().substring("MEMBER_EXIT:".length()).trim() : "";
                        Long maybeMid = !exitHintName.isBlank()
                                ? resolveMemberFromText(exitHintName, memberIdByNormName)
                                : resolveMemberFromText(line.uraian(), memberIdByNormName);
                        List<JournalLine> jLines = new ArrayList<>();
                        for (Map.Entry<String, Long> e : line.accountAmounts().entrySet()) {
                            jLines.add(JournalLine.debit(e.getKey(), Money.of(e.getValue()), maybeMid, line.uraian()));
                        }
                        jLines.add(JournalLine.credit(AccountCode.KAS_TUNAI.code(), Money.of(total), null, line.uraian()));
                        String vNo = nextVoucher(fy, month, "BKK-OUT", ++voucherSeq[0]);
                        accountingService.postJournal(JournalEntry.create(
                                vNo, line.date() != null ? line.date() : monthEnd, fy, jType,
                                line.uraian(), "TABELARIS_KELUAR", "M" + month + "-R" + line.rowNumber(), actor, jLines
                        ));
                        counts.journalCount++;

                        if ("MEMBER_RESIGNATION".equals(jType) && maybeMid != null) {
                            long dPok = line.accountAmounts().getOrDefault("3101", 0L);
                            long dWaj = line.accountAmounts().getOrDefault("3102", 0L);
                            long dSwk = line.accountAmounts().getOrDefault("3103", 0L);
                            long dSkr = line.accountAmounts().getOrDefault("2101", 0L);
                            long dCrp = line.accountAmounts().getOrDefault("2201", 0L);
                            if (dPok > 0 || dWaj > 0 || dSwk > 0 || dSkr > 0 || dCrp > 0) {
                                jdbc.sql("""
                                        UPDATE member_savings
                                        SET simpanan_pokok = simpanan_pokok - :pok,
                                            simpanan_wajib = simpanan_wajib - :waj,
                                            swk = swk - :swk,
                                            simpanan_sukarela = simpanan_sukarela - :skr,
                                            crpjak_dauk = crpjak_dauk - :crp,
                                            updated_at = :now
                                        WHERE member_id = :mid
                                        """)
                                        .param("pok", dPok).param("waj", dWaj).param("swk", dSwk)
                                        .param("skr", dSkr).param("crp", dCrp)
                                        .param("now", now).param("mid", maybeMid).update();
                                LocalDate exitDate = line.date() != null ? line.date() : monthEnd;
                                jdbc.sql("UPDATE members SET status = 'KELUAR', tgl_keluar = :tgl WHERE id = :mid")
                                        .param("tgl", exitDate.toString()).param("mid", maybeMid).update();
                            }
                        }
                    }
                }

                // Post any unpaired Komparador interest lines and link them in komparador_payments
                for (Map.Entry<String, Long> rem : kompBungaByKey.entrySet()) {
                    long bb = rem.getValue();
                    if (bb <= 0) continue;
                    String remKey = rem.getKey();
                    String vNo = nextVoucher(fy, month, "BKK-BNG", ++voucherSeq[0]);
                    JournalEntry bj = accountingService.postJournal(JournalEntry.create(
                            vNo, monthEnd, fy, "KOMPARADOR_PAYMENT",
                            "Pembayaran bunga pinjaman non anggota — " + remKey,
                            "KOMPARADOR", remKey, actor,
                            List.of(
                                    JournalLine.debit(AccountCode.BEBAN_BUNGA_NON_ANGGOTA.code(), Money.of(bb), null, remKey),
                                    JournalLine.credit(AccountCode.KAS_TUNAI.code(), Money.of(bb), null, remKey)
                            )
                    ));
                    counts.journalCount++;

                    Matcher tm = TRANCHE_PATTERN.matcher(remKey);
                    String lenderRaw = remKey;
                    Integer parsedAngsKe = null;
                    if (tm.matches()) {
                        lenderRaw = tm.group(1).trim();
                        parsedAngsKe = Integer.parseInt(tm.group(2));
                    }
                    String canonLender = PoiExcelWorkbookParser.canonicalKomparadorLender(lenderRaw);
                    String normLender = PoiExcelWorkbookParser.normalizeName(canonLender);
                    final Integer fParsed = parsedAngsKe;

                    LiveTrancheState matched = null;
                    if (fParsed != null) {
                        matched = liveTranches.stream()
                                .filter(t -> t.normLender.equals(normLender) && t.bungaBulanan == bb && t.angsKe[0] == fParsed)
                                .findFirst().orElse(null);
                    }
                    if (matched == null && fParsed != null) {
                        matched = liveTranches.stream()
                                .filter(t -> t.normLender.equals(normLender) && t.bungaBulanan == bb)
                                .min(Comparator.comparingInt(t -> Math.abs(t.angsKe[0] - fParsed)))
                                .orElse(null);
                    }
                    if (matched == null) {
                        matched = liveTranches.stream()
                                .filter(t -> t.normLender.equals(normLender) && t.bungaBulanan == bb)
                                .findFirst().orElse(null);
                    }
                    if (matched != null) {
                        int angsKe = fParsed != null ? fParsed : matched.angsKe[0];
                        jdbc.sql("""
                                INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
                                VALUES (:tid, :jid, :tgl, :ak, 0, :bb, 'POSTED')
                                """)
                                .param("tid", matched.id)
                                .param("jid", bj.id())
                                .param("tgl", monthEnd.toString())
                                .param("ak", angsKe)
                                .param("bb", bb)
                                .update();
                        counts.komparadorPaymentCount++;
                    }
                }
            }
        }

        // Insert allocated per-period-month dues coverage rows while preserving original paid_date & journal_id
        for (Map.Entry<Long, List<CashDuesPayment>> entry : replayDuesByMember.entrySet()) {
            Long mid = entry.getKey();
            List<AllocatedDuesSlot> slots = DuesCoverageAllocator.allocateForMember(
                    entry.getValue(), replayDuesRates[0], replayDuesRates[1]
            );
            for (AllocatedDuesSlot s : slots) {
                jdbc.sql("""
                        INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, journal_id, status)
                        VALUES (:mid, :fy, :month, :wajib, :dauk, :paidDate, :jid, 'POSTED')
                        """)
                        .param("mid", mid)
                        .param("fy", fy)
                        .param("month", s.periodMonth())
                        .param("wajib", s.wajibAmount())
                        .param("dauk", s.daukAmount())
                        .param("paidDate", s.paidDate())
                        .param("jid", s.journalId())
                        .update();
                counts.duesCount++;
            }
        }
        return counts;
    }

    public record DuesRepairSummary(
            int fiscalYear,
            int membersRepaired,
            int rowsBefore,
            int rowsAfter,
            long totalWajibBefore,
            long totalWajibAfter,
            long totalDaukBefore,
            long totalDaukAfter
    ) {}

    /**
     * Idempotent repair for migrated lump-sum ("rapel") dues rows in an existing database.
     * Splits multi-month payments across sequential {@code period_month} coverage slots
     * while preserving each row's original {@code paid_date} and {@code journal_id}.
     * Throws {@link DomainException} (rolling back the transaction) if any rupiah total differs.
     */
    @Transactional
    public DuesRepairSummary repairLumpSumDuesCoverage(int fiscalYear) {
        long[] rates = resolveMonthlyDuesRates();
        long wajibRate = rates[0];
        long daukRate = rates[1];

        record ExistingDuesRow(long id, long memberId, int periodMonth, long wajib, long dauk, String paidDate, Long journalId) {}
        List<ExistingDuesRow> allRows = jdbc.sql("""
                SELECT id, member_id, period_month, wajib_amount, dauk_amount, paid_date, journal_id
                FROM dues_payments
                WHERE fiscal_year = :fy AND status = 'POSTED'
                ORDER BY member_id ASC, period_month ASC, id ASC
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    long jv = rs.getLong("journal_id");
                    Long jid = rs.wasNull() ? null : jv;
                    return new ExistingDuesRow(
                            rs.getLong("id"),
                            rs.getLong("member_id"),
                            rs.getInt("period_month"),
                            rs.getLong("wajib_amount"),
                            rs.getLong("dauk_amount"),
                            rs.getString("paid_date"),
                            jid
                    );
                })
                .list();

        int rowsBefore = allRows.size();
        long totalWajibBefore = 0L;
        long totalDaukBefore = 0L;
        Map<String, long[]> beforeByJournal = new HashMap<>();
        Map<Long, List<ExistingDuesRow>> byMember = new LinkedHashMap<>();

        for (ExistingDuesRow r : allRows) {
            totalWajibBefore += r.wajib();
            totalDaukBefore += r.dauk();
            String jKey = r.journalId() == null ? "NULL" : String.valueOf(r.journalId());
            long[] jTotals = beforeByJournal.computeIfAbsent(jKey, k -> new long[2]);
            jTotals[0] += r.wajib();
            jTotals[1] += r.dauk();
            byMember.computeIfAbsent(r.memberId(), k -> new ArrayList<>()).add(r);
        }

        int membersRepaired = 0;
        for (Map.Entry<Long, List<ExistingDuesRow>> entry : byMember.entrySet()) {
            long mid = entry.getKey();
            List<ExistingDuesRow> mRows = entry.getValue();
            boolean anyOverRate = false;
            Set<Integer> distinctMonths = new HashSet<>();
            for (ExistingDuesRow r : mRows) {
                distinctMonths.add(r.periodMonth());
                if (r.wajib() > wajibRate || r.dauk() > daukRate) {
                    anyOverRate = true;
                }
            }
            if (!anyOverRate || distinctMonths.size() >= 12) {
                continue;
            }

            List<CashDuesPayment> cashPayments = new ArrayList<>(mRows.size());
            for (ExistingDuesRow r : mRows) {
                LocalDate pd = parseDateSafe(r.paidDate());
                int cashMonth = (pd != null && pd.getYear() == fiscalYear) ? pd.getMonthValue() : r.periodMonth();
                cashPayments.add(new CashDuesPayment(cashMonth, r.wajib(), r.dauk(), r.paidDate(), r.journalId()));
            }
            List<AllocatedDuesSlot> slots = DuesCoverageAllocator.allocateForMember(cashPayments, wajibRate, daukRate);

            jdbc.sql("DELETE FROM dues_payments WHERE member_id = :mid AND fiscal_year = :fy AND status = 'POSTED'")
                    .param("mid", mid)
                    .param("fy", fiscalYear)
                    .update();

            for (AllocatedDuesSlot s : slots) {
                jdbc.sql("""
                        INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, journal_id, status)
                        VALUES (:mid, :fy, :month, :wajib, :dauk, :paidDate, :jid, 'POSTED')
                        """)
                        .param("mid", mid)
                        .param("fy", fiscalYear)
                        .param("month", s.periodMonth())
                        .param("wajib", s.wajibAmount())
                        .param("dauk", s.daukAmount())
                        .param("paidDate", s.paidDate())
                        .param("jid", s.journalId())
                        .update();
            }
            membersRepaired++;
        }

        // Strict conservation check before commit
        int[] rowsAfterBox = {0};
        long[] wajibAfterBox = {0L};
        long[] daukAfterBox = {0L};
        Map<String, long[]> afterByJournal = new HashMap<>();
        jdbc.sql("""
                SELECT wajib_amount, dauk_amount, journal_id
                FROM dues_payments
                WHERE fiscal_year = :fy AND status = 'POSTED'
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    rowsAfterBox[0]++;
                    long w = rs.getLong("wajib_amount");
                    long d = rs.getLong("dauk_amount");
                    long jv = rs.getLong("journal_id");
                    String jKey = rs.wasNull() ? "NULL" : String.valueOf(jv);
                    wajibAfterBox[0] += w;
                    daukAfterBox[0] += d;
                    long[] jt = afterByJournal.computeIfAbsent(jKey, k -> new long[2]);
                    jt[0] += w;
                    jt[1] += d;
                    return null;
                })
                .list();

        if (wajibAfterBox[0] != totalWajibBefore || daukAfterBox[0] != totalDaukBefore) {
            throw new DomainException("Perbaikan dues_payments dibatalkan: total rupiah berubah (Wajib "
                    + wajibAfterBox[0] + " vs " + totalWajibBefore + ", DAUK "
                    + daukAfterBox[0] + " vs " + totalDaukBefore + ").");
        }
        if (beforeByJournal.size() != afterByJournal.size()) {
            throw new DomainException("Perbaikan dues_payments dibatalkan: jumlah journal_id berubah.");
        }
        for (Map.Entry<String, long[]> e : beforeByJournal.entrySet()) {
            long[] after = afterByJournal.get(e.getKey());
            if (after == null || after[0] != e.getValue()[0] || after[1] != e.getValue()[1]) {
                throw new DomainException("Perbaikan dues_payments dibatalkan: total rupiah journal_id="
                        + e.getKey() + " berubah.");
            }
        }

        return new DuesRepairSummary(
                fiscalYear,
                membersRepaired,
                rowsBefore,
                rowsAfterBox[0],
                totalWajibBefore,
                wajibAfterBox[0],
                totalDaukBefore,
                daukAfterBox[0]
        );
    }

    private long[] resolveMonthlyDuesRates() {
        long wajibRate = DuesCoverageAllocator.DEFAULT_MONTHLY_RATE;
        long daukRate = DuesCoverageAllocator.DEFAULT_MONTHLY_RATE;
        try {
            List<Map<String, Object>> rows = jdbc.sql("""
                    SELECT setting_key, setting_value FROM app_settings
                    WHERE setting_key IN ('iuran.wajib_bulanan', 'iuran.dauk_bulanan')
                    """).query().listOfRows();
            for (Map<String, Object> r : rows) {
                String k = String.valueOf(r.get("setting_key"));
                String v = r.get("setting_value") == null ? "" : String.valueOf(r.get("setting_value")).trim();
                if (v.isEmpty()) continue;
                long parsed = Long.parseLong(v);
                if (parsed > 0) {
                    if ("iuran.wajib_bulanan".equals(k)) wajibRate = parsed;
                    else if ("iuran.dauk_bulanan".equals(k)) daukRate = parsed;
                }
            }
        } catch (Exception ignored) {
            // Fall back to default Rp 15.000
        }
        return new long[]{wajibRate, daukRate};
    }

    // ==================== V1 BACKWARD-COMPATIBLE METHODS ====================

    public ExcelImportPreview previewFromDirectory(Path dir) {
        return parser.parseDirectory(dir);
    }

    @Transactional
    public ExcelImportResult executeImport(Path dir, Money openingKasTunai, Money openingBankBri, String actor) {
        if (journalRepository.countNonOpeningJournals() > 0) {
            throw new DomainException("Import ulang ditolak karena sudah ada transaksi operasional di database.");
        }

        ExcelImportPreview preview = parser.parseDirectory(dir);

        jdbc.sql("DELETE FROM komparador_payments").update();
        jdbc.sql("DELETE FROM komparador_tranches").update();
        jdbc.sql("DELETE FROM komparador_lenders").update();
        jdbc.sql("DELETE FROM loan_payments").update();
        jdbc.sql("DELETE FROM loans").update();
        jdbc.sql("DELETE FROM dues_payments").update();
        jdbc.sql("DELETE FROM member_savings").update();
        jdbc.sql("DELETE FROM members").update();
        journalRepository.deleteByJournalType("OPENING_BALANCE");

        String now = Instant.now().toString();
        Map<Integer, Long> memberIdByNo = new HashMap<>();

        for (ImportedMember m : preview.members()) {
            KeyHolder kh = new GeneratedKeyHolder();
            jdbc.sql("""
                    INSERT INTO members (no_anggota, no_urut, nama, status, tgl_gabung)
                    VALUES (:noAgt, :noUrt, :nama, 'AKTIF', '2025-12-31')
                    """)
                    .param("noAgt", m.noAnggota())
                    .param("noUrt", m.noUrut())
                    .param("nama", m.nama())
                    .update(kh, "id");
            Long memberId = kh.getKey().longValue();
            memberIdByNo.put(m.noAnggota(), memberId);

            jdbc.sql("""
                    INSERT INTO member_savings (member_id, simpanan_pokok, simpanan_wajib, swk, simpanan_sukarela, crpjak_dauk, updated_at)
                    VALUES (:mid, :pokok, :wajib, :swk, :sukarela, :crpjak, :now)
                    """)
                    .param("mid", memberId)
                    .param("pokok", m.simpananPokok())
                    .param("wajib", m.simpananWajib())
                    .param("swk", m.swk())
                    .param("sukarela", m.simpananSukarela())
                    .param("crpjak", m.crpjakDauk())
                    .param("now", now)
                    .update();
        }

        int duesInserted = 0;
        long[] v1Rates = resolveMonthlyDuesRates();
        Map<Long, List<CashDuesPayment>> v1DuesByMember = new LinkedHashMap<>();
        Map<Long, Integer> v1FyByMember = new HashMap<>();
        Set<String> seenDues = new HashSet<>();
        for (ImportedDuesEntry d : preview.duesEntries()) {
            Long memberId = memberIdByNo.get(d.noAnggota());
            if (memberId == null) continue;
            if (!seenDues.add(memberId + ":" + d.fiscalYear() + ":" + d.month())) continue;
            v1FyByMember.putIfAbsent(memberId, d.fiscalYear());
            v1DuesByMember.computeIfAbsent(memberId, k -> new ArrayList<>())
                    .add(new CashDuesPayment(
                            d.month(),
                            d.wajibAmount(),
                            d.daukAmount(),
                            String.format("%d-%02d-28", d.fiscalYear(), d.month()),
                            null
                    ));
        }
        for (Map.Entry<Long, List<CashDuesPayment>> entry : v1DuesByMember.entrySet()) {
            Long memberId = entry.getKey();
            int dfy = v1FyByMember.get(memberId);
            List<AllocatedDuesSlot> slots = DuesCoverageAllocator.allocateForMember(
                    entry.getValue(), v1Rates[0], v1Rates[1]
            );
            for (AllocatedDuesSlot s : slots) {
                jdbc.sql("""
                        INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, status)
                        VALUES (:mid, :fy, :month, :wajib, :dauk, :paidDate, 'POSTED')
                        """)
                        .param("mid", memberId)
                        .param("fy", dfy)
                        .param("month", s.periodMonth())
                        .param("wajib", s.wajibAmount())
                        .param("dauk", s.daukAmount())
                        .param("paidDate", s.paidDate())
                        .update();
                duesInserted++;
            }
        }

        int coCount = insertLoansV1(preview.carryoverLoans(), memberIdByNo);
        int new2026Count = insertLoansV1(preview.new2026Loans(), memberIdByNo);

        Set<String> uniqueLenders = new HashSet<>();
        Set<String> seenTranches = new HashSet<>();
        Map<String, Long> lenderIdByName = new HashMap<>();
        int trancheCount = 0;
        for (ImportedKomparador k : preview.komparadorTranches()) {
            Long lenderId = lenderIdByName.get(k.lenderName());
            if (lenderId == null) {
                KeyHolder kh = new GeneratedKeyHolder();
                jdbc.sql("""
                        INSERT INTO komparador_lenders (nama, jenis, catatan)
                        VALUES (:nama, :jenis, 'Imported from Tabelaris Kas Keluar 2026')
                        """)
                        .param("nama", k.lenderName())
                        .param("jenis", k.jenis())
                        .update(kh, "id");
                lenderId = kh.getKey().longValue();
                lenderIdByName.put(k.lenderName(), lenderId);
                uniqueLenders.add(k.lenderName());
            }
            if (!seenTranches.add(k.kodeTranche())) continue;
            jdbc.sql("""
                    INSERT INTO komparador_tranches (
                        lender_id, kode_tranche, pokok_awal, cicilan_pokok_bulanan,
                        bunga_bulanan, angsuran_ke, sisa_pokok, tgl_mulai, status
                    ) VALUES (
                        :lid, :kode, 0, :cicilan, :bunga, :angsKe, 0, '2026-01-01', :status
                    )
                    """)
                    .param("lid", lenderId)
                    .param("kode", k.kodeTranche())
                    .param("cicilan", k.cicilanPokokBulanan())
                    .param("bunga", k.bungaBulanan())
                    .param("angsKe", k.angsuranKe())
                    .param("status", k.lunas() ? "LUNAS" : "AKTIF")
                    .update();
            trancheCount++;
        }

        Money totalPiutang = Money.of(preview.sumCarryoverSisaDes2025());
        Money totalAssets = openingKasTunai.plus(openingBankBri).plus(totalPiutang);
        Money totalCreditFromSavings = Money.of(preview.totalSimpanan());
        Money balancingReserve = totalAssets.minus(totalCreditFromSavings);

        List<JournalLine> lines = new ArrayList<>();
        if (openingKasTunai.isPositive()) {
            lines.add(JournalLine.debit(AccountCode.KAS_TUNAI.code(), openingKasTunai, null, "Saldo Awal Kas Tunai 2026"));
        }
        if (openingBankBri.isPositive()) {
            lines.add(JournalLine.debit(AccountCode.BANK_BRI.code(), openingBankBri, null, "Saldo Awal Bank BRI 2026"));
        }
        if (totalPiutang.isPositive()) {
            lines.add(JournalLine.debit(AccountCode.PIUTANG_SP.code(), totalPiutang, null, "Saldo Awal Piutang SP (100 Pinjaman Carryover)"));
        }
        lines.add(JournalLine.credit(AccountCode.SIMPANAN_POKOK.code(), Money.of(preview.sumPokok()), null, "Saldo Awal Simpanan Pokok"));
        lines.add(JournalLine.credit(AccountCode.SIMPANAN_WAJIB.code(), Money.of(preview.sumWajib()), null, "Saldo Awal Simpanan Wajib"));
        lines.add(JournalLine.credit(AccountCode.SIMPANAN_SWK.code(), Money.of(preview.sumSwk()), null, "Saldo Awal SWK"));
        lines.add(JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), Money.of(preview.sumSukarela()), null, "Saldo Awal Simpanan Sukarela"));
        lines.add(JournalLine.credit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), Money.of(preview.sumCrpjak()), null, "Saldo Awal Cadangan CRPJAK/DAUK"));

        if (balancingReserve.isPositive()) {
            lines.add(JournalLine.credit(AccountCode.DANA_CADANGAN.code(), balancingReserve, null, "Penyeimbang Saldo Awal Ekuitas / Dana Cadangan"));
        } else if (balancingReserve.isNegative()) {
            lines.add(JournalLine.debit(AccountCode.DANA_CADANGAN.code(), balancingReserve.abs(), null, "Selisih Awal Saldo Cadangan (perlu input saldo Kas/Bank/Komparador)"));
        }

        String voucherNo = "SALDO-AWAL-2026";
        accountingService.postJournal(JournalEntry.create(
                voucherNo,
                LocalDate.of(2026, 1, 1),
                2026,
                "OPENING_BALANCE",
                "Import Saldo Awal 2026 dari 6 File Excel Koperasi Dana Hidup Sejahtera",
                "EXCEL_MIGRATION",
                dir.toAbsolutePath().toString(),
                actor,
                lines
        ));

        AccountingService.NeracaSnapshot neraca = accountingService.getNeracaSnapshot(2026);
        return new ExcelImportResult(
                preview.members().size(),
                duesInserted,
                coCount,
                new2026Count,
                uniqueLenders.size(),
                trancheCount,
                voucherNo,
                openingKasTunai,
                openingBankBri,
                totalCreditFromSavings,
                totalPiutang,
                balancingReserve,
                neraca.selisih(),
                neraca.isBalanced()
        );
    }

    // ==================== HELPERS ====================

    private Map<String, Money> computeOpeningAccounts(ParsedMigrationBundle bundle) {
        Map<String, Money> map = new LinkedHashMap<>();
        LocalDate fyStart = LocalDate.of(bundle.fiscalYear(), 1, 1);

        // Supplement non-subledger accounts
        for (Map.Entry<String, Long> e : bundle.supplementOpeningBalances().entrySet()) {
            map.put(e.getKey(), Money.of(e.getValue()));
        }

        long piutang;
        long pokok = 0, wajib = 0, swk = 0, sukarela = 0, crpjak = 0, shuPriorSukarela = 0;
        long komp = 0;

        if (bundle.mode() == MigrationMode.FULL_YTD_REPLAY) {
            piutang = bundle.carryoverLoans().stream().mapToLong(l -> l.loan().sisaPokokAwalTahun()).sum();
            for (MemberSnapshot m : bundle.members()) {
                if (m.isNewInFiscalYear()) continue;
                pokok += m.pokokOpening();
                wajib += m.wajibOpening();
                swk += m.swkOpening();
                sukarela += m.sukarelaOpening();
                shuPriorSukarela += Math.max(0L, m.sukarelaYtd());
                crpjak += m.crpjakOpening();
            }
            for (SupplementKomparadorTranche t : bundle.komparadorTranches()) {
                LocalDate d = parseDateSafe(t.tglMulai());
                if (d == null || d.isBefore(fyStart)) {
                    komp += t.sisaPokokAwal();
                }
            }
        } else {
            piutang = bundle.carryoverLoans().stream().mapToLong(l -> Math.max(0L, l.loan().sisaPokokAwalTahun() - l.totalPokokUpTo(bundle.cutoverMonth()))).sum()
                    + bundle.newYearLoans().stream().mapToLong(l -> Math.max(0L, l.loan().pokokAwal() - l.totalPokokUpTo(bundle.cutoverMonth()))).sum();
            for (MemberSnapshot m : bundle.members()) {
                pokok += m.pokok();
                wajib += m.wajibClosing();
                swk += m.swkClosing();
                sukarela += m.sukarelaClosing();
                crpjak += m.crpjakClosing();
            }
            komp = bundle.komparadorTranches().stream().mapToLong(SupplementKomparadorTranche::sisaPokokAwal).sum();
        }

        map.put(AccountCode.PIUTANG_SP.code(), Money.of(piutang));
        map.put(AccountCode.SIMPANAN_POKOK.code(), Money.of(pokok));
        map.put(AccountCode.SIMPANAN_WAJIB.code(), Money.of(wajib));
        map.put(AccountCode.SIMPANAN_SWK.code(), Money.of(swk));
        map.put(AccountCode.SIMPANAN_SUKARELA.code(), Money.of(sukarela));
        if (shuPriorSukarela > 0L) {
            map.merge(AccountCode.SHU_TAHUN_BERJALAN.code(), Money.of(shuPriorSukarela), Money::plus);
        }
        map.put(AccountCode.CADANGAN_CRPJAK_DAUK.code(), Money.of(crpjak));
        map.put(AccountCode.HUTANG_KOMPARADOR.code(), Money.of(komp));

        // Provisional balancing mode: balance against 3201 Dana Cadangan when no Cutover Supplement was provided
        if (!bundle.hasSupplementFile() && !bundle.komparadorTranches().isEmpty()) {
            long aktiva = sumAccounts(map, "1101", "1102", "1201");
            long liabEq = sumAccounts(map,
                    "2101", "2102", "2103", "2201", "2202",
                    "2301", "2302", "2303", "2304", "2305", "2306",
                    "3101", "3102", "3103", "3201", "3301");
            long balancing = aktiva - liabEq;
            if (balancing != 0L) {
                map.put(AccountCode.DANA_CADANGAN.code(), Money.of(balancing));
            }
        }
        return map;
    }

    private List<MonthFlowPreview> buildMonthPreviews(ParsedMigrationBundle bundle) {
        Map<Integer, TabelarisMonthBlock> masuk = new HashMap<>();
        for (TabelarisMonthBlock b : bundle.tabelarisMasukMonths()) masuk.put(b.month(), b);
        Map<Integer, TabelarisMonthBlock> keluar = new HashMap<>();
        for (TabelarisMonthBlock b : bundle.tabelarisKeluarMonths()) keluar.put(b.month(), b);
        List<MonthFlowPreview> list = new ArrayList<>();
        for (int m = 1; m <= bundle.cutoverMonth(); m++) {
            TabelarisMonthBlock mb = masuk.get(m);
            TabelarisMonthBlock kb = keluar.get(m);
            if (mb == null && kb == null) continue;
            list.add(new MonthFlowPreview(
                    m,
                    mb == null ? "-" : mb.noKas(),
                    kb == null ? "-" : kb.noKas(),
                    Money.of(mb == null ? 0L : mb.computedTotal()),
                    Money.of(kb == null ? 0L : kb.computedTotal())
            ));
        }
        return list;
    }

    private void postOpeningJournal(int fy, String voucherNo, Map<String, Money> accounts, String sourceLabel, String actor) {
        List<JournalLine> lines = new ArrayList<>();
        Set<String> debitAccounts = Set.of("1101", "1102", "1201");
        for (Map.Entry<String, Money> e : accounts.entrySet()) {
            if (e.getValue() == null || e.getValue().isZero()) continue;
            if (debitAccounts.contains(e.getKey())) {
                if (e.getValue().isPositive()) {
                    lines.add(JournalLine.debit(e.getKey(), e.getValue(), null, "Saldo Awal " + fy));
                } else {
                    lines.add(JournalLine.credit(e.getKey(), e.getValue().abs(), null, "Saldo Awal " + fy));
                }
            } else {
                if (e.getValue().isPositive()) {
                    lines.add(JournalLine.credit(e.getKey(), e.getValue(), null, "Saldo Awal " + fy));
                } else {
                    lines.add(JournalLine.debit(e.getKey(), e.getValue().abs(), null, "Penyeimbang Sementara Saldo Awal " + fy));
                }
            }
        }
        accountingService.postJournal(JournalEntry.create(
                voucherNo,
                LocalDate.of(fy, 1, 1),
                fy,
                "OPENING_BALANCE",
                "Saldo Awal TA " + fy + " (" + sourceLabel + ")",
                "EXCEL_MIGRATION_V2",
                sourceLabel,
                actor,
                lines
        ));
    }

    // ==================== POST-MIGRATION OPENING BALANCE ADJUSTMENT ====================

    public record OpeningBalanceSnapshot(
            int fiscalYear,
            boolean provisional,
            String voucherNo,
            Map<String, Money> lockedSubledgerAccounts,
            Map<String, Money> editableAccounts,
            Money totalAktiva,
            Money totalPasiva,
            Money selisih
    ) {}

    public OpeningBalanceSnapshot getOpeningBalanceSnapshot(int fiscalYear) {
        String voucherNo = "SALDO-AWAL-" + fiscalYear;
        Optional<JournalEntry> opt = journalRepository.findByVoucherNo(voucherNo);
        Map<String, Money> all = new LinkedHashMap<>();
        boolean provisional = false;
        if (opt.isPresent()) {
            JournalEntry entry = opt.get();
            provisional = entry.description() != null && entry.description().toLowerCase(Locale.ROOT).contains("provisional");
            Set<String> debitAccounts = Set.of("1101", "1102", "1201");
            for (JournalLine line : entry.lines()) {
                long signed = debitAccounts.contains(line.accountCode())
                        ? (line.debit().rupiah() - line.credit().rupiah())
                        : (line.credit().rupiah() - line.debit().rupiah());
                all.merge(line.accountCode(), Money.of(signed), Money::plus);
            }
            // Also detect provisional if 1101 and 1102 are both zero and sourceLabel was not marked final
            if (!provisional && all.getOrDefault("1101", Money.ZERO).isZero() && all.getOrDefault("1102", Money.ZERO).isZero()
                    && entry.referenceId() != null && !entry.referenceId().equals("FINAL_ADJUSTED")) {
                provisional = true;
            }
        }
        Map<String, Money> locked = new LinkedHashMap<>();
        for (String c : List.of("1201", "3101", "3102", "3103", "2101", "2201", "2102")) {
            locked.put(c, all.getOrDefault(c, Money.ZERO));
        }
        Map<String, Money> editable = new LinkedHashMap<>();
        for (String c : EDITABLE_OPENING_ACCOUNTS) {
            editable.put(c, all.getOrDefault(c, Money.ZERO));
        }
        Map<String, Money> combined = new LinkedHashMap<>(locked);
        combined.putAll(editable);
        long aktiva = sumAccounts(combined, "1101", "1102", "1201");
        long pasiva = sumAccounts(combined,
                "2101", "2102", "2103", "2201", "2202",
                "2301", "2302", "2303", "2304", "2305", "2306",
                "3101", "3102", "3103", "3201", "3301");
        return new OpeningBalanceSnapshot(fiscalYear, provisional, voucherNo, locked, editable,
                Money.of(aktiva), Money.of(pasiva), Money.of(aktiva - pasiva));
    }

    @Transactional
    public OpeningBalanceSnapshot updateOpeningBalances(
            int fiscalYear,
            Map<String, Money> nonSubledgerBalances,
            String reason,
            String actor
    ) {
        if (reason == null || reason.isBlank()) {
            throw new DomainException("Alasan penyesuaian saldo awal wajib diisi.");
        }
        for (String key : nonSubledgerBalances.keySet()) {
            if (SUBLEDGER_OPENING_ACCOUNTS.contains(key)) {
                throw new DomainException("Akun sub-ledger " + key + " terkunci dan tidak dapat diubah manual dari menu Saldo Awal.");
            }
        }
        OpeningBalanceSnapshot before = getOpeningBalanceSnapshot(fiscalYear);
        Map<String, Money> next = new LinkedHashMap<>(before.lockedSubledgerAccounts());
        for (String code : EDITABLE_OPENING_ACCOUNTS) {
            Money val = nonSubledgerBalances.getOrDefault(code, before.editableAccounts().getOrDefault(code, Money.ZERO));
            if (val == null) val = Money.ZERO;
            if (!"3201".equals(code) && val.isNegative()) {
                throw new DomainException("Saldo awal akun " + code + " tidak boleh negatif.");
            }
            next.put(code, val);
        }
        long aktiva = sumAccounts(next, "1101", "1102", "1201");
        long pasiva = sumAccounts(next,
                "2101", "2102", "2103", "2201", "2202",
                "2301", "2302", "2303", "2304", "2305", "2306",
                "3101", "3102", "3103", "3201", "3301");
        long selisih = aktiva - pasiva;
        if (selisih != 0L) {
            throw new DomainException("Neraca Saldo Awal tidak seimbang! Aktiva = " + Money.of(aktiva).formatRupiah()
                    + ", Kewajiban + Ekuitas = " + Money.of(pasiva).formatRupiah()
                    + ", Selisih = " + Money.of(selisih).formatRupiah() + ". Selisih wajib Rp 0.");
        }

        String safeActor = (actor == null || actor.isBlank()) ? "system" : actor.trim();
        journalRepository.deleteByJournalTypeAndFiscalYear("OPENING_BALANCE", fiscalYear);
        postOpeningJournal(fiscalYear, "SALDO-AWAL-" + fiscalYear, next, "FINAL_ADJUSTED", safeActor);

        auditLogService.record(
                safeActor,
                "OPENING_BALANCE_ADJUSTED",
                "OPENING_BALANCE",
                String.valueOf(fiscalYear),
                "Penyesuaian SALDO-AWAL-" + fiscalYear + " • Aktiva=" + Money.of(aktiva).formatRupiah()
                        + " • Kas=" + next.getOrDefault("1101", Money.ZERO).formatRupiah()
                        + " • Bank=" + next.getOrDefault("1102", Money.ZERO).formatRupiah()
                        + " • Cadangan=" + next.getOrDefault("3201", Money.ZERO).formatRupiah()
                        + " • Alasan: " + reason.trim()
        );
        return getOpeningBalanceSnapshot(fiscalYear);
    }

    private void ensureFiscalYearExists(int fy) {
        Integer count = jdbc.sql("SELECT COUNT(*) FROM fiscal_years WHERE fiscal_year = :fy")
                .param("fy", fy).query(Integer.class).single();
        if (count == null || count == 0) {
            jdbc.sql("INSERT INTO fiscal_years (fiscal_year, status) VALUES (:fy, 'OPEN')")
                    .param("fy", fy).update();
        }
    }

    private void clearPreviousMigrationState(int fy) {
        jdbc.sql("DELETE FROM period_snapshots WHERE fiscal_year = :fy").param("fy", fy).update();
        jdbc.sql("DELETE FROM period_locks WHERE fiscal_year = :fy").param("fy", fy).update();
        jdbc.sql("DELETE FROM komparador_payments").update();
        jdbc.sql("DELETE FROM komparador_tranches").update();
        jdbc.sql("DELETE FROM komparador_lenders").update();
        jdbc.sql("DELETE FROM loan_payments").update();
        jdbc.sql("DELETE FROM loans").update();
        jdbc.sql("DELETE FROM dues_payments").update();
        jdbc.sql("DELETE FROM member_savings").update();
        jdbc.sql("DELETE FROM members").update();
        journalRepository.deleteByJournalType("OPENING_BALANCE");
        jdbc.sql("DELETE FROM app_settings WHERE setting_key LIKE :pat")
                .param("pat", "tabelaris.no_kas.%." + fy + ".%").update();
    }

    private long insertMember(MemberSnapshot m, String tglGabung) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO members (no_anggota, no_urut, nama, no_hp, tempat_tinggal, status, tgl_gabung)
                VALUES (:noAgt, :noUrt, :nama, :hp, :alamat, 'AKTIF', :tgl)
                """)
                .param("noAgt", m.noAnggota())
                .param("noUrt", m.noUrut())
                .param("nama", m.nama())
                .param("hp", m.noHp() == null || m.noHp().isBlank() ? null : m.noHp())
                .param("alamat", m.tempatTinggal() == null || m.tempatTinggal().isBlank() ? null : m.tempatTinggal())
                .param("tgl", tglGabung)
                .update(kh, "id");
        return kh.getKey().longValue();
    }

    private long insertLoanOpening(LoanWithMonthlyPayments l, long memberId, boolean isCarryover) {
        long atb = l.loan().tenorBulan() > 0 ? Math.round((double) l.loan().pokokAwal() / l.loan().tenorBulan()) : 0L;
        long sisaAwal = isCarryover ? l.loan().sisaPokokAwalTahun() : l.loan().pokokAwal();
        String status = sisaAwal <= 0 ? "LUNAS" : "BERJALAN";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO loans (
                    no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                    tenor_bulan, suku_bunga_persen, atb_bulanan,
                    potongan_adm, adm_persen, potongan_swk, swk_persen,
                    potongan_crppu, crppu_persen, potongan_sukarela,
                    sisa_pokok_awal_tahun, sisa_pokok, status
                ) VALUES (
                    :noPk, :mid, :loanType, :origin, :pokokAwal, :tgl,
                    :tenor, 1.5, :atb,
                    :pAdm, :admPct, :pSwk, :swkPct,
                    :pCrp, :crpPct, :pSkr,
                    :sisaAwal, :sisaCur, :status
                )
                """)
                .param("noPk", l.loan().noPk())
                .param("mid", memberId)
                .param("loanType", l.loan().tenorBulan() <= 6 ? "JANGKA_PENDEK" : "REGULER")
                .param("origin", l.loan().originCategory())
                .param("pokokAwal", l.loan().pokokAwal())
                .param("tgl", l.loan().tglRealisasi())
                .param("tenor", l.loan().tenorBulan())
                .param("atb", atb)
                .param("pAdm", l.potonganAdm())
                .param("admPct", l.admPersen())
                .param("pSwk", l.potonganSwk())
                .param("swkPct", l.swkPersen())
                .param("pCrp", l.potonganCrppu())
                .param("crpPct", l.crppuPersen())
                .param("pSkr", l.potonganSukarela())
                .param("sisaAwal", isCarryover ? l.loan().sisaPokokAwalTahun() : 0L)
                .param("sisaCur", sisaAwal)
                .param("status", status)
                .update(kh, "id");
        return kh.getKey().longValue();
    }

    private long insertLoanWithDeductions(LoanWithMonthlyPayments l, Map<Integer, Long> memberIdByNo, boolean isCarryover, int cutoverMonth) {
        Long mid = memberIdByNo.get(l.loan().noAnggota());
        if (mid == null) return -1L;
        long base = isCarryover ? l.loan().sisaPokokAwalTahun() : l.loan().pokokAwal();
        long sisaAkhir = Math.max(0L, base - l.totalPokokUpTo(cutoverMonth));
        long atb = l.loan().tenorBulan() > 0 ? Math.round((double) l.loan().pokokAwal() / l.loan().tenorBulan()) : 0L;
        String status = sisaAkhir <= 0 ? "LUNAS" : "BERJALAN";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO loans (
                    no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                    tenor_bulan, suku_bunga_persen, atb_bulanan,
                    potongan_adm, adm_persen, potongan_swk, swk_persen,
                    potongan_crppu, crppu_persen, potongan_sukarela,
                    sisa_pokok_awal_tahun, sisa_pokok, status
                ) VALUES (
                    :noPk, :mid, :loanType, :origin, :pokokAwal, :tgl,
                    :tenor, 1.5, :atb,
                    :pAdm, :admPct, :pSwk, :swkPct,
                    :pCrp, :crpPct, :pSkr,
                    :sisaAwal, :sisaAkhir, :status
                )
                """)
                .param("noPk", l.loan().noPk())
                .param("mid", mid)
                .param("loanType", l.loan().tenorBulan() <= 6 ? "JANGKA_PENDEK" : "REGULER")
                .param("origin", l.loan().originCategory())
                .param("pokokAwal", l.loan().pokokAwal())
                .param("tgl", l.loan().tglRealisasi())
                .param("tenor", l.loan().tenorBulan())
                .param("atb", atb)
                .param("pAdm", l.potonganAdm())
                .param("admPct", l.admPersen())
                .param("pSwk", l.potonganSwk())
                .param("swkPct", l.swkPersen())
                .param("pCrp", l.potonganCrppu())
                .param("crpPct", l.crppuPersen())
                .param("pSkr", l.potonganSukarela())
                .param("sisaAwal", isCarryover ? l.loan().sisaPokokAwalTahun() : 0L)
                .param("sisaAkhir", sisaAkhir)
                .param("status", status)
                .update(kh, "id");
        return kh.getKey().longValue();
    }

    private int insertSnapshotLoanPayments(long loanId, LoanWithMonthlyPayments l, int fy, int cutoverMonth) {
        int inserted = 0;
        boolean isCo = "CARRYOVER_2025".equals(l.loan().originCategory());
        long runningSisa = isCo ? l.loan().sisaPokokAwalTahun() : l.loan().pokokAwal();
        for (int m = 1; m <= cutoverMonth; m++) {
            long p = l.monthlyPokok()[m - 1];
            long b = l.monthlyBunga()[m - 1];
            long a = l.monthlyAtb()[m - 1];
            if (p <= 0 && b <= 0) continue;
            runningSisa = Math.max(0L, runningSisa - p);
            LocalDate d = LocalDate.of(fy, m, 1);
            jdbc.sql("""
                    INSERT INTO loan_payments (
                        loan_id, tgl_bayar, fiscal_year, period_month,
                        bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, is_pelunasan, status
                    ) VALUES (
                        :lid, :tgl, :fy, :month, :p, :b, :a, :sisa, :pel, 'POSTED'
                    )
                    """)
                    .param("lid", loanId)
                    .param("tgl", d.withDayOfMonth(d.lengthOfMonth()).toString())
                    .param("fy", fy)
                    .param("month", m)
                    .param("p", p)
                    .param("b", b)
                    .param("a", a)
                    .param("sisa", runningSisa)
                    .param("pel", runningSisa == 0L ? 1 : 0)
                    .update();
            inserted++;
        }
        return inserted;
    }

    private long ensureKomparadorLender(String nama, String jenis, Map<String, Long> cache) {
        String norm = PoiExcelWorkbookParser.normalizeName(nama);
        Long existing = cache.get(norm);
        if (existing != null) return existing;
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO komparador_lenders (nama, jenis, catatan)
                VALUES (:nama, :jenis, 'Migrasi Excel Ground Truth')
                """)
                .param("nama", nama.trim())
                .param("jenis", jenis)
                .update(kh, "id");
        long id = kh.getKey().longValue();
        cache.put(norm, id);
        return id;
    }

    private long insertKomparadorTranche(long lenderId, SupplementKomparadorTranche t, int angsKe, long sisa, String status) {
        return insertKomparadorTrancheRaw(lenderId, t.kodeTranche(), t.pokokAwal(), t.tenorBulan(),
                t.cicilanPokokBulanan(), t.bungaBulanan(), angsKe, sisa, t.tglMulai(), status);
    }

    private long insertKomparadorTrancheRaw(
            long lenderId, String kode, long pokokAwal, int tenor, long cicilan,
            long bunga, int angsKe, long sisa, String tglMulai, String status
    ) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO komparador_tranches (
                    lender_id, kode_tranche, pokok_awal, tenor_bulan, cicilan_pokok_bulanan,
                    bunga_bulanan, angsuran_ke, sisa_pokok, tgl_mulai, status
                ) VALUES (
                    :lid, :kode, :pokokAwal, :tenor, :cicilan, :bunga, :ak, :sisa, :tgl, :status
                )
                """)
                .param("lid", lenderId)
                .param("kode", kode)
                .param("pokokAwal", pokokAwal)
                .param("tenor", tenor)
                .param("cicilan", cicilan)
                .param("bunga", bunga)
                .param("ak", angsKe)
                .param("sisa", sisa)
                .param("tgl", tglMulai)
                .param("status", status)
                .update(kh, "id");
        return kh.getKey().longValue();
    }

    private int insertLoansV1(List<ImportedLoan> loans, Map<Integer, Long> memberIdByNo) {
        int inserted = 0;
        for (ImportedLoan l : loans) {
            Long memberId = memberIdByNo.get(l.noAnggota());
            if (memberId == null) continue;
            long atb = l.tenorBulan() > 0 ? Math.round((double) l.pokokAwal() / l.tenorBulan()) : 0L;
            String status = l.sisaPokokAkhir() <= 0 ? "LUNAS" : "BERJALAN";
            jdbc.sql("""
                    INSERT INTO loans (
                        no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                        tenor_bulan, suku_bunga_persen, atb_bulanan, potongan_adm, potongan_swk,
                        potongan_crppu, crppu_persen, sisa_pokok_awal_tahun, sisa_pokok, status
                    ) VALUES (
                        :noPk, :mid, :loanType, :origin, :pokokAwal, :tgl,
                        :tenor, 1.5, :atb, 0, 0, 0, 0, :sisaAwal, :sisaAkhir, :status
                    )
                    """)
                    .param("noPk", l.noPk())
                    .param("mid", memberId)
                    .param("loanType", l.tenorBulan() <= 6 ? "JANGKA_PENDEK" : "REGULER")
                    .param("origin", l.originCategory())
                    .param("pokokAwal", l.pokokAwal())
                    .param("tgl", l.tglRealisasi())
                    .param("tenor", l.tenorBulan())
                    .param("atb", atb)
                    .param("sisaAwal", l.sisaPokokAwalTahun())
                    .param("sisaAkhir", l.sisaPokokAkhir())
                    .param("status", status)
                    .update();
            inserted++;
        }
        return inserted;
    }

    private String classifyKeluarJournalType(TabelarisExcelLine line) {
        if (line.sectionHint().startsWith("MEMBER_EXIT")) return "MEMBER_RESIGNATION";
        for (String code : line.accountAmounts().keySet()) {
            if (code.startsWith("23") || code.equals("3201") || code.equals("2202")) return "FUND_DISBURSEMENT";
            if (code.equals("5102") || code.equals("5103") || code.equals("2103")) return "EXPENSE";
            if (code.equals("2101")) return "SUKARELA_WITHDRAW";
        }
        return "EXPENSE";
    }

    private Long resolveMemberFromText(String text, Map<String, Long> memberIdByNormName) {
        if (text == null || text.isBlank()) return null;
        String upper = PoiExcelWorkbookParser.normalizeName(text);
        for (Map.Entry<String, Long> e : memberIdByNormName.entrySet()) {
            if (!e.getKey().isBlank() && upper.contains(e.getKey())) {
                return e.getValue();
            }
        }
        // Fallback: fuzzy match (handles e.g. "Made Sunarsih" -> "MADE SUNARSIH BADRA")
        Long bestId = null;
        double bestScore = 0.0;
        for (Map.Entry<String, Long> e : memberIdByNormName.entrySet()) {
            double score = PoiExcelWorkbookParser.fuzzyNameScore(upper, e.getKey());
            if (score > bestScore && score >= 0.72) {
                bestScore = score;
                bestId = e.getValue();
            }
        }
        return bestId;
    }

    private String normalizeTrancheKey(String uraian) {
        return uraian.toLowerCase(Locale.ROOT).replace("lunas", "").replaceAll("\\s+", " ").trim();
    }

    private String nextVoucher(int fy, int month, String prefix, int seq) {
        return String.format("%s-%d%02d-%04d", prefix, fy, month, seq);
    }

    private long sumAccounts(Map<String, Money> map, String... codes) {
        long sum = 0L;
        for (String c : codes) sum += map.getOrDefault(c, Money.ZERO).rupiah();
        return sum;
    }

    private LocalDate parseDateSafe(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.length() > 10 ? raw.substring(0, 10) : raw);
        } catch (Exception ignored) {
            return null;
        }
    }
}
