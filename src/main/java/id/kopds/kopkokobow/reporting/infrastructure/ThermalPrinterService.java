package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.membership.domain.ActiveLoanItem;
import id.kopds.kopkokobow.membership.domain.LoketReceiptSummary;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig.ConnectionMode;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.telemetry.application.TelemetryContext;
import id.kopds.kopkokobow.telemetry.infrastructure.OpenTelemetryConfig.OtelDomainMeters;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.print.Doc;
import javax.print.DocFlavor;
import javax.print.DocPrintJob;
import javax.print.PrintService;
import javax.print.PrintServiceLookup;
import javax.print.SimpleDoc;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

@Service
public class ThermalPrinterService {

    private static final Logger log = LoggerFactory.getLogger(ThermalPrinterService.class);
    private final EscPosReceiptFormatter formatter;
    private final ObjectProvider<OtelDomainMeters> metersProvider;

    public ThermalPrinterService(EscPosReceiptFormatter formatter) {
        this(formatter, null);
    }

    @Autowired
    public ThermalPrinterService(
            EscPosReceiptFormatter formatter,
            ObjectProvider<OtelDomainMeters> metersProvider
    ) {
        this.formatter = formatter;
        this.metersProvider = metersProvider;
    }

    public static Path defaultConfigFile() {
        return Path.of(System.getProperty("user.home", ""), ".kopkokobow", "printer.properties");
    }

    public ThermalPrinterConfig loadConfig() {
        return loadConfig(defaultConfigFile());
    }

