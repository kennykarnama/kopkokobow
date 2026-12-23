package id.kopds.kopkokobow.reporting.domain;

public record ImportedKomparador(
        String lenderName,
        String jenis,
        String kodeTranche,
        int angsuranKe,
        long cicilanPokokBulanan,
        long bungaBulanan,
        boolean lunas
) {}
