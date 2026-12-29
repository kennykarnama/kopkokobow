package id.kopds.kopkokobow.reporting.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.ImportedDuesEntry;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.MigrationMode;
import id.kopds.kopkokobow.reporting.domain.MigrationVerificationReport;
import id.kopds.kopkokobow.reporting.domain.MigrationVerificationReport.CheckResult;
import id.kopds.kopkokobow.reporting.domain.NominatifSimpananRow;
import id.kopds.kopkokobow.reporting.domain.NominatifUtangRow;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.LoanWithMonthlyPayments;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.MemberSnapshot;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.TabelarisMonthBlock;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 7-Check Ground-Truth Parity Verification Suite comparing live database reports
 * against parsed legacy Excel workbooks.
 */
@Service
public class ExcelMigrationVerifier {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JdbcClient jdbc;
    private final AccountingService accountingService;
    private final ReportingQueryService reportingService;

    public ExcelMigrationVerifier(
            JdbcClient jdbc,
            AccountingService accountingService,
            ReportingQueryService reportingService
    ) {
        this.jdbc = jdbc;
        this.accountingService = accountingService;
        this.reportingService = reportingService;
    }

    public MigrationVerificationReport verify(ParsedMigrationBundle bundle, String actor, int lockedMonthsCount) {
        int fy = bundle.fiscalYear();
        int cutoverMonth = bundle.cutoverMonth();
        boolean isReplay = bundle.mode() == MigrationMode.FULL_YTD_REPLAY;

        List<CheckResult> checks = new ArrayList<>();
        checks.add(check1NeracaBalanced(fy));
        checks.add(check2GlSubLedgerTieOut(fy));
        checks.add(check3NominatifSimpanan(bundle));
        checks.add(check4NominatifUtang(bundle));
        checks.add(check5KontrolIuran(bundle));
        if (isReplay) {
            checks.add(check6TabelarisCashFlow(bundle));
            checks.add(check7BpkAndDaftarPeminjam(bundle));
        } else {
            checks.add(new CheckResult(6, "Tabelaris Kas Masuk & Keluar", true, true,
                    "Dilewati pada Mode B (Snapshot Saldo Akhir — pembukuan bulanan dimulai bulan berikutnya).", List.of()));
            checks.add(new CheckResult(7, "Bukti Penerimaan Kas & Daftar Peminjam", true, true,
                    "Dilewati pada Mode B (Snapshot Saldo Akhir — laporan bulanan dimulai bulan berikutnya).", List.of()));
        }

        return new MigrationVerificationReport(
                fy,
                cutoverMonth,
                bundle.mode(),
                LocalDateTime.now().format(TS_FMT),
                actor == null ? "system" : actor,
                checks,
                lockedMonthsCount,
                bundle.anomalies()
        );
    }

    private CheckResult check1NeracaBalanced(int fy) {
        AccountingService.NeracaSnapshot neraca = accountingService.getNeracaSnapshot(fy);
        List<String> diffs = new ArrayList<>();
        if (!neraca.isBalanced()) {
            diffs.add("Total Aktiva = " + neraca.totalAktiva().formatRupiah()
                    + ", Total Pasiva = " + neraca.totalPasiva().formatRupiah()
                    + ", Selisih = " + neraca.selisih().formatRupiah());
        }
        String summary = "Aktiva " + neraca.totalAktiva().formatRupiah()
                + " vs Pasiva " + neraca.totalPasiva().formatRupiah()
                + " (Selisih " + neraca.selisih().formatRupiah() + ")";
        return new CheckResult(1, "Persamaan Neraca (Aktiva = Kewajiban + Ekuitas)", neraca.isBalanced(), false, summary, diffs);
    }

