package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.reporting.application.ExcelMigrationService;
import id.kopds.kopkokobow.reporting.domain.ExcelImportPreview;
import id.kopds.kopkokobow.reporting.domain.ExcelImportResult;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class ExcelMigrationServiceTest {

    private static final Path EXCEL_DIR = Path.of("/Users/kennykarnama/Documents/koperasi DS dev");

    @Autowired
    private ExcelMigrationService migrationService;

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private DashboardSummaryQueryService summaryService;

    @Test
    void previewAndImportReconcileExactlyWithReal2026ExcelWorkbooks() {
        ExcelImportPreview pv = migrationService.previewFromDirectory(EXCEL_DIR);
        assertEquals(214, pv.members().size(), "Harus mengimpor tepat 214 anggota dari Nominatif Simpanan TA 2026");
        assertEquals(21_400_000L, pv.sumPokok());
        assertEquals(514_435_000L, pv.sumWajib());
        assertEquals(121_705_000L, pv.sumSwk());
        assertEquals(370_838_000L, pv.sumSukarela());
        assertEquals(427_729_069L, pv.sumCrpjak());
        assertEquals(100, pv.carryoverLoans().size(), "Harus ada tepat 100 pinjaman carryover per 31 Des 2025");
        assertEquals(2_550_984_000L, pv.sumCarryoverSisaDes2025(), "Tidak boleh menduplikasi baris arsip 2025!");
        assertTrue(pv.komparadorTranches().size() > 0, "Harus mendeteksi tranche Komparador dari Tabelaris Kas Keluar 2026");

        ExcelImportResult res = migrationService.executeImport(EXCEL_DIR, Money.ZERO, Money.ZERO, "test-admin");
        assertEquals(214, res.memberCount());
        assertEquals(100, res.carryoverLoanCount());
        assertTrue(res.neracaBalanced(), "Neraca Saldo Awal harus SEIMBANG Rp 0!");
        assertEquals(Money.ZERO, res.neracaSelisih());

        AccountingService.NeracaSnapshot neraca = accountingService.getNeracaSnapshot(2026);
        assertTrue(neraca.isBalanced());
        assertEquals(Money.ZERO, neraca.selisih());

        // Verify exact match for No. Urut and No. Anggota, and substring match for Nama
        var byUrut1 = summaryService.searchMembers("1", MemberSearchBy.NO_URUT, 20);
        assertEquals(1, byUrut1.size(), "Pencarian No. Urut '1' harus exact match (1 hasil saja, bukan 10/11/100)");
        assertEquals(1, byUrut1.getFirst().noUrut());
        assertEquals(1, byUrut1.getFirst().noAnggota());
        assertEquals("I GEDE SUWECA", byUrut1.getFirst().nama());

        var byUrut01 = summaryService.searchMembers("01", MemberSearchBy.NO_URUT, 20);
        assertEquals(1, byUrut01.size());
        assertEquals(1, byUrut01.getFirst().noUrut());

        var byAgt001 = summaryService.searchMembers("001", MemberSearchBy.NO_ANGGOTA, 20);
        assertEquals(1, byAgt001.size());
        assertEquals(1, byAgt001.getFirst().noAnggota());

        var byNama = summaryService.searchMembers("suweca", MemberSearchBy.NAMA, 20);
        assertTrue(byNama.stream().anyMatch(m -> m.noAnggota() == 1));

        // Verify server-side pagination across all 214 members
        var page1 = summaryService.searchMembersPage("", MemberSearchBy.NAMA, 1, 20);
        assertEquals(20, page1.items().size());
        assertEquals(214L, page1.totalItems());
        assertEquals(11, page1.totalPages());
        assertEquals(1, page1.items().getFirst().noUrut());

        var page11 = summaryService.searchMembersPage("", MemberSearchBy.NAMA, 11, 20);
        assertEquals(14, page11.items().size());
        assertEquals(214, page11.items().getLast().noUrut());

        var exactPage = summaryService.searchMembersPage("1", MemberSearchBy.NO_URUT, 1, 20);
        assertEquals(1L, exactPage.totalItems());
        assertEquals(1, exactPage.totalPages());
    }
}
