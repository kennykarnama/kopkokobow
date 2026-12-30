package id.kopds.kopkokobow.membership.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.membership.domain.ActiveLoanItem;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.membership.domain.MemberJournalItem;
import id.kopds.kopkokobow.membership.domain.MemberRepository;
import id.kopds.kopkokobow.membership.domain.MemberStatus;
import id.kopds.kopkokobow.membership.domain.SavingsSnapshot;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class MembershipService {

    private final MemberRepository memberRepository;
    private final AccountingService accountingService;
    private final PolicySettingsService policySettingsService;

    public MembershipService(
            MemberRepository memberRepository,
            AccountingService accountingService,
            PolicySettingsService policySettingsService
    ) {
        this.memberRepository = memberRepository;
        this.accountingService = accountingService;
        this.policySettingsService = policySettingsService;
    }

    public NextMemberNumbers getNextNumbers() {
        return new NextMemberNumbers(memberRepository.nextNoAnggota(), memberRepository.nextNoUrut());
    }

    public PageResult<Member> searchMembers(String query, MemberSearchBy searchBy, MemberStatus statusFilter, int page, int pageSize) {
        return memberRepository.searchPage(query, searchBy, statusFilter, page, pageSize);
    }

    public Member getMemberDetail(Long memberId) {
        return memberRepository.findById(memberId)
                .orElseThrow(() -> new DomainException("Anggota dengan ID " + memberId + " tidak ditemukan."));
    }

    public Optional<Member> findByNoAnggota(int noAnggota) {
        return memberRepository.findByNoAnggota(noAnggota);
    }

    public List<MemberJournalItem> getMemberHistory(Long memberId) {
        return memberRepository.findMemberHistory(memberId, 100);
    }

    @Transactional
    public MemberActionResult registerMember(RegisterMemberCmd cmd, String actor) {
        if (cmd.noAnggota() <= 0) {
            throw new DomainException("Nomor anggota harus lebih besar dari 0.");
        }
        if (cmd.nama() == null || cmd.nama().trim().length() < 2) {
            throw new DomainException("Nama anggota minimal 2 karakter.");
        }
        if (cmd.noHp() == null || cmd.noHp().isBlank()) {
            throw new DomainException("No. HP anggota wajib diisi.");
        }
        if (cmd.tempatTinggal() == null || cmd.tempatTinggal().isBlank()) {
            throw new DomainException("Tempat tinggal anggota wajib diisi.");
        }
        if (memberRepository.findByNoAnggota(cmd.noAnggota()).isPresent()) {
            throw new DomainException("Nomor anggota " + String.format("%03d", cmd.noAnggota()) + " sudah digunakan.");
        }
        SavingsSnapshot initial = new SavingsSnapshot(
                nonNegative(cmd.simpananPokok(), "Simpanan Pokok"),
                nonNegative(cmd.simpananWajib(), "Simpanan Wajib"),
                Money.ZERO,
                nonNegative(cmd.simpananSukarela(), "Simpanan Sukarela"),
                nonNegative(cmd.apjakDauk(), "APJAK / DAUK")
        );
        LocalDate joinDate = cmd.tglGabung() == null ? LocalDate.now() : cmd.tglGabung();
        String upperName = cmd.nama().trim().toUpperCase(Locale.ROOT);
        String cleanPhone = cmd.noHp().trim();
        String cleanAddress = cmd.tempatTinggal().trim();
        String cleanPekerjaan = cleanOptional(cmd.pekerjaan());
        String cleanJenisKelamin = cleanOptional(cmd.jenisKelamin());
        int noUrut = cmd.noUrut() > 0 ? cmd.noUrut() : memberRepository.nextNoUrut();

        Long memberId = memberRepository.insertMemberWithSavings(
                cmd.noAnggota(), noUrut, upperName, cleanPhone, cleanAddress, cleanPekerjaan, cleanJenisKelamin, joinDate, cmd.catatan(), initial
        );

        Money totalDeposit = initial.totalAll();
        String voucherNo = null;
        Long journalId = null;

        if (totalDeposit.isPositive()) {
            String cashAccount = resolveCashAccount(cmd.cashAccountCode());
            voucherNo = uniqueVoucher("BKM-REG", cmd.noAnggota());
            List<JournalLine> lines = new ArrayList<>();
            lines.add(JournalLine.debit(cashAccount, totalDeposit, memberId, "Setoran awal anggota baru " + upperName));
            if (initial.simpananPokok().isPositive()) {
                lines.add(JournalLine.credit(AccountCode.SIMPANAN_POKOK.code(), initial.simpananPokok(), memberId, "Simpanan Pokok anggota baru"));
            }
            if (initial.simpananWajib().isPositive()) {
                lines.add(JournalLine.credit(AccountCode.SIMPANAN_WAJIB.code(), initial.simpananWajib(), memberId, "Simpanan Wajib awal"));
            }
            if (initial.crpjakDauk().isPositive()) {
                lines.add(JournalLine.credit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), initial.crpjakDauk(), memberId, "APJAK / DAUK awal"));
            }
            if (initial.simpananSukarela().isPositive()) {
                lines.add(JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), initial.simpananSukarela(), memberId, "Simpanan Sukarela awal"));
            }

            JournalEntry entry = JournalEntry.create(
                    voucherNo,
                    joinDate,
                    joinDate.getYear(),
                    "MEMBER_REGISTER",
                    "Pendaftaran anggota baru #" + String.format("%03d", cmd.noAnggota()) + " — " + upperName,
                    "MEMBER",
                    String.valueOf(memberId),
                    actor,
                    lines
            );
            JournalEntry posted = accountingService.postJournal(entry);
            journalId = posted.id();
        }

        if (initial.simpananWajib().isPositive() || initial.crpjakDauk().isPositive()) {
            memberRepository.insertInitialDues(
                    memberId, joinDate.getYear(), joinDate.getMonthValue(),
                    initial.simpananWajib(), initial.crpjakDauk(), joinDate, journalId
            );
        }

        return new MemberActionResult(
                getMemberDetail(memberId),
                voucherNo,
                totalDeposit,
                "Anggota baru #" + String.format("%03d", cmd.noAnggota()) + " (" + upperName + ") berhasil didaftarkan."
        );
    }

    @Transactional
    public Member updateProfile(Long memberId, String nama, String noHp, String tempatTinggal, LocalDate tglGabung, String catatan) {
        Member current = getMemberDetail(memberId);
        return updateProfile(memberId, nama, noHp, tempatTinggal, current.pekerjaan(), current.jenisKelamin(), tglGabung, catatan);
    }

    @Transactional
    public Member updateProfile(Long memberId, String nama, String noHp, String tempatTinggal, String pekerjaan, String jenisKelamin, LocalDate tglGabung, String catatan) {
        getMemberDetail(memberId);
        if (nama == null || nama.trim().length() < 2) {
            throw new DomainException("Nama anggota minimal 2 karakter.");
        }
        String cleanPhone = cleanOptional(noHp);
        String cleanAddress = cleanOptional(tempatTinggal);
        String cleanPekerjaan = cleanOptional(pekerjaan);
        String cleanJenisKelamin = cleanOptional(jenisKelamin);
        memberRepository.updateProfile(
                memberId, nama.trim().toUpperCase(Locale.ROOT), cleanPhone, cleanAddress,
                cleanPekerjaan, cleanJenisKelamin, tglGabung, catatan
        );
        return getMemberDetail(memberId);
    }

    @Transactional
    public Member updateLoanFormProfile(Long memberId, String noHp, String tempatTinggal, String pekerjaan, String jenisKelamin) {
        getMemberDetail(memberId);
        memberRepository.updateLoanFormProfile(
                memberId,
                cleanOptional(noHp),
                cleanOptional(tempatTinggal),
                cleanOptional(pekerjaan),
                cleanOptional(jenisKelamin)
        );
        return getMemberDetail(memberId);
    }

    private String cleanOptional(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }

    @Transactional
    public MemberActionResult withdrawSukarela(WithdrawSukarelaCmd cmd, String actor) {
        Member member = getMemberDetail(cmd.memberId());
        member.requireActive();

        KoperasiPolicy policy = policySettingsService.loadPolicy();
        Money amount = nonNegative(cmd.amount(), "Nominal Penarikan");
        member.savings().validateSukarelaWithdrawal(amount, policy.minSaldoSukarela());

        Money admFee = policy.admPenarikanSukarela();
        if (admFee.compareTo(amount) >= 0) {
            throw new DomainException("Nominal penarikan harus lebih besar dari biaya admin (" + admFee.formatRupiah() + ").");
        }
        Money netCash = amount.minus(admFee);

        SavingsSnapshot updated = new SavingsSnapshot(
                member.savings().simpananPokok(),
                member.savings().simpananWajib(),
                member.savings().swk(),
                member.savings().simpananSukarela().minus(amount),
                member.savings().crpjakDauk()
        );
        memberRepository.updateSavings(member.id(), updated);

        LocalDate txDate = cmd.tglTransaksi() == null ? LocalDate.now() : cmd.tglTransaksi();
        String cashAccount = resolveCashAccount(cmd.cashAccountCode());
        String voucherNo = uniqueVoucher("BKK-TRK", member.noAnggota().value());

        List<JournalLine> lines = new ArrayList<>();
        lines.add(JournalLine.debit(AccountCode.SIMPANAN_SUKARELA.code(), amount, member.id(),
                cmd.note() == null || cmd.note().isBlank() ? "Penarikan Simpanan Sukarela" : cmd.note()));
        lines.add(JournalLine.credit(cashAccount, netCash, member.id(), "Pencairan Simpanan Sukarela bersih"));
        if (admFee.isPositive()) {
            lines.add(JournalLine.credit(AccountCode.PENDAPATAN_ADM_SP.code(), admFee, member.id(), "Biaya admin penarikan Sukarela"));
        }

        JournalEntry entry = JournalEntry.create(
                voucherNo, txDate, txDate.getYear(), "SAVINGS_WITHDRAWAL",
                "Penarikan Simpanan Sukarela #" + member.noAnggota().formatted() + " — " + member.nama(),
                "MEMBER", String.valueOf(member.id()), actor, lines
        );
        accountingService.postJournal(entry);

        return new MemberActionResult(
                getMemberDetail(member.id()),
                voucherNo,
                netCash,
                "Penarikan berhasil. Uang bersih diserahkan: " + netCash.formatRupiah()
        );
    }

    @Transactional
    public MemberActionResult processResignation(ResignMemberCmd cmd, String actor) {
        Member member = getMemberDetail(cmd.memberId());
        Money bungaPelunasan = cmd.bungaPelunasan() == null ? Money.ZERO : cmd.bungaPelunasan();
        Money topUpCash = cmd.topUpCash() == null ? Money.ZERO : cmd.topUpCash();
        member.validateCanResign(cmd.offsetLoanFromSavings(), cmd.includeCrpjak(), bungaPelunasan, topUpCash);

        SavingsSnapshot s = member.savings();
        Money totalRefundable = s.totalRefundable(cmd.includeCrpjak());
        Money loanPrincipal = cmd.offsetLoanFromSavings() ? member.activeLoanPrincipal() : Money.ZERO;
        Money totalLoanDue = loanPrincipal.plus(bungaPelunasan);
        long netDiff = totalRefundable.rupiah() - totalLoanDue.rupiah();
        LocalDate exitDate = cmd.tglKeluar() == null ? LocalDate.now() : cmd.tglKeluar();
        String cashAccount = resolveCashAccount(cmd.cashAccountCode());

        String bkkVoucherNo = null;
        String bkmVoucherNo = null;

        // Journal 1 (Gross): Pengembalian Simpanan -> Tabelaris Kas Keluar
        if (totalRefundable.isPositive()) {
            bkkVoucherNo = uniqueVoucher("BKK-KLR", member.noAnggota().value());
            List<JournalLine> lines = new ArrayList<>();
            if (s.simpananPokok().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.SIMPANAN_POKOK.code(), s.simpananPokok(), member.id(), "Pengembalian Simpanan Pokok"));
            }
            if (s.simpananWajib().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.SIMPANAN_WAJIB.code(), s.simpananWajib(), member.id(), "Pengembalian Simpanan Wajib"));
            }
            if (s.swk().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.SIMPANAN_SWK.code(), s.swk(), member.id(), "Pengembalian SWK"));
            }
            if (s.simpananSukarela().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.SIMPANAN_SUKARELA.code(), s.simpananSukarela(), member.id(), "Pengembalian Simpanan Sukarela"));
            }
            if (cmd.includeCrpjak() && s.crpjakDauk().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), s.crpjakDauk(), member.id(), "Pengembalian CRPJAK / DAUK"));
            }
            lines.add(JournalLine.credit(cashAccount, totalRefundable, member.id(), "Pengembalian penuh simpanan anggota keluar"));

            JournalEntry bkkEntry = JournalEntry.create(
                    bkkVoucherNo, exitDate, exitDate.getYear(), "MEMBER_RESIGNATION",
                    "Pengunduran diri anggota #" + member.noAnggota().formatted() + " — " + member.nama(),
                    "MEMBER", String.valueOf(member.id()), actor, lines
            );
            accountingService.postJournal(bkkEntry);
        }

        // Journal 2 (Gross): Pelunasan Pinjaman Aktif -> Tabelaris Kas Masuk & Bukti Penerimaan Kas
        if (loanPrincipal.isPositive()) {
            bkmVoucherNo = uniqueVoucher("BKM-PLK", member.noAnggota().value());
            List<JournalLine> payLines = new ArrayList<>();
            payLines.add(JournalLine.debit(cashAccount, totalLoanDue, member.id(), "Pelunasan pinjaman anggota keluar"));
            payLines.add(JournalLine.credit(AccountCode.PIUTANG_SP.code(), loanPrincipal, member.id(), "Pelunasan sisa pokok pinjaman anggota keluar"));
            if (bungaPelunasan.isPositive()) {
                payLines.add(JournalLine.credit(AccountCode.PENDAPATAN_BUNGA_SP.code(), bungaPelunasan, member.id(), "Bunga pelunasan anggota keluar"));
            }
            JournalEntry bkmEntry = JournalEntry.create(
                    bkmVoucherNo, exitDate, exitDate.getYear(), "MEMBER_RESIGNATION_SETTLEMENT",
                    "Pelunasan pinjaman keluar anggota #" + member.noAnggota().formatted() + " — " + member.nama(),
                    "MEMBER", String.valueOf(member.id()), actor, payLines
            );
            JournalEntry postedBkm = accountingService.postJournal(bkmEntry);
            memberRepository.settleAllActiveLoans(member.id(), postedBkm.id(), exitDate, bungaPelunasan);
        }

        SavingsSnapshot afterSavings = new SavingsSnapshot(
                Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO,
                cmd.includeCrpjak() ? Money.ZERO : s.crpjakDauk()
        );
        memberRepository.updateSavings(member.id(), afterSavings);

        String note = appendNote(member.catatan(), "Keluar tgl " + exitDate + (cmd.alasan() != null && !cmd.alasan().isBlank() ? ": " + cmd.alasan() : ""));
        memberRepository.updateStatusAndExitDate(member.id(), MemberStatus.KELUAR, exitDate, note);

        Money resultAmount;
        String msg;
        if (netDiff > 0) {
            resultAmount = Money.of(netDiff);
            msg = "Anggota berhasil diproses keluar. Dana bersih dibayarkan: " + resultAmount.formatRupiah();
        } else if (netDiff < 0) {
            resultAmount = Money.of(-netDiff);
            msg = "Anggota berhasil diproses keluar. Tambahan (top-up) diterima dari anggota: " + resultAmount.formatRupiah();
        } else {
            resultAmount = Money.ZERO;
            msg = "Anggota berhasil diproses keluar (impas: Rp 0).";
        }
        String primaryVoucher = bkkVoucherNo != null ? bkkVoucherNo : bkmVoucherNo;
        return new MemberActionResult(getMemberDetail(member.id()), primaryVoucher, resultAmount, msg);
    }

    public List<ActiveLoanItem> listActiveLoans(Long memberId) {
        return memberRepository.findActiveLoans(memberId);
    }

    public Money estimateOneMonthLoanInterest(Long memberId) {
        String metode = policySettingsService.loadPolicy().metodeBunga();
        long sum = 0L;
        for (ActiveLoanItem loan : memberRepository.findActiveLoans(memberId)) {
            sum += loan.monthlyInterest(metode).rupiah();
        }
        return Money.of(sum);
    }

    public Optional<MemberExitInvoiceData> getExitInvoiceData(Long memberId, String namaBendahara) {
        return memberRepository.findExitInvoiceData(memberId, "I Gede Suweca", namaBendahara);
    }

    @Transactional
    public MemberActionResult processDeathClaim(DeathClaimCmd cmd, String actor) {
        Member member = getMemberDetail(cmd.memberId());
        member.requireActive();

        Money santunanCrpjak = nonNegative(cmd.santunanCrpjak(), "Santunan CRPJAK/DAUK");
        Money loanCoverCrppu = cmd.coverLoanWithCrppu() ? member.activeLoanPrincipal() : Money.ZERO;
        SavingsSnapshot s = member.savings();
        Money savingsToHeirs = s.totalCoreSavings();
        Money totalCashToHeirs = savingsToHeirs.plus(santunanCrpjak);
        LocalDate claimDate = cmd.tglKlaim() == null ? LocalDate.now() : cmd.tglKlaim();

        String voucherNo = null;
        Long journalId = null;

        if (totalCashToHeirs.plus(loanCoverCrppu).isPositive()) {
            String cashAccount = resolveCashAccount(cmd.cashAccountCode());
            voucherNo = uniqueVoucher("BKK-KLM", member.noAnggota().value());
            List<JournalLine> lines = new ArrayList<>();
            if (s.simpananPokok().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.SIMPANAN_POKOK.code(), s.simpananPokok(), member.id(), "Pengembalian Simpanan Pokok ke ahli waris"));
            }
            if (s.simpananWajib().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.SIMPANAN_WAJIB.code(), s.simpananWajib(), member.id(), "Pengembalian Simpanan Wajib ke ahli waris"));
            }
            if (s.swk().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.SIMPANAN_SWK.code(), s.swk(), member.id(), "Pengembalian SWK ke ahli waris"));
            }
            if (s.simpananSukarela().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.SIMPANAN_SUKARELA.code(), s.simpananSukarela(), member.id(), "Pengembalian Simpanan Sukarela ke ahli waris"));
            }
            if (santunanCrpjak.isPositive()) {
                lines.add(JournalLine.debit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), santunanCrpjak, member.id(), "Santunan perlindungan jiwa (CRPJAK/DAUK)"));
            }
            if (loanCoverCrppu.isPositive()) {
                lines.add(JournalLine.debit(AccountCode.CADANGAN_CRPPU.code(), loanCoverCrppu, member.id(), "Penutupan sisa pinjaman dari CRPPU"));
                lines.add(JournalLine.credit(AccountCode.PIUTANG_SP.code(), loanCoverCrppu, member.id(), "Pelunasan otomatis pinjaman (klaim jiwa)"));
            }
            if (totalCashToHeirs.isPositive()) {
                lines.add(JournalLine.credit(cashAccount, totalCashToHeirs, member.id(), "Pencairan simpanan & santunan ke ahli waris"));
            }

            JournalEntry entry = JournalEntry.create(
                    voucherNo, claimDate, claimDate.getYear(), "DEATH_CLAIM",
                    "Klaim meninggal anggota #" + member.noAnggota().formatted() + " — " + member.nama(),
                    "MEMBER", String.valueOf(member.id()), actor, lines
            );
            JournalEntry posted = accountingService.postJournal(entry);
            journalId = posted.id();
        }

        if (loanCoverCrppu.isPositive()) {
            memberRepository.settleAllActiveLoans(member.id(), journalId, claimDate);
        }

        memberRepository.updateSavings(member.id(), SavingsSnapshot.ZERO);

        String extra = "Klaim meninggal tgl " + claimDate
                + (cmd.ahliWaris() != null && !cmd.ahliWaris().isBlank() ? " • Ahli waris: " + cmd.ahliWaris() : "")
                + (cmd.catatan() != null && !cmd.catatan().isBlank() ? " • " + cmd.catatan() : "");
        memberRepository.updateStatusAndExitDate(member.id(), MemberStatus.MENINGGAL, claimDate, appendNote(member.catatan(), extra));

        return new MemberActionResult(
                getMemberDetail(member.id()),
                voucherNo,
                totalCashToHeirs,
                "Klaim meninggal berhasil diproses. Total diserahkan ke ahli waris: " + totalCashToHeirs.formatRupiah()
        );
    }

    private Money nonNegative(Money value, String label) {
        Money safe = value == null ? Money.ZERO : value;
        if (safe.isNegative()) {
            throw new DomainException(label + " tidak boleh negatif.");
        }
        return safe;
    }

    private String resolveCashAccount(String code) {
        if (AccountCode.BANK_BRI.code().equals(code)) {
            return AccountCode.BANK_BRI.code();
        }
        return AccountCode.KAS_TUNAI.code();
    }

    private String uniqueVoucher(String prefix, int noAnggota) {
        return String.format("%s-%03d-%d", prefix, noAnggota, System.nanoTime() % 1_000_000L);
    }

    private String appendNote(String existing, String addition) {
        if (existing == null || existing.isBlank()) return addition;
        return existing + " | " + addition;
    }

    public record NextMemberNumbers(int nextNoAnggota, int nextNoUrut) {}

    public record RegisterMemberCmd(
            int noAnggota,
            int noUrut,
            String nama,
            String noHp,
            String tempatTinggal,
            LocalDate tglGabung,
            Money simpananPokok,
            Money simpananWajib,
            Money apjakDauk,
            Money simpananSukarela,
            String cashAccountCode,
            String catatan,
            String pekerjaan,
            String jenisKelamin
    ) {
        public RegisterMemberCmd(
                int noAnggota,
                int noUrut,
                String nama,
                String noHp,
                String tempatTinggal,
                LocalDate tglGabung,
                Money simpananPokok,
                Money simpananWajib,
                Money apjakDauk,
                Money simpananSukarela,
                String cashAccountCode,
                String catatan
        ) {
            this(noAnggota, noUrut, nama, noHp, tempatTinggal, tglGabung,
                    simpananPokok, simpananWajib, apjakDauk, simpananSukarela,
                    cashAccountCode, catatan, null, null);
        }
    }

    public record WithdrawSukarelaCmd(
            Long memberId,
            Money amount,
            LocalDate tglTransaksi,
            String cashAccountCode,
            String note
    ) {}

    public record ResignMemberCmd(
            Long memberId,
            LocalDate tglKeluar,
            boolean offsetLoanFromSavings,
            boolean includeCrpjak,
            String cashAccountCode,
            String alasan,
            Money bungaPelunasan,
            Money topUpCash
    ) {
        public ResignMemberCmd(
                Long memberId,
                LocalDate tglKeluar,
                boolean offsetLoanFromSavings,
                boolean includeCrpjak,
                String cashAccountCode,
                String alasan
        ) {
            this(memberId, tglKeluar, offsetLoanFromSavings, includeCrpjak, cashAccountCode, alasan, Money.ZERO, Money.ZERO);
        }
    }

    public record DeathClaimCmd(
            Long memberId,
            LocalDate tglKlaim,
            Money santunanCrpjak,
            boolean coverLoanWithCrppu,
            String cashAccountCode,
            String ahliWaris,
            String catatan
    ) {}

    public record MemberActionResult(
            Member member,
            String voucherNo,
            Money netAmount,
            String message
    ) {}
}