    private CheckResult check2GlSubLedgerTieOut(int fy) {
        Map<String, Money> gl = accountingService.getAccountBalances(fy);
        List<String> diffs = new ArrayList<>();

        long subPokok = queryLong("SELECT COALESCE(SUM(simpanan_pokok), 0) FROM member_savings");
        long subWajib = queryLong("SELECT COALESCE(SUM(simpanan_wajib), 0) FROM member_savings");
        long subSwk = queryLong("SELECT COALESCE(SUM(swk), 0) FROM member_savings");
        long subSukarela = queryLong("SELECT COALESCE(SUM(simpanan_sukarela), 0) FROM member_savings");
        long subCrpjak = queryLong("SELECT COALESCE(SUM(crpjak_dauk), 0) FROM member_savings");
        long subPiutang = queryLong("SELECT COALESCE(SUM(sisa_pokok), 0) FROM loans WHERE status IN ('BERJALAN','LUNAS')");
        long subKomp = queryLong("SELECT COALESCE(SUM(sisa_pokok), 0) FROM komparador_tranches WHERE status IN ('AKTIF','LUNAS')");

        long driftWajib = queryLongParam("""
                SELECT COALESCE(SUM(jl.credit - jl.debit), 0)
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.fiscal_year = :fy AND j.reference_type = 'DUES_DRIFT_ADJ' AND jl.account_code = '3102'
                """, fy);
        long driftCrpjak = queryLongParam("""
                SELECT COALESCE(SUM(jl.credit - jl.debit), 0)
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.fiscal_year = :fy AND j.reference_type = 'DUES_DRIFT_ADJ' AND jl.account_code = '2201'
                """, fy);

        compareGlSub("3101 Simpanan Pokok", gl.getOrDefault("3101", Money.ZERO).rupiah(), subPokok, diffs);
        compareGlSub("3102 Simpanan Wajib" + (driftWajib != 0 ? " (termasuk penyesuaian selisih Kontrol)" : ""),
                gl.getOrDefault("3102", Money.ZERO).rupiah(), subWajib + driftWajib, diffs);
        compareGlSub("3103 SWK", gl.getOrDefault("3103", Money.ZERO).rupiah(), subSwk, diffs);
        compareGlSub("2101 Simpanan Sukarela", gl.getOrDefault("2101", Money.ZERO).rupiah(), subSukarela, diffs);
        compareGlSub("2201 CRPJAK / DAUK" + (driftCrpjak != 0 ? " (termasuk penyesuaian selisih Kontrol)" : ""),
                gl.getOrDefault("2201", Money.ZERO).rupiah(), subCrpjak + driftCrpjak, diffs);
        compareGlSub("1201 Piutang SP", gl.getOrDefault("1201", Money.ZERO).rupiah(), subPiutang, diffs);
        compareGlSub("2102 Hutang Komparador", gl.getOrDefault("2102", Money.ZERO).rupiah(), subKomp, diffs);

        boolean ok = diffs.isEmpty();
        String driftNote = (driftWajib != 0 || driftCrpjak != 0)
                ? " (Termasuk penyesuaian terflag Kontrol vs Tabelaris: Wajib "
                + Money.of(driftWajib).formatRupiah() + ", APJAK " + Money.of(driftCrpjak).formatRupiah() + ")"
                : "";
        String summary = ok ? "7/7 akun buku besar cocok persis dengan sub-ledger (selisih Rp 0)." + driftNote
                : diffs.size() + " akun tidak cocok dengan sub-ledger.";
        return new CheckResult(2, "Kesesuaian Buku Besar (GL) ↔ Sub-Ledger", ok, false, summary, diffs);
    }

