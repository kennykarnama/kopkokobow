package id.kopds.kopkokobow.reporting.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.accounting.domain.JournalRepository;
import id.kopds.kopkokobow.reporting.domain.ExcelImportPreview;
import id.kopds.kopkokobow.reporting.domain.ExcelImportResult;
import id.kopds.kopkokobow.reporting.domain.ImportedDuesEntry;
import id.kopds.kopkokobow.reporting.domain.ImportedKomparador;
import id.kopds.kopkokobow.reporting.domain.ImportedLoan;
import id.kopds.kopkokobow.reporting.domain.ImportedMember;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelWorkbookParser;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ExcelMigrationService {

    private final PoiExcelWorkbookParser parser;
    private final JdbcClient jdbc;
    private final JournalRepository journalRepository;
    private final AccountingService accountingService;

    public ExcelMigrationService(
            PoiExcelWorkbookParser parser,
            JdbcClient jdbc,
            JournalRepository journalRepository,
            AccountingService accountingService
    ) {
        this.parser = parser;
        this.jdbc = jdbc;
        this.journalRepository = journalRepository;
        this.accountingService = accountingService;
    }

    public ExcelImportPreview previewFromDirectory(Path dir) {
        return parser.parseDirectory(dir);
    }

    /**
     * Imports real 2026 Excel balances cleanly and posts ONE balanced SALDO-AWAL-2026 journal.
     * Safe to re-run as long as no operational journals exist yet.
     */
    @Transactional
    public ExcelImportResult executeImport(Path dir, Money openingKasTunai, Money openingBankBri, String actor) {
        if (journalRepository.countNonOpeningJournals() > 0) {
            throw new DomainException("Import ulang ditolak karena sudah ada transaksi operasional di database.");
        }

        ExcelImportPreview preview = parser.parseDirectory(dir);

        // Clear previous migration state idempotently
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

        // 1. Insert Members & Opening Savings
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

        // 2. Insert 2026 Dues History (Kontrol Simpanan Wajib & CRPJAK)
        int duesInserted = 0;
        Set<String> seenDues = new HashSet<>();
        for (ImportedDuesEntry d : preview.duesEntries()) {
            Long memberId = memberIdByNo.get(d.noAnggota());
            if (memberId == null) continue;
            if (!seenDues.add(memberId + ":" + d.fiscalYear() + ":" + d.month())) continue;
            jdbc.sql("""
                    INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, status)
                    VALUES (:mid, :fy, :month, :wajib, :dauk, :paidDate, 'POSTED')
                    """)
                    .param("mid", memberId)
                    .param("fy", d.fiscalYear())
                    .param("month", d.month())
                    .param("wajib", d.wajibAmount())
                    .param("dauk", d.daukAmount())
                    .param("paidDate", String.format("%d-%02d-28", d.fiscalYear(), d.month()))
                    .update();
            duesInserted++;
        }

        // 3. Insert Carryover Loans (per 31 Des 2025) & New 2026 Loans
        int coCount = insertLoans(preview.carryoverLoans(), memberIdByNo);
        int new2026Count = insertLoans(preview.new2026Loans(), memberIdByNo);

        // 4. Insert Komparador Lenders & Active Tranches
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

        // 5. Post ONE balanced Opening Balance Journal (Saldo Awal 2026)
        // Assets: Piutang SP (carryover 31 Des 2025) + Opening Kas Tunai + Opening Bank BRI
        // Liabilities/Reserves/Equity: Pokok, Wajib, SWK, Sukarela, CRPJAK, plugged to Dana Cadangan (3201)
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
            // If assets < savings, record debit side balancing figure on Dana Cadangan so double-entry remains exact
            lines.add(JournalLine.debit(AccountCode.DANA_CADANGAN.code(), balancingReserve.abs(), null, "Selisih Awal Saldo Cadangan (perlu input saldo Kas/Bank/Komparador)"));
        }

        String voucherNo = "SALDO-AWAL-2026";
        JournalEntry openingJournal = JournalEntry.create(
                voucherNo,
                LocalDate.of(2026, 1, 1),
                2026,
                "OPENING_BALANCE",
                "Import Saldo Awal 2026 dari 6 File Excel Koperasi Dana Hidup Sejahtera",
                "EXCEL_MIGRATION",
                dir.toAbsolutePath().toString(),
                actor,
                lines
        );
        accountingService.postJournal(openingJournal);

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

    private int insertLoans(List<ImportedLoan> loans, Map<Integer, Long> memberIdByNo) {
        int inserted = 0;
        for (ImportedLoan l : loans) {
            Long memberId = memberIdByNo.get(l.noAnggota());
            if (memberId == null) continue; // Only attach loans whose member exists in master list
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
}
