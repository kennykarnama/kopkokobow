package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record DuesMonthStatus(
        int month,
        boolean paid,
        Money wajibPaid,
        Money daukPaid,
        LocalDate paidDate,
        Long journalId
) {
    public static DuesMonthStatus unpaid(int month) {
        return new DuesMonthStatus(month, false, Money.ZERO, Money.ZERO, null, null);
    }

    public String shortLabel() {
        return switch (month) {
            case 1 -> "Jan";
            case 2 -> "Feb";
            case 3 -> "Mar";
            case 4 -> "Apr";
            case 5 -> "Mei";
            case 6 -> "Jun";
            case 7 -> "Jul";
            case 8 -> "Agu";
            case 9 -> "Sep";
            case 10 -> "Okt";
            case 11 -> "Nov";
            case 12 -> "Des";
            default -> "B" + month;
        };
    }
}
