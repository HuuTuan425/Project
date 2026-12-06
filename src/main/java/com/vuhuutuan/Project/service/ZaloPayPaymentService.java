package com.vuhuutuan.Project.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * Kết nối cổng thanh toán ZaloPay (API v2). Khóa đọc từ cấu hình zalopay.*;
 * mặc định dùng môi trường thử nghiệm sb-openapi.zalopay.vn.
 */
@Service
public class ZaloPayPaymentService {
    public static final long MIN_AMOUNT = 1_000;
    public static final long MAX_AMOUNT = 50_000_000;
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    private final String endpoint;
    private final String appId;
    private final String key1;
    private final String key2;
    private final String redirectUrl;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public ZaloPayPaymentService(
            @Value("${zalopay.endpoint:https://sb-openapi.zalopay.vn}") String endpoint,
            @Value("${zalopay.app-id:}") String appId,
            @Value("${zalopay.key1:}") String key1,
            @Value("${zalopay.key2:}") String key2,
            @Value("${zalopay.redirect-url:http://localhost:8081/hoa-don/zalopay/ket-qua}") String redirectUrl
    ) {
        this.endpoint = endpoint;
        this.appId = appId;
        this.key1 = key1;
        this.key2 = key2;
        this.redirectUrl = redirectUrl;
    }

    public boolean isConfigured() {
        return !appId.isBlank() && !key1.isBlank() && !key2.isBlank();
    }

    /** Mã giao dịch phía siêu thị theo quy định ZaloPay: yyMMdd_xxx (ngày theo giờ Việt Nam). */
    public String newAppTransId() {
        return LocalDate.now(VIETNAM).format(DateTimeFormatter.ofPattern("yyMMdd"))
                + "_" + System.currentTimeMillis() + ThreadLocalRandom.current().nextInt(100, 1000);
    }

    /** Tạo đơn thanh toán và trả về đường dẫn trang thanh toán của ZaloPay (có mã QR). */
    public String createOrder(String appTransId, long amount, String description) {
        if (!isConfigured()) {
            throw new IllegalStateException("Chưa cấu hình tài khoản cổng thanh toán ZaloPay.");
        }
        if (amount < MIN_AMOUNT || amount > MAX_AMOUNT) {
            throw new IllegalArgumentException("ZaloPay chỉ nhận thanh toán từ 1.000 đ đến 50.000.000 đ.");
        }
        String appUser = "sieuthi";
        long appTime = System.currentTimeMillis();
        String embedData = jsonMapper.writeValueAsString(Map.of("redirecturl", redirectUrl));
        String item = "[]";
        String mac = sign(key1, appId + "|" + appTransId + "|" + appUser + "|" + amount + "|" + appTime
                + "|" + embedData + "|" + item);

        Map<String, String> form = new LinkedHashMap<>();
        form.put("app_id", appId);
        form.put("app_trans_id", appTransId);
        form.put("app_user", appUser);
        form.put("app_time", String.valueOf(appTime));
        form.put("amount", String.valueOf(amount));
        form.put("item", item);
        form.put("embed_data", embedData);
        form.put("description", description);
        form.put("bank_code", "");
        form.put("mac", mac);

        Map<?, ?> response = postForm("/v2/create", form);
        Object orderUrl = response.get("order_url");
        if (!"1".equals(String.valueOf(response.get("return_code"))) || orderUrl == null) {
            throw new IllegalStateException("ZaloPay từ chối yêu cầu thanh toán: "
                    + response.get("sub_return_message"));
        }
        return orderUrl.toString();
    }

    /** Kiểm tra checksum ZaloPay gửi kèm khi chuyển trình duyệt về redirectUrl. */
    public boolean isValidRedirect(Map<String, String> params) {
        String checksum = params.get("checksum");
        if (!isConfigured() || checksum == null || !appId.equals(params.get("appid"))) {
            return false;
        }
        String data = value(params, "appid") + "|" + value(params, "apptransid") + "|"
                + value(params, "pmcid") + "|" + value(params, "bankcode") + "|"
                + value(params, "amount") + "|" + value(params, "discountamount") + "|"
                + value(params, "status");
        byte[] expected = sign(key2, data).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = checksum.toLowerCase().getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    private Map<?, ?> postForm(String path, Map<String, String> form) {
        String body = form.entrySet().stream()
                .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint + path))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            String responseBody = response.body() == null ? "" : response.body().trim();
            if (!responseBody.startsWith("{")) {
                throw new IllegalStateException("Máy chủ ZaloPay từ chối kết nối (HTTP " + response.statusCode()
                        + "). Vui lòng thử lại sau hoặc chọn phương thức thanh toán khác.");
            }
            return jsonMapper.readValue(responseBody, Map.class);
        } catch (IllegalStateException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Không kết nối được cổng thanh toán ZaloPay.", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Không kết nối được cổng thanh toán ZaloPay.", exception);
        }
    }

    private static String sign(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Không tạo được chữ ký ZaloPay.", exception);
        }
    }

    private static String value(Map<String, String> params, String key) {
        String value = params.get(key);
        return value == null ? "" : value;
    }
}
