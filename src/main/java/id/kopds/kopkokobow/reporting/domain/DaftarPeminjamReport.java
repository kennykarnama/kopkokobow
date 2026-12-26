package id.kopds.kopkokobow.reporting.domain;

import java.time.LocalDate;
import java.util.List;

public record DaftarPeminjamReport(
        int fiscalYear,
        int month,
        String kotaTtd,
        LocalDate tglTtd,
        String namaBendahara,
        int startPageNumber,
        boolean blankFormMode,
        List<DaftarPeminjamRow> rows
) {}
