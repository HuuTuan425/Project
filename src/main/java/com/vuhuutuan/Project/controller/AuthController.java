package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.config.RememberMeService;
import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.service.AccountService;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class AuthController {
    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccountService accountService;
    private final RememberMeService rememberMeService;

    public AuthController(
            AppUserRepository appUserRepository,
            PasswordEncoder passwordEncoder,
            AccountService accountService,
            RememberMeService rememberMeService
    ) {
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
    public String login(HttpSession session) {
        // Đã đăng nhập (kể cả nhờ "ghi nhớ đăng nhập") thì vào thẳng trang làm việc.
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        if (user != null) {
            return "redirect:" + defaultPage(user);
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
        if (account == null || !passwordEncoder.matches(password, account.getPasswordHash())) {
            return "redirect:/dang-nhap?error";
        }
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
