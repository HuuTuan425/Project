package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.HoaDonTam;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.repository.HoaDonTamRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Tạm giữ giỏ hàng: khách quên ví, chạy đi lấy thêm đồ thì cất giỏ lại để tính tiền cho khách sau.
 * Quầy nào cũng thấy và lấy lại được. Giỏ tạm giữ chưa trừ kho nên hàng vẫn bán được cho người khác.
 */
@RestController
@RequestMapping("/hoa-don/tam")
public class HoaDonTamController {
    private static final int MAX_LINES = 200;
    private static final int MAX_HELD = 100;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HoaDonTamRepository repository;

    public HoaDonTamController(HoaDonTamRepository repository) {
        this.repository = repository;
    }

    public record Line(Long productId, BigDecimal quantity, String unit) {
    }

    public record Cart(Long customerId, Integer points, String voucher, List<Line> lines) {
    }

    public record HoldRequest(String note, Double total, Cart cart) {
    }

    public record Held(Long id, String username, String note, int lineCount, double total, LocalDateTime createdAt) {
    }

    @GetMapping
    public List<Held> list() {
        return repository.findTop100ByOrderByCreatedAtAsc().stream()
                .map(held -> new Held(held.getId(), held.getUsername(), held.getNote(), held.getLineCount(),
                        held.getTotal(), held.getCreatedAt()))
                .toList();
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> hold(@RequestBody HoldRequest request, HttpSession session) {
        Cart cart = request.cart();
        if (cart == null || cart.lines() == null || cart.lines().isEmpty() || cart.lines().size() > MAX_LINES
                || cart.lines().stream().anyMatch(line -> line == null || line.productId() == null)) {
            return error("Giỏ hàng chưa có mặt hàng nào để tạm giữ.");
        }
        if (repository.count() >= MAX_HELD) {
            return error("Đang có quá nhiều hóa đơn tạm giữ. Hãy xóa bớt hóa đơn cũ.");
        }
        String data = JSON.writeValueAsString(cart);
        if (data.length() > 20_000) {
            return error("Giỏ hàng quá lớn để tạm giữ.");
        }
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        HoaDonTam held = new HoaDonTam();
        held.setUsername(user == null ? "" : user.username());
        String note = request.note() == null ? "" : request.note().trim();
        held.setNote(note.isEmpty() ? null : note.length() > 100 ? note.substring(0, 100) : note);
        held.setData(data);
        held.setLineCount(cart.lines().size());
        held.setTotal(request.total() == null || !Double.isFinite(request.total()) ? 0 : Math.max(0, request.total()));
        held.setCreatedAt(LocalDateTime.now());
        return ResponseEntity.ok(Map.of("id", repository.save(held).getId()));
    }

    /** Lấy lại giỏ hàng: đọc rồi xóa trong một giao dịch để hai quầy không cùng lấy một giỏ. */
    @PostMapping("/{id}/lay")
    @Transactional
    public ResponseEntity<?> resume(@PathVariable Long id) {
        HoaDonTam held = repository.findById(id).orElse(null);
        if (held == null || repository.removeById(id) == 0) {
            return error("Hóa đơn này đã được quầy khác lấy hoặc đã xóa.");
        }
        return ResponseEntity.ok(JSON.readValue(held.getData(), Cart.class));
    }

    @PostMapping("/{id}/xoa")
    @Transactional
    public ResponseEntity<Map<String, Object>> remove(@PathVariable Long id) {
        repository.removeById(id);
        return ResponseEntity.ok(Map.of());
    }

    private static ResponseEntity<Map<String, Object>> error(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}
