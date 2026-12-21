package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.config.RememberMeService;
import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.service.AccountService;
import com.vuhuutuan.Project.service.AuditService;
import com.vuhuutuan.Project.service.LoginThrottle;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class AuthController {
    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccountService accountService;
    private final RememberMeService rememberMeService;
    private final LoginThrottle loginThrottle;
    private final AuditService auditService;

    public AuthController(
            AppUserRepository appUserRepository,
            PasswordEncoder passwordEncoder,
            AccountService accountService,
            RememberMeService rememberMeService,
            LoginThrottle loginThrottle,
            AuditService auditService
    ) {
        this.loginThrottle = loginThrottle;
        this.auditService = auditService;
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.accountService = accountService;
        this.rememberMeService = rememberMeService;
    }

    @GetMapping("/")
    public String home(HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        if (user == null) {
            return "redirect:/dang-nhap";
        }
        return "redirect:" + defaultPage(user);
    }

    @GetMapping("/dang-nhap")
    public String login(@RequestParam(name = "wait", required = false) String wait, HttpSession session, Model model) {
        // Đã đăng nhập (kể cả nhờ "ghi nhớ đăng nhập") thì vào thẳng trang làm việc.
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        if (user != null) {
            return "redirect:" + defaultPage(user);
        }
        if (wait != null && wait.matches("\\d{1,4}")) {
            model.addAttribute("waitSeconds", Math.min(900, Integer.parseInt(wait)));
        }
        return "taikhoandangnhap";
    }

    @PostMapping("/dang-nhap")
    public String authenticate(
            @RequestParam String username,
            @RequestParam String password,
            @RequestParam(name = "remember", required = false) String remember,
            HttpServletRequest request,
            HttpServletResponse response,
            HttpSession session
    ) {
        AppUser account = appUserRepository.findByUsernameIgnoreCase(username.trim()).orElse(null);
        String passwordHash = account == null ? null : account.getPasswordHash();
        long wait = loginThrottle.secondsToWait(username, passwordHash);
        if (wait > 0) {
            return "redirect:/dang-nhap?wait=" + wait;
        }
        if (account == null || !passwordEncoder.matches(password, passwordHash)) {
            wait = loginThrottle.recordFailure(username, passwordHash);
            if (wait > 0) {
                if (account != null) {
                    auditService.log("Tạm chặn đăng nhập", account.getUsername(),
                            "Nhập sai mật khẩu nhiều lần, chặn " + wait / 60 + " phút.");
                }
                return "redirect:/dang-nhap?wait=" + wait;
            }
            return "redirect:/dang-nhap?error";
        }
        loginThrottle.recordSuccess(username);
        // Chỉ báo rõ lý do khi đã nhập đúng mật khẩu, để người ngoài không dò được trạng thái tài khoản.
        if (account.isDeleted()) {
            return "redirect:/dang-nhap?deleted";
        }
        if (!account.isEnabled()) {
            return "redirect:/dang-nhap?locked";
        }

        accountService.recordLogin(account.getUsername());
        request.changeSessionId();
        SessionUser sessionUser = new SessionUser(
                account.getId(), account.getUsername(), account.getRole(), account.getPasswordHash());
        session.setAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE, sessionUser);
        if (remember != null) {
            rememberMeService.remember(account, request, response);
        } else {
            rememberMeService.forget(request, response);
        }
        return "redirect:" + defaultPage(sessionUser);
    }

    @PostMapping("/dang-xuat")
    public String logout(HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        session.invalidate();
        rememberMeService.forget(request, response);
        return "redirect:/dang-nhap?logout";
    }

    @GetMapping(SessionAuthInterceptor.CHANGE_PASSWORD_PATH)
    public String changePasswordForm(HttpSession session, Model model) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        model.addAttribute("forced", accountService.findById(user.id()).isMustChangePassword());
        return "doimatkhau";
    }

    @PostMapping(SessionAuthInterceptor.CHANGE_PASSWORD_PATH)
    public String changePassword(
            @RequestParam String currentPassword,
            @RequestParam String newPassword,
            @RequestParam String confirmPassword,
            HttpServletRequest request,
            HttpServletResponse response,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        AppUser account;
        try {
            account = accountService.changePassword(user.id(), currentPassword, newPassword, confirmPassword);
        } catch (IllegalArgumentException exception) {
            model.addAttribute("forced", accountService.findById(user.id()).isMustChangePassword());
            model.addAttribute("changeError", exception.getMessage());
            return "doimatkhau";
        }
        // Giữ người dùng đăng nhập trên máy này; các phiên/cookie ở máy khác sẽ tự hết hiệu lực
        // vì chữ ký của chúng gắn với mật khẩu cũ.
        request.changeSessionId();
        SessionUser refreshed = new SessionUser(
                account.getId(), account.getUsername(), account.getRole(), account.getPasswordHash());
        session.setAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE, refreshed);
        if (rememberMeService.hasCookie(request)) {
            rememberMeService.remember(account, request, response);
        }
        redirectAttributes.addFlashAttribute("passwordChangedMessage","Đã đổi mật khẩu thành công.");
        return "redirect:" + defaultPage(refreshed);
    }

    @GetMapping("/khong-co-quyen")
    public String accessDenied() {
        return "taikhoankhongquyen";
    }

    private String defaultPage(SessionUser user) {
        if (user.isWarehouse() || user.isPurchasing()) {
            return "/nhap-hang";
        }
        if (user.isAdmin() || user.isManager()) {
            return "/tong-quan";
        }
        return "/hoa-don/lap";
    }
}
