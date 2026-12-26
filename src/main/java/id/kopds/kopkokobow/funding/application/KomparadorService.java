package id.kopds.kopkokobow.funding.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.funding.domain.KomparadorLender;
import id.kopds.kopkokobow.funding.domain.KomparadorPaymentItem;
import id.kopds.kopkokobow.funding.domain.KomparadorRepository;
import id.kopds.kopkokobow.funding.domain.KomparadorSummary;
import id.kopds.kopkokobow.funding.domain.KomparadorTranche;
import id.kopds.kopkokobow.funding.domain.LenderType;
import id.kopds.kopkokobow.funding.domain.TrancheScheduleRow;
import id.kopds.kopkokobow.funding.domain.TrancheStatus;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class KomparadorService {

    private final KomparadorRepository komparadorRepository;
    private final AccountingService accountingService;

    public KomparadorService(KomparadorRepository komparadorRepository, AccountingService accountingService) {
        this.komparadorRepository = komparadorRepository;
        this.accountingService = accountingService;
    }

    @Transactional
    public KomparadorLender createLender(CreateLenderCmd cmd) {
        String cleanName = cmd.nama() == null ? "" : cmd.nama().trim();
        if (cleanName.length() < 2) {
            throw new DomainException("Nama pemberi modal minimal 2 karakter.");
        }
        if (komparadorRepository.findLenderByNameIgnoreCase(cleanName).isPresent()) {
            throw new DomainException("Pemberi modal '" + cleanName + "' sudah terdaftar.");
        }
        LenderType jenis = cmd.jenis() == null ? LenderType.INDIVIDU : cmd.jenis();
        Long id = komparadorRepository.insertLender(cleanName, jenis, cmd.catatan());
        return komparadorRepository.findLenderById(id)
                .orElseThrow(() -> new DomainException("Gagal memuat ulang pemberi modal."));
    }

    @Transactional
    public ReceiveCapitalResult receiveCapital(ReceiveCapitalCmd cmd, String actor) {
        if (cmd.tglTerima() == null) {
            throw new DomainException("Tanggal penerimaan modal wajib diisi.");
        }
        if (cmd.pokokAwal() == null || !cmd.pokokAwal().isPositive()) {
            throw new DomainException("Pokok modal baru harus lebih besar dari Rp 0.");
        }
        Money cicilan = cmd.cicilanPokokBulanan() == null ? Money.ZERO : cmd.cicilanPokokBulanan();
        Money bunga = cmd.bungaBulanan() == null ? Money.ZERO : cmd.bungaBulanan();
        if (cicilan.isNegative() || bunga.isNegative()) {
            throw new DomainException("Cicilan pokok dan bunga bulanan tidak boleh negatif.");
        }
        if (cmd.tenorBulan() < 0) {
            throw new DomainException("Tenor bulan tidak boleh negatif.");
        }
        int tenor = cmd.tenorBulan();
        if (tenor == 0 && cicilan.isPositive()) {
            tenor = (int) Math.ceil((double) cmd.pokokAwal().rupiah() / cicilan.rupiah());
        }

        KomparadorLender lender;
        if (cmd.lenderId() != null) {
            lender = komparadorRepository.findLenderById(cmd.lenderId())
                    .orElseThrow(() -> new DomainException("Pemberi modal tidak ditemukan."));
        } else {
            String newName = cmd.newLenderName() == null ? "" : cmd.newLenderName().trim();
            if (newName.length() < 2) {
                throw new DomainException("Pilih pemberi modal atau ketik nama pemberi modal baru.");
            }
            var existing = komparadorRepository.findLenderByNameIgnoreCase(newName);
            if (existing.isPresent()) {
                lender = existing.get();
            } else {
                LenderType type = cmd.newLenderType() == null ? LenderType.INDIVIDU : cmd.newLenderType();
                Long newId = komparadorRepository.insertLender(newName, type, cmd.catatan());
                lender = komparadorRepository.findLenderById(newId)
                        .orElseThrow(() -> new DomainException("Gagal memuat pemberi modal baru."));
            }
        }

        String kodeTranche = (cmd.customKodeTranche() == null || cmd.customKodeTranche().isBlank())
                ? komparadorRepository.nextTrancheCode(lender.nama(), cicilan.isPositive() ? cicilan : cmd.pokokAwal())
                : cmd.customKodeTranche().trim().toUpperCase();

        String cashAccount = normalizeCashAccount(cmd.cashAccountCode());
        long nonce = System.nanoTime() % 1_000_000L;
        String voucherNo = String.format("BKM-KMP-%d-%d", lender.id(), nonce);

        List<JournalLine> lines = List.of(
                JournalLine.debit(cashAccount, cmd.pokokAwal(), null,
                        "Penerimaan Modal Komparador — " + lender.nama() + " (" + kodeTranche + ")"),
                JournalLine.credit(AccountCode.HUTANG_KOMPARADOR.code(), cmd.pokokAwal(), null,
                        "Hutang Pihak Ketiga — " + lender.nama() + " (" + kodeTranche + ")")
        );

        JournalEntry posted = accountingService.postJournal(JournalEntry.create(
                voucherNo, cmd.tglTerima(), cmd.tglTerima().getYear(), "KOMPARADOR_RECEIPT",
                "Terima Modal Komparador — " + lender.nama() + " (" + kodeTranche + ")",
                "KOMPARADOR", kodeTranche, actor, lines
        ));

        Long trancheId = komparadorRepository.insertTranche(
                lender.id(), kodeTranche, cmd.pokokAwal(), cicilan, bunga,
                0, cmd.pokokAwal(), tenor, cmd.tglTerima(), TrancheStatus.AKTIF
        );
        KomparadorTranche tranche = komparadorRepository.findTrancheById(trancheId)
                .orElseThrow(() -> new DomainException("Gagal memuat tranche komparador baru."));

        return new ReceiveCapitalResult(tranche, voucherNo, posted.id());
    }

    @Transactional
    public PayChecklistResult payMonthlyChecklist(PayChecklistCmd cmd, String actor) {
        if (cmd.payDate() == null) {
            throw new DomainException("Tanggal pembayaran wajib diisi.");
        }
        if (cmd.items() == null || cmd.items().isEmpty()) {
            throw new DomainException("Pilih minimal satu tranche untuk dibayar.");
        }

        record PreparedLine(
                KomparadorTranche tranche,
                Money bayarPokok,
                Money bayarBunga,
                int nextAngsuranKe,
                Money newSisaPokok,
                TrancheStatus newStatus
        ) {}

        List<PreparedLine> prepared = new ArrayList<>();
        Money totalPokok = Money.ZERO;
        Money totalBunga = Money.ZERO;

        for (TranchePayInput item : cmd.items()) {
            KomparadorTranche t = komparadorRepository.findTrancheById(item.trancheId())
                    .orElseThrow(() -> new DomainException("Tranche ID " + item.trancheId() + " tidak ditemukan."));
            if (t.status() != TrancheStatus.AKTIF) {
                throw new DomainException("Tranche " + t.kodeTranche() + " sudah berstatus Lunas.");
            }
            Money pokok = item.bayarPokok() == null ? Money.ZERO : item.bayarPokok();
            Money bunga = item.bayarBunga() == null ? Money.ZERO : item.bayarBunga();
            if (pokok.isNegative() || bunga.isNegative()) {
                throw new DomainException("Nominal pokok / bunga tidak boleh negatif (" + t.kodeTranche() + ").");
            }
            if (pokok.isZero() && bunga.isZero()) {
                throw new DomainException("Nominal pembayaran untuk " + t.kodeTranche() + " harus lebih dari Rp 0.");
            }

            Money newSisa;
            TrancheStatus newStatus;
            if (t.hasTrackedPrincipal()) {
                if (pokok.compareTo(t.sisaPokok()) > 0) {
                    throw new DomainException("Bayar pokok melebihi sisa pokok " + t.kodeTranche()
                            + " (" + t.sisaPokok().formatRupiah() + ").");
                }
                newSisa = t.sisaPokok().minus(pokok);
                newStatus = (item.markLunas() || newSisa.isZero()) ? TrancheStatus.LUNAS : TrancheStatus.AKTIF;
            } else {
                // Historical Excel-imported tranche (opening principal was not tracked in cashbook)
                newSisa = Money.ZERO;
                boolean reachedTenor = t.effectiveTenor() > 0 && t.nextInstallmentNumber() >= t.effectiveTenor();
                newStatus = (item.markLunas() || reachedTenor) ? TrancheStatus.LUNAS : TrancheStatus.AKTIF;
            }

            prepared.add(new PreparedLine(t, pokok, bunga, t.nextInstallmentNumber(), newSisa, newStatus));
            totalPokok = totalPokok.plus(pokok);
            totalBunga = totalBunga.plus(bunga);
        }

        Money grandTotal = totalPokok.plus(totalBunga);
        if (!grandTotal.isPositive()) {
            throw new DomainException("Total pembayaran harus lebih besar dari Rp 0.");
        }

        String cashAccount = normalizeCashAccount(cmd.cashAccountCode());
        long nonce = System.nanoTime() % 1_000_000L;
        String voucherNo = String.format("BKK-KMP-%d-%d", cmd.payDate().getMonthValue(), nonce);

        List<JournalLine> lines = new ArrayList<>();
        for (PreparedLine p : prepared) {
            String suffix = p.tranche().lenderNama() + " (" + p.nextAngsuranKe() + "X"
                    + (p.newStatus() == TrancheStatus.LUNAS ? " Lunas" : "") + ")";
            if (p.bayarPokok().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.HUTANG_KOMPARADOR.code(), p.bayarPokok(), null,
                        "Pokok Komparador — " + suffix));
            }
            if (p.bayarBunga().isPositive()) {
                lines.add(JournalLine.debit(AccountCode.BEBAN_BUNGA_NON_ANGGOTA.code(), p.bayarBunga(), null,
                        "Bunga Non-Anggota — " + suffix));
            }
        }
        lines.add(JournalLine.credit(cashAccount, grandTotal, null,
                "Pembayaran Komparador (" + prepared.size() + " tranche)"));

        JournalEntry posted = accountingService.postJournal(JournalEntry.create(
                voucherNo, cmd.payDate(), cmd.payDate().getYear(), "KOMPARADOR_PAYMENT",
                "Pembayaran Bulanan Komparador (" + prepared.size() + " tranche)",
                "KOMPARADOR_BATCH", voucherNo, actor, lines
        ));

        for (PreparedLine p : prepared) {
            komparadorRepository.insertPayment(
                    p.tranche().id(), posted.id(), cmd.payDate(),
                    p.nextAngsuranKe(), p.bayarPokok(), p.bayarBunga()
            );
            komparadorRepository.applyTranchePayment(
                    p.tranche().id(), p.nextAngsuranKe(), p.newSisaPokok(), p.newStatus()
            );
        }

        return new PayChecklistResult(posted.id(), voucherNo, prepared.size(), totalPokok, totalBunga, grandTotal);
    }

    @Transactional
    public KomparadorTranche updateTrancheTerms(UpdateTrancheCmd cmd) {
        KomparadorTranche existing = komparadorRepository.findTrancheById(cmd.trancheId())
                .orElseThrow(() -> new DomainException("Tranche tidak ditemukan."));
        Money pokokAwal = cmd.pokokAwal() == null ? Money.ZERO : cmd.pokokAwal();
        Money sisaPokok = cmd.sisaPokok() == null ? Money.ZERO : cmd.sisaPokok();
        Money cicilan = cmd.cicilanPokokBulanan() == null ? Money.ZERO : cmd.cicilanPokokBulanan();
        Money bunga = cmd.bungaBulanan() == null ? Money.ZERO : cmd.bungaBulanan();
        if (pokokAwal.isNegative() || sisaPokok.isNegative() || cicilan.isNegative() || bunga.isNegative()) {
            throw new DomainException("Nominal tranche tidak boleh negatif.");
        }
        if (cmd.angsuranKe() < 0) {
            throw new DomainException("Nomor angsuran ke tidak boleh negatif.");
        }
        if (cmd.tenorBulan() < 0) {
            throw new DomainException("Tenor bulan tidak boleh negatif.");
        }
        TrancheStatus status = cmd.status() == null ? existing.status() : cmd.status();
        komparadorRepository.updateTrancheTerms(
                existing.id(), pokokAwal, sisaPokok, cicilan, bunga, cmd.angsuranKe(), cmd.tenorBulan(), status
        );
        return komparadorRepository.findTrancheById(existing.id())
                .orElseThrow(() -> new DomainException("Gagal memuat ulang tranche."));
    }

    @Transactional
    public void voidPaymentJournal(Long journalId, String reason, String actor) {
        String safeReason = (reason == null || reason.isBlank()) ? "Koreksi pembayaran komparador" : reason.trim();
        accountingService.voidJournal(journalId, LocalDate.now(), safeReason, actor);
        komparadorRepository.reversePaymentsByJournalId(journalId);
    }

    public List<KomparadorLender> listLenders() {
        return komparadorRepository.findAllLenders();
    }

    public Optional<KomparadorLender> findLenderById(Long lenderId) {
        if (lenderId == null) {
            return Optional.empty();
        }
        return komparadorRepository.findLenderById(lenderId);
    }

    public List<KomparadorTranche> listTranches(String query, TrancheStatus statusFilter) {
        return komparadorRepository.findTranches(query, statusFilter);
    }

    public KomparadorSummary getSummary() {
        return komparadorRepository.computeSummary();
    }

    public PageResult<KomparadorPaymentItem> listPaymentsPage(int page, int pageSize) {
        return komparadorRepository.findPaymentsPage(page, pageSize);
    }

    public List<KomparadorPaymentItem> listPaymentsByTranche(Long trancheId) {
        return komparadorRepository.findPaymentsByTrancheId(trancheId);
    }

    public List<TrancheScheduleRow> buildRemainingSchedule(KomparadorTranche t, LocalDate referenceDate) {
        if (t == null || t.status() == TrancheStatus.LUNAS) {
            return List.of();
        }
        int rem = t.remainingInstallments();
        if (rem <= 0) {
            return List.of();
        }
        LocalDate baseDate = (t.tglMulai() != null && t.angsuranKe() == 0 && t.effectiveTenor() > 0)
                ? t.tglMulai()
                : (referenceDate == null ? LocalDate.now() : referenceDate);

        boolean trackSisa = t.hasTrackedPrincipal();
        long sisa = t.sisaPokok() == null ? 0L : t.sisaPokok().rupiah();
        long cicilan = t.cicilanPokokBulanan() == null ? 0L : t.cicilanPokokBulanan().rupiah();
        Money bunga = t.bungaBulanan() == null ? Money.ZERO : t.bungaBulanan();

        List<TrancheScheduleRow> rows = new ArrayList<>(rem);
        for (int i = 1; i <= rem; i++) {
            int angsKe = t.angsuranKe() + i;
            LocalDate estDate = baseDate.plusMonths(i);
            boolean isLast = (i == rem);
            long payPokok;
            if (trackSisa) {
                payPokok = isLast ? sisa : Math.min(cicilan, sisa);
                sisa = Math.max(0L, sisa - payPokok);
            } else {
                payPokok = cicilan;
            }
            Money pokokMoney = Money.of(payPokok);
            rows.add(new TrancheScheduleRow(
                    angsKe,
                    estDate,
                    pokokMoney,
                    bunga,
                    pokokMoney.plus(bunga),
                    trackSisa ? Money.of(sisa) : Money.ZERO,
                    isLast ? "Pelunasan Terakhir" : "Angsuran Rutin"
            ));
        }
        return rows;
    }

    private String normalizeCashAccount(String raw) {
        return AccountCode.BANK_BRI.code().equals(raw)
                ? AccountCode.BANK_BRI.code()
                : AccountCode.KAS_TUNAI.code();
    }

    public List<KomparadorTranche> listTranchesByMonth(int fiscalYear, int month) {
        return komparadorRepository.findTranchesByMonth(fiscalYear, month);
    }

    public record CreateLenderCmd(String nama, LenderType jenis, String catatan) {}

    public record ReceiveCapitalCmd(
            Long lenderId,
            String newLenderName,
            LenderType newLenderType,
            String customKodeTranche,
            Money pokokAwal,
            Money cicilanPokokBulanan,
            Money bungaBulanan,
            int tenorBulan,
            LocalDate tglTerima,
            String cashAccountCode,
            String catatan
    ) {}

    public record ReceiveCapitalResult(KomparadorTranche tranche, String voucherNo, Long journalId) {}

    public record TranchePayInput(Long trancheId, Money bayarPokok, Money bayarBunga, boolean markLunas) {}

    public record PayChecklistCmd(
            LocalDate payDate,
            String cashAccountCode,
            List<TranchePayInput> items
    ) {}

    public record PayChecklistResult(
            Long journalId,
            String voucherNo,
            int trancheCount,
            Money totalPokok,
            Money totalBunga,
            Money grandTotal
    ) {}

    public record UpdateTrancheCmd(
            Long trancheId,
            Money pokokAwal,
            Money sisaPokok,
            Money cicilanPokokBulanan,
            Money bungaBulanan,
            int angsuranKe,
            int tenorBulan,
            TrancheStatus status
    ) {}
}