    public ThermalPrinterConfig loadConfig(Path file) {
        ThermalPrinterConfig def = ThermalPrinterConfig.defaults();
        if (file == null || !Files.exists(file)) {
            return def;
        }
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
            ConnectionMode mode;
            try {
                mode = ConnectionMode.valueOf(p.getProperty("mode", def.mode().name()).trim());
            } catch (IllegalArgumentException ignored) {
                mode = def.mode();
            }
            int port = parseInt(p.getProperty("lan.port"), def.lanPort());
            int copies = parseInt(p.getProperty("default.copies"), def.defaultCopies());
            boolean showAll = Boolean.parseBoolean(p.getProperty("show.all.items", String.valueOf(def.showAll11Items())));
            boolean autoCut = Boolean.parseBoolean(p.getProperty("auto.cut", String.valueOf(def.autoCut())));
            return new ThermalPrinterConfig(
                    mode,
                    p.getProperty("usb.printer.name", def.usbPrinterName()).trim(),
                    p.getProperty("lan.host", def.lanHost()).trim(),
                    port,
                    copies,
                    showAll,
                    autoCut,
                    p.getProperty("bendahara.name", def.namaBendahara()).trim()
            );
        } catch (IOException ex) {
            log.warn("Gagal membaca konfigurasi printer {}: {}", file, ex.getMessage());
            return def;
        }
    }

    public void saveConfig(ThermalPrinterConfig cfg) throws IOException {
        saveConfig(defaultConfigFile(), cfg);
    }

    public void saveConfig(Path file, ThermalPrinterConfig cfg) throws IOException {
        Path parent = file.getParent();
        if (parent != null) Files.createDirectories(parent);
        Properties p = new Properties();
        p.setProperty("mode", cfg.mode().name());
        p.setProperty("usb.printer.name", cfg.usbPrinterName());
        p.setProperty("lan.host", cfg.lanHost());
        p.setProperty("lan.port", String.valueOf(cfg.lanPort()));
        p.setProperty("default.copies", String.valueOf(cfg.defaultCopies()));
        p.setProperty("show.all.items", String.valueOf(cfg.showAll11Items()));
        p.setProperty("auto.cut", String.valueOf(cfg.autoCut()));
        p.setProperty("bendahara.name", cfg.namaBendahara());
        try (OutputStream out = Files.newOutputStream(file)) {
            p.store(out, "Koperasi DHS Thermal Printer Configuration (Iware XH-80UL)");
        }
    }

    public List<String> listInstalledPrinters() {
        List<String> names = new ArrayList<>();
        try {
            PrintService[] services = PrintServiceLookup.lookupPrintServices(null, null);
            if (services != null) {
                for (PrintService s : services) {
                    names.add(s.getName());
                }
            }
        } catch (Exception ex) {
            log.warn("Tidak dapat membaca daftar printer OS: {}", ex.getMessage());
        }
        return names;
    }

    public String describeActivePrinter() {
        ThermalPrinterConfig cfg = loadConfig();
        return switch (cfg.mode()) {
            case USB_OS -> cfg.usbPrinterName().isBlank()
                    ? "USB: Printer default OS (belum dipilih)"
                    : "USB: " + cfg.usbPrinterName();
            case LAN_TCP -> "LAN: " + cfg.lanHost() + ":" + cfg.lanPort();
            case PDF_ONLY -> "PDF 80mm Saja";
        };
    }

    public String previewText(ThermalReceiptData data, int copyNumber, boolean showAll11Items) {
        return formatter.formatPlainTextPreview(data, copyNumber, showAll11Items);
    }

    public void printEscPos(ThermalReceiptData data, int copies, boolean showAll11Items) {
        ThermalPrinterConfig cfg = loadConfig();
        byte[] bytes = formatter.formatBytes(data, copies, showAll11Items, cfg.autoCut());
        sendRawBytes(cfg, bytes);
    }

    public String previewMemberExitText(MemberExitInvoiceData data, int copyNumber) {
        return formatter.formatMemberExitPreview(data, copyNumber);
    }

    public void printMemberExitEscPos(MemberExitInvoiceData data, int copies) {
        ThermalPrinterConfig cfg = loadConfig();
        byte[] bytes = formatter.formatMemberExitBytes(data, copies, cfg.autoCut());
        sendRawBytes(cfg, bytes);
    }

    public void printTestReceipt() {
        ThermalPrinterConfig cfg = loadConfig();
        byte[] bytes = formatter.formatTestPageBytes(describeActivePrinter(), cfg.autoCut());
        sendRawBytes(cfg, bytes);
    }

    private void sendRawBytes(ThermalPrinterConfig cfg, byte[] bytes) {
        String targetLabel = cfg.mode() == ConnectionMode.LAN_TCP
                ? cfg.lanHost() + ":" + cfg.lanPort()
                : (cfg.mode() == ConnectionMode.USB_OS ? cfg.usbPrinterName() : "PDF_ONLY");
        TelemetryContext.tagPrinter(cfg.mode().name(), targetLabel);
        OtelDomainMeters meters = metersProvider == null ? null : metersProvider.getIfAvailable();

        try {
            switch (cfg.mode()) {
                case PDF_ONLY -> throw new DomainException(
                        "Mode printer saat ini diatur ke 'PDF 80mm Saja'. Gunakan tombol Download PDF 80mm atau ubah mode ke USB/LAN di Pengaturan."
                );
                case LAN_TCP -> {
                    try (Socket socket = new Socket()) {
                        socket.connect(new InetSocketAddress(cfg.lanHost(), cfg.lanPort()), 3000);
                        OutputStream os = socket.getOutputStream();
                        os.write(bytes);
                        os.flush();
                    } catch (IOException ex) {
                        throw new DomainException(
                                "Gagal terhubung ke printer LAN " + cfg.lanHost() + ":" + cfg.lanPort()
                                        + ". Pastikan Iware XH-80UL menyala dan satu jaringan. (" + ex.getMessage() + ")"
                        );
                    }
                }
                case USB_OS -> {
                    PrintService target = findPrintService(cfg.usbPrinterName());
                    if (target == null) {
                        throw new DomainException(
                                "Printer thermal '" + (cfg.usbPrinterName().isBlank() ? "(default)" : cfg.usbPrinterName())
                                        + "' tidak ditemukan. Sambungkan Iware XH-80UL atau gunakan tombol Download PDF 80mm."
                        );
                    }
                    try {
                        DocPrintJob job = target.createPrintJob();
                        Doc doc = new SimpleDoc(bytes, DocFlavor.BYTE_ARRAY.AUTOSENSE, null);
                        job.print(doc, null);
                    } catch (Exception ex) {
                        throw new DomainException("Gagal mencetak ke printer '" + target.getName() + "': " + ex.getMessage());
                    }
                }
            }
            if (meters != null) meters.recordPrinterJob(cfg.mode().name(), true);
        } catch (RuntimeException ex) {
            if (meters != null) meters.recordPrinterJob(cfg.mode().name(), false);
            TelemetryContext.recordError(ex, "printer_error");
            log.warn("Kesalahan printer thermal ({} -> {}): {}", cfg.mode(), targetLabel, ex.getMessage());
            throw ex;
        }
    }

    private PrintService findPrintService(String desiredName) {
        try {
            if (desiredName == null || desiredName.isBlank()) {
                return PrintServiceLookup.lookupDefaultPrintService();
            }
            PrintService[] services = PrintServiceLookup.lookupPrintServices(null, null);
            if (services == null || services.length == 0) return null;
            String needle = desiredName.trim().toLowerCase(Locale.ROOT);
            for (PrintService s : services) {
                if (s.getName().equalsIgnoreCase(desiredName.trim())) return s;
            }
            for (PrintService s : services) {
                if (s.getName().toLowerCase(Locale.ROOT).contains(needle)) return s;
            }
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    public ThermalReceiptData fromLoketReceipt(
            LoketReceiptSummary receipt, Member member, List<ActiveLoanItem> activeLoans
    ) {
        ThermalPrinterConfig cfg = loadConfig();
        boolean hasLoan = (activeLoans != null && !activeLoans.isEmpty())
                || receipt.totalPokokPinjaman().isPositive()
                || receipt.totalBungaPinjaman().isPositive();
        LocalDate tglRealisasi = null;
        Money pokokPinj = Money.ZERO;
        Integer tenor = null;
        String angsKeText = "-";
        String sisaText = "-";

        if (activeLoans != null && !activeLoans.isEmpty()) {
            ActiveLoanItem loan = activeLoans.getFirst();
            tglRealisasi = loan.tglRealisasi();
            pokokPinj = loan.pokokAwal();
            tenor = loan.tenorBulan();
            long atb = loan.atbBulanan().isPositive()
                    ? loan.atbBulanan().rupiah()
                    : (loan.tenorBulan() > 0 ? Math.round((double) loan.pokokAwal().rupiah() / loan.tenorBulan()) : 0L);
            long paidPrincipal = Math.max(0L, loan.pokokAwal().rupiah() - loan.sisaPokok().rupiah());
            int angsKe = (paidPrincipal > 0 && atb > 0)
                    ? Math.min(loan.tenorBulan(), Math.max(1, (int) Math.round((double) paidPrincipal / atb)))
                    : 0;
            int sisaAngs = Math.max(0, loan.tenorBulan() - angsKe);
            angsKeText = angsKe > 0 ? angsKe + "x" : "-";
            sisaText = sisaAngs + "x (" + loan.sisaPokok().formatPlain() + ")";
        }

        LocalDate payDate = receipt.payDate() == null ? LocalDate.now() : receipt.payDate();
        String method = AccountCode.BANK_BRI.code().equals(receipt.cashAccountCode()) ? "Bank BRI" : "Kas Tunai";
        String months = "-".equals(receipt.formattedMonths()) ? "" : receipt.formattedMonths();

        return new ThermalReceiptData(
                receipt.voucherNo(),
                payDate,
                payDate.plusDays(1),
                member != null ? member.noAnggota().value() : receipt.memberNoAnggota(),
                member != null ? member.nama() : receipt.memberName(),
                method,
                hasLoan,
                tglRealisasi,
                pokokPinj,
                tenor,
                Money.ZERO,
                receipt.totalWajib(),
                receipt.totalDauk(),
                receipt.totalPokokPinjaman(),
                receipt.totalBungaPinjaman(),
                Money.ZERO, 0.0,
                Money.ZERO, 0.0,
                Money.ZERO, 0.0,
                receipt.simpananSukarela(),
                angsKeText,
                sisaText,
                months,
                cfg.namaBendahara()
        );
    }

    public ThermalReceiptData fromLoanDisbursement(LoanApplication loan) {
        ThermalPrinterConfig cfg = loadConfig();
        LocalDate payDate = loan.tglRealisasi() != null ? loan.tglRealisasi()
                : (loan.tglPengajuan() != null ? loan.tglPengajuan() : LocalDate.now());
        String method = AccountCode.BANK_BRI.code().equals(loan.cashAccountCode()) ? "Bank BRI" : "Kas Tunai";
        return new ThermalReceiptData(
                loan.noPk(),
                payDate,
                payDate.plusDays(1),
                loan.noAnggota(),
                loan.memberNama(),
                method,
                true,
                payDate,
                loan.pokokAwal(),
                loan.tenorBulan(),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                loan.deductions().potonganAdm(), loan.deductions().admPersen(),
                loan.deductions().potonganSwk(), loan.deductions().swkPersen(),
                loan.deductions().potonganAsuransi(), loan.deductions().asuransiPersen(),
                loan.deductions().potonganSukarela(),
                "-",
                loan.tenorBulan() + "x (" + loan.sisaPokok().formatPlain() + ")",
                "",
                cfg.namaBendahara()
        );
    }

    private int parseInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
