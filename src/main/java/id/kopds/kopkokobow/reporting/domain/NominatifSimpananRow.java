package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record NominatifSimpananRow(
        int noUrut,
        int noAnggota,
        String nama,
        String status,
        Money pokok,
        Money wajib,
        Money swk,
        Money sukarela,
        Money crpjak,
        Money total
) {}
