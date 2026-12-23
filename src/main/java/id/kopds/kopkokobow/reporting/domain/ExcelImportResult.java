package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record ExcelImportResult(
        int memberCount,
        int duesCount,
        int carryoverLoanCount,
        int new2026LoanCount,
        int komparadorLenderCount,
        int komparadorTrancheCount,
        String openingVoucherNo,
        Money openingKasTunai,
        Money openingBankBri,
        Money totalSimpanan,
        Money totalPiutangCarryover,
        Money danaCadanganBalancing,
        Money neracaSelisih,
        boolean neracaBalanced
) {}
