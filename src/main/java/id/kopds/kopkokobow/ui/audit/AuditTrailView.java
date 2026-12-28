package id.kopds.kopkokobow.ui.audit;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.accounting.application.PeriodLockGuard.LockState;
import id.kopds.kopkokobow.accounting.domain.AuditLogEntry;
import id.kopds.kopkokobow.accounting.domain.DeletedAttachmentAuditRow;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.PeriodLockStatus;
import id.kopds.kopkokobow.reporting.domain.PeriodSnapshotSummary;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import jakarta.annotation.security.PermitAll;

import java.util.ArrayList;
import java.util.List;

@Route(value = "audit-trail", layout = MainLayout.class)
@PageTitle("Audit Trail | Koperasi DHS")
@PermitAll
public class AuditTrailView extends VerticalLayout {

    private static final String PDF_MIME = "application/pdf";
    private static final String[] MONTH_NAMES = {
            "Semua Bulan", "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final String[] MONTH_SHORT = {
            "", "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
            "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
    };

    private final transient AuditLogService auditLogService;
    private final transient PeriodGovernanceService governanceService;
    private final transient ReportingQueryService reportingService;
    private final transient PdfReportWriter pdfWriter;

    private final ComboBox<Integer> yearCombo = new ComboBox<>("Tahun Buku");
    private final ComboBox<String> monthCombo = new ComboBox<>("Bulan");
    private final ComboBox<String> actionCombo = new ComboBox<>("Jenis Aksi");
    private final ComboBox<String> actorCombo = new ComboBox<>("Persona");
    private final TextField searchField = new TextField("Cari");

    private final Div kpiStrip = new Div();
    private final Div lockStripCard = new Div();
    private final Div lockGrid = new Div();

    private final Button pillLogs = new Button("Log Audit Aktivitas", VaadinIcon.LIST_UL.create());
    private final Button pillSnaps = new Button("Riwayat Kunci & Snapshot", VaadinIcon.LOCK.create());
    private final Button pillDeleted = new Button("Lampiran Dihapus (Soft-Delete)", VaadinIcon.TRASH.create());
    private String activeTab = "LOGS";

    private final Grid<AuditLogEntry> logGrid = new Grid<>();
    private final Grid<PeriodSnapshotSummary> snapGrid = new Grid<>();
    private final Grid<DeletedAttachmentAuditRow> deletedGrid = new Grid<>();
    private final Div emptyHint = new Div();

    private List<AuditLogEntry> currentLogs = List.of();
    private List<PeriodSnapshotSummary> currentSnaps = List.of();
    private List<DeletedAttachmentAuditRow> currentDeleted = List.of();

    public AuditTrailView(
            AuditLogService auditLogService,
            PeriodGovernanceService governanceService,
            ReportingQueryService reportingService,
            PdfReportWriter pdfWriter
    ) {
        this.auditLogService = auditLogService;
        this.governanceService = governanceService;
        this.reportingService = reportingService;
        this.pdfWriter = pdfWriter;

        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        kpiStrip.addClassName("kop-kpi-grid");
        kpiStrip.setWidthFull();

        lockStripCard.addClassName("kop-card");
        lockStripCard.setWidthFull();
        Span lsTitle = new Span("Status Kunci Laporan Bulanan (Klik bulan untuk filter)");
        lsTitle.getStyle().set("font-weight", "700").set("font-size", "0.9rem").set("display", "block").set("margin-bottom", "0.55rem");
        lockGrid.addClassName("kop-month-grid");
        lockStripCard.add(lsTitle, lockGrid);

        configureFilters();
        configureGrids();

        add(buildFilterBar(), kpiStrip, lockStripCard, buildDataCard());
        refresh();
    }

