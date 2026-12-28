package id.kopds.kopkokobow.desktop;

import id.kopds.kopkokobow.settings.infrastructure.DatabaseConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.UIManager;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Helper for desktop-mode startup behaviors (single-instance check, first-run
 * database configuration dialog, system tray controls, and native browser app launch).
 */
public final class DesktopShellSupport {

    private static final Logger log = LoggerFactory.getLogger(DesktopShellSupport.class);
    private static final int DEFAULT_PORT = 18080;
    private static TrayIcon activeTrayIcon;

    private DesktopShellSupport() {}

    public static boolean isDesktopModeEnabled(String[] args) {
        if ("true".equalsIgnoreCase(System.getProperty("java.awt.headless"))) {
            return false;
        }
        if ("false".equalsIgnoreCase(System.getProperty("kopkokobow.desktop.auto-open"))) {
            return false;
        }
        if (args != null) {
            for (String arg : args) {
                if ("--kopkokobow.desktop.auto-open=false".equalsIgnoreCase(arg)) {
                    return false;
                }
            }
        }
        return true;
    }

    public static int resolveServerPort(String[] args) {
        if (args != null) {
            for (String arg : args) {
                if (arg != null && arg.startsWith("--server.port=")) {
                    String value = arg.substring("--server.port=".length()).trim();
                    Integer parsed = parsePort(value);
                    if (parsed != null) return parsed;
                }
            }
        }
        Integer sysPort = parsePort(System.getProperty("server.port"));
        return sysPort != null ? sysPort : DEFAULT_PORT;
    }

