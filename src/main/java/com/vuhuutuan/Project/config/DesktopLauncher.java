package com.vuhuutuan.Project.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.data.repository.Repository;
import org.springframework.stereotype.Component;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.UIManager;
import java.awt.AWTException;
import java.awt.CheckboxMenuItem;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chạy ứng dụng như một phần mềm trên máy tính (bản cài đặt .exe):
 * mở trong cửa sổ riêng (chế độ ứng dụng của Microsoft Edge), có biểu tượng ở khay hệ thống,
 * hỏi thông tin cơ sở dữ liệu ở lần chạy đầu. Đóng cửa sổ thì phần mềm vẫn chạy ngầm ở khay hệ thống,
 * và mặc định chạy ngầm sẵn khi mở máy, nên bấm vào biểu tượng là mở được ngay.
 * Chỉ bật khi có -Dapp.desktop=true (do trình cài đặt thêm vào); chạy bình thường hoặc trên Render thì không ảnh hưởng.
 */
@Component
public class DesktopLauncher {
    private static final Logger logger = LoggerFactory.getLogger(DesktopLauncher.class);
    private static final String TITLE = "Quản lý siêu thị";
    private static final int PORT = Integer.getInteger("app.desktop.port", 8081);
    private static final String URL = "http://localhost:" + PORT + "/";
    /** Trang khung chứa các trang khác, để thanh tiêu đề cửa sổ không hiện vòng xoay và tên trang. */
    private static final String WINDOW_URL = URL + "desktop/khung";
    /** Tham số khi Windows tự chạy phần mềm lúc mở máy: khởi động ngầm, chưa mở cửa sổ. */
    private static final String BACKGROUND_ARGUMENT = "--chay-nen";
    private static final String RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    private static final String RUN_VALUE = "SieuThi";
    private static final String AUTOSTART_OPTION = "chay-cung-windows";
    private static final String STARTING = "Đang khởi động phần mềm, vui lòng chờ trong giây lát…";

    private static volatile boolean ready;
    /** Đang chờ mạng và máy đã có sẵn dữ liệu để bán khi mất mạng: màn hình chờ hiện nút vào bán. */
    private static volatile boolean offlineSelling;
    private static volatile boolean windowSeen;
    private static TrayIcon trayIcon;
    /** Giữ khóa suốt lúc chạy để bấm mở nhiều lần không khởi động thêm phần mềm thứ hai. */
    private static FileLock runningLock;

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
    public static boolean prepare(String[] args) {
        if (!isDesktop()) {
            return true;
        }
        boolean background = List.of(args).contains(BACKGROUND_ARGUMENT);
        if (isPortInUse()) {
            if (!background) {
                openWindow(WINDOW_URL);
            }
            return false;
        }
        Path dir = dataDir();
        try {
            Files.createDirectories(dir.resolve("logs"));
            if (!lockSingleInstance(dir)) {
                // Lần bấm trước đang khởi động dở: chỉ mở màn hình chờ của lần đó.
                if (!background) {
                    openWindow(loadingPage(dir).toUri().toString());
                }
                return false;
            }
            copyBundledConfigIfMissing(dir.resolve("sieuthi.properties"));
        } catch (IOException exception) {
            showError("Không tạo được thư mục dữ liệu:\n" + dir + "\n\n" + exception.getMessage());
            return false;
        }

        // Mở màn hình chờ trước mọi việc khác để người dùng thấy phần mềm phản hồi ngay.
        Path config = dir.resolve("sieuthi.properties");
        showStatus(STARTING);
        boolean loadingPageReady = writeLoadingPage(dir);
        if (!background && isConfigured(config)) {
            openWindow(loadingPageReady ? loadingPage(dir).toUri().toString() : URL);
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Giao diện mặc định của Java vẫn dùng được.
        }
        if (!isConfigured(config)) {
            if (background || !askDatabaseSettings(config)) {
                return false;
            }
            openWindow(loadingPageReady ? loadingPage(dir).toUri().toString() : URL);
        }

        System.setProperty("spring.config.additional-location", "optional:file:" + config);
        System.setProperty("logging.file.name", dir.resolve("logs").resolve("sieuthi.log").toString());
        System.setProperty("server.port", String.valueOf(PORT));
        System.setProperty("MAX_UPLOAD_SIZE", "1GB");
        // Chạy ngầm cả ngày: chỉ giữ một kết nối chờ sẵn, và không đọc lại các trang giao diện mỗi lần mở.
        System.setProperty("spring.datasource.hikari.minimum-idle", "1");
        // Mất mạng thì báo lỗi sau 10 giây thay vì 30, để thu ngân chuyển sang bán khi mất mạng sớm.
        System.setProperty("spring.datasource.hikari.connection-timeout", "10000");
        System.setProperty("spring.thymeleaf.cache", "true");
        // Mở cửa sổ trước, chuẩn bị các câu truy vấn sau (xem warmUp): bước này chiếm gần nửa thời gian khởi động.
        System.setProperty("spring.data.jpa.repositories.bootstrap-mode", "lazy");
        installTrayIcon();
        Thread autostart = new Thread(DesktopLauncher::applyAutostartOption, "autostart");
        autostart.setDaemon(true);
        autostart.start();
        UpdateChecker.start();
        waitForDatabase();
        return true;
    }