    private void configureFilters() {
        List<Integer> years = reportingService.listFiscalYears();
        yearCombo.setItems(years);
        yearCombo.setValue(years.contains(2026) ? 2026 : years.getFirst());
        yearCombo.setWidth("125px");
        yearCombo.addValueChangeListener(e -> refresh());

        monthCombo.setItems(MONTH_NAMES);
        monthCombo.setValue("Semua Bulan");
        monthCombo.setWidth("155px");
        monthCombo.addValueChangeListener(e -> refresh());

        actionCombo.setItems(
                "SEMUA",
                "PERIOD_LOCKED",
                "PERIOD_UNLOCKED_FOR_REVISION",
                "PERIOD_REVISED",
                "JOURNAL_POSTED_IN_REVISION",
                "JOURNAL_VOIDED",
                "JOURNAL_VOIDED_IN_REVISION",
                "ATTACHMENT_DELETED"
        );
        actionCombo.setItemLabelGenerator(a -> "SEMUA".equals(a) ? "Semua Aksi" : AuditLogService.friendlyAction(a));
        actionCombo.setValue("SEMUA");
        actionCombo.setWidth("225px");
        actionCombo.addValueChangeListener(e -> refresh());

        actorCombo.setItems(buildActorOptions());
        actorCombo.setItemLabelGenerator(a -> "SEMUA".equals(a) ? "Semua Persona" : a);
        actorCombo.setValue("SEMUA");
        actorCombo.setWidth("150px");
        actorCombo.addValueChangeListener(e -> refresh());

        searchField.setPlaceholder("Cari periode, ref, keterangan...");
        searchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        searchField.setClearButtonVisible(true);
        searchField.setWidth("250px");
        searchField.setValueChangeMode(ValueChangeMode.EAGER);
        searchField.setValueChangeTimeout(250);
        searchField.addValueChangeListener(e -> refresh());
    }

    private List<String> buildActorOptions() {
        List<String> actors = new ArrayList<>();
        actors.add("SEMUA");
        actors.addAll(auditLogService.listDistinctActors());
        return actors;
    }

    private Div buildFilterBar() {
        Div bar = new Div();
        bar.addClassName("kop-card");
        bar.setWidthFull();
        bar.getStyle().set("padding", "0.9rem 1.15rem");

        Button refreshBtn = new Button("Muat Ulang", VaadinIcon.REFRESH.create(), e -> {
            String prevActor = actorCombo.getValue();
            List<String> updatedActors = buildActorOptions();
            actorCombo.setItems(updatedActors);
            actorCombo.setValue(updatedActors.contains(prevActor) ? prevActor : "SEMUA");
            refresh();
        });
        refreshBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        refreshBtn.getStyle().set("margin", "0");

        DownloadHandler pdfHandler = event -> {
            byte[] bytes = pdfWriter.exportAuditTrail(selectedYear(), buildFilterDesc(), currentSnaps, currentLogs);
            event.attachment("audit-trail-" + selectedYear() + ".pdf");
            event.setContentType(PDF_MIME);
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Button pdfBtn = new Button("Export PDF", VaadinIcon.FILE_TEXT_O.create());
        pdfBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        pdfBtn.getStyle().set("margin", "0");
        Anchor pdfAnchor = new Anchor(pdfHandler, "");
        pdfAnchor.getElement().setAttribute("download", true);
        pdfAnchor.add(pdfBtn);

        Div spacer = new Div();
        HorizontalLayout row1 = new HorizontalLayout(yearCombo, monthCombo, actionCombo, actorCombo, searchField, spacer, refreshBtn, pdfAnchor);
        row1.setWidthFull();
        row1.setSpacing(true);
        row1.setAlignItems(Alignment.END);
        row1.expand(spacer);
        row1.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");
        bar.add(row1);
        return bar;
    }

    private Div buildDataCard() {
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        pillLogs.addClickListener(e -> switchTab("LOGS"));
        pillSnaps.addClickListener(e -> switchTab("SNAPS"));
        pillDeleted.addClickListener(e -> switchTab("DELETED"));

        HorizontalLayout pillBar = new HorizontalLayout(pillLogs, pillSnaps, pillDeleted);
        pillBar.addClassName("kop-pill-bar");
        pillBar.setSpacing(false);

        emptyHint.getStyle().set("font-size", "0.82rem").set("color", "var(--kop-muted)").set("padding", "0.6rem 0");

        card.add(pillBar, emptyHint, logGrid, snapGrid, deletedGrid);
        updateTabStyles();
        return card;
    }

    private void switchTab(String tab) {
        this.activeTab = tab;
        updateTabStyles();
        updateGridVisibility();
    }

    private void updateTabStyles() {
        stylePill(pillLogs, "LOGS".equals(activeTab));
        stylePill(pillSnaps, "SNAPS".equals(activeTab));
        stylePill(pillDeleted, "DELETED".equals(activeTab));
    }

    private void stylePill(Button btn, boolean active) {
        btn.removeThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_TERTIARY);
        btn.addThemeVariants(ButtonVariant.LUMO_SMALL, active ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_TERTIARY);
        btn.getStyle().set("margin", "0");
    }

