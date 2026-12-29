package id.kopds.kopkokobow.reporting.domain;

public record ThermalPrinterConfig(
        ConnectionMode mode,
        String usbPrinterName,
        String lanHost,
        int lanPort,
        int defaultCopies,
        boolean showAll11Items,
        boolean autoCut,
        String namaBendahara,
        int defaultKkCopies,
        String namaKetua
) {
    public static final String DEFAULT_BENDAHARA = "I Dewa Putu Ariyoga";
    public static final String DEFAULT_KETUA = "I Gede Suweca";

    public enum ConnectionMode {
        USB_OS("USB / Driver Windows (ESC/POS)"),
        LAN_TCP("LAN / Jaringan (TCP Port 9100)"),
        PDF_ONLY("PDF 80mm Saja");

        private final String label;

        ConnectionMode(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public ThermalPrinterConfig(
            ConnectionMode mode,
            String usbPrinterName,
            String lanHost,
            int lanPort,
            int defaultCopies,
            boolean showAll11Items,
            boolean autoCut,
            String namaBendahara
    ) {
        this(mode, usbPrinterName, lanHost, lanPort, defaultCopies, showAll11Items, autoCut,
                namaBendahara, defaultCopies, DEFAULT_KETUA);
    }

    public static ThermalPrinterConfig defaults() {
        return new ThermalPrinterConfig(
                ConnectionMode.USB_OS,
                "",
                "192.168.1.100",
                9100,
                2,
                true,
                true,
                DEFAULT_BENDAHARA,
                2,
                DEFAULT_KETUA
        );
    }

    public ThermalPrinterConfig {
        if (mode == null) mode = ConnectionMode.USB_OS;
        if (usbPrinterName == null) usbPrinterName = "";
        if (lanHost == null || lanHost.isBlank()) lanHost = "192.168.1.100";
        if (lanPort <= 0 || lanPort > 65535) lanPort = 9100;
        if (defaultCopies < 1) defaultCopies = 1;
        if (defaultCopies > 3) defaultCopies = 3;
        if (namaBendahara == null || namaBendahara.isBlank()) namaBendahara = DEFAULT_BENDAHARA;
        if (defaultKkCopies < 1) defaultKkCopies = 1;
        if (defaultKkCopies > 5) defaultKkCopies = 5;
        if (namaKetua == null || namaKetua.isBlank()) namaKetua = DEFAULT_KETUA;
    }
}
