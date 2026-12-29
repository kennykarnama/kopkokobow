package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Hr;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import id.kopds.kopkokobow.membership.domain.DuesMonthStatus;
import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.List;

/**
 * Sticky printable BKM (Bukti Kas Masuk) live receipt preview card.
 */
public class LiveReceiptCard extends Div {

    private final Span voucherSpan = new Span("BKM (Draft)");
    private final Span memberSpan = new Span("-");
    private final Span dateSpan = new Span("-");
    private final Span methodSpan = new Span("Kas Tunai");
    private final Div linesArea = new Div();
    private final Span totalValue = new Span("Rp 0");

    public LiveReceiptCard() {
        setId("kop-printable-receipt");
        addClassName("kop-receipt-card");
        setWidthFull();

        Div hdr = new Div();
        hdr.getStyle().set("text-align", "center").set("margin-bottom", "0.65rem");
        Image logo = new Image("images/koperasi-dhs-logo.png", "Logo Koperasi Dana Hidup Sejahtera");
        logo.getStyle()
                .set("width", "48px")
                .set("height", "48px")
                .set("object-fit", "contain")
                .set("display", "block")
                .set("margin", "0 auto 0.35rem auto");
        H3 title = new H3("KOPERASI DANA HIDUP SEJAHTERA");
        title.getStyle().set("margin", "0").set("font-size", "0.95rem").set("letter-spacing", "0.02em");
        Div sub = new Div("Bukti Penerimaan Kas (BKM)");
        sub.getStyle().set("font-size", "0.78rem").set("color", "var(--kop-muted)");
        hdr.add(logo, title, sub);

        voucherSpan.getStyle().set("font-size", "0.76rem").set("font-weight", "700").set("color", "var(--kop-primary)");

        add(
                hdr,
                metaLine("No. Bukti", voucherSpan),
                metaLine("Anggota", memberSpan),
                metaLine("Tanggal", dateSpan),
                metaLine("Diterima Via", methodSpan),
                new Hr(),
                linesArea,
                new Hr(),
                totalRow()
        );
    }

    public void updateReceipt(
            String voucherNo,
            String memberLabel,
            LocalDate payDate,
            String methodLabel,
            List<Integer> selectedMonths,
            Money totalWajib,
            Money totalDauk,
            Money sukarela,
            List<ReceiptLoanLine> loanLines,
            Money grandTotal
    ) {
        voucherSpan.setText(voucherNo == null || voucherNo.isBlank() ? "Otomatis saat disimpan" : voucherNo);
        memberSpan.setText(memberLabel == null || memberLabel.isBlank() ? "-" : memberLabel);
        dateSpan.setText(payDate == null ? "-" : payDate.toString());
        methodSpan.setText(methodLabel);

        linesArea.removeAll();
        boolean anyLine = false;

        if (selectedMonths != null && !selectedMonths.isEmpty()) {
            String monthText = selectedMonths.stream()
                    .sorted()
                    .map(m -> DuesMonthStatus.unpaid(m).shortLabel())
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("");
            if (totalWajib.isPositive()) {
                linesArea.add(itemRow("Simpanan Wajib (" + selectedMonths.size() + " bln: " + monthText + ")", totalWajib));
                anyLine = true;
            }
            if (totalDauk.isPositive()) {
                linesArea.add(itemRow("APJAK / DAUK (" + selectedMonths.size() + " bln)", totalDauk));
                anyLine = true;
            }
        }
        if (sukarela != null && sukarela.isPositive()) {
            linesArea.add(itemRow("Simpanan Sukarela", sukarela));
            anyLine = true;
        }
        if (loanLines != null) {
            for (ReceiptLoanLine ll : loanLines) {
                if (ll.pokok().isPositive()) {
                    linesArea.add(itemRow("Pokok " + ll.noPk(), ll.pokok()));
                    anyLine = true;
                }
                if (ll.bunga().isPositive()) {
                    linesArea.add(itemRow("Bunga " + ll.noPk(), ll.bunga()));
                    anyLine = true;
                }
            }
        }
        if (!anyLine) {
            Div empty = new Div("Belum ada item pembayaran dipilih.");
            empty.getStyle().set("font-size", "0.8rem").set("color", "var(--kop-muted)").set("padding", "0.5rem 0").set("text-align", "center");
            linesArea.add(empty);
        }

        totalValue.setText(grandTotal == null ? "Rp 0" : grandTotal.formatRupiah());
    }

    private Div metaLine(String label, Span valueSpan) {
        Div row = new Div();
        row.getStyle().set("display", "flex").set("justify-content", "space-between").set("gap", "0.5rem")
                .set("font-size", "0.79rem").set("padding", "0.14rem 0");
        Span l = new Span(label);
        l.getStyle().set("color", "var(--kop-muted)");
        valueSpan.getStyle().set("font-weight", "600").set("text-align", "right");
        row.add(l, valueSpan);
        return row;
    }

    private Div itemRow(String label, Money amount) {
        Div row = new Div();
        row.getStyle().set("display", "flex").set("justify-content", "space-between").set("gap", "0.75rem")
                .set("font-size", "0.82rem").set("padding", "0.28rem 0");
        Span amt = new Span(amount.formatRupiah());
        amt.getStyle().set("font-weight", "600").set("font-variant-numeric", "tabular-nums").set("white-space", "nowrap");
        row.add(new Span(label), amt);
        return row;
    }

    private Div totalRow() {
        Div row = new Div();
        row.getStyle().set("display", "flex").set("justify-content", "space-between").set("align-items", "center")
                .set("padding", "0.45rem 0.65rem").set("background", "var(--kop-primary-soft)")
                .set("border-radius", "8px");
        Span lbl = new Span("TOTAL DITERIMA");
        lbl.getStyle().set("font-size", "0.82rem").set("font-weight", "700").set("color", "var(--kop-primary)");
        totalValue.getStyle().set("font-size", "1.18rem").set("font-weight", "800")
                .set("color", "var(--kop-primary)").set("font-variant-numeric", "tabular-nums");
        row.add(lbl, totalValue);
        return row;
    }

    public record ReceiptLoanLine(String noPk, Money pokok, Money bunga) {}
}