    private void configureGrids() {
        // 1. Audit Logs Grid
        logGrid.setWidthFull();
        logGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        logGrid.setHeight("440px");
        logGrid.addColumn(AuditLogEntry::createdAt).setHeader("Waktu").setWidth("150px").setFlexGrow(0);
        logGrid.addColumn(AuditLogEntry::actor).setHeader("Persona").setWidth("110px").setFlexGrow(0);
        logGrid.addComponentColumn(e -> {
            Span b = new Span(AuditLogService.friendlyAction(e.action()));
            String cls = switch (e.action()) {
                case "PERIOD_LOCKED", "PERIOD_REVISED" -> "kop-badge-ok";
                case "PERIOD_UNLOCKED_FOR_REVISION", "JOURNAL_POSTED_IN_REVISION" -> "kop-badge-warn";
                case "JOURNAL_VOIDED", "JOURNAL_VOIDED_IN_REVISION", "ATTACHMENT_DELETED" -> "kop-badge-err";
                default -> "kop-badge-muted";
            };
            b.addClassName(cls);
            return b;
        }).setHeader("Aksi").setWidth("205px").setFlexGrow(0);
        logGrid.addColumn(AuditLogEntry::entityId).setHeader("Periode / Ref").setWidth("115px").setFlexGrow(0);
        logGrid.addColumn(AuditLogEntry::details).setHeader("Keterangan").setFlexGrow(1);
        logGrid.addItemClickListener(ev -> openLogDetailDialog(ev.getItem()));

        // 2. Period Snapshots Grid
        snapGrid.setWidthFull();
        snapGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        snapGrid.setHeight("440px");
        snapGrid.addColumn(s -> s.periodMonth() >= 1 && s.periodMonth() <= 12 ? MONTH_NAMES[s.periodMonth()] : String.valueOf(s.periodMonth()))
                .setHeader("Bulan").setWidth("105px").setFlexGrow(0);
        snapGrid.addColumn(PeriodSnapshotSummary::versionLabel).setHeader("Versi").setWidth("68px").setFlexGrow(0);
        snapGrid.addColumn(s -> s.totalPenerimaan().formatRupiah()).setHeader("Penerimaan").setTextAlign(ColumnTextAlign.END).setWidth("135px").setFlexGrow(0);
        snapGrid.addColumn(s -> s.totalPengeluaran().formatRupiah()).setHeader("Pengeluaran").setTextAlign(ColumnTextAlign.END).setWidth("135px").setFlexGrow(0);
        snapGrid.addColumn(s -> s.version() == 1 ? "-" : "Masuk " + PeriodGovernanceService.formatSigned(s.deltaPenerimaan().rupiah())
                + " | Keluar " + PeriodGovernanceService.formatSigned(s.deltaPengeluaran().rupiah()))
                .setHeader("Delta vs Sebelumnya").setWidth("215px").setFlexGrow(0);
        snapGrid.addColumn(PeriodSnapshotSummary::revisionReason).setHeader("Alasan / Catatan").setFlexGrow(1);
        snapGrid.addComponentColumn(s -> {
            String full = s.checksumSha256() == null ? "" : s.checksumSha256();
            String shortHash = full.length() > 12 ? full.substring(0, 12) + "…" : full;
            Span sp = new Span(shortHash);
            sp.getStyle().set("font-family", "ui-monospace, monospace").set("font-size", "0.75rem").set("color", "var(--kop-muted)");
            sp.getElement().setAttribute("title", "SHA-256: " + full);
            return sp;
        }).setHeader("Checksum").setWidth("120px").setFlexGrow(0);
        snapGrid.addColumn(PeriodSnapshotSummary::createdBy).setHeader("Oleh").setWidth("95px").setFlexGrow(0);
        snapGrid.addColumn(PeriodSnapshotSummary::createdAt).setHeader("Waktu").setWidth("145px").setFlexGrow(0);

        // 3. Soft-deleted Attachments Grid
        deletedGrid.setWidthFull();
        deletedGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        deletedGrid.setHeight("440px");
        deletedGrid.addColumn(DeletedAttachmentAuditRow::deletedAt).setHeader("Waktu Hapus").setWidth("150px").setFlexGrow(0);
        deletedGrid.addColumn(DeletedAttachmentAuditRow::deletedBy).setHeader("Dihapus Oleh").setWidth("115px").setFlexGrow(0);
        deletedGrid.addColumn(r -> r.voucherNo() == null ? "-" : r.voucherNo()).setHeader("No. Bukti").setWidth("160px").setFlexGrow(0);
        deletedGrid.addColumn(DeletedAttachmentAuditRow::fileName).setHeader("Nama File").setWidth("200px").setFlexGrow(0);
        deletedGrid.addColumn(r -> r.deleteReason() == null || r.deleteReason().isBlank() ? "-" : r.deleteReason())
                .setHeader("Alasan Penghapusan").setFlexGrow(1);
        deletedGrid.addColumn(r -> r.uploadedBy() + (r.uploadedAt() == null ? "" : " (" + r.uploadedAt() + ")"))
                .setHeader("Diunggah Awal").setWidth("215px").setFlexGrow(0);
    }