    private static Integer parsePort(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            int p = Integer.parseInt(raw.trim());
            return (p > 0 && p <= 65535) ? p : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static boolean isServerAlreadyRunning(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 300);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    public static boolean ensureDatabaseConfiguredOrPrompt() {
        if (DatabaseConfig.hasConfiguredJdbcUrl()) {
            return true;
        }
        if (GraphicsEnvironment.isHeadless()) {
            return true;
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Keep default Swing look and feel
        }

        String configPath = DatabaseConfig.defaultConfigFile().toString();
        String currentInput = "";
        String errorText = null;

        while (true) {
            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));

            JLabel intro = new JLabel(
                    "<html><b>Selamat datang di Koperasi Dana Hidup Sejahtera (DHS)!</b><br>"
                            + "Masukkan URL koneksi database CockroachDB / PostgreSQL untuk pertama kali.<br>"
                            + "URL akan disimpan otomatis di:<br>"
                            + "<code>" + escapeHtml(configPath) + "</code></html>"
            );
            panel.add(intro);
            panel.add(Box.createVerticalStrut(10));

            JLabel fieldLabel = new JLabel("JDBC Database URL:");
            fieldLabel.setFont(fieldLabel.getFont().deriveFont(Font.BOLD));
            panel.add(fieldLabel);
            panel.add(Box.createVerticalStrut(4));

            JTextField urlField = new JTextField(currentInput, 46);
            urlField.setMaximumSize(new Dimension(560, 28));
            panel.add(urlField);
            panel.add(Box.createVerticalStrut(4));

            JLabel hint = new JLabel(
                    "<html><small>Contoh: jdbc:postgresql://host:26257/kopdsdev?sslmode=verify-full&amp;user=...&amp;password=...</small></html>"
            );
            panel.add(hint);

            if (errorText != null) {
                panel.add(Box.createVerticalStrut(6));
                JLabel errLabel = new JLabel("<html><font color='#b91c1c'>" + escapeHtml(errorText) + "</font></html>");
                panel.add(errLabel);
            }

            Object[] options = {"Simpan & Jalankan", "Batal"};
            int choice = JOptionPane.showOptionDialog(
                    null,
                    panel,
                    "Pengaturan Awal Database — Koperasi DHS",
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE,
                    null,
                    options,
                    options[0]
            );

            if (choice != JOptionPane.OK_OPTION) {
                return false;
            }

            currentInput = urlField.getText() == null ? "" : urlField.getText().trim();
            try {
                DatabaseConfig.saveJdbcUrl(currentInput);
                return true;
            } catch (IllegalArgumentException ex) {
                errorText = ex.getMessage();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(
                        null,
                        "Gagal menyimpan file konfigurasi:\n" + configPath + "\n\nDetail: " + ex.getMessage(),
                        "Gagal Menyimpan Konfigurasi",
                        JOptionPane.ERROR_MESSAGE
                );
                return false;
            }
        }
    }

    public static void openAppWindow(String url) {
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("win")) {
                List<String> candidates = new ArrayList<>(List.of(
                        "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe",
                        "C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe",
                        "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
                        "C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe"
                ));
                String localAppData = System.getenv("LOCALAPPDATA");
                if (localAppData != null && !localAppData.isBlank()) {
                    candidates.add(localAppData + "\\Google\\Chrome\\Application\\chrome.exe");
                    candidates.add(localAppData + "\\Microsoft\\Edge\\Application\\msedge.exe");
                }
                for (String browser : candidates) {
                    if (new File(browser).exists()) {
                        new ProcessBuilder(browser, "--app=" + url).start();
                        return;
                    }
                }
                try {
                    new ProcessBuilder("cmd", "/c", "start", "", url).start();
                    return;
                } catch (Exception ignored) {
                    // Fall through to Desktop.browse
                }
            } else if (os.contains("mac")) {
                List<String> appBrowsers = List.of(
                        "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
                        "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
                        "/Applications/Brave Browser.app/Contents/MacOS/Brave Browser"
                );
                for (String browser : appBrowsers) {
                    if (new File(browser).exists()) {
                        new ProcessBuilder(browser, "--app=" + url).start();
                        return;
                    }
                }
                new ProcessBuilder("open", url).start();
                return;
            }

            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception e) {
            log.warn("Tidak dapat membuka jendela desktop otomatis. Buka manual: {}", url);
        }
    }

    public static synchronized void installSystemTray(String url, Runnable shutdownAction) {
        installSystemTray(url, null, null, shutdownAction);
    }

    public static synchronized void installSystemTray(
            String url,
            Runnable exportTelemetryAction,
            Runnable openLogsAction,
            Runnable shutdownAction
    ) {
        if (GraphicsEnvironment.isHeadless() || !SystemTray.isSupported()) {
            return;
        }
        if (activeTrayIcon != null) {
            return;
        }
        try (InputStream in = DesktopShellSupport.class.getResourceAsStream("/icons/koperasi-dhs-tray.png")) {
            if (in == null) {
                log.warn("Ikon system tray /icons/koperasi-dhs-tray.png tidak ditemukan.");
                return;
            }
            Image image = ImageIO.read(in);
            if (image == null) {
                log.warn("Gagal membaca gambar ikon system tray.");
                return;
            }

            PopupMenu menu = new PopupMenu();

            MenuItem openItem = new MenuItem("Buka Koperasi DHS");
            openItem.addActionListener(e -> openAppWindow(url));
            menu.add(openItem);

            if (exportTelemetryAction != null || openLogsAction != null) {
                menu.addSeparator();
            }
            if (exportTelemetryAction != null) {
                MenuItem exportItem = new MenuItem("Simpan Paket Telemetri (.zip)");
                exportItem.addActionListener(e -> new Thread(exportTelemetryAction, "tray-telemetry-export").start());
                menu.add(exportItem);
            }
            if (openLogsAction != null) {
                MenuItem logsItem = new MenuItem("Buka Folder Log");
                logsItem.addActionListener(e -> openLogsAction.run());
                menu.add(logsItem);
            }

            menu.addSeparator();

            MenuItem exitItem = new MenuItem("Keluar (Matikan Aplikasi)");
            exitItem.addActionListener(e -> {
                removeSystemTray();
                shutdownAction.run();
            });
            menu.add(exitItem);

            TrayIcon trayIcon = new TrayIcon(image, "Koperasi DHS — Berjalan di " + url, menu);
            trayIcon.setImageAutoSize(true);
            trayIcon.addActionListener(e -> openAppWindow(url));

            SystemTray.getSystemTray().add(trayIcon);
            activeTrayIcon = trayIcon;
        } catch (Exception e) {
            log.warn("Gagal memasang ikon system tray: {}", e.getMessage());
        }
    }

    public static void openFolder(Path folder) {
        if (folder == null) return;
        try {
            Files.createDirectories(folder);
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(folder.toFile());
                return;
            }
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", folder.toAbsolutePath().toString()).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", folder.toAbsolutePath().toString()).start();
            }
        } catch (Exception ex) {
            log.warn("Gagal membuka folder {}: {}", folder, ex.getMessage());
        }
    }

    public static synchronized void removeSystemTray() {
        if (activeTrayIcon != null && SystemTray.isSupported()) {
            SystemTray.getSystemTray().remove(activeTrayIcon);
            activeTrayIcon = null;
        }
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