    private CheckResult check3NominatifSimpanan(ParsedMigrationBundle bundle) {
        List<NominatifSimpananRow> liveRows = reportingService.getNominatifSimpanan(bundle.fiscalYear());
        Map<Integer, NominatifSimpananRow> liveByNo = new HashMap<>();
        for (NominatifSimpananRow r : liveRows) {
            liveByNo.put(r.noAnggota(), r);
        }

        String crpjakMode = jdbc.sql("SELECT setting_value FROM app_settings WHERE setting_key = 'iuran.crpjak_mode'")
                .query(String.class).optional().orElse("EQUAL_POOL_SHARE");
        boolean equalPoolMode = !"AKUMULASI_INDIVIDU".equalsIgnoreCase(crpjakMode.trim());

        List<String> diffs = new ArrayList<>();
        long expCrp = 0, expPok = 0, expWaj = 0, expSwk = 0, expSkr = 0;
        long actCrp = 0, actPok = 0, actWaj = 0, actSwk = 0, actSkr = 0;
        int expectedActiveCount = 0;
        boolean isReplay = bundle.mode() == MigrationMode.FULL_YTD_REPLAY;

        Map<Integer, long[]> ytdDuesByMember = new HashMap<>();
        Map<Integer, long[]> ytdDedByMember = new HashMap<>();
        Map<Integer, long[]> exitByMember = new HashMap<>();
        if (isReplay) {
            for (ImportedDuesEntry d : bundle.duesEntries()) {
                if (d.month() < 1 || d.month() > bundle.cutoverMonth()) continue;
                long[] arr = ytdDuesByMember.computeIfAbsent(d.noAnggota(), k -> new long[2]);
                arr[0] += d.wajibAmount();
                arr[1] += d.daukAmount();
            }
            for (LoanWithMonthlyPayments l : bundle.newYearLoans()) {
                LocalDate td = parseDateSafe(l.loan().tglRealisasi());
                if (td == null || td.getYear() != bundle.fiscalYear() || td.getMonthValue() > bundle.cutoverMonth()) continue;
                long[] arr = ytdDedByMember.computeIfAbsent(l.loan().noAnggota(), k -> new long[2]);
                arr[0] += l.potonganSwk();
                arr[1] += l.potonganSukarela();
            }
            // Collect member exits recorded via MEMBER_RESIGNATION journals
            jdbc.sql("""
                    SELECT m.no_anggota, jl.account_code, COALESCE(SUM(jl.debit - jl.credit), 0) AS amt
                    FROM journal_lines jl
                    JOIN journals j ON j.id = jl.journal_id
                    JOIN members m ON m.id = jl.member_id
                    WHERE j.fiscal_year = :fy AND j.journal_type = 'MEMBER_RESIGNATION'
                      AND jl.account_code IN ('3101','3102','3103','2101','2201')
                    GROUP BY m.no_anggota, jl.account_code
                    """)
                    .param("fy", bundle.fiscalYear())
                    .query((rs, rowNum) -> {
                        long[] arr = exitByMember.computeIfAbsent(rs.getInt("no_anggota"), k -> new long[5]);
                        long amt = rs.getLong("amt");
                        switch (rs.getString("account_code")) {
                            case "3101" -> arr[0] += amt;
                            case "3102" -> arr[1] += amt;
                            case "3103" -> arr[2] += amt;
                            case "2101" -> arr[3] += amt;
                            case "2201" -> arr[4] += amt;
                        }
                        return null;
                    })
                    .list();
        }

        for (MemberSnapshot m : bundle.members()) {
            long eCrp, ePok, eWaj, eSwk, eSkr;
            if (isReplay) {
                long[] dues = ytdDuesByMember.getOrDefault(m.noAnggota(), new long[2]);
                long[] ded = ytdDedByMember.getOrDefault(m.noAnggota(), new long[2]);
                long[] ex = exitByMember.getOrDefault(m.noAnggota(), new long[5]);
                boolean isNew = m.isNewInFiscalYear();
                ePok = (isNew ? (m.joinMonth() <= bundle.cutoverMonth() ? m.pokok() : 0L) : m.pokokOpening()) - ex[0];
                eWaj = (isNew ? 0L : m.wajibOpening()) + dues[0] - ex[1];
                eSwk = (isNew ? 0L : m.swkOpening()) + ded[0] - ex[2];
                eSkr = (isNew ? 0L : (m.sukarelaOpening() + m.sukarelaYtd())) + ded[1] - ex[3];
                eCrp = (isNew ? 0L : m.crpjakOpening()) + dues[1] - ex[4];
                if (exitByMember.containsKey(m.noAnggota())
                        && ePok == 0L && eWaj == 0L && eSwk == 0L && eSkr == 0L && eCrp == 0L) {
                    continue;
                }
            } else {
                eCrp = m.crpjakClosing();
                ePok = m.pokok();
                eWaj = m.wajibClosing();
                eSwk = m.swkClosing();
                eSkr = m.sukarelaClosing();
            }

            expectedActiveCount++;
            expCrp += eCrp;
            expPok += ePok;
            expWaj += eWaj;
            expSwk += eSwk;
            expSkr += eSkr;

            NominatifSimpananRow lr = liveByNo.get(m.noAnggota());
            if (lr == null) {
                diffs.add("Anggota #" + m.noAnggota() + " (" + m.nama() + ") tidak ada di laporan Nominatif Simpanan.");
                continue;
            }
            actCrp += lr.crpjak().rupiah();
            actPok += lr.pokok().rupiah();
            actWaj += lr.wajib().rupiah();
            actSwk += lr.swk().rupiah();
            actSkr += lr.sukarela().rupiah();

            boolean crpMismatch = !equalPoolMode && lr.crpjak().rupiah() != eCrp;
            if (crpMismatch
                    || lr.pokok().rupiah() != ePok
                    || lr.wajib().rupiah() != eWaj
                    || lr.swk().rupiah() != eSwk
                    || lr.sukarela().rupiah() != eSkr) {
                if (diffs.size() < 25) {
                    diffs.add("Anggota #" + m.noAnggota() + " " + m.nama() + ": "
                            + "CRPJAK " + lr.crpjak().rupiah() + "/" + eCrp
                            + ", Pokok " + lr.pokok().rupiah() + "/" + ePok
                            + ", Wajib " + lr.wajib().rupiah() + "/" + eWaj
                            + ", SWK " + lr.swk().rupiah() + "/" + eSwk
                            + ", Sukarela " + lr.sukarela().rupiah() + "/" + eSkr);
                }
            }
        }

        if (liveRows.size() != expectedActiveCount) {
            diffs.add(0, "Jumlah anggota aktif berbeda: DB = " + liveRows.size() + ", Expected = " + expectedActiveCount);
        }
        if (equalPoolMode && actCrp != expCrp) {
            diffs.add("Total pool CRPJAK berbeda: DB = " + Money.of(actCrp).formatRupiah() + ", Expected = " + Money.of(expCrp).formatRupiah());
        }

        boolean ok = diffs.isEmpty();
        long expTot = expPok + expWaj + expSwk + expSkr;
        long actTot = actPok + actWaj + actSwk + actSkr;
        String summary = expectedActiveCount + " anggota aktif • Total Simpanan (1771-V) "
                + Money.of(actTot).formatRupiah() + " vs Excel " + Money.of(expTot).formatRupiah()
                + " • CRPJAK " + Money.of(actCrp).formatRupiah() + " vs " + Money.of(expCrp).formatRupiah();
        return new CheckResult(3, "Nominatif Simpanan Anggota (Lampiran 1771-V)", ok, false, summary, diffs);
    }

