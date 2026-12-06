package com.vuhuutuan.Project.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Kết nối cổng thanh toán MoMo (API v2, "One-time payment").
 * Khóa bí mật đọc từ cấu hình momo.*; mặc định dùng môi trường thử nghiệm test-payment.momo.vn.
 */
@Service
public class MomoPaymentService {
    public static final long MIN_AMOUNT = 1_000;
    public static final long MAX_AMOUNT = 50_000_000;

    private final String endpoint;
    private final String partnerCode;
    private final String accessKey;
    private final String secretKey;
    private final String redirectUrl;
    private final String ipnUrl;
    private final String requestType;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public MomoPaymentService(
            @Value("${momo.endpoint:https://test-payment.momo.vn}") String endpoint,
            @Value("${momo.partner-code:}") String partnerCode,
            @Value("${momo.access-key:}") String accessKey,
            @Value("${momo.secret-key:}") String secretKey,
            @Value("${momo.redirect-url:http://localhost:8081/hoa-don/momo/ket-qua}") String redirectUrl,
            @Value("${momo.ipn-url:http://localhost:8081/hoa-don/momo/ipn}") String ipnUrl,
            @Value("${momo.request-type:payWithMethod}") String requestType
    ) {
        this.endpoint = endpoint;
        this.partnerCode = partnerCode;
        this.accessKey = accessKey;
        this.secretKey = secretKey;
        this.redirectUrl = redirectUrl;
        this.ipnUrl = ipnUrl;
        this.requestType = requestType;
    }

    public boolean isConfigured() {
        return !partnerCode.isBlank() && !accessKey.isBlank() && !secretKey.isBlank();
    }

    /** Tạo yêu cầu thanh toán và trả về đường dẫn trang thanh toán của MoMo. */
    public String createPayment(String orderId, long amount, String orderInfo) {
        if (!isConfigured()) {
            throw new IllegalStateException("Chưa cấu hình tài khoản cổng thanh toán MoMo.");
        }
        if (amount < MIN_AMOUNT || amount > MAX_AMOUNT) {
            throw new IllegalArgumentException("MoMo chỉ nhận thanh toán từ 1.000 đ đến 50.000.000 đ.");
        }
        String extraData = "";
        String rawSignature = "accessKey=" + accessKey
                + "&amount=" + amount
                + "&extraData=" + extraData
                + "&ipnUrl=" + ipnUrl
                + "&orderId=" + orderId
                + "&orderInfo=" + orderInfo
                + "&partnerCode=" + partnerCode
                + "&redirectUrl=" + redirectUrl
                + "&requestId=" + orderId
                + "&requestType=" + requestType;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", partnerCode);
        body.put("requestId", orderId);
        body.put("amount", amount);
        body.put("orderId", orderId);
        body.put("orderInfo", orderInfo);
        body.put("redirectUrl", redirectUrl);
        body.put("ipnUrl", ipnUrl);
        body.put("extraData", extraData);
        body.put("requestType", requestType);
        body.put("lang", "vi");
        body.put("signature", sign(rawSignature));

        Map<?, ?> response = post("/v2/gateway/api/create", body);
        Object resultCode = response.get("resultCode");
        Object payUrl = response.get("payUrl");
        if (!"0".equals(String.valueOf(resultCode)) || payUrl == null) {
            throw new IllegalStateException("MoMo từ chối yêu cầu thanh toán: " + response.get("message"));
        }
        return payUrl.toString();
    }

    /** Kiểm tra chữ ký của kết quả MoMo gửi về (qua redirectUrl hoặc ipnUrl). */
    public boolean isValidResult(Map<String, String> params) {
        if (!isConfigured() || params.get("signature") == null) {
            return false;
        }
        if (!partnerCode.equals(params.get("partnerCode"))) {
            return false;
        }
        String rawSignature = "accessKey=" + accessKey
                + "&amount=" + value(params, "amount")
                + "&extraData=" + value(params, "extraData")
                + "&message=" + value(params, "message")
                + "&orderId=" + value(params, "orderId")
                + "&orderInfo=" + value(params, "orderInfo")
                + "&orderType=" + value(params, "orderType")
                + "&partnerCode=" + value(params, "partnerCode")
                + "&payType=" + value(params, "payType")
                + "&requestId=" + value(params, "requestId")
                + "&responseTime=" + value(params, "responseTime")
                + "&resultCode=" + value(params, "resultCode")
                + "&transId=" + value(params, "transId");
        byte[] expected = sign(rawSignature).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = params.get("signature").toLowerCase().getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    private Map<?, ?> post(String path, Map<String, Object> body) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint + path))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            String responseBody = response.body() == null ? "" : response.body().trim();
            if (!responseBody.startsWith("{")) {
                throw new IllegalStateException("Máy chủ MoMo từ chối kết nối (HTTP " + response.statusCode()
                        + "). Vui lòng thử lại sau hoặc chọn phương thức thanh toán khác.");
            }
            return jsonMapper.readValue(responseBody, Map.class);
        } catch (IllegalStateException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Không kết nối được cổng thanh toán MoMo.", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Không kết nối được cổng thanh toán MoMo.", exception);
        }
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Không tạo được chữ ký MoMo.", exception);
        }
    }

    private static String value(Map<String, String> params, String key) {
        String value = params.get(key);
        return value == null ? "" : value;
    }
}
