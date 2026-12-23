package id.kopds.kopkokobow.lending.domain;

import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;

/**
 * Value Object representing loan insurance & deduction breakdown filled by Bendahara.
 * Components:
 * - Simpanan Wajib Khusus (SWK) -> credit 3103 + member_savings.swk
 * - Asuransi Perlindungan Pinj. Uang (CRPPU/APPU) -> credit 2202
 * - Simpanan Sukarela -> credit 2101 + member_savings.simpanan_sukarela
 * - Biaya Adm Pinjaman (optional) -> credit 4102
 */
public record LoanDeductionBreakdown(
        double swkPersen,
        Money potonganSwk,
        double asuransiPersen,
        Money potonganAsuransi,
        double sukarelaPersen,
        Money potonganSukarela,
        double admPersen,
        Money potonganAdm
) {
    public LoanDeductionBreakdown {
        if (swkPersen < 0 || asuransiPersen < 0 || sukarelaPersen < 0 || admPersen < 0) {
            throw new DomainException("Persentase potongan / asuransi pinjaman tidak boleh negatif.");
        }
        if (potonganSwk == null || potonganAsuransi == null || potonganSukarela == null || potonganAdm == null) {
            throw new DomainException("Nominal potongan / asuransi pinjaman tidak boleh kosong.");
        }
        if (potonganSwk.isNegative() || potonganAsuransi.isNegative()
                || potonganSukarela.isNegative() || potonganAdm.isNegative()) {
            throw new DomainException("Nominal potongan / asuransi pinjaman tidak boleh negatif.");
        }
    }

    public static LoanDeductionBreakdown fromPercentages(
            Money pokokAwal,
            double swkPersen,
            double asuransiPersen,
            double sukarelaPersen,
            double admPersen
    ) {
        if (swkPersen < 0 || asuransiPersen < 0 || sukarelaPersen < 0 || admPersen < 0) {
            throw new DomainException("Persentase potongan / asuransi pinjaman tidak boleh negatif.");
        }
        long pokok = pokokAwal.rupiah();
        Money swk = Money.of(Math.round(pokok * swkPersen / 100.0));
        Money asuransi = Money.of(Math.round(pokok * asuransiPersen / 100.0));
        Money sukarela = Money.of(Math.round(pokok * sukarelaPersen / 100.0));
        Money adm = Money.of(Math.round(pokok * admPersen / 100.0));
        return new LoanDeductionBreakdown(
                swkPersen, swk,
                asuransiPersen, asuransi,
                sukarelaPersen, sukarela,
                admPersen, adm
        );
    }

    public Money totalPotongan() {
        return potonganSwk.plus(potonganAsuransi).plus(potonganSukarela).plus(potonganAdm);
    }

    public double totalPersen() {
        return Math.round((swkPersen + asuransiPersen + sukarelaPersen + admPersen) * 100.0) / 100.0;
    }

    public Money netCashHanded(Money pokokAwal, Money topupPokok, Money topupBunga) {
        Money safeTopupPokok = topupPokok == null ? Money.ZERO : topupPokok;
        Money safeTopupBunga = topupBunga == null ? Money.ZERO : topupBunga;
        Money net = pokokAwal.minus(totalPotongan()).minus(safeTopupPokok).minus(safeTopupBunga);
        if (net.isNegative()) {
            throw new DomainException("Uang diterima bersih tidak boleh negatif (total potongan + pelunasan top-up melebihi pokok pinjaman baru).");
        }
        return net;
    }
}
