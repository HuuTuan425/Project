package com.vuhuutuan.Project.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.UIManager;
import java.awt.AWTException;
import java.awt.Color;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

/**
 * Chạy ứng dụng như một phần mềm trên máy tính (bản cài đặt .exe):
 * mở trong cửa sổ riêng (chế độ ứng dụng của Microsoft Edge), có biểu tượng ở khay hệ thống,
 * hỏi thông tin cơ sở dữ liệu ở lần chạy đầu và tự tắt khi không còn cửa sổ nào mở.
 * Chỉ bật khi có -Dapp.desktop=true (do trình cài đặt thêm vào); chạy bình thường hoặc trên Render thì không ảnh hưởng.
 */
@Component
public class DesktopLauncher {
    private static final Logger logger = LoggerFactory.getLogger(DesktopLauncher.class);
    private static final String TITLE = "Quản lý siêu thị";
    private static final int PORT = 8081;
    private static final String URL = "http://localhost:" + PORT + "/";
    /** Trang khung chứa các trang khác, để thanh tiêu đề cửa sổ không hiện vòng xoay và tên trang. */
    private static final String WINDOW_URL = URL + "desktop/khung";
    /** Các trang gửi tín hiệu mỗi 20 giây; trình duyệt có thể giãn xuống 1 phút khi cửa sổ thu nhỏ. */
    private static final long NO_WINDOW_TIMEOUT_MS = 150_000;

    private static volatile long lastHeartbeat;
    private static TrayIcon trayIcon;

    public static boolean isDesktop() {
        return Boolean.getBoolean("app.desktop");
    }

    /** Thư mục dữ liệu riêng của phần mềm, không bị xóa khi cài bản mới: %APPDATA%\SieuThi. */
    public static Path dataDir() {
        String appData = System.getenv("APPDATA");
        return Path.of(appData != null ? appData : System.getProperty("user.home"), "SieuThi");
    }

    /**
     * Gọi trước khi Spring khởi động. Trả về false nếu không cần khởi động
     * (người dùng hủy cấu hình, hoặc phần mềm đang chạy sẵn nên chỉ cần mở thêm cửa sổ).
     */
    public static boolean prepare() {
        if (!isDesktop()) {
            return true;
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Giao diện mặc định của Java vẫn dùng được.
        }
        if (isPortInUse()) {
            openWindow(WINDOW_URL);
            return false;
        }

        Path dir = dataDir();
        Path config = dir.resolve("sieuthi.properties");
        try {
            Files.createDirectories(dir.resolve("logs"));
            copyBundledConfigIfMissing(config);
        } catch (IOException exception) {
            showError("Không tạo được thư mục dữ liệu:\n" + dir + "\n\n" + exception.getMessage());
            return false;
        }
        if (!isConfigured(config) && !askDatabaseSettings(config)) {
            return false;
        }

        System.setProperty("spring.config.additional-location", "optional:file:" + config);
        System.setProperty("logging.file.name", dir.resolve("logs").resolve("sieuthi.log").toString());
        System.setProperty("server.port", String.valueOf(PORT));
        System.setProperty("MAX_UPLOAD_SIZE", "1GB");
        installTrayIcon();
        UpdateChecker.start();
        openWindow(writeLoadingPage(dir).toUri().toString());
        return true;
    }

    /** Spring không khởi động được (thường do sai thông tin hoặc mất kết nối cơ sở dữ liệu). */
    public static void startupFailed(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        logger.error("Phần mềm không khởi động được", error);
        int choice = JOptionPane.showOptionDialog(null,
                "Phần mềm không khởi động được, thường do không kết nối được cơ sở dữ liệu\n"
                        + "(sai thông tin, mất Internet hoặc cơ sở dữ liệu đang tắt).\n\n"
                        + "Chi tiết: " + shorten(root.getClass().getSimpleName() + ": " + root.getMessage()) + "\n\n"
                        + "Nhật ký: " + dataDir().resolve("logs").resolve("sieuthi.log"),
                TITLE, JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null,
                new Object[]{"Sửa thông tin cơ sở dữ liệu", "Đóng"}, "Đóng");
        if (choice == 0 && askDatabaseSettings(dataDir().resolve("sieuthi.properties"))) {
            JOptionPane.showMessageDialog(null, "Đã lưu. Hãy mở lại phần mềm.", TITLE,
                    JOptionPane.INFORMATION_MESSAGE);
        }
        System.exit(1);
    }

