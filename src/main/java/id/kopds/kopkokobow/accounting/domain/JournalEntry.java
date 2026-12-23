package id.kopds.kopkokobow.accounting.domain;

import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.UnbalancedJournalException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Aggregate Root enforcing Double-Entry Accounting invariants.
 * Every posted journal guarantees: lines >= 2, totalDebit == totalCredit > 0.
 */
public record JournalEntry(
        Long id,
        String voucherNo,
        LocalDate entryDate,
        int fiscalYear,
        String journalType,
        String description,
        String referenceType,
        String referenceId,
        JournalStatus status,
        Long reversedByJournalId,
        String reversalReason,
        String createdBy,
        Instant createdAt,
        List<JournalLine> lines
) {
    public JournalEntry {
        if (voucherNo == null || voucherNo.isBlank()) {
            throw new DomainException("Nomor bukti jurnal wajib diisi.");
        }
        if (entryDate == null) {
            throw new DomainException("Tanggal jurnal wajib diisi.");
        }
        if (lines == null || lines.size() < 2) {
            throw new DomainException("Jurnal minimal harus memiliki 2 baris (debit & kredit).");
        }
        lines = List.copyOf(lines);

        Money totalDebit = lines.stream().map(JournalLine::debit).reduce(Money.ZERO, Money::plus);
        Money totalCredit = lines.stream().map(JournalLine::credit).reduce(Money.ZERO, Money::plus);

        if (totalDebit.isZero() || !totalDebit.equals(totalCredit)) {
            throw new UnbalancedJournalException(voucherNo, totalDebit, totalCredit);
        }
    }

    public static JournalEntry create(
            String voucherNo,
            LocalDate entryDate,
            int fiscalYear,
            String journalType,
            String description,
            String referenceType,
            String referenceId,
            String createdBy,
            List<JournalLine> lines
    ) {
        List<JournalLine> nonZeroLines = lines.stream()
                .filter(l -> l.debit().isPositive() || l.credit().isPositive())
                .toList();
        return new JournalEntry(
                null,
                voucherNo,
                entryDate,
                fiscalYear,
                journalType,
                description,
                referenceType,
                referenceId,
                JournalStatus.POSTED,
                null,
                null,
                createdBy,
                Instant.now(),
                nonZeroLines
        );
    }

    public Money totalDebit() {
        return lines.stream().map(JournalLine::debit).reduce(Money.ZERO, Money::plus);
    }

    public Money totalCredit() {
        return lines.stream().map(JournalLine::credit).reduce(Money.ZERO, Money::plus);
    }

    public JournalEntry createReversal(String reversalVoucherNo, LocalDate reversalDate, String reason, String actor) {
        if (this.status == JournalStatus.REVERSED) {
            throw new DomainException("Jurnal " + voucherNo + " sudah pernah dibatalkan (REVERSED).");
        }
        List<JournalLine> contraLines = lines.stream()
                .map(JournalLine::reversed)
                .toList();
        return new JournalEntry(
                null,
                reversalVoucherNo,
                reversalDate,
                this.fiscalYear,
                "REVERSAL",
                "Jurnal Balik atas " + this.voucherNo + (reason != null && !reason.isBlank() ? " — " + reason : ""),
                "REVERSAL_OF",
                String.valueOf(this.id),
                JournalStatus.POSTED,
                null,
                reason,
                actor,
                Instant.now(),
                contraLines
        );
    }
}
