package id.kopds.kopkokobow.membership.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.membership.domain.ActiveLoanItem;
import id.kopds.kopkokobow.membership.domain.DuesMonthStatus;
import id.kopds.kopkokobow.membership.domain.LoketReceiptSummary;
import id.kopds.kopkokobow.membership.domain.LoketRepository;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberRepository;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.telemetry.application.TelemetryContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

@Service
public class LoketCollectionService {

    private final MemberRepository memberRepository;
    private final LoketRepository loketRepository;
    private final AccountingService accountingService;
    private final PolicySettingsService policyService;

    public LoketCollectionService(
            MemberRepository memberRepository,
            LoketRepository loketRepository,
            AccountingService accountingService,
            PolicySettingsService policyService
    ) {
        this.memberRepository = memberRepository;
        this.loketRepository = loketRepository;
        this.accountingService = accountingService;
        this.policyService = policyService;
    }

    public List<ActiveLoanItem> findLoansByJournalId(Long journalId) {
        return loketRepository.findLoansByJournalId(journalId);
    }

    public LoketMemberContext loadMemberContext(Long memberId, int fiscalYear) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new DomainException("Anggota tidak ditemukan."));
        TelemetryContext.tagMember(member.noAnggota() != null ? member.noAnggota().value() : null, member.nama());
        TelemetryContext.tag("kopds.fiscal_year", fiscalYear);
        KoperasiPolicy policy = policyService.loadPolicy();
        List<DuesMonthStatus> matrix = loketRepository.findDuesMatrix(memberId, fiscalYear);
        List<ActiveLoanItem> activeLoans = loketRepository.findActiveLoans(memberId);
        List<LoketReceiptSummary> receipts = loketRepository.findRecentReceipts(memberId, fiscalYear, 30);
        return new LoketMemberContext(member, policy, fiscalYear, matrix, activeLoans, receipts);
    }

    @Transactional
    public LoketReceiptSummary collectPayment(CollectPaymentCmd cmd, String actor) {
        if (cmd.payDate() == null) {
            throw new DomainException("Tanggal pembayaran wajib diisi.");
        }
        Member member = memberRepository.findById(cmd.memberId())
                .orElseThrow(() -> new DomainException("Anggota tidak ditemukan."));
        TelemetryContext.tagMember(member.noAnggota() != null ? member.noAnggota().value() : null, member.nama());
        TelemetryContext.tag("kopds.fiscal_year", cmd.fiscalYear());
        TelemetryContext.tag("kopds.tx.date", cmd.payDate().toString());
        member.requireActive();

        KoperasiPolicy policy = policyService.loadPolicy();
        List<DuesMonthStatus> matrix = loketRepository.findDuesMatrix(member.id(), cmd.fiscalYear());
        Set<Integer> alreadyPaid = new HashSet<>();
        for (DuesMonthStatus d : matrix) {
            if (d.paid()) alreadyPaid.add(d.month());
        }

        TreeSet<Integer> uniqueMonths = new TreeSet<>();
        if (cmd.selectedMonths() != null) {
            for (Integer m : cmd.selectedMonths()) {
                if (m == null || m < 1 || m > 12) {
                    throw new DomainException("Bulan iuran tidak valid: " + m);
                }
                if (alreadyPaid.contains(m)) {
                    throw new DomainException("Bulan " + DuesMonthStatus.unpaid(m).shortLabel() + " sudah lunas.");
                }
                uniqueMonths.add(m);
            }
        }

        Money wajibPerMonth = cmd.wajibPerMonth() == null ? policy.wajibBulanan() : cmd.wajibPerMonth();
        Money daukPerMonth = cmd.daukPerMonth() == null ? policy.daukBulanan() : cmd.daukPerMonth();
        if (wajibPerMonth.isNegative() || daukPerMonth.isNegative()) {
            throw new DomainException("Nominal iuran bulanan tidak boleh negatif.");
        }

        Money totalWajib = wajibPerMonth.multiply(uniqueMonths.size());
        Money totalDauk = daukPerMonth.multiply(uniqueMonths.size());
        Money sukarela = cmd.simpananSukarela() == null ? Money.ZERO : cmd.simpananSukarela();
        if (sukarela.isNegative()) {
            throw new DomainException("Nominal Simpanan Sukarela tidak boleh negatif.");
        }

        record ValidatedLoanPay(ActiveLoanItem loan, Money pokok, Money bunga, Money atb, Money sisaSetelah, boolean isPelunasan) {}
        List<ValidatedLoanPay> validLoanPays = new ArrayList<>();
        Money totalPokok = Money.ZERO;
        Money totalBunga = Money.ZERO;

        if (cmd.loanPayments() != null) {
            for (LoanPaymentInput lp : cmd.loanPayments()) {
                Money pokok = lp.bayarPokok() == null ? Money.ZERO : lp.bayarPokok();
                Money bunga = lp.bayarBunga() == null ? Money.ZERO : lp.bayarBunga();
                if (pokok.isNegative() || bunga.isNegative()) {
                    throw new DomainException("Nominal angsuran tidak boleh negatif.");
                }
                if (lp.atbTercatat() != null && lp.atbTercatat().isNegative()) {
                    throw new DomainException("Nominal ATB tidak boleh negatif.");
                }
                if (pokok.isZero() && bunga.isZero()) continue;

                ActiveLoanItem loan = loketRepository.findLoanById(lp.loanId())
                        .orElseThrow(() -> new DomainException("Pinjaman ID " + lp.loanId() + " tidak ditemukan."));
                if (!"BERJALAN".equals(loan.status())) {
                    throw new DomainException("Pinjaman " + loan.noPk() + " sudah tidak berjalan (" + loan.status() + ").");
                }
                if (pokok.compareTo(loan.sisaPokok()) > 0) {
                    throw new DomainException("Pembayaran pokok melebihi sisa pokok " + loan.noPk() + " (" + loan.sisaPokok().formatRupiah() + ").");
                }
                Money atb = lp.atbTercatat() != null
                        ? lp.atbTercatat()
                        : loan.suggestedAtb(pokok, bunga, policy.metodeBunga());
                Money sisaSetelah = loan.sisaPokok().minus(pokok);
                validLoanPays.add(new ValidatedLoanPay(loan, pokok, bunga, atb, sisaSetelah, sisaSetelah.isZero()));
                totalPokok = totalPokok.plus(pokok);
                totalBunga = totalBunga.plus(bunga);
            }
        }

        Money grandTotal = totalWajib.plus(totalDauk).plus(sukarela).plus(totalPokok).plus(totalBunga);
        if (!grandTotal.isPositive()) {
            throw new DomainException("Total pembayaran harus lebih besar dari Rp 0.");
        }

        String cashAccount = AccountCode.BANK_BRI.code().equals(cmd.cashAccountCode())
                ? AccountCode.BANK_BRI.code()
                : AccountCode.KAS_TUNAI.code();
        String voucherNo = String.format("BKM-LKT-%03d-%d", member.noAnggota().value(), System.nanoTime() % 1_000_000L);

        List<JournalLine> lines = new ArrayList<>();
        lines.add(JournalLine.debit(cashAccount, grandTotal, member.id(), "Penerimaan Loket #" + member.noAnggota().formatted()));
        if (totalWajib.isPositive()) {
            lines.add(JournalLine.credit(AccountCode.SIMPANAN_WAJIB.code(), totalWajib, member.id(),
                    "Simpanan Wajib (" + uniqueMonths.size() + " bln)"));
        }
        if (totalDauk.isPositive()) {
            lines.add(JournalLine.credit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), totalDauk, member.id(),
                    "APJAK / DAUK (" + uniqueMonths.size() + " bln)"));
        }
        if (sukarela.isPositive()) {
            lines.add(JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), sukarela, member.id(),
                    "Setoran Simpanan Sukarela"));
        }
        for (ValidatedLoanPay vp : validLoanPays) {
            if (vp.pokok().isPositive()) {
                lines.add(JournalLine.credit(AccountCode.PIUTANG_SP.code(), vp.pokok(), member.id(),
                        "Angsuran Pokok " + vp.loan().noPk()));
            }
            if (vp.bunga().isPositive()) {
                lines.add(JournalLine.credit(AccountCode.PENDAPATAN_BUNGA_SP.code(), vp.bunga(), member.id(),
                        "Bunga Pinjaman " + vp.loan().noPk()));
            }
        }

        JournalEntry entry = JournalEntry.create(
                voucherNo, cmd.payDate(), cmd.fiscalYear(), "LOKET_COLLECTION",
                "Penerimaan Loket #" + member.noAnggota().formatted() + " — " + member.nama(),
                "MEMBER", String.valueOf(member.id()), actor, lines
        );
        JournalEntry posted = accountingService.postJournal(entry);

        for (Integer m : uniqueMonths) {
            loketRepository.insertDuesPayment(member.id(), cmd.fiscalYear(), m, wajibPerMonth, daukPerMonth, cmd.payDate(), posted.id());
        }
        if (totalWajib.isPositive() || totalDauk.isPositive() || sukarela.isPositive()) {
            loketRepository.addSavingsDelta(member.id(), totalWajib, totalDauk, sukarela);
        }
        for (ValidatedLoanPay vp : validLoanPays) {
            loketRepository.recordLoanInstallment(
                    vp.loan().loanId(), posted.id(), cmd.payDate(),
                    vp.pokok(), vp.bunga(), vp.atb(), vp.sisaSetelah(), vp.isPelunasan()
            );
        }

        return new LoketReceiptSummary(
                posted.id(),
                voucherNo,
                cmd.payDate(),
                member.noAnggota().value(),
                member.nama(),
                cashAccount,
                new ArrayList<>(uniqueMonths),
                totalWajib,
                totalDauk,
                sukarela,
                totalPokok,
                totalBunga,
                grandTotal,
                "POSTED"
        );
    }

    @Transactional
    public void voidReceipt(Long journalId, String reason, String actor) {
        String safeReason = (reason == null || reason.isBlank()) ? "Koreksi transaksi loket" : reason.trim();
        accountingService.voidJournal(journalId, LocalDate.now(), safeReason, actor);
        loketRepository.reverseLoketSideEffects(journalId);
    }

    public record LoketMemberContext(
            Member member,
            KoperasiPolicy policy,
            int fiscalYear,
            List<DuesMonthStatus> duesMatrix,
            List<ActiveLoanItem> activeLoans,
            List<LoketReceiptSummary> recentReceipts
    ) {}

    public record LoanPaymentInput(Long loanId, Money bayarPokok, Money bayarBunga, Money atbTercatat) {
        public LoanPaymentInput(Long loanId, Money bayarPokok, Money bayarBunga) {
            this(loanId, bayarPokok, bayarBunga, null);
        }
    }

    public record CollectPaymentCmd(
            Long memberId,
            int fiscalYear,
            LocalDate payDate,
            String cashAccountCode,
            List<Integer> selectedMonths,
            Money wajibPerMonth,
            Money daukPerMonth,
            Money simpananSukarela,
            List<LoanPaymentInput> loanPayments
    ) {}
}
