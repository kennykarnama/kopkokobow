package id.kopds.kopkokobow.ui.dashboard;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.router.Route;
import id.kopds.kopkokobow.ui.anggota.AnggotaView;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.DashboardKpi;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberRow;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.shared.domain.PageResult;
import id.kopds.kopkokobow.ui.components.PaginationBar;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import id.kopds.kopkokobow.ui.pengaturan.PengaturanImportView;
import jakarta.annotation.security.PermitAll;

@Route(value = "ringkasan", layout = MainLayout.class)
@PageTitle("Ringkasan | Koperasi DHS")
@PermitAll
public class BerandaView extends VerticalLayout {

    private final transient DashboardSummaryQueryService summaryService;
    private final Grid<MemberRow> memberGrid = new Grid<>();

    public BerandaView(DashboardSummaryQueryService summaryService) {
        this.summaryService = summaryService;
        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        DashboardKpi kpi = summaryService.getKpi(2026);

        if (kpi.activeMembers() == 0) {
            Div banner = new Div();
            banner.addClassName("kop-banner-cta");
            Div text = new Div();
            H3 h = new H3("Database masih kosong — Siap Import Data Excel 2026");
            h.getStyle().set("margin", "0 0 0.25rem 0").set("color", "var(--kop-primary)");
            Paragraph p = new Paragraph("Buka menu Pengaturan & Import untuk memuat 214 anggota, saldo simpanan, pinjaman aktif, dan daftar Komparador dari 6 file Excel asli Anda.");
            p.getStyle().set("margin", "0").set("font-size", "0.85rem").set("color", "#1e40af");
            text.add(h, p);
            Button goBtn = new Button("Buka Import Excel", VaadinIcon.UPLOAD.create(),
                    e -> UI.getCurrent().navigate(PengaturanImportView.class));
            goBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            banner.add(text, goBtn);
            add(banner);
        }

        Div kpiGrid = new Div();
        kpiGrid.addClassName("kop-kpi-grid");
        kpiGrid.add(
                kpiCard("Anggota Aktif", String.valueOf(kpi.activeMembers()), "Terdaftar di Nominatif 2026"),
                kpiCard("Total Simpanan Anggota", kpi.totalSimpanan().formatRupiah(), "Pokok + Wajib + SWK + Sukarela + CRPJAK"),
                kpiCard("Total Piutang SP", kpi.totalPiutang().formatRupiah(), kpi.activeLoans() + " pinjaman aktif berjalan"),
                kpiCard("Kas Tunai & Bank BRI", kpi.totalKasBank().formatRupiah(),
                        "Kas: " + kpi.kasTunai().formatRupiah() + " • BRI: " + kpi.bankBri().formatRupiah()),
                balanceCard(kpi)
        );
        add(kpiGrid);

        // Quick Member Preview Card
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        HorizontalLayout header = new HorizontalLayout();
        header.setWidthFull();
        header.setAlignItems(Alignment.CENTER);
        H3 gridTitle = new H3("Daftar Anggota Koperasi");
        gridTitle.getStyle().set("margin", "0").set("font-size", "1rem");

        ComboBox<MemberSearchBy> searchBy = new ComboBox<>();
        searchBy.setItems(MemberSearchBy.values());
        searchBy.setItemLabelGenerator(MemberSearchBy::label);
        searchBy.setValue(MemberSearchBy.NAMA);
        searchBy.setWidth("145px");

        TextField search = new TextField();
        search.setPlaceholder("Ketik nama anggota...");
        search.setPrefixComponent(VaadinIcon.SEARCH.create());
        search.setClearButtonVisible(true);
        search.setWidth("280px");
        search.setValueChangeMode(ValueChangeMode.EAGER);
        search.setValueChangeTimeout(200);

        final PaginationBar[] barRef = new PaginationBar[1];
        java.util.function.BiConsumer<Integer, Integer> loadPage = (page, pageSize) -> {
            MemberSearchBy mode = searchBy.getValue() == null ? MemberSearchBy.NAMA : searchBy.getValue();
            PageResult<MemberRow> result = summaryService.searchMembersPage(search.getValue(), mode, page, pageSize);
            memberGrid.setItems(result.items());
            barRef[0].update(result);
        };
        PaginationBar pager = new PaginationBar(loadPage);
        barRef[0] = pager;

        searchBy.addValueChangeListener(e -> {
            MemberSearchBy mode = e.getValue() == null ? MemberSearchBy.NAMA : e.getValue();
            String placeholder = switch (mode) {
                case NO_URUT -> "Ketik No. Urut persis (mis. 1)...";
                case NO_ANGGOTA -> "Ketik No. Anggota persis (mis. 001)...";
                case NAMA -> "Ketik nama anggota...";
            };
            search.setPlaceholder(placeholder);
            pager.resetToFirstPage();
        });
        search.addValueChangeListener(e -> pager.resetToFirstPage());

        Button manageBtn = new Button("Kelola Anggota", VaadinIcon.USER_CARD.create(),
                e -> UI.getCurrent().navigate(AnggotaView.class));
        manageBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);

