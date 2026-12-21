package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AccountRole;
import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.repository.AppUserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Thu ngân trả hoặc đổi hàng thì quản lý phải nhập tài khoản của mình ngay tại quầy để duyệt,
 * tránh một người tự lập phiếu trả rồi lấy tiền. Tắt được trong Cài đặt cửa hàng.
 */
@Service
public class DuyetTraHangService {
    private final CaiDatService caiDatService;
    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final LoginThrottle loginThrottle;

    public DuyetTraHangService(CaiDatService caiDatService, AppUserRepository appUserRepository,
                               PasswordEncoder passwordEncoder, LoginThrottle loginThrottle) {
        this.caiDatService = caiDatService;
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.loginThrottle = loginThrottle;
    }

    public boolean isRequired(SessionUser user) {
        return (user == null || !user.isAdmin() && !user.isManager()) && caiDatService.store().approveReturns();
    }

    /** Trả về người duyệt, hoặc null nếu người đang đăng nhập không cần ai duyệt. */
    public AppUser approve(SessionUser user, String username, String password) {
        if (!isRequired(user)) {
            return null;
        }
        String name = username == null ? "" : username.trim();
        if (name.isEmpty() || password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Cần quản lý duyệt: nhờ quản lý nhập tên đăng nhập và mật khẩu.");
        }
        AppUser manager = appUserRepository.findByUsernameIgnoreCase(name).orElse(null);
        String hash = manager == null ? null : manager.getPasswordHash();
        // Đếm riêng với màn hình đăng nhập, để gõ sai ở quầy không làm quản lý bị chặn đăng nhập.
        String throttleKey = "duyet:" + name;
        long wait = loginThrottle.secondsToWait(throttleKey, hash);
        if (wait > 0) {
            throw new IllegalArgumentException("Nhập sai mật khẩu duyệt nhiều lần. Hãy chờ " + wait + " giây rồi thử lại.");
        }
        if (manager == null || !manager.isEnabled() || manager.isDeleted()
                || manager.getRole() != AccountRole.MANAGER && manager.getRole() != AccountRole.ADMIN
                || !passwordEncoder.matches(password, hash)) {
            loginThrottle.recordFailure(throttleKey, hash);
            throw new IllegalArgumentException("Tên đăng nhập hoặc mật khẩu của quản lý không đúng.");
        }
        loginThrottle.recordSuccess(throttleKey);
        return manager;
    }
}
