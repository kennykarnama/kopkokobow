package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData.SettlementDirection;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData.SettledLoanLine;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 48-column ESC/POS receipt formatter for 80mm thermal printers (Iware XH-80UL).
 * Generates both raw ESC/POS bytes (with auto-cutter) and exact plain-text previews.
 */
@Component
public class EscPosReceiptFormatter {

    public static final int WIDTH = 48;
    private static final String LINE_EQ = "=".repeat(WIDTH);
    private static final String LINE_DASH = "-".repeat(WIDTH);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final String[] COPY_LABELS = {
            "LEMBAR 1: PENYETOR",
            "LEMBAR 2: BENDAHARA",
            "LEMBAR 3: SEKRETARIS"
    };

    private static final byte[] CMD_INIT = {0x1B, 0x40};
    private static final byte[] CMD_ALIGN_LEFT = {0x1B, 0x61, 0x00};
    private static final byte[] CMD_ALIGN_CENTER = {0x1B, 0x61, 0x01};
    private static final byte[] CMD_BOLD_ON = {0x1B, 0x45, 0x01};
    private static final byte[] CMD_BOLD_OFF = {0x1B, 0x45, 0x00};
    private static final byte[] CMD_DBL_HEIGHT_ON = {0x1D, 0x21, 0x01};
    private static final byte[] CMD_NORMAL_SIZE = {0x1D, 0x21, 0x00};
    private static final byte[] CMD_FEED_CUT = {0x1D, 0x56, 0x42, 0x00};

    public byte[] formatBytes(ThermalReceiptData data, int copies, boolean showAll11Items, boolean autoCut) {
        int safeCopies = Math.max(1, Math.min(3, copies));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, CMD_INIT);

