package id.kopds.kopkokobow.settings.domain;

import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;

/**
 * Pure Domain Policy holding all configurable rules for Koperasi Dana Hidup Sejahtera (DHS).
 * Enforces that SHU allocation ratios always sum to exactly 100.00%.
 */
public record KoperasiPolicy(
        // Iuran & CRPJAK
        Money simpananPokok,
        Money wajibBulanan,
        Money daukBulanan,
        Money minSaldoSukarela,
        Money admPenarikanSukarela,
        String crpjakMode,

        // Pinjaman, Asuransi Pinjaman & CRPPU
        double bungaRegulerPersen,
        double bungaJangkaPendekPersen,
        String metodeBunga,
        double admPinjamanPersen,
        double swkPinjamanPersen,
        double asuransiPinjamanPersen,
        double admPerBulanPersen,
        double admMinPersen,
        double admMaxPersen,
        double crppuPerBulanPersen,
        double crppuMinPersen,
        double crppuMaxPersen,
        Money batasAccKetua,

        // 9 Komponen SHU RAT (must sum to 100.0%)
        double shuJasaModal,
        double shuJasaAnggota,
        double shuDanaCadangan,
        double shuDanaPengurus,
        double shuDanaKaryawan,
        double shuDanaPendidikan,
        double shuDanaSosial,
        double shuDanaPembDaerah,
        double shuPenyisihanInsentif,

        // Provisi Akhir Tahun (sebelum SHU Bersih — tidak termasuk total 100% pembagian SHU)
        double shuPphFinalPersen,
        double shuInsentifPpPersen
) {
    public KoperasiPolicy(
            Money simpananPokok,
            Money wajibBulanan,
            Money daukBulanan,
            Money minSaldoSukarela,
            Money admPenarikanSukarela,
            String crpjakMode,
            double bungaRegulerPersen,
            double bungaJangkaPendekPersen,
            String metodeBunga,
            double admPinjamanPersen,
            double swkPinjamanPersen,
            double asuransiPinjamanPersen,
            double admPerBulanPersen,
            double admMinPersen,
            double admMaxPersen,
            double crppuPerBulanPersen,
            double crppuMinPersen,
            double crppuMaxPersen,
            Money batasAccKetua,
            double shuJasaModal,
            double shuJasaAnggota,
            double shuDanaCadangan,
            double shuDanaPengurus,
            double shuDanaKaryawan,
            double shuDanaPendidikan,
            double shuDanaSosial,
            double shuDanaPembDaerah,
            double shuPenyisihanInsentif
    ) {
        this(
                simpananPokok, wajibBulanan, daukBulanan, minSaldoSukarela, admPenarikanSukarela, crpjakMode,
                bungaRegulerPersen, bungaJangkaPendekPersen, metodeBunga, admPinjamanPersen, swkPinjamanPersen,
                asuransiPinjamanPersen, admPerBulanPersen, admMinPersen, admMaxPersen,
                crppuPerBulanPersen, crppuMinPersen, crppuMaxPersen, batasAccKetua,
                shuJasaModal, shuJasaAnggota, shuDanaCadangan, shuDanaPengurus, shuDanaKaryawan,
                shuDanaPendidikan, shuDanaSosial, shuDanaPembDaerah, shuPenyisihanInsentif,
                0.5, 0.3
        );
    }

    public KoperasiPolicy {
        if (simpananPokok.isNegative() || wajibBulanan.isNegative() || daukBulanan.isNegative()
                || minSaldoSukarela.isNegative() || admPenarikanSukarela.isNegative() || batasAccKetua.isNegative()) {
            throw new DomainException("Nominal aturan koperasi tidak boleh negatif.");
        }
        if (bungaRegulerPersen < 0 || bungaJangkaPendekPersen < 0 || admPinjamanPersen < 0
                || swkPinjamanPersen < 0 || asuransiPinjamanPersen < 0
                || admPerBulanPersen < 0 || admMinPersen < 0 || admMaxPersen < admMinPersen
                || crppuPerBulanPersen < 0 || crppuMinPersen < 0 || crppuMaxPersen < crppuMinPersen
                || shuPphFinalPersen < 0 || shuInsentifPpPersen < 0) {
            throw new DomainException("Persentase bunga, potongan pinjaman, atau provisi tidak valid.");
        }
        double totalShu = shuJasaModal + shuJasaAnggota + shuDanaCadangan + shuDanaPengurus
                + shuDanaKaryawan + shuDanaPendidikan + shuDanaSosial + shuDanaPembDaerah + shuPenyisihanInsentif;
        if (Math.abs(totalShu - 100.0) > 0.01) {
            throw new DomainException(String.format("Total rasio pembagian SHU harus tepat 100%% (saat ini: %.2f%%).", totalShu));
        }
    }

    public double totalShuPercent() {
        return shuJasaModal + shuJasaAnggota + shuDanaCadangan + shuDanaPengurus
                + shuDanaKaryawan + shuDanaPendidikan + shuDanaSosial + shuDanaPembDaerah + shuPenyisihanInsentif;
    }

    /**
     * Computes Administrasi Pinjaman Uang percentage on loan origination: tenor / 10
     * (default 0.1% per month: 10->1%, 20->2%, 30->3%, 40->4%), clamped [1.0%, 4.0%].
     */
    public double calculateAdmPinjamanPercent(int tenorMonths) {
        double raw = tenorMonths * admPerBulanPersen;
        return Math.max(admMinPersen, Math.min(admMaxPersen, Math.round(raw * 100.0) / 100.0));
    }

    /**
     * Computes CRPPU percentage scaled by tenor (default 0.1% per month, clamped [1.0%, 6.0%]).
     */
    public double calculateCrppuPercent(int tenorMonths) {
        double raw = tenorMonths * crppuPerBulanPersen;
        return Math.max(crppuMinPersen, Math.min(crppuMaxPersen, Math.round(raw * 100.0) / 100.0));
    }
}