    private CheckResult check4NominatifUtang(ParsedMigrationBundle bundle) {
        List<NominatifUtangRow> liveRows = reportingService.getNominatifUtang(bundle.fiscalYear());
        Map<String, NominatifUtangRow> liveByPk = new HashMap<>();
        for (NominatifUtangRow r : liveRows) {
            liveByPk.put(r.noPk(), r);
        }

        List<LoanWithMonthlyPayments> expected = new ArrayList<>();
        expected.addAll(bundle.carryoverLoans());
        expected.addAll(bundle.newYearLoans());

        List<String> diffs = new ArrayList<>();
        if (liveRows.size() != expected.size()) {
            diffs.add("Jumlah pinjaman berbeda: DB = " + liveRows.size() + ", Excel = " + expected.size());
        }

        long expSisaTotal = 0L;
        long actSisaTotal = 0L;
        for (LoanWithMonthlyPayments el : expected) {
            String pk = el.loan().noPk();
            boolean isCo = "CARRYOVER_2025".equals(el.loan().originCategory());
            long base = isCo ? el.loan().sisaPokokAwalTahun() : el.loan().pokokAwal();
            long expPaidPokok = el.totalPokokUpTo(bundle.cutoverMonth());
            long expPaidBunga = el.totalBungaUpTo(bundle.cutoverMonth());
            long expSisa = Math.max(0L, base - expPaidPokok);
            String expStatus = expSisa == 0L ? "LUNAS" : "BERJALAN";
            expSisaTotal += expSisa;

            NominatifUtangRow lr = liveByPk.get(pk);
            if (lr == null) {
                if (diffs.size() < 25) diffs.add("Pinjaman " + pk + " (" + el.loan().nama() + ") hilang di Nominatif Utang.");
                continue;
            }
            actSisaTotal += lr.sisaPokok().rupiah();

            if (lr.pokokAwal().rupiah() != el.loan().pokokAwal()
                    || lr.bayarPokokTahunIni().rupiah() != expPaidPokok
                    || lr.bayarBungaTahunIni().rupiah() != expPaidBunga
                    || lr.sisaPokok().rupiah() != expSisa
                    || !lr.status().equalsIgnoreCase(expStatus)) {
                if (diffs.size() < 25) {
                    diffs.add("PK " + pk + " (" + el.loan().nama() + "): "
                            + "PokokBayar " + lr.bayarPokokTahunIni().rupiah() + "/" + expPaidPokok
                            + ", BungaBayar " + lr.bayarBungaTahunIni().rupiah() + "/" + expPaidBunga
                            + ", Sisa " + lr.sisaPokok().rupiah() + "/" + expSisa
                            + ", Status " + lr.status() + "/" + expStatus);
                }
            }
        }

        boolean ok = diffs.isEmpty();
        String summary = expected.size() + " pinjaman • Sisa Pokok "
                + Money.of(actSisaTotal).formatRupiah() + " vs Excel " + Money.of(expSisaTotal).formatRupiah();
        return new CheckResult(4, "Nominatif Utang Anggota", ok, false, summary, diffs);
    }

