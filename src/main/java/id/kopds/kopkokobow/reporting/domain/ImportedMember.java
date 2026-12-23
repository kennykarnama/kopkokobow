package id.kopds.kopkokobow.reporting.domain;

public record ImportedMember(
        int noUrut,
        int noAnggota,
        String nama,
        long crpjakDauk,
        long simpananPokok,
        long simpananWajib,
        long swk,
        long simpananSukarela
) {}
