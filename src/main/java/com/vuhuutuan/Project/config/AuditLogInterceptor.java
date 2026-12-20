package com.vuhuutuan.Project.config;

import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.service.AuditLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.support.RequestContextUtils;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tự động ghi nhật ký cho mọi thao tác thay đổi dữ liệu (POST) đã thành công.
 * Một thao tác được coi là thành công khi controller gửi thông báo "successMessage",
 * nên không cần sửa từng controller; thao tác bị lỗi hoặc bị từ chối quyền không được ghi.
 */
@Component
public class AuditLogInterceptor implements HandlerInterceptor {
    private static final Logger logger = LoggerFactory.getLogger(AuditLogInterceptor.class);
    private static final String USER_BEFORE_REQUEST = AuditLogInterceptor.class.getName() + ".user";
    private static final Pattern ID_IN_PATH = Pattern.compile("/(\\d+)(?:/|$)");
    /** Chỉ những trường này được đưa vào nội dung nhật ký; tuyệt đối không ghi mật khẩu. */
    private static final List<String[]> DESCRIBED_FIELDS = List.of(
            new String[]{"tenMatHang", "mặt hàng"},
            new String[]{"hoTen", "khách hàng"},
            new String[]{"name", "nhà cung cấp"},
            new String[]{"username", "tài khoản"},
            new String[]{"fullName", "họ tên"},
            new String[]{"reason", "lý do"}
    );

    private final AuditLogService auditLogService;

    public AuditLogInterceptor(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // Lưu lại người dùng trước khi xử lý, vì khi đăng xuất phiên sẽ bị hủy.
        SessionUser user = currentUser(request);
        if (user != null) {
            request.setAttribute(USER_BEFORE_REQUEST, user.username());
        }
        return true;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request, HttpServletResponse response, Object handler, Exception exception
    ) {
        if (!"POST".equals(request.getMethod()) || exception != null) {
            return;
        }
        try {
            String path = request.getRequestURI().substring(request.getContextPath().length());
            String location = response.getHeader("Location");
            if (path.equals("/dang-nhap")) {
                recordLogin(request, location, path);
                return;
            }
            String username = (String) request.getAttribute(USER_BEFORE_REQUEST);
            if (username == null) {
                return;
            }
            if (path.equals("/dang-xuat")) {
                auditLogService.record(username, "Đăng nhập", "Đăng xuất khỏi hệ thống.", path);
                return;
            }
            FlashMap flash = RequestContextUtils.getOutputFlashMap(request);
            Object successMessage = flash == null ? null : flash.get("successMessage");
            if (successMessage == null) {
                return;
            }
            auditLogService.record(username, moduleOf(path),
                    describe(successMessage.toString(), request, path, location), path);
        } catch (RuntimeException failure) {
            // Nhật ký chỉ là phụ trợ: lỗi ở đây không được ảnh hưởng tới người dùng.
            logger.warn("Không ghi được nhật ký thao tác: {}", failure.getMessage());
        }
    }

    private void recordLogin(HttpServletRequest request, String location, String path) {
        SessionUser user = currentUser(request);
        if (user != null && location != null && !location.contains("/dang-nhap")) {
            auditLogService.record(user.username(), "Đăng nhập", "Đăng nhập thành công.", path);
            return;
        }
        String attempted = request.getParameter("username");
        if (attempted == null || attempted.isBlank() || location == null) {
            return;
        }
        String reason = location.endsWith("?locked") ? "tài khoản đang bị khóa"
                : location.endsWith("?deleted") ? "tài khoản đã bị xóa"
                : "sai tên đăng nhập hoặc mật khẩu";
        auditLogService.record(attempted.trim(), "Đăng nhập", "Đăng nhập thất bại: " + reason + ".", path);
    }

    private static String describe(String message, HttpServletRequest request, String path, String location) {
        StringBuilder description = new StringBuilder(message.trim());
        String id = firstId(path);
        if (id == null && location != null) {
            // Ví dụ: lập hóa đơn xong thì chuyển tới /hoa-don/{mã hóa đơn mới}
            id = firstId(location);
        }
        if (id != null) {
            description.append(" Mã: ").append(id).append('.');
        }
        for (String[] field : DESCRIBED_FIELDS) {
            String value = request.getParameter(field[0]);
            if (value != null && !value.isBlank()) {
                description.append(' ').append(capitalize(field[1])).append(": ").append(value.trim()).append('.');
            }
        }
        return description.toString();
    }

    private static String firstId(String path) {
        Matcher matcher = ID_IN_PATH.matcher(path);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String moduleOf(String path) {
        if (path.startsWith("/mat-hang")) {
            return "Mặt hàng";
        }
        if (path.startsWith("/khach-hang")) {
            return "Khách hàng";
        }
        if (path.equals("/hoa-don/lap")) {
            return "Bán hàng";
        }
        if (path.startsWith("/hoa-don")) {
            return "Hóa đơn";
        }
        if (path.startsWith("/nhap-hang/nha-cung-cap")) {
            return "Nhà cung cấp";
        }
        if (path.startsWith("/nhap-hang")) {
            return "Nhập kho";
        }
        if (path.startsWith("/tai-khoan")) {
            return "Tài khoản";
        }
        return "Khác";
    }

    private static String capitalize(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static SessionUser currentUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        try {
            return (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        } catch (IllegalStateException invalidated) {
            return null;
        }
    }
}
