package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.config.BanMatMang;
import com.vuhuutuan.Project.config.DesktopLauncher;
import com.vuhuutuan.Project.controller.InvoiceLineForm;
import com.vuhuutuan.Project.model.AccountRole;
import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.repository.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.SocketException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.SQLTransientConnectionException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bản .exe: lúc có mạng thì chép danh sách hàng, giá, tài khoản thu ngân về máy (để bán được khi mất mạng),
 * và gửi các hóa đơn bán lúc mất mạng lên cơ sở dữ liệu.
 */
@Component
public class BanMatMangSync {
    private static final Logger logger = LoggerFactory.getLogger(BanMatMangSync.class);

    private final HoaDonService hoaDonService;
    private final MatHangService matHangService;
    private final CaiDatService caiDatService;
    private final AppUserRepository appUserRepository;
    private final AuditService auditService;
    private String qrKey;
    private String qrImage;

    public BanMatMangSync(HoaDonService hoaDonService, MatHangService matHangService, CaiDatService caiDatService,
                          AppUserRepository appUserRepository, AuditService auditService) {
        this.hoaDonService = hoaDonService;
        this.matHangService = matHangService;
        this.caiDatService = caiDatService;
        this.appUserRepository = appUserRepository;
        this.auditService = auditService;
    }

    /** Gửi hóa đơn bán lúc mất mạng; mỗi 15 giây, chỉ làm việc khi có hóa đơn chờ. */
    @Scheduled(initialDelay = 10_000, fixedDelay = 15_000)
    public void send() {
        if (!DesktopLauncher.isDesktop()) {
            return;
        }
        List<JsonNode> sales = BanMatMang.toSend();
        if (sales.isEmpty() || !BanMatMang.databaseReachable()) {
            return;
        }
        for (JsonNode sale : sales) {
            String id = BanMatMang.text(sale, "id");
            try {
                HoaDon invoice = sendOne(sale);
                BanMatMang.markSent(id, invoice.getMaHoaDon());
                auditService.log("Bán lúc mất mạng", "HĐ " + invoice.getMaHoaDon(), "Thu ngân "
                        + BanMatMang.text(sale, "thuNgan") + " bán lúc " + BanMatMang.text(sale, "thoiGian")
                        + ", " + AuditService.vnd(invoice.getTongTien()) + ", gửi lên khi có mạng lại.");
                logger.info("Bán khi mất mạng: đã gửi hóa đơn {} thành HĐ {}", id, invoice.getMaHoaDon());
            } catch (RuntimeException exception) {
                if (isConnectionProblem(exception)) {
                    BanMatMang.markUnreachable();
                    logger.info("Bán khi mất mạng: chưa gửi được (mất mạng), để lần sau.");
                    return;
                }
                String message = exception instanceof IllegalArgumentException ? exception.getMessage()
                        : "Lỗi khi ghi vào cơ sở dữ liệu, sẽ thử lại sau.";
                BanMatMang.markFailed(id, message);
                logger.warn("Bán khi mất mạng: hóa đơn {} không gửi được: {}", id, exception.toString());
            }
        }
    }

    private HoaDon sendOne(JsonNode sale) {
        List<InvoiceLineForm> lines = new ArrayList<>();
        Map<Long, Double> prices = new HashMap<>();
        for (JsonNode line : sale.get("lines")) {
            InvoiceLineForm form = new InvoiceLineForm();
            long productId = line.path("productId").asLong();
            form.setProductId(productId);
            form.setQuantity(new BigDecimal(BanMatMang.text(line, "quantity")));
            form.setUnit(BanMatMang.text(line, "unit"));
            lines.add(form);
            prices.put(productId, new BigDecimal(BanMatMang.text(line, "price")).doubleValue());
        }
        PaymentMethod method = PaymentMethod.valueOf(BanMatMang.text(sale, "method"));
        String cash = BanMatMang.text(sale, "tienKhachDua");
        return hoaDonService.createOfflineInvoice(lines, method,
                cash.isEmpty() ? null : Double.valueOf(cash),
                BanMatMang.text(sale, "thuNgan"),
                new HoaDonService.OfflineSale(BanMatMang.text(sale, "id"),
                        LocalDateTime.parse(BanMatMang.text(sale, "thoiGian")), prices));
    }

