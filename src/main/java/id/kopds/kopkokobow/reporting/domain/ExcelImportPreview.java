package id.kopds.kopkokobow.reporting.domain;

import java.util.List;

public record ExcelImportPreview(
        String sourceDirectory,
        List<ImportedMember> members,
        List<ImportedDuesEntry> duesEntries,
        List<ImportedLoan> carryoverLoans,
        List<ImportedLoan> new2026Loans,
        List<ImportedKomparador> komparadorTranches,
        long sumPokok,
        long sumWajib,
        long sumSwk,
        long sumSukarela,
        long sumCrpjak,
        long sumCarryoverSisaDes2025,
        long sumNew2026Pokok,
        List<String> warnings
) {
    public long totalSimpanan() {
        return sumPokok + sumWajib + sumSwk + sumSukarela + sumCrpjak;
    }
}
