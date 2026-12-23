package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.util.List;

public record ShuAllocationPlan(
        int fiscalYear,
        boolean alreadyPosted,
        boolean fiscalYearClosed,
        Money shuBersih,
        Money jasaModal,
        Money jasaAnggota,
        Money danaCadangan,
        Money danaPengurus,
        Money danaKaryawan,
        Money danaPendidikan,
        Money danaSosial,
        Money danaPembDaerah,
        Money penyisihanInsentif,
        List<MemberShuShare> memberShares
) {
    public Money totalAllocated() {
        return jasaModal
                .plus(jasaAnggota)
                .plus(danaCadangan)
                .plus(danaPengurus)
                .plus(danaKaryawan)
                .plus(danaPendidikan)
                .plus(danaSosial)
                .plus(danaPembDaerah)
                .plus(penyisihanInsentif);
    }
}