    /**
     * Spring không khởi động được. Trả về true nếu do mất mạng giữa chừng và nên thử lại;
     * lỗi khác (thường do sai thông tin cơ sở dữ liệu) thì báo cho người dùng rồi tắt.
     */
    public static boolean startupFailed(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        if (root instanceof UnknownHostException || root instanceof SocketException
                || root instanceof SocketTimeoutException) {
            logger.warn("Mất kết nối cơ sở dữ liệu khi đang khởi động ({}), thử lại.", root.toString());
            sleep(3000);
            waitForDatabase();
            return true;
        }
        logger.error("Phần mềm không khởi động được", error);
        showStatus("Phần mềm không khởi động được. Xem thông báo lỗi vừa hiện trên màn hình.");
        int choice = JOptionPane.showOptionDialog(dialogOwner(),
                "Phần mềm không khởi động được, thường do sai thông tin cơ sở dữ liệu\n"
                        + "hoặc cơ sở dữ liệu đang tắt.\n\n"
                        + "Chi tiết: " + shorten(root.getClass().getSimpleName() + ": " + root.getMessage()) + "\n\n"
                        + "Nhật ký: " + dataDir().resolve("logs").resolve("sieuthi.log"),
                TITLE, JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null,
                new Object[]{"Sửa thông tin cơ sở dữ liệu", "Đóng"}, "Đóng");
        if (choice == 0 && askDatabaseSettings(dataDir().resolve("sieuthi.properties"))) {
            showStatus("Đã lưu thông tin cơ sở dữ liệu. Hãy đóng cửa sổ này rồi mở lại phần mềm.");
        } else {
            showStatus("Phần mềm chưa khởi động được. Hãy đóng cửa sổ này rồi mở lại phần mềm.");
        }
        System.exit(1);
        return false;
    }

