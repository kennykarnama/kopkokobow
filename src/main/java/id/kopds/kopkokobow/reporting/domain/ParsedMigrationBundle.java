package id.kopds.kopkokobow.reporting.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record ParsedMigrationBundle(
        int fiscalYear,
        int cutoverMonth,
        MigrationMode mode,
        String sourceLabel,
        List<MemberSnapshot> members,
        List<ImportedDuesEntry> duesEntries,
        List<LoanWithMonthlyPayments> carryoverLoans,
        List<LoanWithMonthlyPayments> newYearLoans,
        List<SupplementKomparadorTranche> komparadorTranches,
        Map<String, Long> supplementOpeningBalances,
        boolean hasSupplementFile,
        boolean hasKontrolFile,
        boolean hasUtangFile,
        boolean hasTabelarisMasukFile,
        boolean hasTabelarisKeluarFile,
        List<TabelarisMonthBlock> tabelarisMasukMonths,
        List<TabelarisMonthBlock> tabelarisKeluarMonths,
        List<MigrationAnomaly> anomalies
) {
    public record MemberSnapshot(
            int noUrut,
            int noAnggota,
            String nama,
            String noHp,
            String tempatTinggal,
            long crpjakOpening,
            long crpjakClosing,
            long pokokOpening,
            long pokok,
            int joinMonth,
            long wajibOpening,
            long wajibClosing,
            long swkOpening,
            long swkYtd,
            long swkClosing,
            long sukarelaOpening,
            long sukarelaYtd,
            long sukarelaClosing,
            double rawCrpjakOpening,
            double rawCrpjakClosing
    ) {
        public long totalSimpananClosing() {
            return pokok + wajibClosing + swkClosing + sukarelaClosing;
        }

        public boolean isNewInFiscalYear() {
            return joinMonth > 0;
        }
    }

    public record LoanWithMonthlyPayments(
            ImportedLoan loan,
            long[] monthlyPokok,
            long[] monthlyBunga,
            long[] monthlyAtb,
            long potonganAdm,
            double admPersen,
            long potonganSwk,
            double swkPersen,
            long potonganCrppu,
            double crppuPersen,
            long potonganSukarela,
            String pkMarker
    ) {
        public long totalPokokUpTo(int month) {
            long sum = 0L;
            int max = Math.min(12, Math.max(0, month));
            for (int i = 0; i < max; i++) sum += monthlyPokok[i];
            return sum;
        }

        public long totalBungaUpTo(int month) {
            long sum = 0L;
            int max = Math.min(12, Math.max(0, month));
            for (int i = 0; i < max; i++) sum += monthlyBunga[i];
            return sum;
        }

        public long totalAtbUpTo(int month) {
            long sum = 0L;
            int max = Math.min(12, Math.max(0, month));
            for (int i = 0; i < max; i++) sum += monthlyAtb[i];
            return sum;
        }
    }

    public record SupplementKomparadorTranche(
            String lenderName,
            String jenis,
            String kodeTranche,
            long pokokAwal,
            int tenorBulan,
            long cicilanPokokBulanan,
            long bungaBulanan,
            int angsuranKeAwal,
            long sisaPokokAwal,
            String tglMulai,
            String status
    ) {}

    public record TabelarisExcelLine(
            int rowNumber,
            LocalDate date,
            String uraian,
            String sectionHint,
            long cashAmount,
            Map<String, Long> accountAmounts
    ) {}

    public record TabelarisMonthBlock(
            int month,
            String noKas,
            List<TabelarisExcelLine> lines,
            long excelReportedTotal,
            long computedTotal
    ) {}
}
