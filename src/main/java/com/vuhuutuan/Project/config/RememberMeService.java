package com.vuhuutuan.Project.config;

import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.repository.AppUserRepository;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * "Ghi nhớ đăng nhập": cookie chứa mã tài khoản, hạn dùng và chữ ký HMAC.
 * Chữ ký gồm cả mã băm mật khẩu hiện tại, nên đổi mật khẩu là mọi cookie cũ mất hiệu lực.
 * Cookie không chứa mật khẩu và không giả mạo được nếu không biết khóa bí mật.
 */
@Service
public class RememberMeService {
    public static final String COOKIE_NAME = "SIEUTHI_REMEMBER";
    private static final Duration VALIDITY = Duration.ofDays(30);

    private final AppUserRepository appUserRepository;
    private final byte[] key;

    public RememberMeService(
            AppUserRepository appUserRepository,
            @Value("${app.remember-me.key:}") String configuredKey,
            @Value("${spring.datasource.password:}") String dbPassword,
            @Value("${spring.datasource.url:}") String dbUrl
    ) {
        this.appUserRepository = appUserRepository;
        // Ưu tiên khóa riêng (biến môi trường REMEMBER_ME_KEY); nếu không có thì suy ra từ
        // mật khẩu CSDL - vốn đã là bí mật và ổn định qua các lần khởi động lại.
        String seed = configuredKey != null && !configuredKey.isBlank()
                ? configuredKey
                : "remember-me|" + dbPassword + "|" + dbUrl;
        this.key = sha256(seed.getBytes(StandardCharsets.UTF_8));
    }

    public void remember(AppUser account, HttpServletRequest request, HttpServletResponse response) {
        long expires = Instant.now().plus(VALIDITY).getEpochSecond();
        String payload = account.getId() + ":" + expires;
        String value = payload + ":" + sign(payload, account.getPasswordHash());
        writeCookie(request, response, Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8)), VALIDITY);
    }

    public void forget(HttpServletRequest request, HttpServletResponse response) {
        writeCookie(request, response, "", Duration.ZERO);
    }

    public boolean hasCookie(HttpServletRequest request) {
        return readCookie(request) != null;
    }

    /** Trả về tài khoản còn hoạt động ứng với cookie hợp lệ, hoặc null. */
    public AppUser resolve(HttpServletRequest request) {
        String raw = readCookie(request);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            String value = new String(Base64.getUrlDecoder().decode(raw), StandardCharsets.UTF_8);
            String[] parts = value.split(":");
            if (parts.length != 3) {
                return null;
            }
            long id = Long.parseLong(parts[0]);
            long expires = Long.parseLong(parts[1]);
            if (expires < Instant.now().getEpochSecond()) {
                return null;
            }
            AppUser account = appUserRepository.findById(id).orElse(null);
            if (account == null || account.isDeleted() || !account.isEnabled()) {
                return null;
            }
            String expected = sign(parts[0] + ":" + parts[1], account.getPasswordHash());
            if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8))) {
                return null;
            }
            return account;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String sign(String payload, String passwordHash) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            byte[] digest = mac.doFinal((payload + ":" + passwordHash).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Không tạo được chữ ký ghi nhớ đăng nhập", ex);
        }
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String readCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private static void writeCookie(HttpServletRequest request, HttpServletResponse response,
                                    String value, Duration maxAge) {
        boolean secure = request.isSecure()
                || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
        String path = request.getContextPath().isEmpty() ? "/" : request.getContextPath();
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path(path)
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
