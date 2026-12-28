package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import id.kopds.kopkokobow.shared.domain.PageResult;

import java.util.function.BiConsumer;

/**
 * Reusable desktop pagination bar with page size selector and First/Prev/Next/Last buttons.
 */
public class PaginationBar extends HorizontalLayout {

    private int currentPage = 1;
    private int pageSize = 20;
    private int totalPages = 1;

    private final Span infoLabel = new Span("Tidak ada data");
    private final Span pageIndicator = new Span("Hal 1 / 1");
    private final ComboBox<Integer> sizeSelect = new ComboBox<>();
    private final Button firstBtn = new Button("«");
    private final Button prevBtn = new Button("‹");
    private final Button nextBtn = new Button("›");
    private final Button lastBtn = new Button("»");

    private final BiConsumer<Integer, Integer> onPageChange;

    public PaginationBar(BiConsumer<Integer, Integer> onPageChange) {
        this.onPageChange = onPageChange;

        setWidthFull();
        setAlignItems(FlexComponent.Alignment.CENTER);
        setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        getStyle()
                .set("padding", "0.65rem 0.25rem 0.1rem")
                .set("border-top", "1px solid var(--kop-border)")
                .set("margin-top", "0.5rem");

        infoLabel.getStyle()
                .set("font-size", "0.82rem")
                .set("color", "var(--kop-muted)")
                .set("font-variant-numeric", "tabular-nums");

        Span sizeLabel = new Span("Per halaman:");
        sizeLabel.getStyle().set("font-size", "0.8rem").set("color", "var(--kop-muted)");

        sizeSelect.setItems(20, 50, 100);
        sizeSelect.setValue(20);
        sizeSelect.setWidth("88px");
        sizeSelect.addValueChangeListener(e -> {
            if (!e.isFromClient()) return;
            Integer selected = e.getValue();
            if (selected != null && selected > 0) {
                this.pageSize = selected;
                this.currentPage = 1;
                fireChange();
            }
        });

        for (Button btn : new Button[]{firstBtn, prevBtn, nextBtn, lastBtn}) {
            btn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            btn.getStyle().set("min-width", "32px").set("font-weight", "700");
        }
        firstBtn.getElement().setAttribute("title", "Halaman pertama");
        prevBtn.getElement().setAttribute("title", "Sebelumnya");
        nextBtn.getElement().setAttribute("title", "Berikutnya");
        lastBtn.getElement().setAttribute("title", "Halaman terakhir");

        firstBtn.addClickListener(e -> goToPage(1));
        prevBtn.addClickListener(e -> goToPage(currentPage - 1));
        nextBtn.addClickListener(e -> goToPage(currentPage + 1));
        lastBtn.addClickListener(e -> goToPage(totalPages));

        pageIndicator.getStyle()
                .set("font-size", "0.82rem")
                .set("font-weight", "600")
                .set("color", "var(--kop-text)")
                .set("padding", "0 0.4rem")
                .set("font-variant-numeric", "tabular-nums");

        HorizontalLayout controls = new HorizontalLayout(
                sizeLabel, sizeSelect, firstBtn, prevBtn, pageIndicator, nextBtn, lastBtn
        );
        controls.setAlignItems(FlexComponent.Alignment.CENTER);
        controls.setSpacing(false);
        controls.getStyle().set("gap", "0.35rem");

        add(infoLabel, controls);
        refreshButtonState();
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int size) {
        if (size > 0) {
            this.pageSize = size;
            this.currentPage = 1;
            sizeSelect.setValue(size);
        }
    }

    public void update(PageResult<?> result) {
        this.currentPage = result.page();
        this.pageSize = result.pageSize();
        this.totalPages = result.totalPages();
        if (result.totalItems() == 0L) {
            infoLabel.setText("Tidak ada data");
        } else {
            infoLabel.setText(String.format("Menampilkan %d–%d dari %d data",
                    result.fromIndex(), result.toIndex(), result.totalItems()));
        }
        pageIndicator.setText("Hal " + currentPage + " / " + totalPages);
        refreshButtonState();
    }

    public void update(long totalItems) {
        this.totalPages = totalItems == 0L ? 1 : (int) Math.ceil((double) totalItems / pageSize);
        if (currentPage > totalPages) currentPage = totalPages;
        if (currentPage < 1) currentPage = 1;
        if (totalItems == 0L) {
            infoLabel.setText("Tidak ada data");
        } else {
            long from = (long) (currentPage - 1) * pageSize + 1L;
            long to = Math.min(totalItems, (long) currentPage * pageSize);
            infoLabel.setText(String.format("Menampilkan %d–%d dari %d data", from, to, totalItems));
        }
        pageIndicator.setText("Hal " + currentPage + " / " + totalPages);
        refreshButtonState();
    }

    public void resetToFirstPage() {
        this.currentPage = 1;
        fireChange();
    }

    private void goToPage(int target) {
        int clamped = Math.max(1, Math.min(totalPages, target));
        if (clamped == this.currentPage) return;
        this.currentPage = clamped;
        fireChange();
    }

    private void fireChange() {
        onPageChange.accept(currentPage, pageSize);
    }

    private void refreshButtonState() {
        firstBtn.setEnabled(currentPage > 1);
        prevBtn.setEnabled(currentPage > 1);
        nextBtn.setEnabled(currentPage < totalPages);
        lastBtn.setEnabled(currentPage < totalPages);
    }
}
