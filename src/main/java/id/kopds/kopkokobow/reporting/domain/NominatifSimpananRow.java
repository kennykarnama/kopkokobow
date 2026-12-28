package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record NominatifSimpananRow(
        int noUrut,
        int noAnggota,
        String nama,
        String status,
        Money crpjak,
        Money pokok,
        Money wajib,
        Money swkPrev,
        Money swkFy,
        Money swk,
        Money sukarelaPrev,
        Money sukarelaFy,
        Money sukarela,
        Money total
) {}
