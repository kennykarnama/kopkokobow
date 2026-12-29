package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import id.kopds.kopkokobow.membership.domain.DuesMonthStatus;
import id.kopds.kopkokobow.shared.domain.MonthRangeFormatter;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * Interactive 12-month strip for selecting single-month or multi-month Rapel dues payments.
 */
public class RapelMonthStrip extends VerticalLayout {

    private final Div summaryStrip = new Div();
    private final Div grid = new Div();
    private final List<DuesMonthStatus> matrix = new ArrayList<>();
    private final Set<Integer> selectedMonths = new TreeSet<>();
    private final Consumer<List<Integer>> onSelectionChange;

    public RapelMonthStrip(Consumer<List<Integer>> onSelectionChange) {
        this.onSelectionChange = onSelectionChange;
        setPadding(false);
        setSpacing(true);
        setWidthFull();

        Button btn1 = presetBtn("+1 Bln", () -> selectNextUnpaid(1));
        Button btn3 = presetBtn("+3 Bln (Rapel)", () -> selectNextUnpaid(3));
        Button btn6 = presetBtn("+6 Bln", () -> selectNextUnpaid(6));
        Button btn12 = presetBtn("1 Tahun", () -> selectNextUnpaid(12));
        Button btnReset = new Button("Reset", e -> {
            selectedMonths.clear();
            renderPills();
            notifyChange();
        });
        btnReset.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        btnReset.getStyle().set("margin", "0");

        HorizontalLayout presets = new HorizontalLayout(btn1, btn3, btn6, btn12, btnReset);
        presets.setWidthFull();
        presets.getStyle().set("flex-wrap", "wrap").set("gap", "0.35rem");
        presets.setSpacing(false);

        summaryStrip.addClassName("kop-month-subtext");
        summaryStrip.getStyle().set("margin", "0");
        grid.addClassName("kop-month-grid");
        add(presets, summaryStrip, grid);
    }

    public void setMatrix(List<DuesMonthStatus> newMatrix) {
        this.matrix.clear();
        this.matrix.addAll(newMatrix);
        this.selectedMonths.clear();
        renderPills();
        notifyChange();
    }

    public List<Integer> getSelectedMonths() {
        return new ArrayList<>(selectedMonths);
    }

    public void selectNextUnpaid(int count) {
        selectedMonths.clear();
        int added = 0;
        for (DuesMonthStatus d : matrix) {
            if (!d.paid() && added < count) {
                selectedMonths.add(d.month());
                added++;
            }
        }
        renderPills();
        notifyChange();
    }

    private void renderPills() {
        updateSummaryStrip();
        grid.removeAll();
        for (DuesMonthStatus d : matrix) {
            Button pill = new Button();
            pill.addClassName("kop-month-pill");
            pill.getStyle().set("margin", "0");
            if (d.paid()) {
                pill.setText(d.shortLabel() + " ✓");
                pill.addClassName("paid");
                pill.setEnabled(false);
                StringBuilder tip = new StringBuilder("Sudah lunas");
                if (d.paidDate() != null) {
                    tip.append(" tgl ").append(MonthRangeFormatter.formatShortDate(d.paidDate().toString()));
                }
                if (d.wajibPaid() != null && d.wajibPaid().isPositive()) {
                    tip.append(" • Wajib ").append(d.wajibPaid().formatRupiah());
                }
                if (d.daukPaid() != null && d.daukPaid().isPositive()) {
                    tip.append(" + APJAK ").append(d.daukPaid().formatRupiah());
                }
                pill.getElement().setAttribute("title", tip.toString());
            } else if (selectedMonths.contains(d.month())) {
                pill.setText(d.shortLabel() + " •");
                pill.addClassName("selected");
                pill.addClickListener(e -> toggle(d.month()));
            } else {
                pill.setText(d.shortLabel());
                pill.addClickListener(e -> toggle(d.month()));
            }
            grid.add(pill);
        }
    }

    private void updateSummaryStrip() {
        summaryStrip.removeAll();
        if (matrix.isEmpty()) {
            return;
        }
        List<Integer> paid = new ArrayList<>();
        List<Integer> unpaid = new ArrayList<>();
        for (DuesMonthStatus d : matrix) {
            if (d.paid()) {
                paid.add(d.month());
            } else {
                unpaid.add(d.month());
            }
        }
        if (unpaid.isEmpty()) {
            Span ok = new Span("✓ Semua " + paid.size() + " bulan sudah lunas ("
                    + MonthRangeFormatter.formatMonths(paid, false) + ")");
            ok.addClassName("kop-month-subtext-paid");
            summaryStrip.add(ok);
            return;
        }
        if (!paid.isEmpty()) {
            Span ok = new Span("Sudah bayar: " + MonthRangeFormatter.formatMonths(paid, false)
                    + " (" + paid.size() + " bln)");
            ok.addClassName("kop-month-subtext-paid");
            summaryStrip.add(ok);
            summaryStrip.add(new Span("  •  "));
        }
        Span un = new Span("Belum bayar: " + MonthRangeFormatter.formatMonths(unpaid, false)
                + " (" + unpaid.size() + " bln)");
        un.addClassName("kop-month-subtext-unpaid");
        summaryStrip.add(un);
    }

    private void toggle(int month) {
        if (selectedMonths.contains(month)) {
            selectedMonths.remove(month);
        } else {
            selectedMonths.add(month);
        }
        renderPills();
        notifyChange();
    }

    private Button presetBtn(String label, Runnable action) {
        Button b = new Button(label, e -> action.run());
        b.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_CONTRAST);
        b.getStyle().set("margin", "0");
        return b;
    }

    private void notifyChange() {
        if (onSelectionChange != null) {
            onSelectionChange.accept(getSelectedMonths());
        }
    }
}
