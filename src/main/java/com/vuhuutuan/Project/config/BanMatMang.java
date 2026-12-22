package com.vuhuutuan.Project.config;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Bán hàng khi mất mạng (chỉ bản .exe). Cơ sở dữ liệu nằm trên Internet nên mất mạng là không bán được;
 * phần này giữ sẵn trên máy danh sách hàng, giá và tài khoản thu ngân (chép từ cơ sở dữ liệu lúc còn mạng),
 * lưu hóa đơn vào thư mục %APPDATA%\SieuThi\ban-mat-mang, có mạng lại thì BanMatMangSync gửi lên.
 * <p>
 * Không dùng Spring và cơ sở dữ liệu: cùng một bộ xử lý chạy trong Spring (mất mạng lúc đang bán) và trong
 * máy chủ nhỏ của Java (mở máy lúc chưa có mạng nên Spring chưa khởi động được), cùng cổng 8081.
 */
public final class BanMatMang {
    private static final Logger logger = LoggerFactory.getLogger(BanMatMang.class);
    public static final JsonMapper JSON = JsonMapper.builder().build();
    private static final BCryptPasswordEncoder PASSWORDS = new BCryptPasswordEncoder();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long TICKET_HOURS = 16;
    private static final int MAX_BODY = 1_000_000;
    private static final Object LOCK = new Object();

    public static final String WAITING = "cho";
    public static final String SENT = "da-gui";
    public static final String FAILED = "loi";

    private record Ticket(String username, LocalDateTime expires) {
    }

    private static final Map<String, Ticket> TICKETS = new ConcurrentHashMap<>();
    private static final Map<String, Integer> FAILED_LOGINS = new ConcurrentHashMap<>();
    private static final Map<String, Long> LOCKED_UNTIL = new ConcurrentHashMap<>();

    private static volatile boolean springReady;
    private static volatile boolean retryRequested;
    private static volatile long checkedAt;
    private static volatile boolean reachable = true;
    private static HttpServer standalone;

    private BanMatMang() {
    }

    public record Reply(int status, String contentType, byte[] body) {
        static Reply json(int status, Object value) {
            return new Reply(status, "application/json;charset=UTF-8", JSON.writeValueAsBytes(value));
        }

        static Reply error(int status, String message) {
            return json(status, Map.of("error", message));
        }
    }

    // ---------- Thư mục và tệp ----------

    public static Path dir() {
        return DesktopLauncher.dataDir().resolve("ban-mat-mang");
    }

    private static Path catalogFile() {
        return dir().resolve("danh-muc.json");
    }

    private static Path accountsFile() {
        return dir().resolve("tai-khoan.json");
    }

    private static Path salesDir() {
        return dir().resolve("hoa-don");
    }

    /** Đã có đủ dữ liệu chép từ lần chạy có mạng trước để bán được không. */
    public static boolean canSell() {
        return Files.isRegularFile(catalogFile()) && Files.isRegularFile(accountsFile());
    }

