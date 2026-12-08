package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.NhatKy;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.repository.NhatKyRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Ghi nhật ký các thao tác quan trọng (hủy hóa đơn, đổi giá, kiểm kho, trả tiền nhà cung cấp...).
 * Người thao tác lấy từ phiên đăng nhập hiện tại. Lỗi khi ghi nhật ký không làm hỏng thao tác chính.
 */
@Service
public class AuditService {
    private static final Logger LOG = LoggerFactory.getLogger(AuditService.class);

    private final NhatKyRepository nhatKyRepository;

    public AuditService(NhatKyRepository nhatKyRepository) {
        this.nhatKyRepository = nhatKyRepository;
    }

    /** Gọi sau khi thao tác chính đã thành công (từ controller, ngoài giao dịch của nghiệp vụ). */
    public void log(String action, String target, String detail) {
        try {
            NhatKy entry = new NhatKy();
            entry.setTime(LocalDateTime.now());
            SessionUser user = currentUser();
            if (user != null) {
                entry.setUserId(user.id());
                entry.setUsername(user.username());
            }
            entry.setAction(cut(action, 50));
            entry.setTarget(cut(target, 100));
            entry.setDetail(cut(detail, 1000));
            nhatKyRepository.save(entry);
        } catch (RuntimeException exception) {
            LOG.warn("Không ghi được nhật ký thao tác {}: {}", action, exception.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public Page<NhatKy> search(LocalDateTime from, LocalDateTime to, String username, String action,
                               String keyword, int page, int size) {
        String user = username == null || username.isBlank() ? null : username.trim().toLowerCase();
        String act = action == null || action.isBlank() ? null : action.trim();
        String key = keyword == null || keyword.isBlank() ? null : "%" + keyword.trim().toLowerCase() + "%";
        return nhatKyRepository.search(from, to, user, act, key, PageRequest.of(Math.max(0, page), size));
    }

    @Transactional(readOnly = true)
    public List<String> actions() {
        return nhatKyRepository.findActions();
    }

    @Transactional(readOnly = true)
    public List<String> usernames() {
        return nhatKyRepository.findUsernames();
    }

    /** Định dạng tiền cho nội dung nhật ký: 1.234.000 đ. */
    public static String vnd(Number amount) {
        return String.format("%,.0f", amount == null ? 0.0 : amount.doubleValue()).replace(',', '.') + " đ";
    }

    private static SessionUser currentUser() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        Object user = attributes.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE,
                RequestAttributes.SCOPE_SESSION);
        return user instanceof SessionUser sessionUser ? sessionUser : null;
    }

    private static String cut(String text, int max) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max - 1) + "…";
    }
}
