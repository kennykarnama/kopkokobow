package id.kopds.kopkokobow.funding.domain;

public record KomparadorLender(
        Long id,
        String nama,
        LenderType jenis,
        String catatan
) {}
