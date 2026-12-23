package id.kopds.kopkokobow.reporting.domain;

public record ImportedDuesEntry(
        int noAnggota,
        int fiscalYear,
        int month,
        long wajibAmount,
        long daukAmount
) {}
