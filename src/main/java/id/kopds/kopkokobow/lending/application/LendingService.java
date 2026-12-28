package id.kopds.kopkokobow.lending.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.lending.domain.LoanDeductionBreakdown;
import id.kopds.kopkokobow.lending.domain.LoanRepository;
import id.kopds.kopkokobow.lending.domain.LoanStatus;
import id.kopds.kopkokobow.lending.domain.LoanType;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberRepository;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import id.kopds.kopkokobow.telemetry.application.TelemetryContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class LendingService {

    private final LoanRepository loanRepository;
    private final MemberRepository memberRepository;
    private final AccountingService accountingService;
    private final PolicySettingsService policyService;

    public LendingService(
            LoanRepository loanRepository,
            MemberRepository memberRepository,
            AccountingService accountingService,
            PolicySettingsService policyService
    ) {
        this.loanRepository = loanRepository;
        this.memberRepository = memberRepository;
        this.accountingService = accountingService;
        this.policyService = policyService;
    }

    public LoanDeductionBreakdown defaultDeductions(Money pokokAwal, int tenorBulan, LoanType type) {
        if (type == LoanType.JANGKA_PENDEK) {
            return LoanDeductionBreakdown.fromPercentages(pokokAwal, 0.0, 0.0, 0.0, 0.0);
        }
        KoperasiPolicy policy = policyService.loadPolicy();
        return LoanDeductionBreakdown.fromPercentages(
                pokokAwal,
                policy.swkPinjamanPersen(),
                policy.calculateCrppuPercent(tenorBulan),
                0.0,
                policy.admPinjamanPersen()
        );
    }

    @Transactional
    public LoanApplication submitApplication(SubmitLoanCmd cmd, String actor) {
        if (cmd.tglPengajuan() == null) {
            throw new DomainException("Tanggal pengajuan wajib diisi.");
        }
        Member member = memberRepository.findById(cmd.memberId())
                .orElseThrow(() -> new DomainException("Anggota tidak ditemukan."));
        TelemetryContext.tagMember(member.noAnggota() != null ? member.noAnggota().value() : null, member.nama());
        TelemetryContext.tag("kopds.tx.date", cmd.tglPengajuan().toString());
        member.requireActive();

        if (cmd.pokokAwal() == null || !cmd.pokokAwal().isPositive()) {
            throw new DomainException("Pokok pinjaman harus lebih besar dari Rp 0.");
        }
        if (cmd.tenorBulan() < 1) {
            throw new DomainException("Tenor pinjaman minimal 1 bulan.");
        }
        if (cmd.sukuBungaPersen() < 0) {
            throw new DomainException("Suku bunga pinjaman tidak boleh negatif.");
        }

        LoanType loanType = cmd.loanType() == null ? LoanType.REGULER : cmd.loanType();
        LoanDeductionBreakdown deductions = LoanDeductionBreakdown.fromPercentages(
                cmd.pokokAwal(),
                cmd.swkPersen(),
                cmd.asuransiPersen(),
                cmd.sukarelaPersen(),
                cmd.admPersen()
        );

        Money topupPokok = Money.ZERO;
        Money topupBunga = cmd.topupPayoffBunga() == null ? Money.ZERO : cmd.topupPayoffBunga();
        if (topupBunga.isNegative()) {
            throw new DomainException("Bunga pelunasan top-up tidak boleh negatif.");
        }
        if (cmd.parentTopupLoanId() != null) {
            LoanApplication parent = validateParentTopupLoan(cmd.parentTopupLoanId(), member.id());
            topupPokok = parent.sisaPokok();
        } else {
            topupBunga = Money.ZERO;
        }

        // Validate net cash >= 0
        deductions.netCashHanded(cmd.pokokAwal(), topupPokok, topupBunga);

        Money atbBulanan = Money.of(Math.round((double) cmd.pokokAwal().rupiah() / cmd.tenorBulan()));
        String cashAccount = normalizeCashAccount(cmd.cashAccountCode());
        String noPk = loanRepository.nextNoPk(cmd.tglPengajuan().getYear());

        Long loanId = loanRepository.insertPendingLoan(
                noPk,
                member.id(),
                loanType,
                cmd.pokokAwal(),
                cmd.tglPengajuan(),
                cmd.tenorBulan(),
                cmd.sukuBungaPersen(),
                atbBulanan,
                deductions,
                cmd.parentTopupLoanId(),
                topupPokok,
                topupBunga,
                cashAccount,
                actor,
                cmd.catatan()
        );

        return loanRepository.findById(loanId)
                .orElseThrow(() -> new DomainException("Gagal memuat ulang pengajuan pinjaman."));
    }

    @Transactional
    public LoanApplication updateAsuransiPinjaman(Long loanId, UpdateAsuransiCmd cmd, String actor) {
        LoanApplication loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new DomainException("Pinjaman tidak ditemukan."));
        if (loan.status() != LoanStatus.MENUNGGU_ACC) {
            throw new DomainException("Asuransi pinjaman hanya bisa diubah pada pengajuan berstatus Menunggu ACC.");
        }

        LoanDeductionBreakdown deductions = LoanDeductionBreakdown.fromPercentages(
                loan.pokokAwal(),
                cmd.swkPersen(),
                cmd.asuransiPersen(),
                cmd.sukarelaPersen(),
                cmd.admPersen()
        );

        Money topupPokok = Money.ZERO;
        Money topupBunga = cmd.topupPayoffBunga() == null ? Money.ZERO : cmd.topupPayoffBunga();
        if (topupBunga.isNegative()) {
            throw new DomainException("Bunga pelunasan top-up tidak boleh negatif.");
        }
        if (loan.parentTopupLoanId() != null) {
            LoanApplication parent = validateParentTopupLoan(loan.parentTopupLoanId(), loan.memberId());
            topupPokok = parent.sisaPokok();
        } else {
            topupBunga = Money.ZERO;
        }

        deductions.netCashHanded(loan.pokokAwal(), topupPokok, topupBunga);
        String cashAccount = normalizeCashAccount(cmd.cashAccountCode() != null ? cmd.cashAccountCode() : loan.cashAccountCode());

        loanRepository.updateDeductionsAndTerms(
                loan.id(),
                deductions,
                topupPokok,
                topupBunga,
                cashAccount,
                cmd.catatan() != null ? cmd.catatan() : loan.catatan()
        );

        return loanRepository.findById(loan.id())
                .orElseThrow(() -> new DomainException("Gagal memuat ulang data pinjaman."));
    }

    @Transactional
    public LoanApplication approveAndRealize(ApproveRealizeCmd cmd, String actor) {
        LoanApplication loan = loanRepository.findById(cmd.loanId())
                .orElseThrow(() -> new DomainException("Pinjaman tidak ditemukan."));
        if (loan.status() != LoanStatus.MENUNGGU_ACC) {
            throw new DomainException("Pinjaman " + loan.noPk() + " tidak berstatus Menunggu ACC (" + loan.status().label() + ").");
        }

        Member member = memberRepository.findById(loan.memberId())
                .orElseThrow(() -> new DomainException("Anggota tidak ditemukan."));
        member.requireActive();

        LocalDate realDate = cmd.tglRealisasi() == null ? LocalDate.now() : cmd.tglRealisasi();
        double swkPct = cmd.overrideSwkPersen() != null ? cmd.overrideSwkPersen() : loan.deductions().swkPersen();
        double asuransiPct = cmd.overrideAsuransiPersen() != null ? cmd.overrideAsuransiPersen() : loan.deductions().asuransiPersen();
        double sukarelaPct = cmd.overrideSukarelaPersen() != null ? cmd.overrideSukarelaPersen() : loan.deductions().sukarelaPersen();
        double admPct = cmd.overrideAdmPersen() != null ? cmd.overrideAdmPersen() : loan.deductions().admPersen();

        LoanDeductionBreakdown deductions = LoanDeductionBreakdown.fromPercentages(
                loan.pokokAwal(), swkPct, asuransiPct, sukarelaPct, admPct
        );

        Money topupPokok = Money.ZERO;
        Money topupBunga = cmd.overrideTopupBunga() != null ? cmd.overrideTopupBunga() : loan.topupPayoffBunga();
        if (topupBunga.isNegative()) {
            throw new DomainException("Bunga pelunasan top-up tidak boleh negatif.");
        }
        LoanApplication parentLoan = null;
        if (loan.parentTopupLoanId() != null) {
            parentLoan = validateParentTopupLoan(loan.parentTopupLoanId(), member.id());
            topupPokok = parentLoan.sisaPokok();
        } else {
            topupBunga = Money.ZERO;
        }

        deductions.netCashHanded(loan.pokokAwal(), topupPokok, topupBunga);
        String cashAccount = normalizeCashAccount(cmd.cashAccountCode() != null ? cmd.cashAccountCode() : loan.cashAccountCode());

        // Persist final deduction & top-up values on loan before posting journals
        loanRepository.updateDeductionsAndTerms(
                loan.id(),
                deductions,
                topupPokok,
                topupBunga,
                cashAccount,
                cmd.catatan() != null ? cmd.catatan() : loan.catatan()
        );

        int fy = realDate.getYear();
        long nonce = System.nanoTime() % 1_000_000L;

        // Journal 1: Gross Loan Disbursement (BKK-PNJ)
        String bkkVoucher = String.format("BKK-PNJ-%03d-%d", member.noAnggota().value(), nonce);
        List<JournalLine> disbLines = List.of(
                JournalLine.debit(AccountCode.PIUTANG_SP.code(), loan.pokokAwal(), member.id(),
                        "Pencairan Pinjaman Gross " + loan.noPk()),
                JournalLine.credit(cashAccount, loan.pokokAwal(), member.id(),
                        "Pengeluaran Pinjaman " + loan.noPk() + " — " + member.nama())
        );
        JournalEntry disbJournal = accountingService.postJournal(JournalEntry.create(
                bkkVoucher, realDate, fy, "LOAN_DISBURSEMENT",
                "Realisasi Pinjaman " + loan.noPk() + " — #" + member.noAnggota().formatted() + " " + member.nama(),
                "LOAN", String.valueOf(loan.id()), actor, disbLines
        ));

        // Journal 2: Asuransi Pinjaman / Deductions + Top-Up Payoff (BKM-PNJ)
        Long deductionJournalId = null;
        Money totalCashIn = deductions.totalPotongan().plus(topupPokok).plus(topupBunga);
        if (totalCashIn.isPositive()) {
            String bkmVoucher = String.format("BKM-PNJ-%03d-%d", member.noAnggota().value(), nonce);
            List<JournalLine> dedLines = new ArrayList<>();
            dedLines.add(JournalLine.debit(cashAccount, totalCashIn, member.id(),
                    "Potongan Asuransi & Pelunasan Top-Up " + loan.noPk()));
            if (deductions.potonganSwk().isPositive()) {
                dedLines.add(JournalLine.credit(AccountCode.SIMPANAN_SWK.code(), deductions.potonganSwk(), member.id(),
                        "SWK Pinjaman (" + deductions.swkPersen() + "%) " + loan.noPk()));
            }
            if (deductions.potonganAsuransi().isPositive()) {
                dedLines.add(JournalLine.credit(AccountCode.CADANGAN_CRPPU.code(), deductions.potonganAsuransi(), member.id(),
                        "Asuransi Perlindungan Pinj. Uang (" + deductions.asuransiPersen() + "%) " + loan.noPk()));
            }
            if (deductions.potonganSukarela().isPositive()) {
                dedLines.add(JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), deductions.potonganSukarela(), member.id(),
                        "Simpanan Sukarela Pinjaman (" + deductions.sukarelaPersen() + "%) " + loan.noPk()));
            }
            if (deductions.potonganAdm().isPositive()) {
                dedLines.add(JournalLine.credit(AccountCode.PENDAPATAN_ADM_SP.code(), deductions.potonganAdm(), member.id(),
                        "Adm Pinjaman (" + deductions.admPersen() + "%) " + loan.noPk()));
            }
            if (topupPokok.isPositive()) {
                dedLines.add(JournalLine.credit(AccountCode.PIUTANG_SP.code(), topupPokok, member.id(),
                        "Pelunasan Pokok Top-Up " + parentLoan.noPk()));
            }
            if (topupBunga.isPositive()) {
                dedLines.add(JournalLine.credit(AccountCode.PENDAPATAN_BUNGA_SP.code(), topupBunga, member.id(),
                        "Bunga Pelunasan Top-Up " + parentLoan.noPk()));
            }

            JournalEntry dedJournal = accountingService.postJournal(JournalEntry.create(
                    bkmVoucher, realDate, fy, "LOAN_DEDUCTION",
                    "Asuransi Pinjaman & Potongan " + loan.noPk() + " — #" + member.noAnggota().formatted() + " " + member.nama(),
                    "LOAN", String.valueOf(loan.id()), actor, dedLines
            ));
            deductionJournalId = dedJournal.id();
        }

        // Update member savings (SWK + Simpanan Sukarela)
        if (deductions.potonganSwk().isPositive() || deductions.potonganSukarela().isPositive()) {
            loanRepository.addMemberLoanSavingsDelta(
                    member.id(),
                    deductions.potonganSwk(),
                    deductions.potonganSukarela()
            );
        }

        // Close parent loan atomically on Top-Up
        if (parentLoan != null) {
            loanRepository.settleTopUpParentLoan(
                    parentLoan.id(),
                    deductionJournalId,
                    realDate,
                    topupPokok,
                    topupBunga
            );
        }

        loanRepository.markRealized(
                loan.id(),
                realDate,
                realDate,
                actor,
                disbJournal.id(),
                deductionJournalId,
                loan.pokokAwal()
        );

        return loanRepository.findById(loan.id())
                .orElseThrow(() -> new DomainException("Gagal memuat ulang pinjaman yang sudah cair."));
    }

    @Transactional
    public LoanApplication submitAndRealizeImmediately(SubmitLoanCmd cmd, String actor) {
        LoanApplication pending = submitApplication(cmd, actor);
        return approveAndRealize(new ApproveRealizeCmd(
                pending.id(),
                cmd.tglPengajuan(),
                cmd.cashAccountCode(),
                cmd.swkPersen(),
                cmd.asuransiPersen(),
                cmd.sukarelaPersen(),
                cmd.admPersen(),
                cmd.topupPayoffBunga(),
                cmd.catatan()
        ), actor);
    }

    @Transactional
    public void rejectApplication(Long loanId, String reason, String actor) {
        LoanApplication loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new DomainException("Pinjaman tidak ditemukan."));
        if (loan.status() != LoanStatus.MENUNGGU_ACC) {
            throw new DomainException("Hanya pengajuan berstatus Menunggu ACC yang dapat ditolak.");
        }
        String safeReason = (reason == null || reason.isBlank()) ? "Ditolak pengurus" : reason.trim();
        loanRepository.markRejected(loan.id(), actor, LocalDate.now(), safeReason);
    }

    public Optional<LoanApplication> findById(Long id) {
        return loanRepository.findById(id);
    }

    public List<LoanApplication> findByMember(Long memberId) {
        return loanRepository.findByMemberId(memberId);
    }

    public PageResult<LoanApplication> searchPage(
            String query, MemberSearchBy searchBy, LoanStatus statusFilter, int page, int pageSize
    ) {
        return loanRepository.searchPage(query, searchBy, statusFilter, page, pageSize);
    }

    public long countPendingApproval() {
        return loanRepository.countByStatus(LoanStatus.MENUNGGU_ACC);
    }

    private LoanApplication validateParentTopupLoan(Long parentLoanId, Long memberId) {
        LoanApplication parent = loanRepository.findById(parentLoanId)
                .orElseThrow(() -> new DomainException("Pinjaman lama untuk Top-Up tidak ditemukan."));
        if (!parent.memberId().equals(memberId)) {
            throw new DomainException("Pinjaman lama bukan milik anggota ini.");
        }
        if (parent.status() != LoanStatus.BERJALAN) {
            throw new DomainException("Pinjaman lama " + parent.noPk() + " sudah tidak berjalan (" + parent.status().label() + ").");
        }
        return parent;
    }

    private String normalizeCashAccount(String raw) {
        return AccountCode.BANK_BRI.code().equals(raw)
                ? AccountCode.BANK_BRI.code()
                : AccountCode.KAS_TUNAI.code();
    }

    public record SubmitLoanCmd(
            Long memberId,
            LoanType loanType,
            Money pokokAwal,
            LocalDate tglPengajuan,
            int tenorBulan,
            double sukuBungaPersen,
            double swkPersen,
            double asuransiPersen,
            double sukarelaPersen,
            double admPersen,
            Long parentTopupLoanId,
            Money topupPayoffBunga,
            String cashAccountCode,
            String catatan
    ) {}

    public record UpdateAsuransiCmd(
            double swkPersen,
            double asuransiPersen,
            double sukarelaPersen,
            double admPersen,
            Money topupPayoffBunga,
            String cashAccountCode,
            String catatan
    ) {}

    public record ApproveRealizeCmd(
            Long loanId,
            LocalDate tglRealisasi,
            String cashAccountCode,
            Double overrideSwkPersen,
            Double overrideAsuransiPersen,
            Double overrideSukarelaPersen,
            Double overrideAdmPersen,
            Money overrideTopupBunga,
            String catatan
    ) {}
}
