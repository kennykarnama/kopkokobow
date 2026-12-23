package id.kopds.kopkokobow.funding.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record KomparadorSummary(
        int activeTrancheCount,
        int totalLenderCount,
        Money totalTrackedSisaPokok,
        Money monthlyPrincipalSchedule,
        Money monthlyInterestSchedule
) {}
