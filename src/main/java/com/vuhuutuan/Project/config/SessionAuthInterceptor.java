package com.vuhuutuan.Project.config;

import com.vuhuutuan.Project.model.AccountRole;
import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.repository.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class SessionAuthInterceptor implements HandlerInterceptor {
    public static final String SESSION_USER_ATTRIBUTE = "SESSION_USER";
    public static final String CHANGE_PASSWORD_PATH = "/doi-mat-khau";

    private final AppUserRepository appUserRepository;
    private final RememberMeService rememberMeService;

    public SessionAuthInterceptor(AppUserRepository appUserRepository, RememberMeService rememberMeService) {
        this.appUserRepository = appUserRepository;
        this.rememberMeService = rememberMeService;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler
    ) throws Exception {
        // getServletPath() is empty under MockMvc and for some servlet mappings, so derive
        // the application path from the request URI instead.
        String path = request.getRequestURI().substring(request.getContextPath().length());
        int pathParameters = path.indexOf(';');
        if (pathParameters >= 0) {
            path = path.substring(0, pathParameters);
        }
        if (path.isEmpty()) {
            path = "/";
        }
        // Bán khi mất mạng và màn hình khách không được đụng tới cơ sở dữ liệu; tự kiểm tra đăng nhập.
        if (isOfflinePath(path)) {
            return true;
        }
        if (!path.startsWith("/css/") && !path.startsWith("/js/") && !path.startsWith("/favicon")) {
            restoreRememberedLogin(request, response);
        }
        if (isPublicPath(path)) {
            return true;
        }

        HttpSession session = request.getSession(false);
        SessionUser sessionUser = session == null
                ? null
                : (SessionUser) session.getAttribute(SESSION_USER_ATTRIBUTE);
        if (sessionUser == null) {
            response.sendRedirect(request.getContextPath() + "/dang-nhap");
            return false;
        }

        AppUser account = appUserRepository.findById(sessionUser.id()).orElse(null);
        if (account == null || account.isDeleted() || !account.isEnabled()
                || account.getRole() != sessionUser.role()
                || !account.getPasswordHash().equals(sessionUser.passwordHash())) {
            String reason;
            if (account == null || account.isDeleted()) {
                reason = "deleted";
            } else if (!account.isEnabled()) {
                reason = "locked";
            } else if (account.getRole() != sessionUser.role()) {
                reason = "roleChanged";
            } else {
                reason = "passwordChanged";
            }
            session.invalidate();
            response.sendRedirect(request.getContextPath() + "/dang-nhap?" + reason);
            return false;
        }

        // Đổi mật khẩu là việc của chính mình: mọi tài khoản đăng nhập đều được vào.
        if (path.equals(CHANGE_PASSWORD_PATH)) {
            return true;
        }
        // Mật khẩu do người khác đặt: phải đổi xong mới được dùng phần mềm.
        if (account.isMustChangePassword()) {
            response.sendRedirect(request.getContextPath() + CHANGE_PASSWORD_PATH);
            return false;
        }

        // Bản cài đặt .exe: ai đang dùng phần mềm trên máy cũng cập nhật được.
        if (path.equals("/desktop/cap-nhat")) {
            return true;
        }

        if (!isAllowed(path, request.getMethod(), account.getRole())) {
            response.sendRedirect(request.getContextPath() + "/khong-co-quyen");
            return false;
        }
        return true;
    }

    /** Phiên đã hết (đóng trình duyệt, máy chủ khởi động lại) nhưng còn cookie ghi nhớ hợp lệ. */
    private void restoreRememberedLogin(HttpServletRequest request, HttpServletResponse response) {
        HttpSession existing = request.getSession(false);
        if (existing != null && existing.getAttribute(SESSION_USER_ATTRIBUTE) != null) {
            return;
        }
        if (!rememberMeService.hasCookie(request)) {
            return;
        }
        AppUser account = rememberMeService.resolve(request);
        if (account == null) {
            rememberMeService.forget(request, response);
            return;
        }
        HttpSession session = request.getSession(true);
        if (existing != null) {
            request.changeSessionId();
        }
        session.setAttribute(SESSION_USER_ATTRIBUTE, new SessionUser(
                account.getId(), account.getUsername(), account.getRole(), account.getPasswordHash()));
    }

    public static boolean isOfflinePath(String path) {
        return path.equals("/man-hinh-khach") || path.equals("/man-hinh-khach/gui.js")
                || path.equals("/ban-mat-mang") || path.startsWith("/ban-mat-mang/");
    }

    private boolean isPublicPath(String path) {
        return path.equals("/")
                || path.equals("/dang-nhap")
                || path.equals("/dang-xuat")
                || path.equals("/khong-co-quyen")
                || path.equals("/quen-mat-khau")
                || path.equals("/dat-lai-mat-khau")
                || path.startsWith("/css/")
                || path.startsWith("/js/")
                || path.startsWith("/favicon")
                || path.equals("/error")
                || path.equals("/desktop/heartbeat")
                || path.equals("/desktop/khung");
    }

    private boolean isAllowed(String path, String method, AccountRole role) {
        if (role == AccountRole.ADMIN) {
            return true;
        }
        if (path.startsWith("/tai-khoan")) {
            return false;
        }
        if (path.equals("/tong-quan")) {
            return "GET".equals(method) && role == AccountRole.MANAGER;
        }
        // Chấm công cá nhân: mọi nhân viên đều tự vào ca / ra ca
        if (path.equals("/cham-cong") || path.startsWith("/cham-cong/")) {
            return role != AccountRole.KHAC;
        }
        // Ảnh nhân viên hiện ở đầu trang của chính người đó, nên vai trò nào cũng xem được
        if (path.matches("^/nhan-vien/\\d+/anh$") && "GET".equals(method)) {
            return role != AccountRole.KHAC;
        }
        // Nhân viên: quản lý xem danh sách, xếp lịch, sửa chấm công, xem lương; chỉ quản trị viên thiết lập lương
        if (path.equals("/nhan-vien") || path.startsWith("/nhan-vien/")) {
            if (path.startsWith("/nhan-vien/thiet-lap") || path.startsWith("/nhan-vien/ca")
                    && !path.startsWith("/nhan-vien/cham-cong")) {
                return false;
            }
            return role == AccountRole.MANAGER;
        }
        // Kho hàng: thủ kho lập phiếu kiểm kho / xuất kho; quản lý được xem lịch sử phiếu
        if (path.equals("/kho") || path.startsWith("/kho/")) {
            if (role == AccountRole.WAREHOUSE) {
                return true;
            }
            return role == AccountRole.MANAGER && "GET".equals(method)
                    && (path.equals("/kho") || path.matches("^/kho/\\d+$"));
        }
        // Quầy thu ngân: trả hàng (khách mua ở quầy nào cũng trả được) và chốt ca
        if (path.equals("/tra-hang") || path.startsWith("/tra-hang/") || path.matches("^/hoa-don/\\d+/tra-hang$")) {
            return role == AccountRole.CASHIER || role == AccountRole.MANAGER;
        }
        // Đổi hàng và thông tin xuất hóa đơn VAT của khách
        if (path.matches("^/hoa-don/\\d+/(doi-hang|doi-hang/tinh-thu|thong-tin-thue)$")) {
            return role == AccountRole.CASHIER || role == AccountRole.MANAGER;
        }
        // Tạm giữ giỏ hàng ở quầy
        if (path.equals("/hoa-don/tam") || path.startsWith("/hoa-don/tam/")) {
            return role == AccountRole.CASHIER;
        }
        // Ảnh mặt hàng hiện ở quầy bán, kho, mua hàng
        if (path.matches("^/mat-hang/\\d+/anh$")) {
            return "GET".equals(method) && role != AccountRole.KHAC;
        }
        if (path.equals("/chot-ca") || path.startsWith("/chot-ca/")) {
            return role == AccountRole.CASHIER || role == AccountRole.MANAGER;
        }
        // Khách nợ: thu ngân xem và thu nợ; hủy phiếu thu và xuất Excel do quản lý
        if (path.equals("/khach-no") || path.startsWith("/khach-no/")) {
            return role == AccountRole.MANAGER || role == AccountRole.CASHIER
                    && path.matches("^/khach-no(/\\d+(/thu)?)?$");
        }
        // Sổ thu chi: thu ngân chỉ thấy khoản của mình (ThuChiService lọc theo người dùng)
        if (path.equals("/thu-chi") || path.startsWith("/thu-chi/")) {
            return role == AccountRole.MANAGER || role == AccountRole.CASHIER;
        }
        // Công nợ nhà cung cấp: nhân viên mua hàng và quản lý theo dõi, ghi nhận trả tiền
        if (path.equals("/nhap-hang/cong-no") || path.startsWith("/nhap-hang/cong-no/")) {
            return role == AccountRole.PURCHASING || role == AccountRole.MANAGER;
        }
        if (path.equals("/hoa-don/bao-cao") || path.startsWith("/hoa-don/bao-cao")) {
            return role == AccountRole.MANAGER;
        }
        // Quầy bán hàng xem trước khuyến mãi của giỏ hàng
        if (path.equals("/hoa-don/khuyen-mai/tinh-thu")) {
            return "GET".equals(method) && role == AccountRole.CASHIER;
        }
        // Chương trình khuyến mãi và nhật ký thao tác: quản lý
        if (path.equals("/khuyen-mai") || path.startsWith("/khuyen-mai/")) {
            return role == AccountRole.MANAGER;
        }
        if (path.equals("/nhat-ky") || path.startsWith("/nhat-ky/")) {
            return "GET".equals(method) && role == AccountRole.MANAGER;
        }
        if (path.equals("/mat-hang/excel")) {
            return "GET".equals(method)
                    && (role == AccountRole.WAREHOUSE || role == AccountRole.PURCHASING);
        }
        if (path.equals("/khach-hang/them")) {
            return (role == AccountRole.ADMIN || role == AccountRole.CASHIER)
                    && ("GET".equals(method) || "POST".equals(method));
        }
        if (path.startsWith("/khach-hang")) {
            return false;
        }
        if (path.equals("/mat-hang/tim-kiem")) {
            return "GET".equals(method)
                    && (role == AccountRole.CASHIER || role == AccountRole.WAREHOUSE
                    || role == AccountRole.PURCHASING);
        }
        if (path.equals("/mat-hang")) {
            return "GET".equals(method)
                    && (role == AccountRole.WAREHOUSE || role == AccountRole.PURCHASING);
        }
        if (path.equals("/mat-hang/them")) {
            // Nhân viên mua hàng cần tạo mặt hàng mới trước khi lập đơn đặt hàng
            return role == AccountRole.WAREHOUSE || role == AccountRole.PURCHASING;
        }
        if (path.startsWith("/mat-hang")) {
            return role == AccountRole.WAREHOUSE;
        }
        if (path.equals("/nhap-hang/nha-cung-cap")) {
            return "GET".equals(method)
                    ? role == AccountRole.PURCHASING || role == AccountRole.WAREHOUSE
                    || role == AccountRole.MANAGER
                    : role == AccountRole.PURCHASING;
        }
        if (path.matches("^/nhap-hang/nha-cung-cap/\\d+/sua$")) {
            return "GET".equals(method) && role == AccountRole.PURCHASING;
        }
        if (path.equals("/nhap-hang/nha-cung-cap/de-xuat")) {
            return "POST".equals(method)
                    && (role == AccountRole.WAREHOUSE || role == AccountRole.PURCHASING);
        }
        if (path.matches("^/nhap-hang/nha-cung-cap/de-xuat/\\d+/(duyet|tu-choi)$")) {
            return "POST".equals(method) && role == AccountRole.PURCHASING;
        }
        if (path.startsWith("/nhap-hang/nha-cung-cap/")) {
            return "POST".equals(method) && role == AccountRole.PURCHASING;
        }
        if (path.equals("/nhap-hang/tao")) {
            return role == AccountRole.PURCHASING;
        }
        if (path.equals("/nhap-hang")) {
            return "GET".equals(method)
                    ? role == AccountRole.PURCHASING || role == AccountRole.WAREHOUSE
                    || role == AccountRole.MANAGER
                    : role == AccountRole.PURCHASING;
        }
        if (path.matches("^/nhap-hang/\\d+/nhan$")) {
            return "POST".equals(method) && role == AccountRole.WAREHOUSE;
        }
        if (path.startsWith("/nhap-hang/")) {
            return role == AccountRole.PURCHASING
                    || role == AccountRole.WAREHOUSE
                    || role == AccountRole.MANAGER;
        }
        if (path.equals("/hoa-don/bao-cao")) {
            return "GET".equals(method) && role == AccountRole.MANAGER;
        }
        if (path.equals("/hoa-don")) {
            return "GET".equals(method) && role == AccountRole.MANAGER;
        }
        if (path.equals("/hoa-don/lap")) {
            return role == AccountRole.CASHIER
                    && ("GET".equals(method) || "POST".equals(method));
        }
        if (path.equals("/hoa-don/momo/ket-qua") || path.equals("/hoa-don/zalopay/ket-qua")) {
            return "GET".equals(method) && role == AccountRole.CASHIER;
        }
        if (path.matches("^/hoa-don/\\d+/huy$")) {
            return "POST".equals(method) && role == AccountRole.MANAGER;
        }
        if (path.matches("^/hoa-don/\\d+(/pdf)?$")) {
            return "GET".equals(method)
                    && (role == AccountRole.CASHIER || role == AccountRole.MANAGER);
        }
        return false;
    }
}
