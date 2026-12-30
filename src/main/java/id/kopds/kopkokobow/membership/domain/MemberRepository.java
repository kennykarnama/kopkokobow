package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MemberRepository {
    Optional<Member> findById(Long id);
    Optional<Member> findByNoAnggota(int noAnggota);
    PageResult<Member> searchPage(String query, MemberSearchBy searchBy, MemberStatus statusFilter, int page, int pageSize);
    int nextNoAnggota();
    int nextNoUrut();
    Long insertMemberWithSavings(int noAnggota, int noUrut, String nama, String noHp, String tempatTinggal, String pekerjaan, String jenisKelamin, LocalDate tglGabung, String catatan, SavingsSnapshot initialSavings);
    default Long insertMemberWithSavings(int noAnggota, int noUrut, String nama, String noHp, String tempatTinggal, LocalDate tglGabung, String catatan, SavingsSnapshot initialSavings) {
        return insertMemberWithSavings(noAnggota, noUrut, nama, noHp, tempatTinggal, null, null, tglGabung, catatan, initialSavings);
    }
    void updateProfile(Long memberId, String nama, String noHp, String tempatTinggal, String pekerjaan, String jenisKelamin, LocalDate tglGabung, String catatan);
    default void updateProfile(Long memberId, String nama, String noHp, String tempatTinggal, LocalDate tglGabung, String catatan) {
        updateProfile(memberId, nama, noHp, tempatTinggal, null, null, tglGabung, catatan);
    }
    void updateLoanFormProfile(Long memberId, String noHp, String tempatTinggal, String pekerjaan, String jenisKelamin);
    void updateSavings(Long memberId, SavingsSnapshot updated);
    void updateStatusAndExitDate(Long memberId, MemberStatus status, LocalDate exitDate, String catatan);
    void insertInitialDues(Long memberId, int fiscalYear, int periodMonth, Money wajib, Money dauk, LocalDate paidDate, Long journalId);
    List<ActiveLoanItem> findActiveLoans(Long memberId);
    List<MemberExitInvoiceData.SettledLoanLine> settleAllActiveLoans(Long memberId, Long journalId, LocalDate settleDate, Money totalBunga);
    default void settleAllActiveLoans(Long memberId, Long journalId, LocalDate settleDate) {
        settleAllActiveLoans(memberId, journalId, settleDate, Money.ZERO);
    }
    Optional<MemberExitInvoiceData> findExitInvoiceData(Long memberId, String namaKetua, String namaBendahara);
    List<MemberJournalItem> findMemberHistory(Long memberId, int limit);
}
