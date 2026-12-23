package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.accounting.domain.JournalStatus;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.UnbalancedJournalException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class LedgerServiceTest {

    @Autowired
    private AccountingService accountingService;

    @Test
    void unbalancedJournalThrowsAndPersistsNothing() {
        String voucher = "TEST-UNBAL-" + UUID.randomUUID();
        assertThrows(UnbalancedJournalException.class, () -> JournalEntry.create(
                voucher,
                LocalDate.of(2026, 2, 1),
                2026,
                "MANUAL",
                "Uji jurnal tidak seimbang",
                "TEST",
                "1",
                "tester",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(100_000), null, "Debit 100k"),
                        JournalLine.credit(AccountCode.SIMPANAN_POKOK.code(), Money.of(90_000), null, "Kredit 90k")
                )
        ));
    }

    @Test
    void postAndVoidJournalMaintainsExactZeroBalance() {
        String voucher = "TEST-OK-" + UUID.randomUUID();
        JournalEntry entry = JournalEntry.create(
                voucher,
                LocalDate.of(2026, 2, 2),
                2026,
                "TEST_POST",
                "Setoran modal uji",
                "TEST",
                "2",
                "tester",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(250_000), null, "Kas masuk"),
                        JournalLine.credit(AccountCode.SIMPANAN_POKOK.code(), Money.of(250_000), null, "Simpanan pokok")
                )
        );

        JournalEntry saved = accountingService.postJournal(entry);
        assertNotNull(saved.id());
        assertEquals(JournalStatus.POSTED, saved.status());

        AccountingService.NeracaSnapshot neracaAfterPost = accountingService.getNeracaSnapshot(2026);
        assertTrue(neracaAfterPost.isBalanced(), "Neraca harus seimbang setelah posting!");
        assertEquals(Money.ZERO, neracaAfterPost.selisih());

        JournalEntry reversal = accountingService.voidJournal(saved.id(), LocalDate.of(2026, 2, 3), "Salah input", "tester");
        assertNotNull(reversal.id());
        assertEquals(Money.of(250_000), reversal.totalDebit());
        assertEquals(Money.of(250_000), reversal.totalCredit());

        JournalEntry reloadedOrig = accountingService.listJournals(2026).stream()
                .filter(j -> j.id().equals(saved.id())).findFirst().orElseThrow();
        assertEquals(JournalStatus.REVERSED, reloadedOrig.status());

        AccountingService.NeracaSnapshot neracaAfterVoid = accountingService.getNeracaSnapshot(2026);
        assertTrue(neracaAfterVoid.isBalanced());
        assertEquals(Money.ZERO, neracaAfterVoid.selisih());
    }
}
