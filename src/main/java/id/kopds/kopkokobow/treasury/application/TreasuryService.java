package id.kopds.kopkokobow.treasury.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.domain.Account;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import id.kopds.kopkokobow.treasury.domain.BankTransferItem;
import id.kopds.kopkokobow.treasury.domain.ExpenseRequest;
import id.kopds.kopkokobow.treasury.domain.ExpenseRequestStatus;
import id.kopds.kopkokobow.treasury.domain.FundBalanceItem;
import id.kopds.kopkokobow.treasury.domain.TransferDirection;
import id.kopds.kopkokobow.treasury.domain.TreasuryAccountCategory;
import id.kopds.kopkokobow.treasury.domain.TreasuryBalances;
import id.kopds.kopkokobow.treasury.domain.TreasuryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TreasuryService {

    public static final List<String> SHU_FUND_CODES = List.of(
            AccountCode.DANA_PENGURUS.code(),
            AccountCode.DANA_KARYAWAN.code(),
            AccountCode.DANA_PENDIDIKAN.code(),
            AccountCode.DANA_SOSIAL.code(),
            AccountCode.DANA_PEMB_DAERAH.code(),
            AccountCode.PENYISIHAN_INSENTIF.code(),
            AccountCode.DANA_CADANGAN.code()
    );

    private static final List<String> OPERASIONAL_CODES = List.of(AccountCode.BEBAN_BO_BU.code());
    private static final List<String> PAJAK_CODES = List.of(
            AccountCode.BEBAN_PAJAK_PPH.code(),
            AccountCode.HUTANG_PAJAK_PPH.code()
    );
    private static final Set<String> FUND_CODE_SET = Set.copyOf(SHU_FUND_CODES);
    private static final Set<String> ALLOWED_TARGET_CODES = Set.of(
            AccountCode.BEBAN_BO_BU.code(),
            AccountCode.BEBAN_PAJAK_PPH.code(),
            AccountCode.HUTANG_PAJAK_PPH.code(),
            AccountCode.DANA_PENGURUS.code(),
            AccountCode.DANA_KARYAWAN.code(),
            AccountCode.DANA_PENDIDIKAN.code(),
            AccountCode.DANA_SOSIAL.code(),
            AccountCode.DANA_PEMB_DAERAH.code(),
            AccountCode.PENYISIHAN_INSENTIF.code(),
            AccountCode.DANA_CADANGAN.code()
    );

    private final TreasuryRepository treasuryRepository;
    private final AccountingService accountingService;
    private final PolicySettingsService policyService;
    private final TransactionAttachmentService attachmentService;

    public TreasuryService(
            TreasuryRepository treasuryRepository,
            AccountingService accountingService,
            PolicySettingsService policyService,
            TransactionAttachmentService attachmentService
    ) {
        this.treasuryRepository = treasuryRepository;
        this.accountingService = accountingService;
        this.policyService = policyService;
        this.attachmentService = attachmentService;
    }

    public boolean canApprove(UserRole role) {
        return role == UserRole.KETUA || role == UserRole.BENDAHARA;
    }

    public List<AccountOption> listTargetAccountOptions(TreasuryAccountCategory category) {
        Map<String, String> nameByCode = new LinkedHashMap<>();
        for (Account acc : accountingService.listAccounts()) {
            nameByCode.put(acc.code(), acc.name());
        }
        List<String> codes = switch (category) {
            case BIAYA_OPERASIONAL -> OPERASIONAL_CODES;
            case PAJAK -> PAJAK_CODES;
            case DANA_SHU -> SHU_FUND_CODES;
        };
        List<AccountOption> options = new ArrayList<>();
        for (String c : codes) {
            options.add(new AccountOption(c, nameByCode.getOrDefault(c, c)));
        }
        return options;
    }

    @Transactional
    public BankTransferItem transferKasBank(TransferCmd cmd, String actor) {
        if (cmd.tglTransaksi() == null) {
            throw new DomainException("Tanggal mutasi wajib diisi.");
        }
        if (cmd.direction() == null) {
            throw new DomainException("Arah mutasi wajib dipilih.");
        }
        if (cmd.nominal() == null || !cmd.nominal().isPositive()) {
            throw new DomainException("Nominal mutasi harus lebih besar dari Rp 0.");
        }

        String debitAcc = cmd.direction() == TransferDirection.SETOR_KE_BANK
                ? AccountCode.BANK_BRI.code() : AccountCode.KAS_TUNAI.code();
        String creditAcc = cmd.direction() == TransferDirection.SETOR_KE_BANK
                ? AccountCode.KAS_TUNAI.code() : AccountCode.BANK_BRI.code();
        String prefix = cmd.direction() == TransferDirection.SETOR_KE_BANK ? "MTR-STR" : "MTR-TRK";
        String voucherNo = String.format("%s-%d-%d", prefix, cmd.tglTransaksi().getMonthValue(), System.nanoTime() % 1_000_000L);
        String desc = (cmd.description() == null || cmd.description().isBlank())
                ? cmd.direction().label()
                : cmd.description().trim();

        List<JournalLine> lines = List.of(
                JournalLine.debit(debitAcc, cmd.nominal(), null, desc),
                JournalLine.credit(creditAcc, cmd.nominal(), null, desc)
        );
        JournalEntry posted = accountingService.postJournal(JournalEntry.create(
                voucherNo, cmd.tglTransaksi(), cmd.tglTransaksi().getYear(), "BANK_TRANSFER",
                desc, "TREASURY", voucherNo, actor, lines
        ));

        return new BankTransferItem(
                posted.id(), voucherNo, cmd.tglTransaksi(), cmd.direction(),
                cmd.nominal(), desc, "POSTED", actor
        );
    }

    @Transactional
    public void voidBankTransfer(Long journalId, String reason, String actor) {
        String safeReason = (reason == null || reason.isBlank()) ? "Koreksi mutasi Kas/Bank BRI" : reason.trim();
        accountingService.voidJournal(journalId, LocalDate.now(), safeReason, actor);
    }

    @Transactional
    public ExpenseRequest submitExpenseOrFund(SubmitExpenseCmd cmd, String actor, UserRole actorRole) {
        if (cmd.tglTransaksi() == null) {
            throw new DomainException("Tanggal transaksi wajib diisi.");
        }
        if (cmd.nominal() == null || !cmd.nominal().isPositive()) {
            throw new DomainException("Nominal pengeluaran / pencairan harus lebih besar dari Rp 0.");
        }
        if (cmd.accountCode() == null || !ALLOWED_TARGET_CODES.contains(cmd.accountCode())) {
            throw new DomainException("Pos akun pengeluaran / dana tidak valid.");
        }
        String cleanUraian = cmd.uraian() == null ? "" : cmd.uraian().trim();
        if (cleanUraian.isEmpty()) {
            throw new DomainException("Uraian / keterangan transaksi wajib diisi.");
        }

        String sourceAcc = normalizeCashAccount(cmd.sourceAccountCode());
        Money threshold = policyService.loadPolicy().batasAccKetua();
        boolean autoApprove = cmd.nominal().compareTo(threshold) <= 0 || canApprove(actorRole);
        String requestNo = treasuryRepository.nextRequestNo(cmd.tglTransaksi().getYear());

        Long journalId = null;
        String approvedBy = null;
        ExpenseRequestStatus status = ExpenseRequestStatus.MENUNGGU_ACC;

        if (autoApprove) {
            JournalEntry posted = postExpenseJournal(
                    requestNo, cmd.tglTransaksi(), cmd.accountCode(), sourceAcc, cmd.nominal(), cleanUraian, actor
            );
            journalId = posted.id();
            approvedBy = actor;
            status = ExpenseRequestStatus.DISETUJUI;
        }

        Long id = treasuryRepository.insertRequest(
                requestNo, cmd.tglTransaksi(), cmd.accountCode(), sourceAcc,
                cmd.nominal(), cleanUraian, status, actor, approvedBy, journalId
        );
        return treasuryRepository.findById(id)
                .orElseThrow(() -> new DomainException("Gagal memuat ulang permintaan pengeluaran."));
    }

    @Transactional
    public ExpenseRequest approveExpenseRequest(Long requestId, String actor, UserRole actorRole) {
        if (!canApprove(actorRole)) {
            throw new DomainException("Hanya Ketua atau Bendahara yang berhak menyetujui pengeluaran ini.");
        }
        ExpenseRequest req = treasuryRepository.findById(requestId)
                .orElseThrow(() -> new DomainException("Permintaan pengeluaran tidak ditemukan."));
        if (req.status() != ExpenseRequestStatus.MENUNGGU_ACC) {
            throw new DomainException("Permintaan " + req.requestNo() + " tidak berstatus Menunggu ACC.");
        }

        JournalEntry posted = postExpenseJournal(
                req.requestNo(), req.tglTransaksi(), req.accountCode(), req.sourceAccountCode(),
                req.nominal(), req.uraian(), actor
        );
        treasuryRepository.markApproved(req.id(), actor, posted.id());
        attachmentService.linkExpenseAttachmentsToJournal(req.id(), posted.id());
        return treasuryRepository.findById(req.id())
                .orElseThrow(() -> new DomainException("Gagal memuat ulang permintaan yang disetujui."));
    }

    @Transactional
    public ExpenseRequest rejectExpenseRequest(Long requestId, String reason, String actor, UserRole actorRole) {
        if (!canApprove(actorRole)) {
            throw new DomainException("Hanya Ketua atau Bendahara yang berhak menolak pengeluaran ini.");
        }
        ExpenseRequest req = treasuryRepository.findById(requestId)
                .orElseThrow(() -> new DomainException("Permintaan pengeluaran tidak ditemukan."));
        if (req.status() != ExpenseRequestStatus.MENUNGGU_ACC) {
            throw new DomainException("Permintaan " + req.requestNo() + " tidak berstatus Menunggu ACC.");
        }
        String safeReason = (reason == null || reason.isBlank()) ? "Ditolak" : reason.trim();
        treasuryRepository.markRejected(req.id(), actor, safeReason);
        return treasuryRepository.findById(req.id())
                .orElseThrow(() -> new DomainException("Gagal memuat ulang permintaan yang ditolak."));
    }

    @Transactional
    public void voidExpense(Long requestId, String reason, String actor) {
        ExpenseRequest req = treasuryRepository.findById(requestId)
                .orElseThrow(() -> new DomainException("Permintaan pengeluaran tidak ditemukan."));
        if (req.status() != ExpenseRequestStatus.DISETUJUI || req.journalId() == null) {
            throw new DomainException("Hanya pengeluaran yang sudah disetujui dan dibukukan yang dapat dibatalkan.");
        }
        String safeReason = (reason == null || reason.isBlank()) ? "Koreksi pengeluaran " + req.requestNo() : reason.trim();
        accountingService.voidJournal(req.journalId(), LocalDate.now(), safeReason, actor);
    }

    public TreasuryBalances getBalances(int fiscalYear) {
        Map<String, Money> balances = accountingService.getAccountBalances(fiscalYear);
        Map<String, String> names = new LinkedHashMap<>();
        for (Account acc : accountingService.listAccounts()) {
            names.put(acc.code(), acc.name());
        }
        Money kas = balances.getOrDefault(AccountCode.KAS_TUNAI.code(), Money.ZERO);
        Money bri = balances.getOrDefault(AccountCode.BANK_BRI.code(), Money.ZERO);
        List<FundBalanceItem> funds = new ArrayList<>();
        for (String code : SHU_FUND_CODES) {
            funds.add(new FundBalanceItem(code, names.getOrDefault(code, code), balances.getOrDefault(code, Money.ZERO)));
        }
        return new TreasuryBalances(kas, bri, kas.plus(bri), funds);
    }

    public PageResult<BankTransferItem> listBankTransfersPage(int fiscalYear, int page, int pageSize) {
        return treasuryRepository.findBankTransfersPage(fiscalYear, page, pageSize);
    }

    public PageResult<ExpenseRequest> listExpenseRequestsPage(ExpenseRequestStatus statusFilter, int page, int pageSize) {
        return treasuryRepository.searchPage(statusFilter, page, pageSize);
    }

    public long countPendingExpenses() {
        return treasuryRepository.countPending();
    }

    private JournalEntry postExpenseJournal(
            String requestNo, LocalDate tgl, String targetAcc, String sourceAcc, Money nominal, String uraian, String actor
    ) {
        String jType = FUND_CODE_SET.contains(targetAcc) ? "FUND_DISBURSEMENT" : "TREASURY_EXPENSE";
        String voucherNo = "BKK-TRS-" + requestNo.replace("REQ-", "") + "-" + (System.nanoTime() % 1000L);
        List<JournalLine> lines = List.of(
                JournalLine.debit(targetAcc, nominal, null, uraian),
                JournalLine.credit(sourceAcc, nominal, null, uraian)
        );
        return accountingService.postJournal(JournalEntry.create(
                voucherNo, tgl, tgl.getYear(), jType, uraian, "EXPENSE_REQ", requestNo, actor, lines
        ));
    }

    private String normalizeCashAccount(String raw) {
        return AccountCode.BANK_BRI.code().equals(raw)
                ? AccountCode.BANK_BRI.code()
                : AccountCode.KAS_TUNAI.code();
    }

    public record AccountOption(String code, String name) {
        public String label() {
            return code + " — " + name;
        }
    }

    public record TransferCmd(
            TransferDirection direction,
            Money nominal,
            LocalDate tglTransaksi,
            String description
    ) {}

    public record SubmitExpenseCmd(
            LocalDate tglTransaksi,
            String accountCode,
            String sourceAccountCode,
            Money nominal,
            String uraian
    ) {}
}
