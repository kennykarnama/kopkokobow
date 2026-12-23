package id.kopds.kopkokobow.accounting.application;

import id.kopds.kopkokobow.accounting.domain.Account;
import id.kopds.kopkokobow.accounting.domain.AccountRepository;
import id.kopds.kopkokobow.accounting.domain.AccountType;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalRepository;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class AccountingService {

    private final AccountRepository accountRepository;
    private final JournalRepository journalRepository;

    public AccountingService(AccountRepository accountRepository, JournalRepository journalRepository) {
        this.accountRepository = accountRepository;
        this.journalRepository = journalRepository;
    }

    @Transactional
    public JournalEntry postJournal(JournalEntry entry) {
        return journalRepository.save(entry);
    }

    @Transactional
    public JournalEntry voidJournal(Long journalId, LocalDate reversalDate, String reason, String actor) {
        JournalEntry original = journalRepository.findById(journalId)
                .orElseThrow(() -> new DomainException("Jurnal dengan ID " + journalId + " tidak ditemukan."));
        String revVoucher = "REV-" + original.voucherNo() + "-" + System.currentTimeMillis() % 10000;
        JournalEntry reversal = original.createReversal(revVoucher, reversalDate, reason, actor);
        JournalEntry savedReversal = journalRepository.save(reversal);
        journalRepository.markReversed(original.id(), savedReversal.id(), reason);
        return savedReversal;
    }

    public List<Account> listAccounts() {
        return accountRepository.findAll();
    }

    public Map<String, Money> getAccountBalances(int fiscalYear) {
        return journalRepository.sumNetBalancesByAccount(fiscalYear);
    }

    public List<JournalEntry> listJournals(int fiscalYear) {
        return journalRepository.findByFiscalYear(fiscalYear);
    }

    public PhuSnapshot getPhuSnapshot(int fiscalYear) {
        Map<String, Money> balances = journalRepository.sumNetBalancesByAccount(fiscalYear);
        List<AccountLine> revenues = new ArrayList<>();
        List<AccountLine> expenses = new ArrayList<>();
        Money totalRev = Money.ZERO;
        Money totalExp = Money.ZERO;

        for (Account acc : accountRepository.findAll()) {
            Money val = balances.getOrDefault(acc.code(), Money.ZERO);
            if (acc.type() == AccountType.REVENUE) {
                revenues.add(new AccountLine(acc.code(), acc.name(), val));
                totalRev = totalRev.plus(val);
            } else if (acc.type() == AccountType.EXPENSE) {
                expenses.add(new AccountLine(acc.code(), acc.name(), val));
                totalExp = totalExp.plus(val);
            }
        }
        return new PhuSnapshot(fiscalYear, revenues, expenses, totalRev, totalExp, totalRev.minus(totalExp));
    }

    public NeracaSnapshot getNeracaSnapshot(int fiscalYear) {
        Map<String, Money> balances = journalRepository.sumNetBalancesByAccount(fiscalYear);
        PhuSnapshot phu = getPhuSnapshot(fiscalYear);

        List<AccountLine> assets = new ArrayList<>();
        List<AccountLine> liabilitiesAndReserves = new ArrayList<>();
        List<AccountLine> equities = new ArrayList<>();

        Money totalAssets = Money.ZERO;
        Money totalLiab = Money.ZERO;
        Money totalEquity = Money.ZERO;

        for (Account acc : accountRepository.findAll()) {
            Money val = balances.getOrDefault(acc.code(), Money.ZERO);
            switch (acc.type()) {
                case ASSET -> {
                    assets.add(new AccountLine(acc.code(), acc.name(), val));
                    totalAssets = totalAssets.plus(val);
                }
                case LIABILITY, RESERVE -> {
                    liabilitiesAndReserves.add(new AccountLine(acc.code(), acc.name(), val));
                    totalLiab = totalLiab.plus(val);
                }
                case EQUITY -> {
                    if ("3301".equals(acc.code())) {
                        val = val.plus(phu.shuBersih());
                    }
                    equities.add(new AccountLine(acc.code(), acc.name(), val));
                    totalEquity = totalEquity.plus(val);
                }
                default -> { /* Revenue/Expense rolled into SHU Tahun Berjalan (3301) */ }
            }
        }

        Money totalPasiva = totalLiab.plus(totalEquity);
        Money selisih = totalAssets.minus(totalPasiva);
        return new NeracaSnapshot(
                fiscalYear,
                assets,
                liabilitiesAndReserves,
                equities,
                totalAssets,
                totalLiab,
                totalEquity,
                totalPasiva,
                selisih,
                selisih.isZero()
        );
    }

    public record AccountLine(String code, String name, Money balance) {}

    public record PhuSnapshot(
            int fiscalYear,
            List<AccountLine> revenues,
            List<AccountLine> expenses,
            Money totalPendapatan,
            Money totalBeban,
            Money shuBersih
    ) {}

    public record NeracaSnapshot(
            int fiscalYear,
            List<AccountLine> assets,
            List<AccountLine> liabilitiesAndReserves,
            List<AccountLine> equities,
            Money totalAktiva,
            Money totalKewajibanCadangan,
            Money totalEkuitas,
            Money totalPasiva,
            Money selisih,
            boolean isBalanced
    ) {}
}
