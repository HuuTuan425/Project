package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.CaThuNgan;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.repository.CaThuNganRepository;
import com.vuhuutuan.Project.service.CaThuNganService;
import jakarta.servlet.http.HttpSession;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;

/** Chốt ca thu ngân: mở ca, theo dõi tiền trong ca và đối chiếu tiền mặt khi kết thúc ca. */
@Controller
@RequestMapping("/chot-ca")
public class ChotCaController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AuditService auditService;

    private static final int PAGE_SIZE = 20;

    private final CaThuNganService caThuNganService;
    private final CaThuNganRepository caThuNganRepository;

    public ChotCaController(CaThuNganService caThuNganService, CaThuNganRepository caThuNganRepository) {
        this.caThuNganService = caThuNganService;
        this.caThuNganRepository = caThuNganRepository;
    }

    @GetMapping
    public String index(HttpSession session, Model model) {
        SessionUser user = currentUser(session);
        var open = caThuNganService.openShift(user.id());
        if (open.isPresent()) {
            model.addAttribute("summary", caThuNganService.summarize(open.get(), LocalDateTime.now()));
        } else {
            caThuNganService.lastClosedShift(user.id()).ifPresent(last -> model.addAttribute("lastShift", last));
        }
        return "chotca/index";
    }

    @PostMapping("/mo")
    public String mo(@RequestParam(required = false) String tienDauCa, HttpSession session,
                     RedirectAttributes redirectAttributes) {
        try {
            caThuNganService.open(currentUser(session).id(), parseMoney(tienDauCa));
            redirectAttributes.addFlashAttribute("successMessage", "Đã mở ca. Chúc bạn một ca làm việc thuận lợi!");
        } catch (IllegalArgumentException | IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/chot-ca";
    }

    @PostMapping("/dong")
    public String dong(@RequestParam(required = false) String tienMatThucTe,
                       @RequestParam(required = false) String ghiChu,
                       HttpSession session, RedirectAttributes redirectAttributes) {
        try {
            CaThuNgan shift = caThuNganService.close(currentUser(session).id(), parseMoney(tienMatThucTe), ghiChu);
            auditService.log("Chốt ca", "Ca " + shift.getId(),
                    "Dự kiến " + com.vuhuutuan.Project.service.AuditService.vnd(shift.getExpectedCash())
                            + ", thực tế " + com.vuhuutuan.Project.service.AuditService.vnd(shift.getCountedCash())
                            + ", chênh lệch " + com.vuhuutuan.Project.service.AuditService.vnd(shift.getDifference())
                            + (shift.getNote() == null ? "" : ". Ghi chú: " + shift.getNote()));
            redirectAttributes.addFlashAttribute("successMessage", "Đã chốt ca. Bạn có thể in biên bản chốt ca.");
            return "redirect:/chot-ca/" + shift.getId();
        } catch (IllegalArgumentException | IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            redirectAttributes.addFlashAttribute("enteredCash", tienMatThucTe);
            redirectAttributes.addFlashAttribute("enteredNote", ghiChu);
            return "redirect:/chot-ca";
        }
    }

    @GetMapping("/lich-su")
    public String lichSu(@RequestParam(defaultValue = "0") int trang, HttpSession session, Model model) {
        SessionUser user = currentUser(session);
        boolean seeAll = user.isAdmin() || user.isManager();
        model.addAttribute("shifts", caThuNganService.history(seeAll ? null : user.id(),
                PageRequest.of(Math.max(0, trang), PAGE_SIZE)));
        model.addAttribute("seeAll", seeAll);
        return "chotca/lichsu";
    }

    @GetMapping("/{id:\\d+}")
    public String chiTiet(@PathVariable Long id, HttpSession session, Model model,
                          RedirectAttributes redirectAttributes) {
        SessionUser user = currentUser(session);
        CaThuNgan shift = caThuNganRepository.findById(id).orElse(null);
        if (shift == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy ca thu ngân.");
            return "redirect:/chot-ca/lich-su";
        }
        if (!user.isAdmin() && !user.isManager() && !shift.getCashier().getId().equals(user.id())) {
            return "redirect:/khong-co-quyen";
        }
        model.addAttribute("summary", caThuNganService.summarize(shift,
                shift.isOpen() ? LocalDateTime.now() : shift.getClosedAt()));
        return "chotca/chitiet";
    }

    private static Double parseMoney(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(value.replace(".", "").replace(",", "").replace(" ", "").trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Số tiền không hợp lệ.");
        }
    }

    private static SessionUser currentUser(HttpSession session) {
        return (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
    }
}