        for (int c = 1; c <= safeCopies; c++) {
            writeCopyBytes(out, data, c, showAll11Items);
            if (autoCut) {
                write(out, "\n\n\n\n".getBytes(StandardCharsets.US_ASCII));
                write(out, CMD_FEED_CUT);
            } else {
                write(out, "\n\n\n".getBytes(StandardCharsets.US_ASCII));
            }
        }
        return out.toByteArray();
    }

    public byte[] formatTestPageBytes(String printerLabel, boolean autoCut) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, CMD_INIT);
        write(out, CMD_ALIGN_CENTER);
        write(out, CMD_BOLD_ON);
        write(out, CMD_DBL_HEIGHT_ON);
        writeln(out, "KOPERASI DANA HIDUP SEJAHTERA");
        write(out, CMD_NORMAL_SIZE);
        write(out, CMD_BOLD_OFF);
        writeln(out, "UJI CETAK PRINTER THERMAL 80MM");
        writeln(out, "MODEL: KM  |  48 KARAKTER / BARIS");
        writeln(out, LINE_EQ);
        write(out, CMD_ALIGN_LEFT);
        writeln(out, "Printer : " + sanitize(printerLabel));
        writeln(out, "Lebar   : 80mm (Iware XH-80UL ESC/POS)");
        writeln(out, "123456789012345678901234567890123456789012345678");
        writeln(out, LINE_DASH);
        writeln(out, "Status  : OK - Siap digunakan!");
        writeln(out, "\n\n\n");
        if (autoCut) {
            write(out, CMD_FEED_CUT);
        }
        return out.toByteArray();
    }

    public String formatPlainTextPreview(ThermalReceiptData data, int copyNumber, boolean showAll11Items) {
        StringBuilder sb = new StringBuilder();
        sb.append(center("KOPERASI SIMPAN PINJAM DANA HIDUP SEJAHTERA")).append('\n');
        sb.append(center("JL. YOS SUDARSO NO.25 RT/RW 17/05 SEKETENG")).append('\n');
        sb.append(center("BANJAR SUKA DUKA SUMBAWA")).append('\n');
        sb.append(center("BH NO. AHU-0017042.AH.01.29.01-04-2022")).append('\n');
        sb.append(LINE_EQ).append('\n');
        sb.append(center("BUKTI PENERIMAAN UANG KAS (MODEL: KM)")).append('\n');
        sb.append(center("NO. " + sanitize(data.voucherNo()))).append('\n');
        sb.append(LINE_DASH).append('\n');
        sb.append(kvLine("No. Anggota / Nama", String.format("#%03d %s", data.noAnggota(), sanitize(data.namaAnggota())))).append('\n');
        sb.append(kvLine("Tgl Pembayaran", data.tglPembayaran() == null ? "-" : data.tglPembayaran().format(DATE_FMT))).append('\n');
        sb.append(kvLine("Tgl Pembukuan", data.tglPembukuan() == null ? "-" : data.tglPembukuan().format(DATE_FMT))).append('\n');
        sb.append(kvLine("Diterima Via", sanitize(data.metodeBayar()))).append('\n');
        if (data.keteranganBulan() != null && !data.keteranganBulan().isBlank()) {
            sb.append(kvLine("Bulan Iuran", sanitize(data.keteranganBulan()))).append('\n');
        }
        if (data.hasLoanInfo()) {
            sb.append(kvLine("Pokok Pinjaman", safeMoney(data.pokokPinjaman()).formatRupiah())).append('\n');
            String tglR = data.tglRealisasiPinjaman() == null ? "-" : data.tglRealisasiPinjaman().format(DATE_FMT);
            String tenor = data.tenorBulan() == null ? "-" : data.tenorBulan() + "x";
            sb.append(kvLine("Realisasi / Lama", tglR + " / " + tenor)).append('\n');
        }
        sb.append(LINE_DASH).append('\n');
        appendItemLines(sb, data, showAll11Items);
        sb.append(LINE_EQ).append('\n');
        sb.append(pairLine("TOTAL DITERIMA", data.totalDiterima().formatRupiah())).append('\n');
        sb.append(LINE_EQ).append('\n');
        sb.append("TERBILANG:\n");
        for (String w : wrap(data.terbilang(), WIDTH)) {
            sb.append(w).append('\n');
        }
        sb.append('\n');
        sb.append(center("Bendahara,")).append("\n\n\n");
        String bendahara = (data.namaBendahara() == null || data.namaBendahara().isBlank())
                ? "I Dewa Putu Ariyoga" : data.namaBendahara().trim();
        sb.append(center(sanitize(bendahara))).append('\n');
        sb.append(LINE_DASH).append('\n');
        sb.append(center("[" + copyLabel(copyNumber) + "]")).append('\n');
        return sb.toString();
    }

    private void writeCopyBytes(ByteArrayOutputStream out, ThermalReceiptData data, int copyNumber, boolean showAll11Items) {
        write(out, CMD_ALIGN_CENTER);
        write(out, CMD_BOLD_ON);
        writeln(out, "KOPERASI SIMPAN PINJAM DANA HIDUP SEJAHTERA");
        write(out, CMD_BOLD_OFF);
        writeln(out, "JL. YOS SUDARSO NO.25 RT/RW 17/05 SEKETENG");
        writeln(out, "BANJAR SUKA DUKA SUMBAWA");
        writeln(out, "BH NO. AHU-0017042.AH.01.29.01-04-2022");
        writeln(out, LINE_EQ);
        write(out, CMD_BOLD_ON);
        write(out, CMD_DBL_HEIGHT_ON);
        writeln(out, "BUKTI PENERIMAAN UANG KAS");
        write(out, CMD_NORMAL_SIZE);
        writeln(out, "MODEL: KM  |  NO. " + sanitize(data.voucherNo()));
        write(out, CMD_BOLD_OFF);
        writeln(out, LINE_DASH);

        write(out, CMD_ALIGN_LEFT);
        writeln(out, kvLine("No. Anggota / Nama", String.format("#%03d %s", data.noAnggota(), sanitize(data.namaAnggota()))));
        writeln(out, kvLine("Tgl Pembayaran", data.tglPembayaran() == null ? "-" : data.tglPembayaran().format(DATE_FMT)));
        writeln(out, kvLine("Tgl Pembukuan", data.tglPembukuan() == null ? "-" : data.tglPembukuan().format(DATE_FMT)));
        writeln(out, kvLine("Diterima Via", sanitize(data.metodeBayar())));
        if (data.keteranganBulan() != null && !data.keteranganBulan().isBlank()) {
            writeln(out, kvLine("Bulan Iuran", sanitize(data.keteranganBulan())));
        }
        if (data.hasLoanInfo()) {
            writeln(out, kvLine("Pokok Pinjaman", safeMoney(data.pokokPinjaman()).formatRupiah()));
            String tglR = data.tglRealisasiPinjaman() == null ? "-" : data.tglRealisasiPinjaman().format(DATE_FMT);
            String tenor = data.tenorBulan() == null ? "-" : data.tenorBulan() + "x";
            writeln(out, kvLine("Realisasi / Lama", tglR + " / " + tenor));
        }
        writeln(out, LINE_DASH);

        StringBuilder items = new StringBuilder();
        appendItemLines(items, data, showAll11Items);
        write(out, items.toString().getBytes(StandardCharsets.US_ASCII));

        writeln(out, LINE_EQ);
        write(out, CMD_BOLD_ON);
        writeln(out, pairLine("TOTAL DITERIMA", data.totalDiterima().formatRupiah()));
        write(out, CMD_BOLD_OFF);
        writeln(out, LINE_EQ);
        writeln(out, "TERBILANG:");
        for (String w : wrap(data.terbilang(), WIDTH)) {
            writeln(out, w);
        }
        writeln(out, "");
        write(out, CMD_ALIGN_CENTER);
        writeln(out, "Bendahara,");
        writeln(out, "");
        writeln(out, "");
        writeln(out, "");
        write(out, CMD_BOLD_ON);
        String bendahara = (data.namaBendahara() == null || data.namaBendahara().isBlank())
                ? "I Dewa Putu Ariyoga" : data.namaBendahara().trim();
        writeln(out, sanitize(bendahara));
        write(out, CMD_BOLD_OFF);
        writeln(out, LINE_DASH);
        writeln(out, "[" + copyLabel(copyNumber) + "]");
    }

    private void appendItemLines(StringBuilder sb, ThermalReceiptData d, boolean all) {
        addMoneyItem(sb, "1. Simpanan Pokok", d.simpananPokok(), "", all);
        addMoneyItem(sb, "2. Simpanan Wajib", d.simpananWajib(), "", all);
        addMoneyItem(sb, "3. Asuransi Jiwa / APJAK", d.apjak(), "", all);
        addMoneyItem(sb, "4. Angsuran Pokok Pinj.", d.angsuranPokok(), "", all);
        addMoneyItem(sb, "5. Bunga / Jasa Pinj.", d.angsuranBunga(), "", all);
        addMoneyItem(sb, "6. Pot. Adm Pinjaman", d.potonganAdm(), fmtPct(d.admPersen()), all);
        addMoneyItem(sb, "7. Pot. SWK", d.potonganSwk(), fmtPct(d.swkPersen()), all);
        addMoneyItem(sb, "8. Pot. Asuransi Pinj.", d.potonganAsuransi(), fmtPct(d.asuransiPersen()), all);
        addMoneyItem(sb, "9. Simpanan Sukarela", d.simpananSukarela(), "", all);
        if (all || (d.angsuranKeText() != null && !d.angsuranKeText().isBlank() && !"-".equals(d.angsuranKeText()))) {
            String v = (d.angsuranKeText() == null || d.angsuranKeText().isBlank()) ? "-" : d.angsuranKeText();
            sb.append(pairLine("10. Angs. Pokok+Bunga ke", sanitize(v))).append('\n');
        }
        if (all || (d.sisaAngsuranText() != null && !d.sisaAngsuranText().isBlank() && !"-".equals(d.sisaAngsuranText()))) {
            String v = (d.sisaAngsuranText() == null || d.sisaAngsuranText().isBlank()) ? "-" : d.sisaAngsuranText();
            sb.append(pairLine("11. Sisa Angs. belum byr", sanitize(v))).append('\n');
        }
    }

    private void addMoneyItem(StringBuilder sb, String label, Money amount, String pctSuffix, boolean showWhenZero) {
        Money safe = safeMoney(amount);
        if (!showWhenZero && !safe.isPositive()) {
            return;
        }
        String right = safe.isPositive()
                ? (safe.formatPlain() + (pctSuffix.isEmpty() ? "" : " " + pctSuffix))
                : "-";
        sb.append(pairLine(label, right)).append('\n');
    }

    public static String copyLabel(int copyNumber) {
        int idx = Math.max(0, Math.min(COPY_LABELS.length - 1, copyNumber - 1));
        return COPY_LABELS[idx];
    }

    public String formatMemberExitPreview(MemberExitInvoiceData data, int copyNumber) {
        StringBuilder sb = new StringBuilder();
        sb.append(center("KOPERASI SIMPAN PINJAM DANA HIDUP SEJAHTERA")).append('\n');
        sb.append(center("JL. YOS SUDARSO NO.25 RT/RW 17/05 SEKETENG")).append('\n');
        sb.append(center("BANJAR SUKA DUKA SUMBAWA")).append('\n');
        sb.append(LINE_EQ).append('\n');
        sb.append(center("BUKTI PENYELESAIAN ANGGOTA KELUAR")).append('\n');
        sb.append(center("BKK: " + sanitize(nonBlank(data.bkkVoucherNo(), "-")))).append('\n');
        if (data.bkmVoucherNo() != null && !data.bkmVoucherNo().isBlank()) {
            sb.append(center("BKM: " + sanitize(data.bkmVoucherNo()))).append('\n');
        }
        sb.append(LINE_DASH).append('\n');
        sb.append(kvLine("No. / Nama", String.format("#%03d %s", data.noAnggota(), sanitize(data.nama())))).append('\n');
        sb.append(kvLine("Tgl Keluar", data.tglKeluar() == null ? "-" : data.tglKeluar().format(DATE_FMT))).append('\n');
        sb.append(kvLine("Metode", sanitize(nonBlank(data.cashAccountLabel(), "Kas Tunai")))).append('\n');
        if (data.alasan() != null && !data.alasan().isBlank()) {
            sb.append(kvLine("Alasan", sanitize(data.alasan()))).append('\n');
        }
        sb.append(LINE_DASH).append('\n');
        sb.append("A. PENGEMBALIAN SIMPANAN:\n");
        appendExitSavingsLines(sb, data);
        sb.append(pairLine("Subtotal Simpanan", data.totalSavingsRefunded().formatPlain())).append('\n');
        if (data.totalLoanDue().isPositive() || !data.settledLoans().isEmpty()) {
            sb.append(LINE_DASH).append('\n');
            sb.append("B. PELUNASAN PINJAMAN AKTIF:\n");
            for (SettledLoanLine l : data.settledLoans()) {
                sb.append(pairLine("PK " + l.noPk() + " (Pokok)", l.sisaPokokDilunasi().formatPlain())).append('\n');
                if (l.bungaPelunasan().isPositive()) {
                    sb.append(pairLine("  Bunga Pelunasan", l.bungaPelunasan().formatPlain())).append('\n');
                }
            }
            if (data.settledLoans().isEmpty()) {
                sb.append(pairLine("Pokok Pinjaman", data.totalLoanPrincipal().formatPlain())).append('\n');
                if (data.totalLoanInterest().isPositive()) {
                    sb.append(pairLine("Bunga Pelunasan", data.totalLoanInterest().formatPlain())).append('\n');
                }
            }
            sb.append(pairLine("Subtotal Pinjaman", data.totalLoanDue().formatPlain())).append('\n');
        }
        sb.append(LINE_EQ).append('\n');
        sb.append(pairLine(exitSummaryLabel(data.direction()), data.netAbsoluteAmount().formatRupiah())).append('\n');
        sb.append(LINE_EQ).append('\n');
        sb.append("TERBILANG:\n");
        for (String w : wrap(data.terbilang(), WIDTH)) {
            sb.append(w).append('\n');
        }
        sb.append('\n');
        sb.append(center("Bendahara,")).append("\n\n\n");
        sb.append(center(sanitize(nonBlank(data.namaBendahara(), "I Dewa Putu Ariyoga")))).append('\n');
        sb.append(LINE_DASH).append('\n');
        sb.append(center("[" + exitCopyLabel(copyNumber) + "]")).append('\n');
        return sb.toString();
    }

    public byte[] formatMemberExitBytes(MemberExitInvoiceData data, int copies, boolean autoCut) {
        int safeCopies = Math.max(1, Math.min(3, copies));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, CMD_INIT);
        for (int c = 1; c <= safeCopies; c++) {
            write(out, CMD_ALIGN_CENTER);
            write(out, CMD_BOLD_ON);
            writeln(out, "KOPERASI SIMPAN PINJAM DANA HIDUP SEJAHTERA");
            write(out, CMD_BOLD_OFF);
            writeln(out, "JL. YOS SUDARSO NO.25 RT/RW 17/05 SEKETENG");
            writeln(out, "BANJAR SUKA DUKA SUMBAWA");
            writeln(out, LINE_EQ);
            write(out, CMD_BOLD_ON);
            write(out, CMD_DBL_HEIGHT_ON);
            writeln(out, "BUKTI ANGGOTA KELUAR");
            write(out, CMD_NORMAL_SIZE);
            writeln(out, "BKK: " + sanitize(nonBlank(data.bkkVoucherNo(), "-")));
            if (data.bkmVoucherNo() != null && !data.bkmVoucherNo().isBlank()) {
                writeln(out, "BKM: " + sanitize(data.bkmVoucherNo()));
            }
            write(out, CMD_BOLD_OFF);
            writeln(out, LINE_DASH);
            write(out, CMD_ALIGN_LEFT);
            writeln(out, kvLine("No. / Nama", String.format("#%03d %s", data.noAnggota(), sanitize(data.nama()))));
            writeln(out, kvLine("Tgl Keluar", data.tglKeluar() == null ? "-" : data.tglKeluar().format(DATE_FMT)));
            writeln(out, kvLine("Metode", sanitize(nonBlank(data.cashAccountLabel(), "Kas Tunai"))));
            if (data.alasan() != null && !data.alasan().isBlank()) {
                writeln(out, kvLine("Alasan", sanitize(data.alasan())));
            }
            writeln(out, LINE_DASH);
            StringBuilder items = new StringBuilder();
            items.append("A. PENGEMBALIAN SIMPANAN:\n");
            appendExitSavingsLines(items, data);
            items.append(pairLine("Subtotal Simpanan", data.totalSavingsRefunded().formatPlain())).append('\n');
            if (data.totalLoanDue().isPositive() || !data.settledLoans().isEmpty()) {
                items.append(LINE_DASH).append('\n');
                items.append("B. PELUNASAN PINJAMAN AKTIF:\n");
                for (SettledLoanLine l : data.settledLoans()) {
                    items.append(pairLine("PK " + l.noPk() + " (Pokok)", l.sisaPokokDilunasi().formatPlain())).append('\n');
                    if (l.bungaPelunasan().isPositive()) {
                        items.append(pairLine("  Bunga Pelunasan", l.bungaPelunasan().formatPlain())).append('\n');
                    }
                }
                if (data.settledLoans().isEmpty()) {
                    items.append(pairLine("Pokok Pinjaman", data.totalLoanPrincipal().formatPlain())).append('\n');
                    if (data.totalLoanInterest().isPositive()) {
                        items.append(pairLine("Bunga Pelunasan", data.totalLoanInterest().formatPlain())).append('\n');
                    }
                }
                items.append(pairLine("Subtotal Pinjaman", data.totalLoanDue().formatPlain())).append('\n');
            }
            write(out, items.toString().getBytes(StandardCharsets.US_ASCII));
            writeln(out, LINE_EQ);
            write(out, CMD_BOLD_ON);
            writeln(out, pairLine(exitSummaryLabel(data.direction()), data.netAbsoluteAmount().formatRupiah()));
            write(out, CMD_BOLD_OFF);
            writeln(out, LINE_EQ);
            writeln(out, "TERBILANG:");
            for (String w : wrap(data.terbilang(), WIDTH)) {
                writeln(out, w);
            }
            writeln(out, "");
            write(out, CMD_ALIGN_CENTER);
            writeln(out, "Bendahara,");
            writeln(out, "\n\n");
            write(out, CMD_BOLD_ON);
            writeln(out, sanitize(nonBlank(data.namaBendahara(), "I Dewa Putu Ariyoga")));
            write(out, CMD_BOLD_OFF);
            writeln(out, LINE_DASH);
            writeln(out, "[" + exitCopyLabel(c) + "]");
            if (autoCut) {
                write(out, "\n\n\n\n".getBytes(StandardCharsets.US_ASCII));
                write(out, CMD_FEED_CUT);
            } else {
                write(out, "\n\n\n".getBytes(StandardCharsets.US_ASCII));
            }
        }
        return out.toByteArray();
    }

    private void appendExitSavingsLines(StringBuilder sb, MemberExitInvoiceData data) {
        addMoneyItem(sb, "Simpanan Pokok", data.simpananPokok(), "", false);
        addMoneyItem(sb, "Simpanan Wajib", data.simpananWajib(), "", false);
        addMoneyItem(sb, "SWK", data.swk(), "", false);
        addMoneyItem(sb, "Simpanan Sukarela", data.simpananSukarela(), "", false);
        if (data.includeCrpjak()) {
            addMoneyItem(sb, "APJAK / CRPJAK", data.crpjakDauk(), "", false);
        }
    }

    private static String exitSummaryLabel(SettlementDirection dir) {
        return switch (dir) {
            case REFUND_TO_MEMBER -> "DIBAYARKAN KE ANGGOTA";
            case TOPUP_FROM_MEMBER -> "TOP-UP DARI ANGGOTA";
            case BREAK_EVEN -> "PENYELESAIAN (IMPAS)";
        };
    }

    public static String exitCopyLabel(int copyNumber) {
        return switch (Math.max(1, Math.min(3, copyNumber))) {
            case 1 -> "LEMBAR 1: ANGGOTA";
            case 2 -> "LEMBAR 2: BENDAHARA";
            default -> "LEMBAR 3: SEKRETARIS";
        };
    }

    private static String nonBlank(String s, String fallback) {
        return (s == null || s.isBlank()) ? fallback : s.trim();
    }

    public static String fmtPct(double pct) {
        if (pct <= 0.0001) return "";
        double r = Math.round(pct * 100.0) / 100.0;
        if (Math.abs(r - Math.rint(r)) < 0.001) return ((int) Math.rint(r)) + "%";
        return String.valueOf(r).replace('.', ',') + "%";
    }

    private String kvLine(String key, String value) {
        String prefix = key + ": ";
        String text = prefix + value;
        if (text.length() <= WIDTH) return text;
        return text.substring(0, WIDTH);
    }

    private String pairLine(String left, String right) {
        String l = sanitize(left);
        String r = sanitize(right);
        int spaces = WIDTH - l.length() - r.length();
        if (spaces >= 1) {
            return l + " ".repeat(spaces) + r;
        }
        int maxLeft = Math.max(8, WIDTH - r.length() - 1);
        if (l.length() > maxLeft) l = l.substring(0, maxLeft);
        spaces = Math.max(1, WIDTH - l.length() - r.length());
        return l + " ".repeat(spaces) + r;
    }

    private String center(String text) {
        String s = sanitize(text);
        if (s.length() >= WIDTH) return s.substring(0, WIDTH);
        int pad = (WIDTH - s.length()) / 2;
        return " ".repeat(pad) + s;
    }

    private List<String> wrap(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        String[] words = sanitize(text).split("\\s+");
        StringBuilder cur = new StringBuilder();
        for (String w : words) {
            if (cur.isEmpty()) {
                cur.append(w);
            } else if (cur.length() + 1 + w.length() <= maxWidth) {
                cur.append(' ').append(w);
            } else {
                lines.add(cur.toString());
                cur.setLength(0);
                cur.append(w);
            }
        }
        if (!cur.isEmpty()) lines.add(cur.toString());
        return lines;
    }

    private String sanitize(String s) {
        if (s == null) return "";
        return s.replace("•", "-")
                .replace("—", "-")
                .replace("–", "-")
                .replace("÷", "/")
                .replace("×", "x")
                .replaceAll("[^\\x20-\\x7E]", "");
    }

    private Money safeMoney(Money m) {
        return m == null ? Money.ZERO : m;
    }

    private void writeln(ByteArrayOutputStream out, String text) {
        write(out, (text + "\n").getBytes(StandardCharsets.US_ASCII));
    }

    private void write(ByteArrayOutputStream out, byte[] bytes) {
        out.writeBytes(bytes);
    }
}
