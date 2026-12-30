package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

/**
 * Data payload for the official 2-page A4 Formulir Permohonan Daftar Pinjaman Uang / Membeli Barang.
 */
public record LoanApplicationFormData(
        String nama,
        String alamat,
        String pekerjaan,
        String jenisKelamin,
        String noTelpHp,
        String noUrutKartuAnggota,
        String noUrutDaftarPinjam,
        LocalDate tanggalPermohonan,
        Money jumlahPinjaman,
        int jangkaWaktuBulan,
        LocalDate mulaiMembayarAngsuran,
        LocalDate jatuhTempo,
        String kotaTtd,
        String namaSekretaris,
        String namaKetua,
        boolean prefillApprovalBlanks
) {
    public static final String DEFAULT_KOTA = "Sumbawa Besar";
    public static final String DEFAULT_SEKRETARIS = "Komang Karmanta";
    public static final String DEFAULT_KETUA = "I Gede Suweca";

    public static LoanApplicationFormData from(LoanApplication loan, Member member) {
        LocalDate tglPermohonan = loan.tglPengajuan() != null
                ? loan.tglPengajuan()
                : (loan.tglRealisasi() != null ? loan.tglRealisasi() : LocalDate.now());
        int tenor = Math.max(1, loan.tenorBulan());
        LocalDate mulaiBayar = tglPermohonan.plusMonths(1);
        LocalDate jatuhTempo = tglPermohonan.plusMonths(tenor);

        Integer noUrut = member != null && member.noUrut() != null ? member.noUrut() : loan.noUrut();
        int noAnggota = member != null ? member.noAnggota().value() : loan.noAnggota();
        String noKartu = noUrut != null
                ? String.format("%03d (Urut %d)", noAnggota, noUrut)
                : String.format("%03d", noAnggota);

        String nama = member != null && member.nama() != null && !member.nama().isBlank()
                ? member.nama() : loan.memberNama();
        String alamat = member != null ? member.tempatTinggal() : null;
        String pekerjaan = member != null ? member.pekerjaan() : null;
        String jenisKelamin = member != null ? member.jenisKelamin() : null;
        String noHp = member != null ? member.noHp() : null;
        Money jumlah = loan.pokokAwal() == null ? Money.ZERO : loan.pokokAwal();

        return new LoanApplicationFormData(
                nama,
                alamat,
                pekerjaan,
                jenisKelamin,
                noHp,
                noKartu,
                loan.noPk(),
                tglPermohonan,
                jumlah,
                tenor,
                mulaiBayar,
                jatuhTempo,
                DEFAULT_KOTA,
                DEFAULT_SEKRETARIS,
                DEFAULT_KETUA,
                true
        );
    }
}
