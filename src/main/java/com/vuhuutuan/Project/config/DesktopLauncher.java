package com.vuhuutuan.Project.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Hỗ trợ chạy ứng dụng như phần mềm trên máy tính (bản cài đặt .exe).
 * Chỉ bật khi có -Dapp.desktop=true (do trình cài đặt thêm vào); chạy bình thường hoặc trên Render thì không ảnh hưởng.
 */
@Component
public class DesktopLauncher {
    private static final Logger logger = LoggerFactory.getLogger(DesktopLauncher.class);
    private static final String DESKTOP_FLAG = "app.desktop";
    private static final String CONFIG_PATH = "app.desktop.config";

    private final Environment environment;

    public DesktopLauncher(Environment environment) {
        this.environment = environment;
    }

    public static boolean isDesktop() {
        return Boolean.getBoolean(DESKTOP_FLAG);
    }

    /**
     * Gọi trước khi Spring khởi động. Trả về false nếu không cần khởi động
     * (chưa cấu hình CSDL, hoặc ứng dụng đang chạy sẵn nên chỉ cần mở trình duyệt).
     */
    public static boolean prepare() {
        if (!isDesktop()) {
            return true;
        }
        useUtf8Console();
        String configPath = System.getProperty(CONFIG_PATH);
        if (configPath != null && !isConfigured(Path.of(configPath))) {
            System.out.println();
            System.out.println("=== CHƯA CẤU HÌNH CƠ SỞ DỮ LIỆU ===");
            System.out.println("Hãy điền thông tin CSDL (Host, Port, User, Password của Aiven) vào file:");
            System.out.println("  " + configPath);
            System.out.println("File sẽ được mở bằng Notepad. Lưu lại rồi mở lại phần mềm.");
            openWith("notepad", configPath);
            waitForEnter();
            return false;
        }
        int port = Integer.parseInt(System.getProperty("server.port", "8081"));
        if (isPortInUse(port)) {
            // Phần mềm đang chạy rồi: chỉ mở thêm trang trên trình duyệt.
            openBrowser("http://localhost:" + port + "/");
            return false;
        }
        System.out.println("Đang khởi động phần mềm Quản lý siêu thị, vui lòng chờ khoảng 30 giây...");
        System.out.println("Trình duyệt sẽ tự mở khi sẵn sàng. Đóng cửa sổ này để tắt phần mềm.");
        return true;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void openOnReady() {
        if (!isDesktop()) {
            return;
        }
        String url = "http://localhost:" + environment.getProperty("local.server.port", "8081") + "/";
        System.out.println();
        System.out.println("=== PHẦN MỀM ĐÃ SẴN SÀNG: " + url + " ===");
        System.out.println("Đóng cửa sổ này để tắt phần mềm.");
        openBrowser(url);
    }

    private static boolean isConfigured(Path config) {
        java.util.Properties properties = new java.util.Properties();
        try (var reader = Files.newBufferedReader(config, java.nio.charset.StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException exception) {
            return false;
        }
        String url = properties.getProperty("spring.datasource.url", "").trim();
        return !url.isEmpty() && !url.contains("HOST:PORT")
                && !properties.getProperty("spring.datasource.username", "").isBlank()
                && !properties.getProperty("spring.datasource.password", "").isBlank();
    }

    private static boolean isPortInUse(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", port), 300);
            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    private static void openBrowser(String url) {
        // Dùng lệnh của Windows thay vì java.awt.Desktop vì Spring Boot chạy ở chế độ headless.
        openWith("rundll32", "url.dll,FileProtocolHandler", url);
    }

    private static void openWith(String... command) {
        try {
            new ProcessBuilder(command).start();
        } catch (IOException exception) {
            logger.warn("Không mở được: {}", String.join(" ", command));
        }
    }

    /** Cửa sổ console của Windows mặc định không hiển thị đúng tiếng Việt: chuyển sang bảng mã UTF-8. */
    private static void useUtf8Console() {
        try {
            new ProcessBuilder("cmd", "/c", "chcp 65001 >nul").inheritIO().start().waitFor();
        } catch (IOException exception) {
            // Không đổi được bảng mã thì chữ có dấu có thể hiển thị sai, phần mềm vẫn chạy.
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static void waitForEnter() {
        System.out.println("Nhấn Enter để đóng cửa sổ.");
        try {
            System.in.read();
        } catch (IOException ignored) {
            // Không đọc được bàn phím thì đóng luôn.
        }
    }
}