    private CheckResult check5KontrolIuran(ParsedMigrationBundle bundle) {
        List<KontrolIuranRow> liveRows = reportingService.getKontrolIuranMatrix(bundle.fiscalYear());
        Map<Integer, KontrolIuranRow> liveByNo = new HashMap<>();
        for (KontrolIuranRow r : liveRows) {
            liveByNo.put(r.noAnggota(), r);
        }

        Map<String, long[]> expByMemberMonth = new HashMap<>();
        for (ImportedDuesEntry d : bundle.duesEntries()) {
            if (d.month() < 1 || d.month() > bundle.cutoverMonth()) continue;
            long[] arr = expByMemberMonth.computeIfAbsent(d.noAnggota() + ":" + d.month(), k -> new long[2]);
            arr[0] += d.wajibAmount();
            arr[1] += d.daukAmount();
        }

        List<String> diffs = new ArrayList<>();
        int checkedCells = 0;
        for (MemberSnapshot m : bundle.members()) {
            KontrolIuranRow lr = liveByNo.get(m.noAnggota());
            if (lr == null) {
                diffs.add("Anggota #" + m.noAnggota() + " tidak ada di Kontrol Iuran.");
                continue;
            }
            for (int month = 1; month <= bundle.cutoverMonth(); month++) {
                checkedCells++;
                long[] exp = expByMemberMonth.getOrDefault(m.noAnggota() + ":" + month, new long[2]);
                long actW = lr.wajibPerMonth()[month - 1];
                long actD = lr.daukPerMonth()[month - 1];
                if (actW != exp[0] || actD != exp[1]) {
                    if (diffs.size() < 25) {
                        diffs.add("Anggota #" + m.noAnggota() + " Bln " + month + ": "
                                + "Wajib " + actW + "/" + exp[0] + ", DAUK " + actD + "/" + exp[1]);
                    }
                }
            }
        }

        boolean ok = diffs.isEmpty();
        String summary = checkedCells + " sel anggota-bulan diperiksa (Bln 1–" + bundle.cutoverMonth() + ") • "
                + (ok ? "0 perbedaan." : diffs.size() + " sel berbeda.");
        return new CheckResult(5, "Kontrol Simpanan Wajib & CRPJAK", ok, false, summary, diffs);
    }

