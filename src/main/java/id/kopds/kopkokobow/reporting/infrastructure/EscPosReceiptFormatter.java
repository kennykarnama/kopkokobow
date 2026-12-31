package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData.SettlementDirection;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData.SettledLoanLine;
import id.kopds.kopkokobow.reporting.domain.ThermalDisbursementReceiptData;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.shared.domain.Money;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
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
    private static final Logger log = LoggerFactory.getLogger(EscPosReceiptFormatter.class);
    private static final String LOGO_RESOURCE_PATH = "/META-INF/resources/images/koperasi-dhs-logo.png";
    private static final int LOGO_TARGET_PX = 160;
    private static volatile byte[] cachedLogoEscPos;

    private static final String LINE_EQ = "=".repeat(WIDTH);
    private static final String LINE_DASH = "-".repeat(WIDTH);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final String[] COPY_LABELS = {
            "LEMBAR 1: PENYETOR",
            "LEMBAR 2: BENDAHARA",
            "LEMBAR 3: SEKRETARIS"
    };
    private static final String[] KK_COPY_LABELS = {
            "LEMBAR 1: PENERIMA",
            "LEMBAR 2: BENDAHARA",
            "LEMBAR 3: SEKRETARIS",
            "LEMBAR 4: BADAN PENGAWAS",
            "LEMBAR 5: KETUA KOPERASI"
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
        byte[] logo = getLogoEscPosBytes();
        if (logo.length > 0) {
            write(out, logo);
        }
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
        return formatKmHeaderForPreview(data, showAll11Items)
                + "\n\n\n"
                + formatKmFooterForPreview(data, copyNumber);
    }

    public String formatKmHeaderForPreview(ThermalReceiptData data, boolean showAll11Items) {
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
            String tenor = data.tenorBulan() == null ? "-" : data.tenorBulan() + " bulan";
            sb.append(kvLine("Realisasi / Jangka waktu", tglR + " / " + tenor)).append('\n');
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
        sb.append(center("Bendahara,"));
        return sb.toString();
    }

    public String formatKmFooterForPreview(ThermalReceiptData data, int copyNumber) {
        StringBuilder sb = new StringBuilder();
        String bendahara = (data.namaBendahara() == null || data.namaBendahara().isBlank())
                ? ThermalPrinterConfig.DEFAULT_BENDAHARA : data.namaBendahara().trim();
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
            String tenor = data.tenorBulan() == null ? "-" : data.tenorBulan() + " bulan";
            writeln(out, kvLine("Realisasi / Jangka waktu", tglR + " / " + tenor));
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
        byte[] sigStamp = ReceiptSignatureStampHelper.getKmSigStampEscPos();
        if (sigStamp.length > 0) {
            write(out, sigStamp);
        } else {
            writeln(out, "");
            writeln(out, "");
            writeln(out, "");
        }
        write(out, CMD_BOLD_ON);
        String bendahara = (data.namaBendahara() == null || data.namaBendahara().isBlank())
                ? ThermalPrinterConfig.DEFAULT_BENDAHARA : data.namaBendahara().trim();
        writeln(out, sanitize(bendahara));
        write(out, CMD_BOLD_OFF);
        writeln(out, LINE_DASH);
        writeln(out, "[" + copyLabel(copyNumber) + "]");
    }

    public static String kkCopyLabel(int copyNumber) {
        int idx = Math.max(0, Math.min(KK_COPY_LABELS.length - 1, copyNumber - 1));
        return KK_COPY_LABELS[idx];
    }

    public byte[] formatDisbursementBytes(ThermalDisbursementReceiptData data, int copies, boolean autoCut) {
        int safeCopies = Math.max(1, Math.min(5, copies));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, CMD_INIT);
        appendDisbursementCopies(out, data, safeCopies, autoCut);
        return out.toByteArray();
    }

    public byte[] formatCombinedKmAndKkBytes(
            ThermalReceiptData kmData,
            int kmCopies,
            boolean showAll11Items,
            ThermalDisbursementReceiptData kkData,
            int kkCopies,
            boolean autoCut
    ) {
        int safeKmCopies = Math.max(1, Math.min(3, kmCopies));
        int safeKkCopies = Math.max(1, Math.min(5, kkCopies));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, CMD_INIT);
        for (int c = 1; c <= safeKmCopies; c++) {
            writeCopyBytes(out, kmData, c, showAll11Items);
            if (autoCut) {
                write(out, "\n\n\n\n".getBytes(StandardCharsets.US_ASCII));
                write(out, CMD_FEED_CUT);
            } else {
                write(out, "\n\n\n".getBytes(StandardCharsets.US_ASCII));
            }
        }
        appendDisbursementCopies(out, kkData, safeKkCopies, autoCut);
        return out.toByteArray();
    }

    private void appendDisbursementCopies(
            ByteArrayOutputStream out, ThermalDisbursementReceiptData data, int safeCopies, boolean autoCut
    ) {
        for (int c = 1; c <= safeCopies; c++) {
            writeDisbursementCopyBytes(out, data, c);
            if (autoCut) {
                write(out, "\n\n\n\n".getBytes(StandardCharsets.US_ASCII));
                write(out, CMD_FEED_CUT);
            } else {
                write(out, "\n\n\n".getBytes(StandardCharsets.US_ASCII));
            }
        }
    }

    public String formatDisbursementPreview(ThermalDisbursementReceiptData data, int copyNumber) {
        StringBuilder sb = new StringBuilder();
        appendDisbursementTopSection(sb, data);
        String kota = nonBlank(data.kotaTtd(), "Sumbawa Besar");
        String tglTtd = ThermalDisbursementReceiptData.formatIndonesianDate(data.tglPembayaran());
        sb.append(rightAlign(kota + ", " + tglTtd)).append('\n');
        sb.append(twoColCenter("Ketua,", "Bendahara,")).append("\n\n\n\n");
        appendDisbursementBottomSection(sb, data, copyNumber);
        return sb.toString();
    }

    public String formatDisbursementHeaderForPreview(ThermalDisbursementReceiptData data) {
        StringBuilder sb = new StringBuilder();
        appendDisbursementTopSection(sb, data);
        String kota = nonBlank(data.kotaTtd(), "Sumbawa Besar");
        String tglTtd = ThermalDisbursementReceiptData.formatIndonesianDate(data.tglPembayaran());
        sb.append(rightAlign(kota + ", " + tglTtd)).append('\n');
        sb.append(twoColCenter("Ketua,", "Bendahara,"));
        return sb.toString();
    }

    public String formatDisbursementFooterForPreview(ThermalDisbursementReceiptData data, int copyNumber) {
        StringBuilder sb = new StringBuilder();
        appendDisbursementBottomSection(sb, data, copyNumber);
        return sb.toString();
    }

    private void writeDisbursementCopyBytes(
            ByteArrayOutputStream out, ThermalDisbursementReceiptData data, int copyNumber
    ) {
        String noSurat = sanitize(nonBlank(data.noSurat(),
                ThermalDisbursementReceiptData.formatDefaultNoSurat(data.noPk(), data.tglPembayaran())));
        // Authentic old blanko letterhead — NO top raster logo
        write(out, CMD_ALIGN_CENTER);
        write(out, CMD_BOLD_ON);
        writeln(out, "KOPERASI DHARMA SENTANA");
        writeln(out, "BANJAR SUKA DUKA");
        write(out, CMD_BOLD_OFF);
        writeln(out, "RT.17/RW.05 Kel. Seketeng SUMBAWA BESAR");
        writeln(out, LINE_EQ);
        write(out, CMD_BOLD_ON);
        write(out, CMD_DBL_HEIGHT_ON);
        writeln(out, "BUKTI PENGELUARAN UANG KAS");
        write(out, CMD_NORMAL_SIZE);
        writeln(out, clampLine("MODEL : KK  |  NO. " + noSurat));
        write(out, CMD_BOLD_OFF);
        writeln(out, LINE_DASH);

        write(out, CMD_ALIGN_LEFT);
        writeln(out, kvLine("Tanggal Pembayaran", formatDate(data.tglPembayaran())));
        writeln(out, kvLine("Tanggal Pembukuan ", formatDate(data.tglPembukuan())));
        if (data.noPk() != null && !data.noPk().isBlank()) {
            writeln(out, kvLine("No. PK            ", sanitize(data.noPk())));
        }
        writeln(out, LINE_DASH);

        StringBuilder items = new StringBuilder();
        appendDisbursementItems(items, data);
        write(out, items.toString().getBytes(StandardCharsets.US_ASCII));

        writeln(out, LINE_EQ);
        write(out, CMD_BOLD_ON);
        String totalLabel = data.pinjamanSementara() ? "   TOTAL" : "   TOTAL / BULAN";
        Money totalAmount = data.totalYangHarusDibayar();
        writeln(out, pairLine(totalLabel, "Rp. " + totalAmount.formatPlain()));
        write(out, CMD_BOLD_OFF);
        writeln(out, LINE_EQ);

        String kota = nonBlank(data.kotaTtd(), "Sumbawa Besar");
        String tglTtd = ThermalDisbursementReceiptData.formatIndonesianDate(data.tglPembayaran());
        writeln(out, rightAlign(kota + ", " + tglTtd));
        writeln(out, twoColCenter("Ketua,", "Bendahara,"));

        byte[] sigStamp = ReceiptSignatureStampHelper.getKkSigStampEscPos();
        if (sigStamp.length > 0) {
            write(out, CMD_ALIGN_CENTER);
            write(out, sigStamp);
        } else {
            writeln(out, "");
            writeln(out, "");
            writeln(out, "");
        }

        write(out, CMD_ALIGN_LEFT);
        write(out, CMD_BOLD_ON);
        String ketua = sanitize(nonBlank(data.namaKetua(), ThermalPrinterConfig.DEFAULT_KETUA));
        String bendahara = sanitize(nonBlank(data.namaBendahara(), ThermalPrinterConfig.DEFAULT_BENDAHARA));
        writeln(out, twoColCenter(ketua, bendahara));
        write(out, CMD_BOLD_OFF);
        writeln(out, "");
        write(out, CMD_ALIGN_CENTER);
        writeln(out, "Penerima,");
        writeln(out, "");
        writeln(out, "");
        writeln(out, "");
        write(out, CMD_BOLD_ON);
        writeln(out, clampLine(sanitize(nonBlank(data.namaAnggota(), "-"))));
        write(out, CMD_BOLD_OFF);
        write(out, CMD_ALIGN_LEFT);
        writeln(out, LINE_DASH);
        writeln(out, "CATATAN :");
        writeln(out, "- Lembar 1 Penerima");
        writeln(out, "- Lembar 2 Bendahara");
        writeln(out, "- Lembar 3 Sekretaris");
        writeln(out, "- Lembar 4 Badan Pengawas");
        writeln(out, "- Lembar 5 Ketua Koperasi");
        writeln(out, LINE_DASH);
        write(out, CMD_ALIGN_CENTER);
        writeln(out, "[" + kkCopyLabel(copyNumber) + "]");
    }

    private void appendDisbursementTopSection(StringBuilder sb, ThermalDisbursementReceiptData data) {
        String noSurat = sanitize(nonBlank(data.noSurat(),
                ThermalDisbursementReceiptData.formatDefaultNoSurat(data.noPk(), data.tglPembayaran())));
        sb.append(center("KOPERASI DHARMA SENTANA")).append('\n');
        sb.append(center("BANJAR SUKA DUKA")).append('\n');
        sb.append(center("RT.17/RW.05 Kel. Seketeng SUMBAWA BESAR")).append('\n');
        sb.append(LINE_EQ).append('\n');
        sb.append(center("BUKTI PENGELUARAN UANG KAS")).append('\n');
        sb.append(center("MODEL : KK  |  NO. " + noSurat)).append('\n');
        sb.append(LINE_DASH).append('\n');
        sb.append(kvLine("Tanggal Pembayaran", formatDate(data.tglPembayaran()))).append('\n');
        sb.append(kvLine("Tanggal Pembukuan ", formatDate(data.tglPembukuan()))).append('\n');
        if (data.noPk() != null && !data.noPk().isBlank()) {
            sb.append(kvLine("No. PK            ", sanitize(data.noPk()))).append('\n');
        }
        sb.append(LINE_DASH).append('\n');
        appendDisbursementItems(sb, data);
        sb.append(LINE_EQ).append('\n');
        String totalLabel = data.pinjamanSementara() ? "   TOTAL" : "   TOTAL / BULAN";
        Money totalAmount = data.totalYangHarusDibayar();
        sb.append(pairLine(totalLabel, "Rp. " + totalAmount.formatPlain())).append('\n');
        sb.append(LINE_EQ).append('\n');
    }

    private void appendDisbursementBottomSection(
            StringBuilder sb, ThermalDisbursementReceiptData data, int copyNumber
    ) {
        String ketua = sanitize(nonBlank(data.namaKetua(), ThermalPrinterConfig.DEFAULT_KETUA));
        String bendahara = sanitize(nonBlank(data.namaBendahara(), ThermalPrinterConfig.DEFAULT_BENDAHARA));
        sb.append(twoColCenter(ketua, bendahara)).append('\n');
        sb.append('\n');
        sb.append(center("Penerima,")).append("\n\n\n");
        sb.append(center(sanitize(nonBlank(data.namaAnggota(), "-")))).append('\n');
        sb.append(LINE_DASH).append('\n');
        sb.append("CATATAN :\n");
        sb.append("- Lembar 1 Penerima\n");
        sb.append("- Lembar 2 Bendahara\n");
        sb.append("- Lembar 3 Sekretaris\n");
        sb.append("- Lembar 4 Badan Pengawas\n");
        sb.append("- Lembar 5 Ketua Koperasi\n");
        sb.append(LINE_DASH).append('\n');
        sb.append(center("[" + kkCopyLabel(copyNumber) + "]")).append('\n');
    }

    private void appendDisbursementItems(StringBuilder sb, ThermalDisbursementReceiptData d) {
        Money pokok = safeMoney(d.pokokPinjaman());
        Money angsPokok = safeMoney(d.angsuranPokok());
        Money bunga = safeMoney(d.bungaBulanan());
        String bulanAcuan = nonBlank(d.mulaiDiangsurBulan(),
                d.pinjamanSementara()
                        ? ThermalDisbursementReceiptData.formatJatuhTempoBulan(d.tglPembayaran(), d.tenorBulan())
                        : ThermalDisbursementReceiptData.formatMulaiDiangsurBulan(d.tglPembayaran()));
        String pctStr = ThermalDisbursementReceiptData.formatPercentPlain(d.bungaPersen());
        String penerimaLine = d.noAnggota() > 0
                ? String.format("#%03d %s", d.noAnggota(), sanitize(nonBlank(d.namaAnggota(), "-")))
                : sanitize(nonBlank(d.namaAnggota(), "-"));

        if (d.pinjamanSementara()) {
            for (String line : wrap("1. Diberikan Pinjaman Sementara Kepada:", WIDTH)) {
                sb.append(line).append('\n');
            }
            for (String line : wrap(penerimaLine, WIDTH - 3)) {
                sb.append("   ").append(line).append('\n');
            }

            sb.append(kvLine("2. Banyaknya Uang", "Rp. " + pokok.formatPlain())).append('\n');
            List<String> terbLines = wrap(d.terbilang(), WIDTH - 14);
            for (int i = 0; i < terbLines.size(); i++) {
                String prefix = (i == 0) ? "   Terbilang: " : "              ";
                sb.append(clampLine(prefix + terbLines.get(i))).append('\n');
            }

            sb.append("3. Untuk Pembayaran :\n");
            for (String line : wrap("Atas pinjaman uang dan atau membeli barang selama : " + d.tenorBulan() + " bulan", WIDTH - 3)) {
                sb.append("   ").append(line).append('\n');
            }

            for (String line : wrap("4. Terhitung dibayar lunas pokok pinjaman + bunga / jasa pinjaman pada bulan : " + bulanAcuan, WIDTH)) {
                sb.append(line).append('\n');
            }

            int tenor = Math.max(1, d.tenorBulan());
            for (String line : wrap("5. Pokok pinjaman sementara ditambah bunganya tiap bulan " + pctStr + "% :", WIDTH)) {
                sb.append(line).append('\n');
            }
            sb.append(pairLine("   Pokok Pinjaman", "Rp. " + pokok.formatPlain())).append('\n');
            sb.append(pairLine("   Bunga/Jasa (" + pctStr + "% x " + tenor + " bln)", "Rp. " + d.totalBungaSementara().formatPlain())).append('\n');
            return;
        }

        for (String line : wrap("1. Diberikan Pinjaman Uang/Membeli Barang Kepada:", WIDTH)) {
            sb.append(line).append('\n');
        }
        for (String line : wrap(penerimaLine, WIDTH - 3)) {
            sb.append("   ").append(line).append('\n');
        }

        sb.append(kvLine("2. Banyaknya Uang", "Rp. " + pokok.formatPlain())).append('\n');
        List<String> terbLines = wrap(d.terbilang(), WIDTH - 14);
        for (int i = 0; i < terbLines.size(); i++) {
            String prefix = (i == 0) ? "   Terbilang: " : "              ";
            sb.append(clampLine(prefix + terbLines.get(i))).append('\n');
        }

        sb.append("3. Untuk Pembayaran :\n");
        for (String line : wrap("Atas pinjaman uang dan atau membeli barang selama : " + d.tenorBulan() + " bulan", WIDTH - 3)) {
            sb.append("   ").append(line).append('\n');
        }

        for (String line : wrap("4. Terhitung mulai diangsur Pokok Pinjaman + Bunga/Jasa Pinjaman Bulan : " + bulanAcuan, WIDTH)) {
            sb.append(line).append('\n');
        }

        for (String line : wrap("5. Pokok Pinjaman Uang Rp. " + pokok.formatPlain(), WIDTH)) {
            sb.append(line).append('\n');
        }
        sb.append(clampLine("   dibagi " + d.tenorBulan() + " bulan,")).append('\n');
        sb.append(pairLine("   Angsuran Pokok", "Rp. " + angsPokok.formatPlain())).append('\n');

        for (String line : wrap("6. Pokok Pinjaman Uang Rp. " + pokok.formatPlain(), WIDTH)) {
            sb.append(line).append('\n');
        }
        sb.append(clampLine("   dikali " + pctStr + " per %,")).append('\n');
        sb.append(pairLine("   Bunga/Jasa", "Rp. " + bunga.formatPlain())).append('\n');

        sb.append(LINE_DASH).append('\n');
        for (String line : wrap("7. Jumlah yang harus dibayar setiap bulan sampai lunas :", WIDTH)) {
            sb.append(line).append('\n');
        }
    }

    private String formatDate(java.time.LocalDate d) {
        return d == null ? "-" : d.format(DATE_FMT);
    }

    private String clampLine(String s) {
        String clean = sanitize(s);
        return clean.length() <= WIDTH ? clean : clean.substring(0, WIDTH);
    }

    private String rightAlign(String text) {
        String s = sanitize(text);
        if (s.length() >= WIDTH) return s.substring(0, WIDTH);
        return " ".repeat(WIDTH - s.length()) + s;
    }

    private String twoColCenter(String left, String right) {
        int colW = WIDTH / 2;
        return centerIn(left, colW) + centerIn(right, WIDTH - colW);
    }

    private String centerIn(String text, int colWidth) {
        String s = sanitize(text);
        if (s.length() >= colWidth) return s.substring(0, colWidth);
        int leftPad = (colWidth - s.length()) / 2;
        int rightPad = colWidth - s.length() - leftPad;
        return " ".repeat(leftPad) + s + " ".repeat(rightPad);
    }

    private void appendItemLines(StringBuilder sb, ThermalReceiptData d, boolean all) {
        addMoneyItem(sb, "1. Simpanan Pokok", d.simpananPokok(), "", all);
        addMoneyItem(sb, "2. Simpanan Wajib", d.simpananWajib(), "", all);
        addMoneyItem(sb, "3. Dana Cadangan Resiko P.J.A.K", d.apjak(), "", all);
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
            byte[] logo = getLogoEscPosBytes();
            if (logo.length > 0) {
                write(out, logo);
            }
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

    private byte[] getLogoEscPosBytes() {
        byte[] cached = cachedLogoEscPos;
        if (cached != null) {
            return cached;
        }
        synchronized (EscPosReceiptFormatter.class) {
            if (cachedLogoEscPos == null) {
                cachedLogoEscPos = buildEscPosRasterLogo(LOGO_RESOURCE_PATH, LOGO_TARGET_PX);
            }
            return cachedLogoEscPos;
        }
    }

    byte[] buildEscPosRasterLogo(String resourcePath, int targetPx) {
        try (InputStream in = EscPosReceiptFormatter.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                log.warn("Logo resource not found for thermal receipt: {}", resourcePath);
                return new byte[0];
            }
            BufferedImage src = ImageIO.read(in);
            if (src == null || src.getWidth() <= 0 || src.getHeight() <= 0) {
                log.warn("Unable to decode logo image for thermal receipt: {}", resourcePath);
                return new byte[0];
            }

            int width = Math.max(8, ((targetPx + 4) / 8) * 8);
            int height = Math.max(8, (int) Math.round((double) src.getHeight() * width / src.getWidth()));

            BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = scaled.createGraphics();
            try {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, width, height);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.drawImage(src, 0, 0, width, height, null);
            } finally {
                g.dispose();
            }

            double[][] gray = new double[height][width];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int rgb = scaled.getRGB(x, y);
                    int r = (rgb >> 16) & 0xFF;
                    int gr = (rgb >> 8) & 0xFF;
                    int b = rgb & 0xFF;
                    double luma = 0.299 * r + 0.587 * gr + 0.114 * b;
                    if (luma >= 245.0) {
                        gray[y][x] = 255.0;
                    } else if (luma <= 45.0) {
                        gray[y][x] = 0.0;
                    } else {
                        gray[y][x] = Math.pow(luma / 255.0, 0.75) * 255.0;
                    }
                }
            }

            boolean[][] mono = new boolean[height][width];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    double oldVal = gray[y][x];
                    double newVal = oldVal < 128.0 ? 0.0 : 255.0;
                    mono[y][x] = (newVal == 0.0);
                    double err = oldVal - newVal;
                    if (x + 1 < width) {
                        gray[y][x + 1] += err * (7.0 / 16.0);
                    }
                    if (y + 1 < height) {
                        if (x - 1 >= 0) {
                            gray[y + 1][x - 1] += err * (3.0 / 16.0);
                        }
                        gray[y + 1][x] += err * (5.0 / 16.0);
                        if (x + 1 < width) {
                            gray[y + 1][x + 1] += err * (1.0 / 16.0);
                        }
                    }
                }
            }

            int widthBytes = width / 8;
            ByteArrayOutputStream out = new ByteArrayOutputStream(8 + widthBytes * height + 1);
            out.write(0x1D);
            out.write(0x76);
            out.write(0x30);
            out.write(0x00);
            out.write(widthBytes & 0xFF);
            out.write((widthBytes >> 8) & 0xFF);
            out.write(height & 0xFF);
            out.write((height >> 8) & 0xFF);

            for (int y = 0; y < height; y++) {
                for (int bx = 0; bx < widthBytes; bx++) {
                    int b = 0;
                    int xBase = bx * 8;
                    for (int bit = 0; bit < 8; bit++) {
                        if (mono[y][xBase + bit]) {
                            b |= (1 << (7 - bit));
                        }
                    }
                    out.write(b);
                }
            }
            out.write(0x0A);
            return out.toByteArray();
        } catch (Throwable t) {
            log.warn("Failed to encode ESC/POS raster logo from {}: {}", resourcePath, t.getMessage());
            return new byte[0];
        }
    }

    private void writeln(ByteArrayOutputStream out, String text) {
        write(out, (text + "\n").getBytes(StandardCharsets.US_ASCII));
    }

    private void write(ByteArrayOutputStream out, byte[] bytes) {
        out.writeBytes(bytes);
    }
}