    static boolean isConnectionProblem(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof DataAccessResourceFailureException || cause instanceof CannotCreateTransactionException
                    || cause instanceof SQLTransientConnectionException || cause instanceof SocketException
                    || cause instanceof UnknownHostException
                    || cause.getClass().getSimpleName().equals("CommunicationsException")
                    || cause.getClass().getSimpleName().equals("JDBCConnectionException")) {
                return true;
            }
        }
        return false;
    }

    /** Chép danh sách hàng còn bán, giá hiện tại và tài khoản thu ngân về máy; 5 phút một lần. */
    @Scheduled(initialDelay = 20_000, fixedDelay = 300_000)
    public void snapshot() {
        if (!DesktopLauncher.isDesktop() || !BanMatMang.databaseReachable()) {
            return;
        }
        try {
            LocalDateTime now = LocalDateTime.now();
            List<Map<String, Object>> products = new ArrayList<>();
            for (MatHang product : matHangService.findAll()) {
                Double price = product.getGiaApDung(now);
                Integer stock = product.getQuantityInStock();
                if (price == null || !Double.isFinite(price) || price <= 0 || stock == null || stock <= 0) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", product.getMaMatHang());
                item.put("name", product.getTenMatHang());
                item.put("barcode", product.getMaVach() == null ? "" : product.getMaVach());
                item.put("price", price);
                item.put("unit", product.getDonViGia());
                item.put("weighted", product.isBanTheoCan());
                item.put("bulkUnit", product.isCoDonViLon() ? product.getDonViLon() : "");
                item.put("bulkFactor", product.isCoDonViLon() ? product.getHeSoQuyDoi() : 1);
                item.put("stock", stock);
                products.add(item);
            }
            CaiDatService.Store store = caiDatService.store();
            Map<String, Object> shop = new LinkedHashMap<>();
            shop.put("name", store.name());
            shop.put("address", store.address());
            shop.put("phone", store.phone());
            shop.put("thanks", store.thanks());
            shop.put("bankOwner", store.hasBank() ? store.bankOwner() : "");
            shop.put("bankName", store.hasBank() ? store.bankName() : "");
            shop.put("bankAccount", store.hasBank() ? store.bankAccount() : "");
            shop.put("qr", store.hasBank() ? accountQr(store) : "");
            shop.put("qrKey", store.bankBin() + "-" + store.bankAccount() + "-" + store.bankOwner());
            Map<String, Object> catalog = new LinkedHashMap<>();
            catalog.put("taoLuc", now.withNano(0).toString());
            catalog.put("store", shop);
            catalog.put("products", products);

            List<Map<String, String>> accounts = new ArrayList<>();
            appUserRepository.findAll().forEach(user -> {
                if (user.getRole() == AccountRole.CASHIER && user.isEnabled() && !user.isDeleted()
                        && !user.isMustChangePassword()) {
                    accounts.add(Map.of("username", user.getUsername(), "hash", user.getPasswordHash()));
                }
            });
            BanMatMang.saveCatalog(catalog);
            BanMatMang.saveAccounts(accounts);
        } catch (IOException | RuntimeException exception) {
            if (!isConnectionProblem(exception)) {
                logger.warn("Bán khi mất mạng: chưa chép được danh sách hàng về máy", exception);
            }
        }
    }

    /**
     * Mã QR của tài khoản (không kèm số tiền) để khách quét lúc mất mạng: tải một lần lúc có mạng,
     * cất vào danh sách hàng. Khách tự nhập số tiền trên ứng dụng ngân hàng.
     */
    private String accountQr(CaiDatService.Store store) {
        String key = store.bankBin() + "-" + store.bankAccount() + "-" + store.bankOwner();
        if (key.equals(qrKey) && qrImage != null) {
            return qrImage;
        }
        String url = "https://img.vietqr.io/image/" + URLEncoder.encode(store.bankBin(), StandardCharsets.UTF_8) + "-"
                + URLEncoder.encode(store.bankAccount(), StandardCharsets.UTF_8) + "-compact2.png?accountName="
                + URLEncoder.encode(store.bankOwner(), StandardCharsets.UTF_8);
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL).build()) {
            HttpResponse<byte[]> response = client.send(HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20)).build(), HttpResponse.BodyHandlers.ofByteArray());
            // Trang mã QR có lúc trả ảnh PNG, có lúc chuyển sang ảnh SVG.
            String type = response.headers().firstValue("Content-Type").orElse("image/png").split(";")[0].trim();
            if (response.statusCode() == 200 && type.startsWith("image/") && response.body().length > 0
                    && response.body().length < 500_000) {
                qrKey = key;
                qrImage = "data:" + type + ";base64," + Base64.getEncoder().encodeToString(response.body());
                return qrImage;
            }
            logger.info("Bán khi mất mạng: chưa tải được mã QR tài khoản (mã {}, {})", response.statusCode(), type);
        } catch (IOException exception) {
            logger.info("Bán khi mất mạng: chưa tải được mã QR tài khoản: {}", exception.getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        // Mở lại phần mềm mà chưa tải lại được: dùng mã đã cất, chỉ khi vẫn đúng tài khoản đó.
        return key.equals(BanMatMang.cachedQrKey()) ? BanMatMang.cachedQr() : "";
    }
}