    private CheckResult check6TabelarisCashFlow(ParsedMigrationBundle bundle) {
        int fy = bundle.fiscalYear();
        Map<Integer, TabelarisMonthBlock> expMasuk = new HashMap<>();
        for (TabelarisMonthBlock b : bundle.tabelarisMasukMonths()) expMasuk.put(b.month(), b);
        Map<Integer, TabelarisMonthBlock> expKeluar = new HashMap<>();
        for (TabelarisMonthBlock b : bundle.tabelarisKeluarMonths()) expKeluar.put(b.month(), b);

        List<String> diffs = new ArrayList<>();
        long totalMasukYtd = 0L;
        long totalKeluarYtd = 0L;

        for (int m = 1; m <= bundle.cutoverMonth(); m++) {
            List<TabelarisRow> mRows = reportingService.getTabelarisKasMasuk(fy, m);
            List<TabelarisRow> kRows = reportingService.getTabelarisKasKeluar(fy, m);
            long actM = mRows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
            long actK = kRows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
            totalMasukYtd += actM;
            totalKeluarYtd += actK;

            TabelarisMonthBlock em = expMasuk.get(m);
            TabelarisMonthBlock ek = expKeluar.get(m);
            long expMVal = em == null ? 0L : em.computedTotal();
            long expKVal = ek == null ? 0L : ek.computedTotal();
            if (actM != expMVal) {
                diffs.add("Kas Masuk Bulan " + m + ": DB " + Money.of(actM).formatRupiah()
                        + " vs Excel " + Money.of(expMVal).formatRupiah()
                        + " (selisih " + Money.of(actM - expMVal).formatRupiah() + ")");
            }
            if (actK != expKVal) {
                diffs.add("Kas Keluar Bulan " + m + ": DB " + Money.of(actK).formatRupiah()
                        + " vs Excel " + Money.of(expKVal).formatRupiah()
                        + " (selisih " + Money.of(actK - expKVal).formatRupiah() + ")");
            }
        }

        // Verify GL Kas Tunai (1101) delta equals (Total Masuk YTD - Total Keluar YTD)
        long openingKas = bundle.supplementOpeningBalances().getOrDefault(AccountCode.KAS_TUNAI.code(), 0L);
        long endingKas = accountingService.getAccountBalances(fy).getOrDefault(AccountCode.KAS_TUNAI.code(), Money.ZERO).rupiah();
        long glDelta = endingKas - openingKas;
        long tabelarisDelta = totalMasukYtd - totalKeluarYtd;
        if (glDelta != tabelarisDelta) {
            diffs.add("Selisih (Masuk − Keluar) Tabelaris = " + Money.of(tabelarisDelta).formatRupiah()
                    + " ≠ Delta GL Kas Tunai (1101) = " + Money.of(glDelta).formatRupiah());
        }

        boolean ok = diffs.isEmpty();
        String summary = "Bln 1–" + bundle.cutoverMonth() + " • Masuk " + Money.of(totalMasukYtd).formatRupiah()
                + ", Keluar " + Money.of(totalKeluarYtd).formatRupiah()
                + " • Δ Kas = " + Money.of(glDelta).formatRupiah();
        return new CheckResult(6, "Tabelaris Kas Masuk & Keluar", ok, false, summary, diffs);
    }