    /** Một trang trong cửa sổ phần mềm vừa gửi tín hiệu "vẫn đang mở". */
    public static void heartbeat() {
        if (lastHeartbeat == 0) {
            logger.info("Cửa sổ phần mềm đã kết nối.");
        }
        lastHeartbeat = System.currentTimeMillis();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        if (!isDesktop()) {
            return;
        }
        if (trayIcon != null) {
            trayIcon.setToolTip(TITLE + " – đang chạy");
        }
        // Tự tắt khi đã lâu không còn cửa sổ nào mở (người dùng đã đóng cửa sổ phần mềm).
        Thread watcher = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(15_000);
                } catch (InterruptedException exception) {
                    return;
                }
                long last = lastHeartbeat;
                if (last > 0 && System.currentTimeMillis() - last > NO_WINDOW_TIMEOUT_MS) {
                    logger.info("Không còn cửa sổ nào mở: tắt phần mềm.");
                    System.exit(0);
                }
            }
        }, "desktop-window-watcher");
        watcher.setDaemon(true);
        watcher.start();
    }

    // ---------- Cấu hình cơ sở dữ liệu ----------

    /** Bộ cài có thể kèm sẵn file cấu hình (packaging/sieuthi.properties): chép sang thư mục dữ liệu ở lần đầu. */
    private static void copyBundledConfigIfMissing(Path config) throws IOException {
        String bundled = System.getProperty("app.desktop.config");
        if (Files.exists(config) || bundled == null) {
            return;
        }
        Path source = Path.of(bundled);
        if (Files.exists(source) && isConfigured(source)) {
            Files.copy(source, config);
        }
    }

    private static Properties load(Path file) {
        Properties properties = new Properties();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(reader);
            } catch (IOException exception) {
                logger.warn("Không đọc được {}", file);
            }
        }
        return properties;
    }

    private static boolean isConfigured(Path config) {
        Properties properties = load(config);
        String url = properties.getProperty("spring.datasource.url", "").trim();
        return url.startsWith("jdbc:mysql://") && !url.contains("HOST:PORT")
                && !properties.getProperty("spring.datasource.username", "").isBlank()
                && !properties.getProperty("spring.datasource.password", "").isBlank();
    }

    /** Hộp thoại nhập thông tin cơ sở dữ liệu. Trả về false nếu người dùng bấm Hủy. */
    private static boolean askDatabaseSettings(Path config) {
        Properties current = load(config);
        JTextField url = new JTextField(current.getProperty("spring.datasource.url", ""), 48);
        JTextField username = new JTextField(current.getProperty("spring.datasource.username", ""), 48);
        JPasswordField password = new JPasswordField(current.getProperty("spring.datasource.password", ""), 48);

        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(3, 0, 3, 0);
        panel.add(new JLabel("<html>Nhập thông tin cơ sở dữ liệu (giống các biến <b>DB_URL</b>, <b>DB_USERNAME</b>, "
                + "<b>DB_PASSWORD</b><br>trong mục Environment của Render). Chỉ cần nhập một lần.</html>"), c);
        panel.add(new JLabel("Địa chỉ cơ sở dữ liệu (DB_URL)"), c);
        panel.add(url, c);
        panel.add(new JLabel("Tên đăng nhập (DB_USERNAME)"), c);
        panel.add(username, c);
        panel.add(new JLabel("Mật khẩu (DB_PASSWORD)"), c);
        panel.add(password, c);

        while (true) {
            int result = JOptionPane.showConfirmDialog(null, panel, TITLE + " – Cấu hình cơ sở dữ liệu",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return false;
            }
            String urlValue = url.getText().trim();
            String userValue = username.getText().trim();
            String passwordValue = new String(password.getPassword()).trim();
            if (!urlValue.startsWith("jdbc:mysql://") || userValue.isEmpty() || passwordValue.isEmpty()) {
                JOptionPane.showMessageDialog(null,
                        "Vui lòng nhập đủ 3 ô. Địa chỉ cơ sở dữ liệu phải bắt đầu bằng jdbc:mysql://",
                        TITLE, JOptionPane.WARNING_MESSAGE);
                continue;
            }
            current.setProperty("spring.datasource.url", urlValue);
            current.setProperty("spring.datasource.username", userValue);
            current.setProperty("spring.datasource.password", passwordValue);
            current.setProperty("spring.jpa.show-sql", "false");
            try (Writer writer = Files.newBufferedWriter(config, StandardCharsets.UTF_8)) {
                current.store(writer, "Cau hinh co so du lieu cua phan mem Quan ly sieu thi");
                return true;
            } catch (IOException exception) {
                showError("Không lưu được cấu hình vào " + config + "\n" + exception.getMessage());
                return false;
            }
        }
    }

    // ---------- Cửa sổ phần mềm ----------

    /** Mở trang trong cửa sổ riêng kiểu ứng dụng (không thanh địa chỉ, không tab). */
    private static void openWindow(String url) {
        String programFiles86 = System.getenv("ProgramFiles(x86)");
        String programFiles = System.getenv("ProgramFiles");
        String localAppData = System.getenv("LOCALAPPDATA");
        List<Path> browsers = new java.util.ArrayList<>();
        for (String base : new String[]{programFiles86, programFiles, localAppData}) {
            if (base != null) {
                browsers.add(Path.of(base, "Microsoft", "Edge", "Application", "msedge.exe"));
            }
        }
        for (String base : new String[]{programFiles, programFiles86, localAppData}) {
            if (base != null) {
                browsers.add(Path.of(base, "Google", "Chrome", "Application", "chrome.exe"));
            }
        }
        for (Path browser : browsers) {
            if (Files.exists(browser)) {
                try {
                    new ProcessBuilder(browser.toString(),
                            "--app=" + url,
                            // Hồ sơ riêng: tách khỏi trình duyệt thường ngày, không lẫn tiện ích
                            "--user-data-dir=" + dataDir().resolve("window"),
                            "--disable-extensions",
                            "--accept-lang=vi-VN,vi,en",
                            "--no-first-run",
                            "--no-default-browser-check",
                            "--window-size=1366,820").start();
                    return;
                } catch (IOException exception) {
                    logger.warn("Không mở được {}", browser);
                }
            }
        }
        // Không có Edge/Chrome: mở bằng trình duyệt mặc định.
        try {
            new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
        } catch (IOException exception) {
            showError("Không mở được cửa sổ phần mềm. Hãy mở trình duyệt và vào " + URL);
        }
    }

    /** Màn hình chờ trong lúc phần mềm khởi động; tự chuyển vào trang đăng nhập khi sẵn sàng. */
    private static Path writeLoadingPage(Path dir) {
        Path page = dir.resolve("dang-khoi-dong.html");
        String html = """
                <!DOCTYPE html>
                <html lang="vi"><head><meta charset="UTF-8"><title>&#8206;</title>
                <style>
                  body{margin:0;height:100vh;display:flex;align-items:center;justify-content:center;
                       font-family:"Segoe UI",Arial,sans-serif;background:#f4f5f7;color:#1f2937}
                  .box{text-align:center}
                  .logo{width:64px;height:64px;margin:0 auto 18px;border-radius:16px;background:#f97316;
                        color:#fff;font:700 34px/64px "Segoe UI",Arial,sans-serif}
                  .spin{width:34px;height:34px;margin:22px auto 0;border:4px solid #fed7aa;
                        border-top-color:#f97316;border-radius:50%;animation:s 0.9s linear infinite}
                  @keyframes s{to{transform:rotate(360deg)}}
                  p{color:#6b7280}
                </style></head>
                <body><div class="box">
                  <div class="logo">S</div>
                  <h2>Quản lý siêu thị</h2>
                  <p>Đang khởi động phần mềm, vui lòng chờ trong giây lát…</p>
                  <div class="spin"></div>
                </div>
                <script>
                  const target = "__URL__";
                  const check = () => fetch(target + "desktop/heartbeat", {mode: "no-cors", cache: "no-store"})
                      .then(() => location.replace(target + "desktop/khung"))
                      .catch(() => setTimeout(check, 1000));
                  check();
                </script></body></html>
                """.replace("__URL__", URL);
        try {
            Files.writeString(page, html, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            logger.warn("Không ghi được trang chờ: {}", exception.getMessage());
            return Path.of(URL);
        }
        return page;
    }

    // ---------- Biểu tượng ở khay hệ thống ----------

    private static void installTrayIcon() {
        if (!SystemTray.isSupported()) {
            return;
        }
        PopupMenu menu = new PopupMenu();
        MenuItem open = new MenuItem("Mở phần mềm");
        open.addActionListener(event -> openWindow(WINDOW_URL));
        MenuItem settings = new MenuItem("Cấu hình cơ sở dữ liệu...");
        settings.addActionListener(event -> {
            if (askDatabaseSettings(dataDir().resolve("sieuthi.properties"))) {
                JOptionPane.showMessageDialog(null, "Đã lưu. Thoát rồi mở lại phần mềm để áp dụng.",
                        TITLE, JOptionPane.INFORMATION_MESSAGE);
            }
        });
        MenuItem exit = new MenuItem("Thoát");
        exit.addActionListener(event -> System.exit(0));
        menu.add(open);
        menu.add(settings);
        menu.addSeparator();
        menu.add(exit);

        trayIcon = new TrayIcon(createIcon(), TITLE + " – đang khởi động...", menu);
        trayIcon.setImageAutoSize(true);
        trayIcon.addActionListener(event -> openWindow(WINDOW_URL));
        try {
            SystemTray.getSystemTray().add(trayIcon);
        } catch (AWTException exception) {
            trayIcon = null;
        }
    }

    private static BufferedImage createIcon() {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0xF9, 0x73, 0x16));
        g.fillRoundRect(0, 0, 64, 64, 18, 18);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Segoe UI", Font.BOLD, 44));
        var metrics = g.getFontMetrics();
        g.drawString("S", (64 - metrics.stringWidth("S")) / 2, (64 - metrics.getHeight()) / 2 + metrics.getAscent());
        g.dispose();
        return image;
    }

    // ---------- Tiện ích ----------

    private static boolean isPortInUse() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", PORT), 300);
            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    private static void showError(String message) {
        JOptionPane.showMessageDialog(null, message, TITLE, JOptionPane.ERROR_MESSAGE);
    }

    private static String shorten(String text) {
        return text.length() <= 300 ? text : text.substring(0, 300) + "…";
    }
}
