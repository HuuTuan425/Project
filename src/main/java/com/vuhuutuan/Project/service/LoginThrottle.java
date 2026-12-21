package com.vuhuutuan.Project.service;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Chặn dò mật khẩu: sai 5 lần liên tiếp thì tên đăng nhập đó phải chờ 1 phút, sai tiếp thì chờ lâu gấp đôi
 * (tối đa 15 phút). Tên không tồn tại cũng bị tính như nhau để không lộ tài khoản nào có thật.
 * Đặt lại mật khẩu (qua email hoặc do quản trị viên) thì hết bị chặn ngay.
 */
@Component
public class LoginThrottle {
    static final int FREE_ATTEMPTS = 5;
    private static final Duration FIRST_WAIT = Duration.ofMinutes(1);
    private static final Duration MAX_WAIT = Duration.ofMinutes(15);
    /** Không thử lại trong khoảng này thì tính lại từ đầu. */
    private static final Duration FORGET_AFTER = Duration.ofMinutes(30);
    private static final int MAX_ENTRIES = 10_000;

    private static final class Entry {
        private int failures;
        private long lastFailure;
        private long lockedUntil;
        private String passwordHash;
    }

    private final Map<String, Entry> entries = new HashMap<>();
    private final Clock clock;

    public LoginThrottle() {
        this(Clock.systemUTC());
    }

    LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** Số giây còn phải chờ; 0 nếu được đăng nhập. */
    public synchronized long secondsToWait(String username, String currentPasswordHash) {
        Entry entry = entries.get(key(username));
        if (entry == null) {
            return 0;
        }
        if (!Objects.equals(entry.passwordHash, currentPasswordHash)) {
            entries.remove(key(username));
            return 0;
        }
        long left = entry.lockedUntil - clock.millis();
        return left <= 0 ? 0 : (left + 999) / 1000;
    }

    /** Ghi nhận một lần sai; trả về số giây bị chặn (0 nếu chưa bị chặn). */
    public synchronized long recordFailure(String username, String currentPasswordHash) {
        long now = clock.millis();
        if (entries.size() >= MAX_ENTRIES) {
            entries.values().removeIf(entry -> entry.lockedUntil <= now
                    && now - entry.lastFailure > Duration.ofMinutes(5).toMillis());
            if (entries.size() >= MAX_ENTRIES) {
                entries.values().removeIf(entry -> entry.lockedUntil <= now);
            }
        }
        Entry entry = entries.computeIfAbsent(key(username), ignored -> new Entry());
        if (now - entry.lastFailure > FORGET_AFTER.toMillis()) {
            entry.failures = 0;
        }
        entry.failures++;
        entry.lastFailure = now;
        entry.passwordHash = currentPasswordHash;
        if (entry.failures < FREE_ATTEMPTS) {
            return 0;
        }
        int doublings = Math.min(10, entry.failures - FREE_ATTEMPTS);
        long wait = Math.min(MAX_WAIT.toMillis(), FIRST_WAIT.toMillis() << doublings);
        entry.lockedUntil = now + wait;
        return wait / 1000;
    }

    public synchronized void recordSuccess(String username) {
        entries.remove(key(username));
    }

    private static String key(String username) {
        String normalized = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        return normalized.length() > 100 ? normalized.substring(0, 100) : normalized;
    }
}