    private void refresh() {
        int fy = selectedYear();
        Integer month = selectedMonth();

        List<PeriodLockStatus> locks = governanceService.listLocksForYear(fy);
        renderLockStrip(locks, month);

        List<PeriodSnapshotSummary> allSnaps = governanceService.listAllSnapshots(fy);
        this.currentSnaps = month == null
                ? allSnaps
                : allSnaps.stream().filter(s -> s.periodMonth() == month).toList();

        this.currentLogs = auditLogService.searchLogs(
                fy, month, actionCombo.getValue(), actorCombo.getValue(), searchField.getValue(), 300
        );

        this.currentDeleted = auditLogService.listDeletedAttachments(fy);

        logGrid.setItems(currentLogs);
        snapGrid.setItems(currentSnaps);
        deletedGrid.setItems(currentDeleted);

        renderKpis(locks, allSnaps);
        updateGridVisibility();
    }

    private void renderKpis(List<PeriodLockStatus> locks, List<PeriodSnapshotSummary> allSnaps) {
        long lockedCount = locks.stream().filter(l -> l.status() == LockState.LOCKED).count();
        long revisingCount = locks.stream().filter(l -> l.status() == LockState.REVISING).count();
        long revisionSnaps = allSnaps.stream().filter(s -> s.version() > 1).count();

        kpiStrip.removeAll();
        kpiStrip.add(
                kpiCard("Periode Terkunci", lockedCount + " / 12 bln",
                        revisingCount > 0 ? revisingCount + " bulan sedang revisi" : "Semua periode terkunci aman"),
                kpiCard("Snapshot Laporan", allSnaps.size() + " versi",
                        revisionSnaps + " revisi (v2+) tersimpan"),
                kpiCard("Log Audit", currentLogs.size() + " kejadian",
                        "Sesuai filter aktif"),
                kpiCard("Lampiran Dihapus (Soft)", currentDeleted.size() + " file",
                        "Tetap tersimpan untuk audit")
        );
    }

    private Div kpiCard(String label, String value, String sub) {
        Div c = new Div();
        c.addClassName("kop-card");
        c.getStyle().set("padding", "0.95rem 1.15rem");
        Div l = new Div(label);
        l.addClassName("kop-kpi-label");
        Div v = new Div(value);
        v.addClassName("kop-kpi-value");
        Div s = new Div(sub);
        s.addClassName("kop-kpi-sub");
        c.add(l, v, s);
        return c;
    }

    private void renderLockStrip(List<PeriodLockStatus> locks, Integer selectedMonth) {
        lockGrid.removeAll();
        for (PeriodLockStatus st : locks) {
            int m = st.periodMonth();
            String badgeText = switch (st.status()) {
                case LOCKED -> MONTH_SHORT[m] + " • v" + st.currentVersion();
                case REVISING -> MONTH_SHORT[m] + " • Revisi";
                case OPEN -> MONTH_SHORT[m];
            };
            Button pill = new Button(badgeText);
            pill.addClassName("kop-month-pill");
            pill.getStyle().set("margin", "0");
            if (st.status() == LockState.LOCKED) {
                pill.setIcon(VaadinIcon.LOCK.create());
                pill.addClassName("paid");
            } else if (st.status() == LockState.REVISING) {
                pill.setIcon(VaadinIcon.UNLOCK.create());
                pill.getStyle().set("background", "#fffbeb").set("border-color", "#fcd34d").set("color", "#92400e");
            }
            if (selectedMonth != null && selectedMonth == m) {
                pill.getStyle().set("outline", "2px solid var(--kop-primary)").set("outline-offset", "1px");
            }
            String tip = MONTH_NAMES[m] + " " + st.fiscalYear() + ": " + switch (st.status()) {
                case LOCKED -> "Terkunci (v" + st.currentVersion() + ")" + (st.updatedBy() != null ? " oleh " + st.updatedBy() : "");
                case REVISING -> "Sedang dibuka untuk revisi" + (st.lastReason() != null ? " — " + st.lastReason() : "");
                case OPEN -> "Terbuka (belum dikunci)";
            };
            pill.getElement().setAttribute("title", tip);
            pill.addClickListener(e -> {
                if (selectedMonth != null && selectedMonth == m) {
                    monthCombo.setValue("Semua Bulan");
                } else {
                    monthCombo.setValue(MONTH_NAMES[m]);
                }
            });
            lockGrid.add(pill);
        }
    }

