package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.PasswordResetTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Quên mật khẩu trong bản cài đặt .exe: gửi mã 6 số qua email để nhập ngay trong phần mềm,
 * thay cho liên kết (liên kết mở bằng trình duyệt và trỏ về trang web).
 * Mã chỉ giữ trong bộ nhớ của phần mềm trên máy này: tắt phần mềm là mã hết hiệu lực.
 */
@Service
public class PasswordResetCodeService {
    private static final Logger logger = LoggerFactory.getLogger(PasswordResetCodeService.class);
    private static final Duration CODE_LIFETIME = Duration.ofMinutes(10);
    private static final Duration RESEND_DELAY = Duration.ofMinutes(1);
    private static final Duration SEND_WINDOW = Duration.ofHours(1);
    private static final int MAX_SENDS_PER_WINDOW = 5;
    private static final int MAX_ATTEMPTS = 5;

    private final AppUserRepository appUserRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JavaMailSender mailSender;
    private final String mailUsername;
    private final String fromAddress;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<Long, CodeState> states = new HashMap<>();

    public PasswordResetCodeService(
            AppUserRepository appUserRepository,
            PasswordResetTokenRepository tokenRepository,
            PasswordEncoder passwordEncoder,
            JavaMailSender mailSender,
            @Value("${spring.mail.username:}") String mailUsername,
            @Value("${app.password-reset.from:}") String fromAddress
    ) {
        this.appUserRepository = appUserRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.mailUsername = mailUsername;
        this.fromAddress = fromAddress;
    }

    /** Email không khớp tài khoản nào thì im lặng bỏ qua, để không lộ email nào đã đăng ký. */
    public synchronized void requestCode(String email) {
        if (mailUsername.isBlank()) {
            throw new IllegalStateException(
                    "Phần mềm trên máy này chưa cấu hình email gửi mã. Hãy liên hệ quản trị viên.");
        }
        AppUser account = findAccount(email);
        if (account == null) {
            return;
        }
        Instant now = Instant.now();
        CodeState state = states.computeIfAbsent(account.getId(), id -> new CodeState(now));
        if (state.windowStart.plus(SEND_WINDOW).isBefore(now)) {
            state.windowStart = now;
            state.sends = 0;
        }
        boolean justSent = state.lastSent != null && state.lastSent.plus(RESEND_DELAY).isAfter(now);
        if (justSent || state.sends >= MAX_SENDS_PER_WINDOW) {
            return; // mã đã gửi trước đó (nếu còn hạn) vẫn dùng được
        }

        String code = String.format("%06d", secureRandom.nextInt(1_000_000));
        SimpleMailMessage message = new SimpleMailMessage();
        if (!fromAddress.isBlank()) {
            message.setFrom(fromAddress);
        }
        message.setTo(account.getEmail());
        message.setSubject("Mã đặt lại mật khẩu");
        message.setText("""
                Xin chào %s,

                Mã đặt lại mật khẩu của bạn là: %s

                Hãy nhập mã này trong phần mềm Quản lý siêu thị. Mã chỉ dùng được một lần và hết hạn sau %d phút.
                Không đưa mã này cho bất kỳ ai.

                Nếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này.
                """.formatted(account.getFullName(), code, CODE_LIFETIME.toMinutes()));
        try {
            mailSender.send(message);
        } catch (MailException exception) {
            logger.error("Could not send password reset code for account id {}", account.getId(), exception);
            throw new IllegalStateException(
                    "Không gửi được email. Hãy kiểm tra kết nối Internet rồi thử lại.");
        }
        state.code = code;
        state.expiresAt = now.plus(CODE_LIFETIME);
        state.attemptsLeft = MAX_ATTEMPTS;
        state.lastSent = now;
        state.sends++;
    }

    /** Mật khẩu mới phải được kiểm tra hợp lệ trước khi gọi, vì mã đúng sẽ bị dùng mất. */
    @Transactional
    public synchronized void resetPassword(String email, String code, String newPassword) {
        AppUser account = findAccount(email);
        CodeState state = account == null ? null : states.get(account.getId());
        if (state == null || state.code == null || !state.expiresAt.isAfter(Instant.now())) {
            throw invalidCode();
        }
        String entered = code == null ? "" : code.strip();
        if (!MessageDigest.isEqual(state.code.getBytes(StandardCharsets.UTF_8),
                entered.getBytes(StandardCharsets.UTF_8))) {
            if (--state.attemptsLeft <= 0) {
                state.code = null;
            }
            throw invalidCode();
        }
        state.code = null;
        account.setPasswordHash(passwordEncoder.encode(newPassword));
        account.setMustChangePassword(false); // người dùng vừa tự chọn mật khẩu
        appUserRepository.save(account);
        // Liên kết đặt lại đã gửi trước đó (nếu có) không còn dùng được.
        tokenRepository.findById(account.getId()).ifPresent(tokenRepository::delete);
    }

    private AppUser findAccount(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        var accounts = appUserRepository.findAllByEmailIgnoreCase(email.trim()).stream()
                .filter(account -> account.isEnabled() && !account.isDeleted())
                .toList();
        if (accounts.size() > 1) {
            logger.warn("Skipped password reset because the email matches {} active accounts.", accounts.size());
        }
        return accounts.size() == 1 ? accounts.getFirst() : null;
    }

    private IllegalArgumentException invalidCode() {
        return new IllegalArgumentException(
                "Mã không đúng hoặc đã hết hạn. Nhập sai " + MAX_ATTEMPTS + " lần thì phải gửi lại mã mới.");
    }

    private static final class CodeState {
        private String code;
        private Instant expiresAt;
        private int attemptsLeft;
        private Instant lastSent;
        private Instant windowStart;
        private int sends;

        private CodeState(Instant windowStart) {
            this.windowStart = windowStart;
        }
    }
}
