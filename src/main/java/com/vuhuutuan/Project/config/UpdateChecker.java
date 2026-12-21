package com.vuhuutuan.Project.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Bản cài đặt .exe: hỏi trang phát hành trên GitHub xem có bản mới hơn không để báo người dùng tải về.
 * Không có mạng hoặc GitHub lỗi thì bỏ qua, phần mềm vẫn chạy bình thường.
 */
public final class UpdateChecker {
    private static final Logger logger = LoggerFactory.getLogger(UpdateChecker.class);
    private static final String REPOSITORY = "HuuTuan425/Project";
    private static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";
    /** Chỉ nhận link tải từ đúng trang phát hành của phần mềm. */
    private static final String DOWNLOAD_PREFIX =
            "https://github.com/" + REPOSITORY + "/releases/download/";
    private static final Duration CHECK_INTERVAL = Duration.ofMinutes(30);
    /** Mở lại cửa sổ liên tục cũng không hỏi GitHub dày hơn mức này (GitHub giới hạn 60 lần mỗi giờ). */
    private static final Duration MIN_INTERVAL = Duration.ofMinutes(2);
    private static final Semaphore checkRequests = new Semaphore(0);

    public record Update(String version, String downloadUrl, String sha256) {
    }

    private static volatile Update available;

    private UpdateChecker() {
    }

    /** Bản mới hơn bản đang chạy, hoặc null nếu không có (hay chưa kiểm tra được). */
    public static Update available() {
        return available;
    }

    /** Hỏi lại sớm, ví dụ khi người dùng mở lại cửa sổ trong lúc phần mềm vẫn chạy ngầm. */
    public static void checkSoon() {
        checkRequests.release();
    }

    /** Kiểm tra ở luồng riêng ngay khi mở phần mềm, rồi lặp lại mỗi 30 phút hoặc khi có yêu cầu. */
    static void start() {
        String currentVersion = System.getProperty("app.version", "");
        if (parse(currentVersion) == null) {
            return;
        }
        Thread checker = new Thread(() -> {
            while (true) {
                try {
                    available = findUpdate(fetchLatestRelease(), currentVersion);
                    if (available != null) {
                        logger.info("Đã có bản mới {} (đang dùng {}).", available.version(), currentVersion);
                    }
                } catch (InterruptedException exception) {
                    return;
                } catch (Exception exception) {
                    logger.info("Chưa kiểm tra được bản mới: {}", exception.toString());
                }
                try {
                    Thread.sleep(MIN_INTERVAL);
                    checkRequests.tryAcquire(CHECK_INTERVAL.toSeconds(), TimeUnit.SECONDS);
                    checkRequests.drainPermits();
                } catch (InterruptedException exception) {
                    return;
                }
            }
        }, "update-checker");
        checker.setDaemon(true);
        checker.start();
    }

    static String fetchLatestRelease() throws Exception {
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(LATEST_RELEASE_URL))
                    .timeout(Duration.ofSeconds(15))
                    .header("Accept", "application/vnd.github+json")
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("GitHub trả về mã " + response.statusCode());
            }
            return response.body();
        }
    }

    static Update findUpdate(String releaseJson, String currentVersion) {
        JsonNode release = JsonMapper.builder().build().readTree(releaseJson);
        String version = release.path("tag_name").asString("").replaceFirst("^[vV]", "");
        int[] latest = parse(version);
        int[] current = parse(currentVersion);
        if (latest == null || current == null || Arrays.compare(latest, current) <= 0) {
            return null;
        }
        for (JsonNode asset : release.path("assets")) {
            String url = asset.path("browser_download_url").asString("");
            String digest = asset.path("digest").asString("");
            if (url.startsWith(DOWNLOAD_PREFIX) && url.endsWith(".exe") && digest.startsWith("sha256:")) {
                return new Update(version, url, digest.substring("sha256:".length()));
            }
        }
        return null; // đã tạo bản phát hành nhưng chưa tải file cài đặt lên
    }

    /** "1.10.2" thành {1, 10, 2}; null nếu không đúng dạng. */
    private static int[] parse(String version) {
        if (!version.matches("\\d{1,6}\\.\\d{1,6}\\.\\d{1,6}")) {
            return null;
        }
        return Arrays.stream(version.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }
}