    /** Ghi ra tệp tạm rồi đổi tên, để không bao giờ đọc phải tệp ghi dở (mất điện, tắt máy đột ngột). */
    static void writeAtomically(Path target, byte[] content) throws IOException {
        Files.createDirectories(target.getParent());
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(temporary, content);
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public static void saveCatalog(Object catalog) throws IOException {
        writeAtomically(catalogFile(), JSON.writeValueAsBytes(catalog));
    }

    public static String cachedQr() {
        return cachedStoreField("qr");
    }

    public static String cachedQrKey() {
        return cachedStoreField("qrKey");
    }

    private static String cachedStoreField(String field) {
        try {
            return Files.isRegularFile(catalogFile()) ? text(JSON.readTree(catalogFile().toFile()).path("store"), field) : "";
        } catch (RuntimeException exception) {
            return "";
        }
    }

    /** Chỉ lưu mã băm mật khẩu (BCrypt) như trong cơ sở dữ liệu, không lưu mật khẩu. */
    public static void saveAccounts(List<Map<String, String>> accounts) throws IOException {
        writeAtomically(accountsFile(), JSON.writeValueAsBytes(accounts));
    }

    // ---------- Tình trạng mạng ----------

    public static void markSpringReady() {
        springReady = true;
    }

    /** Có nối được tới máy chủ cơ sở dữ liệu không (thử mở kết nối, nhớ kết quả 3 giây). */
    public static boolean databaseReachable() {
        long now = System.currentTimeMillis();
        if (now - checkedAt < 3000) {
            return reachable;
        }
        synchronized (BanMatMang.class) {
            if (now - checkedAt < 3000) {
                return reachable;
            }
            InetSocketAddress address = DesktopLauncher.databaseAddress(DesktopLauncher.databaseUrl());
            boolean result = true;
            if (address != null) {
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress(address.getHostString(), address.getPort()), 2500);
                } catch (IOException exception) {
                    result = false;
                }
            }
            reachable = result;
            checkedAt = System.currentTimeMillis();
            return result;
        }
    }

    public static void markUnreachable() {
        reachable = false;
        checkedAt = System.currentTimeMillis();
    }

    // ---------- Đăng nhập ----------

    /** Thu ngân đã đăng nhập phần mềm (lúc còn mạng) thì vào bán khi mất mạng không phải đăng nhập lại. */
    public static String issueTicket(String username) {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String ticket = HexFormat.of().formatHex(bytes);
        TICKETS.entrySet().removeIf(entry -> entry.getValue().expires().isBefore(LocalDateTime.now()));
        TICKETS.put(ticket, new Ticket(username, LocalDateTime.now().plusHours(TICKET_HOURS)));
        return ticket;
    }

    private static String userFor(String ticket) {
        Ticket found = ticket == null ? null : TICKETS.get(ticket);
        if (found == null || found.expires().isBefore(LocalDateTime.now())) {
            return null;
        }
        return found.username();
    }

    private static Reply login(byte[] body) throws IOException {
        JsonNode request = JSON.readTree(body);
        String username = text(request, "username").trim();
        String password = text(request, "password");
        String key = username.toLowerCase();
        Long lockedUntil = LOCKED_UNTIL.get(key);
        if (lockedUntil != null && lockedUntil > System.currentTimeMillis()) {
            long seconds = (lockedUntil - System.currentTimeMillis()) / 1000 + 1;
            return Reply.error(429, "Nhập sai nhiều lần. Hãy chờ " + seconds + " giây rồi thử lại.");
        }
        JsonNode accounts = Files.isRegularFile(accountsFile()) ? JSON.readTree(accountsFile().toFile()) : null;
        if (accounts != null) {
            for (JsonNode account : accounts) {
                if (text(account, "username").equalsIgnoreCase(username)
                        && PASSWORDS.matches(password, text(account, "hash"))) {
                    FAILED_LOGINS.remove(key);
                    String name = text(account, "username");
                    return Reply.json(200, Map.of("ve", issueTicket(name), "ten", name));
                }
            }
        }
        int failures = FAILED_LOGINS.merge(key, 1, Integer::sum);
        if (failures >= 5) {
            FAILED_LOGINS.remove(key);
            LOCKED_UNTIL.put(key, System.currentTimeMillis() + 60_000);
        }
        return Reply.error(401, "Sai tên đăng nhập hoặc mật khẩu, hoặc tài khoản không phải nhân viên bán hàng.");
    }

    // ---------- Xử lý yêu cầu ----------

    /**
     * Bộ xử lý chung cho cả Spring và máy chủ nhỏ. ticket: đầu "X-Ve" (thay cho phiên đăng nhập, cũng chống
     * giả mạo yêu cầu vì trang khác không tự gửi được đầu này).
     */
    public static Reply handle(String method, String path, String ticket, String origin, byte[] body) {
        try {
            if (path.equals("/man-hinh-khach") && method.equals("GET")) {
                return page("/banmatmang/man-hinh-khach.html");
            }
            if (path.equals("/man-hinh-khach/gui.js") && method.equals("GET")) {
                Reply script = page("/banmatmang/gui-man-hinh-khach.js");
                return new Reply(script.status(), "text/javascript;charset=UTF-8", script.body());
            }
            if (!DesktopLauncher.isDesktop()) {
                return Reply.error(404, "Chỉ có ở bản cài trên máy tính.");
            }
            if (method.equals("POST") && origin != null && !isLocalOrigin(origin)) {
                return Reply.error(403, "Yêu cầu không hợp lệ.");
            }
            if (path.equals("/ban-mat-mang") && method.equals("GET")) {
                return page("/banmatmang/ban-mat-mang.html");
            }
            if (path.equals("/ban-mat-mang/trang-thai") && method.equals("GET")) {
                return Reply.json(200, status());
            }
            if (path.equals("/ban-mat-mang/dang-nhap") && method.equals("POST")) {
                return login(body);
            }
            String username = userFor(ticket);
            if (username == null) {
                return Reply.error(401, "Cần đăng nhập.");
            }
            if (path.equals("/ban-mat-mang/danh-muc") && method.equals("GET")) {
                if (!Files.isRegularFile(catalogFile())) {
                    return Reply.error(404, "Máy này chưa có danh sách hàng.");
                }
                return new Reply(200, "application/json;charset=UTF-8", Files.readAllBytes(catalogFile()));
            }
            if (path.equals("/ban-mat-mang/luu") && method.equals("POST")) {
                return Reply.json(200, Map.of("id", queue(username, body)));
            }
            if (path.equals("/ban-mat-mang/hoa-don") && method.equals("GET")) {
                return Reply.json(200, recentSales());
            }
            if (path.equals("/ban-mat-mang/gui-lai") && method.equals("POST")) {
                retryRequested = true;
                return Reply.json(200, Map.of("ok", true));
            }
            return Reply.error(404, "Không có trang này.");
        } catch (IllegalArgumentException exception) {
            return Reply.error(400, exception.getMessage());
        } catch (IOException | RuntimeException exception) {
            logger.warn("Bán khi mất mạng: lỗi xử lý {}", path, exception);
            return Reply.error(500, "Máy không ghi được dữ liệu. Hãy thử lại.");
        }
    }

    private static boolean isLocalOrigin(String origin) {
        return origin.matches("http://(localhost|127\\.0\\.0\\.1)(:\\d+)?") || origin.equals("null");
    }

    private static Reply page(String resource) throws IOException {
        try (InputStream input = BanMatMang.class.getResourceAsStream(resource)) {
            if (input == null) {
                return Reply.error(404, "Thiếu trang " + resource);
            }
            return new Reply(200, "text/html;charset=UTF-8", input.readAllBytes());
        }
    }

    private static Map<String, Object> status() {
        int waiting = 0;
        int failed = 0;
        for (JsonNode sale : allSales()) {
            String state = text(sale, "trangThai");
            if (state.equals(WAITING)) {
                waiting++;
            } else if (state.equals(FAILED)) {
                failed++;
            }
        }
        return Map.of("online", databaseReachable(), "spring", springReady,
                "cho", waiting, "loi", failed, "coDanhMuc", canSell());
    }

    // ---------- Hóa đơn lưu trên máy ----------

    /** Kiểm tra hóa đơn trang gửi lên rồi lưu thành một tệp; giờ bán lấy theo đồng hồ của máy. */
    private static String queue(String username, byte[] body) throws IOException {
        JsonNode sale = JSON.readTree(body);
        String id = text(sale, "id");
        if (!id.matches("[0-9a-f]{32}")) {
            throw new IllegalArgumentException("Mã hóa đơn không hợp lệ.");
        }
        String method = text(sale, "method");
        if (!method.equals("TIEN_MAT") && !method.equals("CHUYEN_KHOAN")) {
            throw new IllegalArgumentException("Chỉ nhận tiền mặt hoặc chuyển khoản.");
        }
        JsonNode lines = sale.get("lines");
        if (lines == null || !lines.isArray() || lines.isEmpty() || lines.size() > 300) {
            throw new IllegalArgumentException("Hóa đơn cần ít nhất một mặt hàng.");
        }
        ArrayNode cleanLines = JSON.createArrayNode();
        BigDecimal total = BigDecimal.ZERO;
        for (JsonNode line : lines) {
            long productId = line.path("productId").asLong(0);
            BigDecimal quantity = decimal(line, "quantity");
            BigDecimal price = decimal(line, "price");
            BigDecimal lineTotal = decimal(line, "total");
            if (productId <= 0 || quantity.signum() <= 0 || price.signum() <= 0 || lineTotal.signum() <= 0) {
                throw new IllegalArgumentException("Có dòng hàng thiếu số lượng hoặc giá.");
            }
            ObjectNode clean = cleanLines.addObject();
            clean.put("productId", productId);
            clean.put("name", cut(text(line, "name"), 200));
            clean.put("quantity", quantity.toPlainString());
            clean.put("unit", "lon".equals(text(line, "unit")) ? "lon" : "");
            clean.put("unitLabel", cut(text(line, "unitLabel"), 40));
            clean.put("price", price);
            clean.put("total", lineTotal);
            total = total.add(lineTotal);
        }
        ObjectNode stored = JSON.createObjectNode();
        stored.put("id", id);
        stored.put("thoiGian", LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString());
        stored.put("thuNgan", username);
        stored.put("method", method);
        stored.put("tongTien", total);
        if (method.equals("TIEN_MAT")) {
            BigDecimal cash = decimal(sale, "cash");
            if (cash.compareTo(total) < 0) {
                throw new IllegalArgumentException("Tiền khách đưa chưa đủ.");
            }
            stored.put("tienKhachDua", cash);
        }
        stored.set("lines", cleanLines);
        stored.put("trangThai", WAITING);
        synchronized (LOCK) {
            Path file = salesDir().resolve(id + ".json");
            if (Files.exists(file)) {
                return id; // trang gửi lại cùng một hóa đơn (mạng nội bộ chập chờn): không lưu hai lần
            }
            writeAtomically(file, JSON.writeValueAsBytes(stored));
        }
        logger.info("Bán khi mất mạng: đã lưu hóa đơn {} của {} ({} đ)", id, username, total.toPlainString());
        return id;
    }

    private static List<JsonNode> allSales() {
        List<JsonNode> sales = new ArrayList<>();
        if (!Files.isDirectory(salesDir())) {
            return sales;
        }
        try (Stream<Path> files = Files.list(salesDir())) {
            for (Path file : files.filter(f -> f.getFileName().toString().endsWith(".json")).toList()) {
                try {
                    sales.add(JSON.readTree(file.toFile()));
                } catch (RuntimeException exception) {
                    logger.warn("Bán khi mất mạng: không đọc được {}", file);
                }
            }
        } catch (IOException exception) {
            logger.warn("Bán khi mất mạng: không đọc được thư mục hóa đơn", exception);
        }
        sales.sort(Comparator.comparing((JsonNode sale) -> text(sale, "thoiGian")));
        return sales;
    }

    /** 50 hóa đơn gần nhất, mới nhất trước, để thu ngân xem đã gửi lên chưa. */
    private static List<JsonNode> recentSales() {
        List<JsonNode> sales = new ArrayList<>(allSales());
        java.util.Collections.reverse(sales);
        return sales.subList(0, Math.min(50, sales.size()));
    }

    /** Hóa đơn cần gửi lên: chờ gửi, và hóa đơn lỗi đã lâu chưa thử lại (hoặc thu ngân bấm "Gửi lại"). */
    public static List<JsonNode> toSend() {
        boolean retryAll = retryRequested;
        retryRequested = false;
        LocalDateTime retryBefore = LocalDateTime.now().minusMinutes(10);
        return allSales().stream().filter(sale -> {
            String state = text(sale, "trangThai");
            if (state.equals(WAITING)) {
                return true;
            }
            if (!state.equals(FAILED)) {
                return false;
            }
            String tried = text(sale, "thuLuc");
            return retryAll || tried.isEmpty() || LocalDateTime.parse(tried).isBefore(retryBefore);
        }).toList();
    }

    public static void markSent(String id, Long invoiceId) {
        update(id, sale -> {
            sale.put("trangThai", SENT);
            sale.put("maHoaDon", invoiceId);
            sale.put("guiLuc", LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString());
            sale.remove("loi");
        });
        cleanUp();
    }

    public static void markFailed(String id, String message) {
        update(id, sale -> {
            sale.put("trangThai", FAILED);
            sale.put("loi", cut(message, 300));
            sale.put("thuLuc", LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString());
        });
    }

    private static void update(String id, java.util.function.Consumer<ObjectNode> change) {
        synchronized (LOCK) {
            Path file = salesDir().resolve(id + ".json");
            try {
                ObjectNode sale = (ObjectNode) JSON.readTree(file.toFile());
                change.accept(sale);
                writeAtomically(file, JSON.writeValueAsBytes(sale));
            } catch (IOException | RuntimeException exception) {
                logger.warn("Bán khi mất mạng: không cập nhật được hóa đơn {}", id, exception);
            }
        }
    }

    /** Hóa đơn đã gửi lên quá 30 ngày thì xóa khỏi máy (đã nằm trong cơ sở dữ liệu). */
    private static void cleanUp() {
        LocalDateTime before = LocalDateTime.now().minusDays(30);
        for (JsonNode sale : allSales()) {
            String sentAt = text(sale, "guiLuc");
            if (text(sale, "trangThai").equals(SENT) && !sentAt.isEmpty() && LocalDateTime.parse(sentAt).isBefore(before)) {
                try {
                    Files.deleteIfExists(salesDir().resolve(text(sale, "id") + ".json"));
                } catch (IOException ignored) {
                    // để lần sau
                }
            }
        }
    }

    // ---------- Máy chủ nhỏ khi Spring chưa chạy được ----------

    /** Mở máy lúc chưa có mạng: chạy tạm máy chủ nhỏ ở cổng của phần mềm để bán được ngay. */
    public static synchronized boolean startStandalone(int port) {
        if (standalone != null) {
            return true;
        }
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 50);
            server.createContext("/", BanMatMang::serve);
            server.setExecutor(Executors.newFixedThreadPool(4, runnable -> {
                Thread thread = new Thread(runnable, "ban-mat-mang");
                thread.setDaemon(true);
                return thread;
            }));
            server.start();
            standalone = server;
            logger.info("Bán khi mất mạng: đã mở máy chủ tạm ở cổng {}", port);
            return true;
        } catch (IOException exception) {
            logger.warn("Bán khi mất mạng: không mở được máy chủ tạm: {}", exception.getMessage());
            return false;
        }
    }

    /** Có mạng lại: tắt máy chủ tạm để nhường cổng cho phần mềm đầy đủ. */
    public static synchronized void stopStandalone() {
        if (standalone != null) {
            standalone.stop(0);
            standalone = null;
            logger.info("Bán khi mất mạng: đã tắt máy chủ tạm");
        }
    }

    private static void serve(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            Reply reply;
            if (SessionAuthInterceptor.isOfflinePath(path)) {
                byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY);
                reply = handle(exchange.getRequestMethod(), path,
                        exchange.getRequestHeaders().getFirst("X-Ve"),
                        exchange.getRequestHeaders().getFirst("Origin"), body);
            } else if (path.equals("/favicon.svg") || path.equals("/favicon.ico") || path.equals("/favicon.png")) {
                try (InputStream input = BanMatMang.class.getResourceAsStream("/static" + path)) {
                    reply = input == null ? Reply.error(404, "")
                            : new Reply(200, path.endsWith("svg") ? "image/svg+xml" : "image/png", input.readAllBytes());
                }
            } else {
                // Trang khác của phần mềm cần cơ sở dữ liệu: báo đang chờ mạng, có mạng lại tự mở.
                reply = page("/banmatmang/cho-mang.html");
            }
            exchange.getResponseHeaders().set("Content-Type", reply.contentType());
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.sendResponseHeaders(reply.status(), reply.body().length == 0 ? -1 : reply.body().length);
            if (reply.body().length > 0) {
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(reply.body());
                }
            }
        }
    }

    // ---------- Tiện ích ----------

    public static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? "" : value.asString();
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        try {
            return new BigDecimal(text(node, field).trim());
        } catch (NumberFormatException exception) {
            return BigDecimal.ZERO;
        }
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