    private void updateGridVisibility() {
        boolean showLogs = "LOGS".equals(activeTab);
        boolean showSnaps = "SNAPS".equals(activeTab);
        boolean showDel = "DELETED".equals(activeTab);
        logGrid.setVisible(showLogs);
        snapGrid.setVisible(showSnaps);
        deletedGrid.setVisible(showDel);

        if (showLogs && currentLogs.isEmpty()) {
            emptyHint.setText("Belum ada log audit yang cocok dengan filter.");
            emptyHint.setVisible(true);
        } else if (showSnaps && currentSnaps.isEmpty()) {
            emptyHint.setText("Belum ada bulan yang dikunci untuk filter ini. Gunakan 'Cetak Bulanan' → 'Kunci & Simpan v1'.");
            emptyHint.setVisible(true);
        } else if (showDel && currentDeleted.isEmpty()) {
            emptyHint.setText("Tidak ada lampiran bukti yang dihapus (soft-delete) pada tahun buku ini.");
            emptyHint.setVisible(true);
        } else {
            emptyHint.setVisible(false);
        }
    }

    private void openLogDetailDialog(AuditLogEntry entry) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Detail Kejadian Audit #" + entry.id());
        d.setWidth("520px");
        d.setMaxWidth("96vw");

        VerticalLayout body = new VerticalLayout(
                detailRow("Waktu", entry.createdAt()),
                detailRow("Persona", entry.actor()),
                detailRow("Aksi", AuditLogService.friendlyAction(entry.action()) + " (" + entry.action() + ")"),
                detailRow("Entitas / Ref", (entry.entityType() == null ? "-" : entry.entityType()) + " / " + (entry.entityId() == null ? "-" : entry.entityId())),
                detailRow("Keterangan Lengkap", entry.details())
        );
        body.setPadding(false);
        body.setSpacing(false);
        body.getStyle().set("gap", "0.45rem");
        d.add(body);
        d.getFooter().add(new Button("Tutup", e -> d.close()));
        d.open();
    }

    private Div detailRow(String label, String value) {
        Div wrap = new Div();
        wrap.getStyle().set("font-size", "0.84rem");
        Span l = new Span(label + ": ");
        l.getStyle().set("font-weight", "700").set("color", "var(--kop-muted)");
        Paragraph v = new Paragraph(value == null || value.isBlank() ? "-" : value);
        v.getStyle().set("margin", "0.1rem 0 0 0").set("white-space", "pre-wrap").set("word-break", "break-word");
        wrap.add(l, v);
        return wrap;
    }

    private int selectedYear() {
        return yearCombo.getValue() == null ? 2026 : yearCombo.getValue();
    }

    private Integer selectedMonth() {
        String val = monthCombo.getValue();
        if (val == null || "Semua Bulan".equals(val)) return null;
        for (int i = 1; i < MONTH_NAMES.length; i++) {
            if (MONTH_NAMES[i].equals(val)) return i;
        }
        return null;
    }

    private String buildFilterDesc() {
        List<String> parts = new ArrayList<>();
        parts.add("Bulan: " + (monthCombo.getValue() == null ? "Semua Bulan" : monthCombo.getValue()));
        String act = actionCombo.getValue();
        if (act != null && !"SEMUA".equals(act)) parts.add("Aksi: " + AuditLogService.friendlyAction(act));
        String actor = actorCombo.getValue();
        if (actor != null && !"SEMUA".equals(actor)) parts.add("Persona: " + actor);
        String q = searchField.getValue();
        if (q != null && !q.isBlank()) parts.add("Cari: \"" + q.trim() + "\"");
        return String.join("  •  ", parts);
    }
}
