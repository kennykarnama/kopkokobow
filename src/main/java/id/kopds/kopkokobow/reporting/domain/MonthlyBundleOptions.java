package id.kopds.kopkokobow.reporting.domain;

import java.time.LocalDate;

public record MonthlyBundleOptions(
        int fiscalYear,
        int month,
        String recipientLabel,
        String noBuktiPenerimaan,
        LocalDate tglPembayaran,
        LocalDate tglPembukuan,
        String namaKetua,
        String namaBendahara,
        String kotaTtd,
        boolean includeBuktiPenerimaan,
        boolean includeDaftarPeminjam,
        boolean includeTabelarisMasuk,
        boolean includeTabelarisKeluar,
        boolean includeKomparadorAgreements,
        boolean includeKomparadorSchedule,
        boolean includeProofAttachments,
        boolean includeHandoverSignature
) {}