    /** Một trang trong cửa sổ phần mềm vừa gửi tín hiệu "vẫn đang mở". */
    public static void heartbeat() {
        if (!windowSeen) {
            windowSeen = true;
            logger.info("Cửa sổ phần mềm đã kết nối.");
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady(ApplicationReadyEvent event) {
        if (!isDesktop()) {
            return;
        }
        ready = true;
        BanMatMang.markSpringReady();
        writeStatus("", true);
        if (trayIcon != null) {
            trayIcon.setToolTip(TITLE + " – đang chạy");
        }
        Thread warmUp = new Thread(() -> warmUp(event.getApplicationContext()), "warm-up");
        warmUp.setDaemon(true);
        warmUp.start();
    }

    /** Chuẩn bị sẵn trang đăng nhập và mọi câu truy vấn, để các trang mở lần đầu không bị chậm. */
    private static void warmUp(ApplicationContext context) {
        try (HttpClient client = HttpClient.newHttpClient()) {
            client.send(HttpRequest.newBuilder(URI.create(URL + "dang-nhap")).timeout(Duration.ofSeconds(30)).build(),
                    HttpResponse.BodyHandlers.discarding());
            int repositories = context.getBeansOfType(Repository.class).size();
            logger.info("Đã chuẩn bị xong {} kho truy vấn.", repositories);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException exception) {
            logger.warn("Chưa chuẩn bị sẵn được hết các trang", exception);
        }
    }

    private static boolean lockSingleInstance(Path dir) throws IOException {
        FileChannel channel = FileChannel.open(dir.resolve("dang-chay.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        runningLock = channel.tryLock();
        if (runningLock == null) {
            channel.close();
            return false;
        }
        return true;
    }

    /**
     * Máy vừa bật thường chưa có mạng: chờ tới khi nối được tới máy chủ cơ sở dữ liệu rồi mới khởi động,
     * thay vì báo lỗi rồi tắt.
     */
    private static void waitForDatabase() {
        boolean waited = false;
        long started = System.currentTimeMillis();
        while (true) {
            // Đọc lại cấu hình mỗi lần để người dùng sửa địa chỉ ngay trong lúc chờ là có tác dụng luôn.
            InetSocketAddress address = databaseAddress(databaseUrl());
            if (address == null) {
                stopOfflineSelling();
                return;
            }
            // Tạo lại địa chỉ mỗi lần vì tên máy chủ chỉ tra được khi đã có mạng.
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(address.getHostString(), address.getPort()), 5000);
                stopOfflineSelling();
                if (waited) {
                    showStatus(STARTING);
                }
                return;
            } catch (IOException exception) {
                if (!waited) {
                    logger.warn("Chưa nối được cơ sở dữ liệu, đang chờ mạng: {}", exception.toString());
                    waited = true;
                }
                // Chờ vài giây cho mạng kịp lên (máy vừa bật), rồi mới cho bán khi mất mạng.
                if (!offlineSelling && System.currentTimeMillis() - started > 6000 && BanMatMang.canSell()) {
                    offlineSelling = BanMatMang.startStandalone(PORT);
                }
                showStatus(offlineSelling
                        ? "Chưa có Internet. Vẫn bán được: bấm nút bên dưới. Có mạng lại thì hóa đơn tự gửi lên."
                        : "Chưa kết nối được cơ sở dữ liệu. Hãy kiểm tra Internet (Wi-Fi hoặc dây mạng); "
                        + "có mạng lại thì phần mềm tự mở tiếp.");
                sleep(2000);
            }
        }
    }

    /** Có mạng lại: tắt máy chủ tạm để phần mềm đầy đủ dùng cổng. */
    private static void stopOfflineSelling() {
        if (offlineSelling) {
            offlineSelling = false;
            BanMatMang.stopStandalone();
        }
    }

    /** Địa chỉ cơ sở dữ liệu trong cấu hình của máy (rỗng nếu chưa cấu hình). */
    static String databaseUrl() {
        return load(dataDir().resolve("sieuthi.properties")).getProperty("spring.datasource.url", "");
    }

    /** Lấy máy chủ và cổng từ jdbc:mysql://may-chu:4000/ten_csdl?...; null nếu không đọc được. */
    static InetSocketAddress databaseAddress(String jdbcUrl) {
        Matcher matcher = Pattern.compile("^jdbc:mysql://([^/:?,()\\[\\]]+)(?::(\\d{1,5}))?(?:[/?].*)?$")
                .matcher(jdbcUrl.trim());
        if (!matcher.matches()) {
            return null;
        }
        int port = matcher.group(2) == null ? 3306 : Integer.parseInt(matcher.group(2));
        return port > 65535 ? null : InetSocketAddress.createUnresolved(matcher.group(1), port);
    }

    // ---------- Chạy cùng Windows ----------

    private static boolean autostartEnabled() {
        return !"false".equals(load(optionsFile()).getProperty(AUTOSTART_OPTION));
    }

    private static Path optionsFile() {
        return dataDir().resolve("tuy-chon.properties");
    }

    private static void setAutostart(boolean enabled) {
        Properties options = load(optionsFile());
        options.setProperty(AUTOSTART_OPTION, String.valueOf(enabled));
        try (Writer writer = Files.newBufferedWriter(optionsFile(), StandardCharsets.UTF_8)) {
            options.store(writer, null);
        } catch (IOException exception) {
            logger.warn("Không lưu được tùy chọn chạy cùng Windows: {}", exception.getMessage());
        }
        applyAutostartOption();
    }

    /** Ghi (hoặc xóa) mục tự chạy của riêng người dùng Windows này, không cần quyền quản trị. */
    private static void applyAutostartOption() {
        String app = System.getProperty("jpackage.app-path");
        if (app == null) {
            return;
        }
        List<String> command = autostartEnabled()
                ? List.of("reg", "add", RUN_KEY, "/v", RUN_VALUE, "/t", "REG_SZ",
                        "/d", "\\\"" + app + "\\\" " + BACKGROUND_ARGUMENT, "/f")
                : List.of("reg", "delete", RUN_KEY, "/v", RUN_VALUE, "/f");
        try {
            new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
        } catch (IOException exception) {
            logger.warn("Không đặt được tùy chọn chạy cùng Windows: {}", exception.getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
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
            int result = JOptionPane.showConfirmDialog(dialogOwner(), panel, TITLE + " – Cấu hình cơ sở dữ liệu",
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
        lightTitleBar(dataDir().resolve("window"));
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

    /**
     * Thanh tiêu đề cửa sổ màu sáng thay vì đen: Windows để chế độ tối thì Edge tô thanh này màu đen.
     * Ghi vào hồ sơ riêng của cửa sổ phần mềm: giao diện sáng, bỏ tông xanh mặc định của Edge.
     */
    private static void lightTitleBar(Path profile) {
        try {
            Path preferences = profile.resolve("Default").resolve("Preferences");
            tools.jackson.databind.node.ObjectNode root = null;
            if (Files.exists(preferences)) {
                if (BanMatMang.JSON.readTree(Files.readString(preferences)) instanceof tools.jackson.databind.node.ObjectNode existing) {
                    root = existing;
                }
            }
            if (root == null) {
                root = BanMatMang.JSON.createObjectNode();
            }
            tools.jackson.databind.node.ObjectNode browser = root.withObjectProperty("browser");
            tools.jackson.databind.node.ObjectNode theme = browser.withObjectProperty("theme");
            if (theme.path("color_scheme2").asInt(-1) == 1
                    && browser.path("mai_ds_default_theme_type").asInt(-1) == 0
                    && !browser.path("default_blue_theme_enrolled").asBoolean(true)) {
                return; // đã đặt rồi
            }
            theme.put("color_scheme2", 1);
            browser.put("default_blue_theme_enrolled", false);
            browser.put("mai_ds_default_theme_type", 0);
            Files.createDirectories(preferences.getParent());
            BanMatMang.writeAtomically(preferences, BanMatMang.JSON.writeValueAsBytes(root));
        } catch (Exception exception) {
            logger.debug("Không đặt được màu thanh tiêu đề", exception);
        }
    }

    /** Màn hình chờ trong lúc phần mềm khởi động; tự chuyển vào trang đăng nhập khi sẵn sàng. */
    private static boolean writeLoadingPage(Path dir) {
        String html = """
                <!DOCTYPE html>
                <html lang="vi"><head><meta charset="UTF-8"><title>&#8206;</title><link rel="icon" href="__ICON__">
                <style>
                  body{margin:0;height:100vh;display:flex;align-items:center;justify-content:center;
                       font-family:"Segoe UI",Arial,sans-serif;background:#f4f5f7;color:#1f2937}
                  .box{text-align:center}
                  .logo{display:block;width:72px;height:72px;margin:0 auto 18px}
                  .spin{width:34px;height:34px;margin:22px auto 0;border:4px solid #fed7aa;
                        border-top-color:#f97316;border-radius:50%;animation:s 0.9s linear infinite}
                  @keyframes s{to{transform:rotate(360deg)}}
                  p{color:#6b7280;max-width:460px;margin:0 auto;padding:0 16px;line-height:1.5}
                  .sell{display:inline-block;margin-top:20px;padding:12px 22px;border-radius:10px;background:#ea580c;
                        color:#fff;font-weight:600;text-decoration:none;font-size:16px}
                  .sell[hidden]{display:none}
                </style></head>
                <body><div class="box">
                  <img class="logo" src="__ICON__" alt="">
                  <h2>Quản lý siêu thị</h2>
                  <p id="tt">__STARTING__</p>
                  <a class="sell" id="sell" href="__URL__ban-mat-mang" hidden>Bán hàng khi mất mạng</a>
                  <div class="spin"></div>
                </div>
                <script>
                  // Phần mềm ghi tình trạng vào trang-thai.js; đọc lại liên tục, sẵn sàng thì vào ngay.
                  function trangThai(text, ready, offline) {
                    if (ready) { location.replace("__URL__desktop/khung"); return; }
                    document.getElementById("tt").textContent = text;
                    document.getElementById("sell").hidden = !offline;
                  }
                  (function check() {
                    const script = document.createElement("script");
                    script.src = "trang-thai.js?t=" + Date.now();
                    script.onload = script.onerror = () => { script.remove(); setTimeout(check, 250); };
                    document.head.append(script);
                  })();
                </script></body></html>
                """.replace("__URL__", URL).replace("__STARTING__", STARTING).replace("__ICON__", iconDataUri());
        try {
            Files.writeString(loadingPage(dir), html, StandardCharsets.UTF_8);
            return true;
        } catch (IOException exception) {
            logger.warn("Không ghi được trang chờ: {}", exception.getMessage());
            return false;
        }
    }

    private static Path loadingPage(Path dir) {
        return dir.resolve("dang-khoi-dong.html");
    }

    private static void showStatus(String text) {
        writeStatus(text, false);
    }

    /** Ghi ra tệp tạm rồi đổi tên để màn hình chờ không bao giờ đọc phải tệp ghi dở. */
    private static void writeStatus(String text, boolean isReady) {
        Path target = dataDir().resolve("trang-thai.js");
        Path temporary = dataDir().resolve("trang-thai.tmp");
        String script = "trangThai(\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\", " + isReady
                + ", " + offlineSelling + ");";
        for (int attempt = 0; attempt < 20; attempt++) {
            try {
                Files.writeString(temporary, script, StandardCharsets.UTF_8);
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException exception) {
                sleep(50); // trình duyệt đang đọc đúng lúc
            }
        }
        logger.warn("Không ghi được tình trạng khởi động vào {}", target);
    }

    private static void openMainWindow() {
        openWindow(ready ? WINDOW_URL : loadingPage(dataDir()).toUri().toString());
    }

    // ---------- Biểu tượng ở khay hệ thống ----------

    private static void installTrayIcon() {
        if (!SystemTray.isSupported()) {
            return;
        }
        PopupMenu menu = new PopupMenu();
        MenuItem open = new MenuItem("Mở phần mềm");
        open.addActionListener(event -> openMainWindow());
        CheckboxMenuItem autostart = new CheckboxMenuItem("Chạy sẵn khi mở máy (mở phần mềm nhanh)",
                autostartEnabled());
        autostart.addItemListener(event -> setAutostart(autostart.getState()));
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
        menu.add(autostart);
        menu.add(settings);
        menu.addSeparator();
        menu.add(exit);

        trayIcon = new TrayIcon(createIcon(), TITLE + " – đang khởi động...", menu);
        trayIcon.setImageAutoSize(true);
        trayIcon.addActionListener(event -> openMainWindow());
        try {
            SystemTray.getSystemTray().add(trayIcon);
        } catch (AWTException exception) {
            trayIcon = null;
        }
    }

    private static BufferedImage createIcon() {
        try (InputStream input = DesktopLauncher.class.getResourceAsStream("/static/favicon.png")) {
            return ImageIO.read(input);
        } catch (IOException | IllegalArgumentException exception) {
            return new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        }
    }

    /** Biểu tượng nhúng thẳng vào trang chờ, vì lúc đó máy chủ chưa chạy. */
    private static String iconDataUri() {
        try (InputStream input = DesktopLauncher.class.getResourceAsStream("/static/favicon.svg")) {
            return input == null ? "" : "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(input.readAllBytes());
        } catch (IOException exception) {
            return "";
        }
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

    private static void sleep(long milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /** Cửa sổ rỗng luôn nằm trên cùng, để hộp thoại không bị màn hình chờ che mất. */
    private static JFrame dialogOwner() {
        JFrame owner = new JFrame(TITLE);
        owner.setUndecorated(true);
        owner.setAlwaysOnTop(true);
        owner.setLocationRelativeTo(null);
        owner.setVisible(true);
        return owner;
    }

    private static void showError(String message) {
        JOptionPane.showMessageDialog(dialogOwner(), message, TITLE, JOptionPane.ERROR_MESSAGE);
    }

    private static String shorten(String text) {
        return text.length() <= 300 ? text : text.substring(0, 300) + "…";
    }
}