        HorizontalLayout searchControls = new HorizontalLayout(searchBy, search, manageBtn);
        searchControls.setAlignItems(Alignment.CENTER);
        searchControls.setSpacing(true);

        header.add(gridTitle, searchControls);
        header.expand(gridTitle);

        memberGrid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        memberGrid.setHeight("440px");
        memberGrid.addColumn(MemberRow::noUrut).setHeader("No. Urut").setWidth("90px").setFlexGrow(0);
        memberGrid.addColumn(r -> String.format("%03d", r.noAnggota())).setHeader("No. Agt").setWidth("95px").setFlexGrow(0);
        memberGrid.addColumn(MemberRow::nama).setHeader("Nama Anggota").setFlexGrow(1);
        memberGrid.addColumn(r -> r.totalSimpanan().formatRupiah()).setHeader("Total Simpanan")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("180px").setFlexGrow(0);
        memberGrid.addColumn(r -> r.sisaUtang().formatRupiah()).setHeader("Sisa Utang SP")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("180px").setFlexGrow(0);
        memberGrid.addComponentColumn(r -> {
            Span badge = new Span(r.status());
            badge.addClassName("AKTIF".equals(r.status()) ? "kop-badge-ok" : "kop-badge-warn");
            return badge;
        }).setHeader("Status").setWidth("110px").setFlexGrow(0);

        memberGrid.addItemClickListener(e -> {
            MemberRow row = e.getItem();
            if (row != null) {
                UI.getCurrent().navigate(AnggotaView.class,
                        QueryParameters.of("no", String.valueOf(row.noAnggota())));
            }
        });

        loadPage.accept(1, pager.getPageSize());

        card.add(header, memberGrid, pager);
        add(card);
    }

    private Div kpiCard(String label, String value, String sub) {
        Div c = new Div();
        c.addClassName("kop-card");
        Div l = new Div(label);
        l.addClassName("kop-kpi-label");
        Div v = new Div(value);
        v.addClassName("kop-kpi-value");
        Div s = new Div(sub);
        s.addClassName("kop-kpi-sub");
        c.add(l, v, s);
        return c;
    }

    private Div balanceCard(DashboardKpi kpi) {
        Div c = new Div();
        c.addClassName("kop-card");
        Div l = new Div("Status Neraca (Double-Entry)");
        l.addClassName("kop-kpi-label");
        Div v = new Div(kpi.neracaBalanced() ? "SEIMBANG" : "SELISIH");
        v.addClassName("kop-kpi-value");
        v.getStyle().set("color", kpi.neracaBalanced() ? "var(--kop-success)" : "var(--kop-danger)");
        Span badge = new Span("Selisih: " + kpi.neracaSelisih().formatRupiah());
        badge.addClassName(kpi.neracaBalanced() ? "kop-badge-ok" : "kop-badge-err");
        Div wrap = new Div(badge);
        wrap.getStyle().set("margin-top", "0.35rem");
        c.add(l, v, wrap);
        return c;
    }
}
