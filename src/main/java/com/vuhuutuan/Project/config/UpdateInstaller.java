package com.vuhuutuan.Project.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.function.IntConsumer;

/** Bản cài đặt .exe: tải bản mới, kiểm tra đúng file đã phát hành, tự thay bản cũ rồi mở lại phần mềm. */
public final class UpdateInstaller {
    private static final Logger logger = LoggerFactory.getLogger(UpdateInstaller.class);

    public enum State { IDLE, DOWNLOADING, STARTED, FAILED }

    public record Status(State state, int percent) {
    }

    /**
     * Chạy ngoài phần mềm (vì phải tắt phần mềm mới thay được file): đóng cửa sổ cũ, chờ phần mềm tắt,
     * cài đè không cần bấm gì, rồi mở lại. Cài tự động không được thì mở bộ cài để người dùng tự bấm.
     */
    private static final String REPLACE_SCRIPT = """
            $ErrorActionPreference = 'SilentlyContinue'
            function Get-AppWindow { Get-CimInstance Win32_Process -Filter "Name='msedge.exe' OR Name='chrome.exe'" |
                Where-Object { $_.CommandLine -and $_.CommandLine.Contains($env:ST_WINDOW) } |
                ForEach-Object { Get-Process -Id $_.ProcessId } | Where-Object { $_.MainWindowHandle -ne 0 } }
            for ($i = 0; $i -lt 10; $i++) {
                $windows = @(Get-AppWindow)
                if ($windows.Count -eq 0) { break }
                $windows | ForEach-Object { [void]$_.CloseMainWindow() }
                Start-Sleep -Milliseconds 500
            }
            for ($i = 0; $i -lt 60; $i++) {
                if (-not (Get-Process | Where-Object { $_.Path -eq $env:ST_APP })) { break }
                Start-Sleep -Seconds 1
            }
            $folder = Split-Path -Parent $env:ST_APP
            $arguments = @('/passive', '/norestart')
            # Cài ở thư mục riêng thì phải chỉ lại thư mục đó. Bộ cài không nhận đường dẫn có dấu cách
            # (kể cả tên ngắn 8.3: sẽ xóa nhầm file vừa cài), khi đó để người dùng tự bấm trong bộ cài.
            $default = Join-Path $env:LOCALAPPDATA (Split-Path -Leaf $folder)
            if ($folder -ne $default) { $arguments += 'INSTALLDIR=' + $folder }
            $exitCode = 1
            if ($folder -eq $default -or -not $folder.Contains(' ')) {
                $exitCode = (Start-Process -FilePath $env:ST_SETUP -PassThru -Wait -ArgumentList $arguments).ExitCode
            }
            if ($exitCode -ne 0) { Start-Process -FilePath $env:ST_SETUP -Wait }
            $defaultApp = Join-Path $default (Split-Path -Leaf $env:ST_APP)
            $app = @($env:ST_APP, $defaultApp) | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
            if ($app) { Start-Process -FilePath $app }
            """;

    private static volatile Status status = new Status(State.IDLE, 0);

    private UpdateInstaller() {
    }

    public static Status status() {
        return status;
    }

    /** Bắt đầu cập nhật ở luồng riêng; đang tải thì không tải thêm lần nữa. */
    public static synchronized Status start() {
        UpdateChecker.Update update = UpdateChecker.available();
        if (!DesktopLauncher.isDesktop() || update == null
                || status.state() == State.DOWNLOADING || status.state() == State.STARTED) {
            return status;
        }
        status = new Status(State.DOWNLOADING, 0);
        Thread worker = new Thread(() -> {
            try {
                Path installer = download(update, DesktopLauncher.dataDir().resolve("updates"),
                        percent -> status = new Status(State.DOWNLOADING, percent));
                status = new Status(State.STARTED, 100);
                Thread.sleep(2500); // để cửa sổ kịp hiện "đang cài đặt"
                replaceApp(installer, Path.of(System.getProperty("jpackage.app-path")),
                        DesktopLauncher.dataDir().resolve("window"));
                logger.info("Tắt phần mềm để thay bằng bản {}.", update.version());
                System.exit(0);
            } catch (Exception exception) {
                logger.error("Không cập nhật được lên bản {}", update.version(), exception);
                status = new Status(State.FAILED, 0);
            }
        }, "update-installer");
        worker.setDaemon(true);
        worker.start();
        return status;
    }

    static void replaceApp(Path installer, Path app, Path windowProfile) throws IOException {
        String encoded = Base64.getEncoder().encodeToString(REPLACE_SCRIPT.getBytes(StandardCharsets.UTF_16LE));
        ProcessBuilder builder = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                "-WindowStyle", "Hidden", "-EncodedCommand", encoded);
        builder.environment().put("ST_SETUP", installer.toAbsolutePath().toString());
        builder.environment().put("ST_APP", app.toAbsolutePath().toString());
        builder.environment().put("ST_WINDOW", windowProfile.toAbsolutePath().toString());
        // Không giữ thư mục cài đặt và không nối luồng xuất với phần mềm sắp tắt.
        builder.directory(installer.toAbsolutePath().getParent().toFile());
        builder.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.start();
    }

    static Path download(UpdateChecker.Update update, Path directory, IntConsumer progress) throws Exception {
        Files.createDirectories(directory);
        Path target = directory.resolve("SieuThi-" + update.version() + ".exe");
        Path partial = directory.resolve("dang-tai.tmp");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15)).build()) {
            HttpResponse<InputStream> response = client.send(
                    HttpRequest.newBuilder(URI.create(update.downloadUrl())).timeout(Duration.ofMinutes(2)).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = new DigestInputStream(response.body(), digest);
                 OutputStream output = Files.newOutputStream(partial)) {
                if (response.statusCode() != 200) {
                    throw new IOException("Máy chủ trả về mã " + response.statusCode());
                }
                long total = response.headers().firstValueAsLong("Content-Length").orElse(0);
                byte[] buffer = new byte[64 * 1024];
                long done = 0;
                int read;
                while ((read = body.read(buffer)) >= 0) {
                    output.write(buffer, 0, read);
                    done += read;
                    if (total > 0) {
                        progress.accept((int) (done * 100 / total));
                    }
                }
            }
        }
        if (!HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(update.sha256())) {
            Files.deleteIfExists(partial);
            throw new IOException("File tải về không khớp với file đã phát hành.");
        }
        // File của bản phát hành có thể ở chế độ chỉ đọc hoặc còn từ lần tải trước.
        Files.deleteIfExists(target);
        return Files.move(partial, target);
    }
}
