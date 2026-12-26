package id.kopds.kopkokobow.funding.domain;

import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface KomparadorRepository {

    List<KomparadorLender> findAllLenders();

    Optional<KomparadorLender> findLenderById(Long id);

    Optional<KomparadorLender> findLenderByNameIgnoreCase(String nama);

    Long insertLender(String nama, LenderType jenis, String catatan);

    Optional<KomparadorTranche> findTrancheById(Long id);

    List<KomparadorTranche> findTranches(String query, TrancheStatus statusFilter);

    List<KomparadorTranche> findTranchesByMonth(int fiscalYear, int month);

    KomparadorSummary computeSummary();

    String nextTrancheCode(String lenderName, Money cicilanPokok);

    Long insertTranche(
            Long lenderId,
            String kodeTranche,
            Money pokokAwal,
            Money cicilanPokokBulanan,
            Money bungaBulanan,
            int angsuranKe,
            Money sisaPokok,
            int tenorBulan,
            LocalDate tglMulai,
            TrancheStatus status
    );

    void updateTrancheTerms(
            Long trancheId,
            Money pokokAwal,
            Money sisaPokok,
            Money cicilanPokokBulanan,
            Money bungaBulanan,
            int angsuranKe,
            int tenorBulan,
            TrancheStatus status
    );

    void applyTranchePayment(
            Long trancheId,
            int newAngsuranKe,
            Money newSisaPokok,
            TrancheStatus newStatus
    );

    void insertPayment(
            Long trancheId,
            Long journalId,
            LocalDate payDate,
            int angsuranKe,
            Money bayarPokok,
            Money bayarBunga
    );

    PageResult<KomparadorPaymentItem> findPaymentsPage(int page, int pageSize);

    List<KomparadorPaymentItem> findPaymentsByTrancheId(Long trancheId);

    void reversePaymentsByJournalId(Long journalId);
}
