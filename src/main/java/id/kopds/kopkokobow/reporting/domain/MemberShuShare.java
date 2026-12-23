package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record MemberShuShare(
        Long memberId,
        int noAnggota,
        String nama,
        Money modalBasis,
        Money jasaBasis,
        Money jasaModal,
        Money jasaAnggota,
        Money totalShare
) {}
