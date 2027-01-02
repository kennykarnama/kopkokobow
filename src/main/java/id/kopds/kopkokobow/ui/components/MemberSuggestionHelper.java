package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberStatus;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Shared server-side lazy autocomplete configuration for member search suggestions.
 * Shows rich 2-line rows so duplicate/similar member names are immediately distinguishable.
 */
public final class MemberSuggestionHelper {

    private MemberSuggestionHelper() {}

    public static String formatLabel(Member m) {
        if (m == null) return "";
        return "#" + m.noAnggota().formatted()
                + (m.noUrut() != null ? " (Urut " + m.noUrut() + ")" : "")
                + " — " + m.nama();
    }

    public static String placeholderFor(MemberSearchBy mode) {
        if (mode == null) return "Ketik nama anggota untuk melihat saran...";
        return switch (mode) {
            case NO_URUT -> "Ketik No. Urut persis (mis. 1)...";
            case NO_ANGGOTA -> "Ketik No. Anggota persis (mis. 001)...";
            case NAMA -> "Ketik nama anggota untuk melihat saran...";
        };
    }

    public static void configureMemberAutocomplete(
            ComboBox<Member> combo,
            Supplier<MemberSearchBy> modeSupplier,
            MembershipService membershipService
    ) {
        combo.setPlaceholder(placeholderFor(modeSupplier.get()));
        combo.setPrefixComponent(VaadinIcon.SEARCH.create());
        combo.setClearButtonVisible(true);
        combo.setAllowCustomValue(false);
        combo.setAutoOpen(true);
        combo.setPageSize(25);
        combo.setItemLabelGenerator(MemberSuggestionHelper::formatLabel);
        combo.setRenderer(new ComponentRenderer<>(MemberSuggestionHelper::buildSuggestionRow));

        combo.setItems(
                query -> {
                    String filter = query.getFilter().orElse("").trim();
                    MemberSearchBy mode = modeSupplier.get() == null ? MemberSearchBy.NAMA : modeSupplier.get();
                    int limit = Math.max(1, query.getLimit());
                    int offset = Math.max(0, query.getOffset());
                    int page = (offset / limit) + 1;
                    int drop = offset % limit;
                    List<Member> items = membershipService
                            .searchMembers(filter, mode, MemberStatus.AKTIF, page, limit)
                            .items();
                    return drop > 0 ? items.stream().skip(drop) : items.stream();
                },
                query -> {
                    String filter = query.getFilter().orElse("").trim();
                    MemberSearchBy mode = modeSupplier.get() == null ? MemberSearchBy.NAMA : modeSupplier.get();
                    return (int) membershipService
                            .searchMembers(filter, mode, MemberStatus.AKTIF, 1, 1)
                            .totalItems();
                }
        );
    }

    private static Div buildSuggestionRow(Member m) {
        Div row = new Div();
        row.getStyle()
                .set("display", "flex")
                .set("flex-direction", "column")
                .set("gap", "0.1rem")
                .set("padding", "0.15rem 0");

        Div top = new Div();
        top.getStyle()
                .set("display", "flex")
                .set("align-items", "center")
                .set("gap", "0.4rem")
                .set("flex-wrap", "wrap");

        Span num = new Span("#" + m.noAnggota().formatted()
                + (m.noUrut() != null ? " · Urut " + m.noUrut() : ""));
        num.getStyle()
                .set("font-size", "0.75rem")
                .set("font-weight", "700")
                .set("color", "var(--kop-primary)")
                .set("background", "var(--kop-primary-soft)")
                .set("padding", "0.08rem 0.42rem")
                .set("border-radius", "6px");

        Span name = new Span(m.nama());
        name.getStyle()
                .set("font-size", "0.86rem")
                .set("font-weight", "600")
                .set("color", "var(--kop-text)");

        top.add(num, name);

        List<String> metaParts = new ArrayList<>(3);
        if (m.tempatTinggal() != null && !m.tempatTinggal().isBlank()) {
            metaParts.add(m.tempatTinggal().trim());
        }
        if (m.noHp() != null && !m.noHp().isBlank()) {
            metaParts.add("HP " + m.noHp().trim());
        }
        if (m.activeLoanCount() > 0 && m.activeLoanPrincipal().isPositive()) {
            metaParts.add("Pinjaman aktif: " + m.activeLoanPrincipal().formatRupiah());
        } else {
            metaParts.add("Tidak ada pinjaman aktif");
        }

        Span meta = new Span(String.join(" • ", metaParts));
        meta.getStyle()
                .set("font-size", "0.74rem")
                .set("color", m.activeLoanCount() > 0 ? "#b45309" : "var(--kop-muted)");

        row.add(top, meta);
        return row;
    }
}
