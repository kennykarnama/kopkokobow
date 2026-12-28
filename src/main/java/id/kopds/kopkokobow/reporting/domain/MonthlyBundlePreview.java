package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.util.List;

public record MonthlyBundlePreview(
        int fiscalYear,
        int month,
        Money totalPenerimaan,
        Money totalPengeluaran,
        int tabelarisMasukCount,
        int tabelarisKeluarCount,
        int daftarPeminjamCount,
        int komparadorAgreementCount,
        int attachmentCount,
        List<String> komparadorSummaries,
        List<MonthlyAttachmentItem> attachments
) {}
