package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import id.kopds.kopkokobow.reporting.application.MonthlyHandoverBundleService;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;

/**
 * Clean 2-click dialog triggered by the "Cetak Bulanan" button in Meja Kerja.
 */
public class BundelBulananDialog extends Dialog {

    public BundelBulananDialog(
            MonthlyHandoverBundleService bundleService,
            ReportingQueryService reportingService,
            PeriodGovernanceService governanceService,
            boolean canManageLock,
            String actor,
            int initialYear,
            int initialMonth
    ) {
        setHeaderTitle("Cetak Bundel Laporan Bulanan");
        setWidth("880px");
        setMaxWidth("96vw");
        add(new BundelBulananPanel(bundleService, reportingService, governanceService, canManageLock, actor, initialYear, initialMonth));
        getFooter().add(new Button("Tutup", e -> close()));
    }
}