    private CheckResult check7BpkAndDaftarPeminjam(ParsedMigrationBundle bundle) {
        int fy = bundle.fiscalYear();
        List<LoanWithMonthlyPayments> allLoans = new ArrayList<>();
        allLoans.addAll(bundle.carryoverLoans());
        allLoans.addAll(bundle.newYearLoans());

        List<String> diffs = new ArrayList<>();
        for (int m = 1; m <= bundle.cutoverMonth(); m++) {
            final int month = m;
            // BPK check
            List<BuktiPenerimaanKasRow> bpk = reportingService.getBuktiPenerimaanKasBulanan(fy, m);
            long actPokok = bpk.stream().mapToLong(r -> r.bayarAngsuranPokok().rupiah()).sum();
            long actBunga = bpk.stream().mapToLong(r -> r.bayarAngsuranBunga().rupiah()).sum();
            long actWajib = bpk.stream().mapToLong(r -> r.bayarWajib().rupiah()).sum();
            long actApjak = bpk.stream().mapToLong(r -> r.bayarApjak().rupiah()).sum();

            long expPokok = allLoans.stream().mapToLong(l -> l.monthlyPokok()[month - 1]).sum();
            long expBunga = allLoans.stream().mapToLong(l -> l.monthlyBunga()[month - 1]).sum();
            long expWajib = bundle.duesEntries().stream().filter(d -> d.month() == month).mapToLong(ImportedDuesEntry::wajibAmount).sum();
            long expApjak = bundle.duesEntries().stream().filter(d -> d.month() == month).mapToLong(ImportedDuesEntry::daukAmount).sum();

            if (actPokok != expPokok || actBunga != expBunga || actWajib != expWajib || actApjak != expApjak) {
                diffs.add("BPK Bulan " + m + ": Pokok " + actPokok + "/" + expPokok
                        + ", Bunga " + actBunga + "/" + expBunga
                        + ", Wajib " + actWajib + "/" + expWajib
                        + ", APJAK " + actApjak + "/" + expApjak);
            }

            // Daftar Peminjam check
            List<DaftarPeminjamRow> dp = reportingService.getDaftarPeminjamBulanan(fy, m);
            List<LoanWithMonthlyPayments> monthNewLoans = bundle.newYearLoans().stream()
                    .filter(l -> {
                        LocalDate d = parseDateSafe(l.loan().tglRealisasi());
                        return d != null && d.getYear() == fy && d.getMonthValue() == month;
                    })
                    .toList();
            long expLoanPokok = monthNewLoans.stream().mapToLong(l -> l.loan().pokokAwal()).sum();
            long expAdm = monthNewLoans.stream().mapToLong(LoanWithMonthlyPayments::potonganAdm).sum();
            long expSwk = monthNewLoans.stream().mapToLong(LoanWithMonthlyPayments::potonganSwk).sum();
            long expAsr = monthNewLoans.stream().mapToLong(LoanWithMonthlyPayments::potonganCrppu).sum();

            long actLoanPokok = dp.stream().mapToLong(r -> r.pokokPinjaman().rupiah()).sum();
            long actAdm = dp.stream().mapToLong(r -> r.potonganAdm().rupiah()).sum();
            long actSwk = dp.stream().mapToLong(r -> r.potonganSwk().rupiah()).sum();
            long actAsr = dp.stream().mapToLong(r -> r.potonganAsuransi().rupiah()).sum();

            if (dp.size() != monthNewLoans.size() || actLoanPokok != expLoanPokok
                    || actAdm != expAdm || actSwk != expSwk || actAsr != expAsr) {
                diffs.add("Daftar Peminjam Bulan " + m + ": Jumlah " + dp.size() + "/" + monthNewLoans.size()
                        + ", Pokok " + actLoanPokok + "/" + expLoanPokok
                        + ", ADM " + actAdm + "/" + expAdm
                        + ", SWK " + actSwk + "/" + expSwk
                        + ", Asuransi " + actAsr + "/" + expAsr);
            }
        }

        boolean ok = diffs.isEmpty();
        String summary = ok ? "BPK & Daftar Peminjam Bln 1–" + bundle.cutoverMonth() + " cocok persis (selisih Rp 0)."
                : diffs.size() + " perbedaan bulanan terdeteksi.";
        return new CheckResult(7, "Bukti Penerimaan Kas & Daftar Peminjam", ok, false, summary, diffs);
    }

    private void compareGlSub(String label, long glVal, long subVal, List<String> diffs) {
        if (glVal != subVal) {
            diffs.add(label + ": GL = " + Money.of(glVal).formatRupiah()
                    + " vs Sub-Ledger = " + Money.of(subVal).formatRupiah()
                    + " (selisih " + Money.of(glVal - subVal).formatRupiah() + ")");
        }
    }

    private long queryLong(String sql) {
        Long val = jdbc.sql(sql).query(Long.class).single();
        return val == null ? 0L : val;
    }

    private long queryLongParam(String sql, int fy) {
        Long val = jdbc.sql(sql).param("fy", fy).query(Long.class).single();
        return val == null ? 0L : val;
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
