package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.model.TraHang;
import com.vuhuutuan.Project.repository.TraHangRepository;
import com.vuhuutuan.Project.service.TraHangService;
import jakarta.servlet.http.HttpSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;

/** Trả hàng: thu ngân hoặc quản lý nhận lại hàng khách trả, nhập lại kho và hoàn tiền. */
@Controller
public class TraHangController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AuditService auditService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.DuyetTraHangService duyetTraHangService;

    private static final int PAGE_SIZE = 20;

    private final TraHangService traHangService;
    private final TraHangRepository traHangRepository;

    public TraHangController(TraHangService traHangService, TraHangRepository traHangRepository) {
        this.traHangService = traHangService;
        this.traHangRepository = traHangRepository;
    }

    @GetMapping("/tra-hang")
    public String danhSach(
            @RequestParam(required = false) String hoaDon,
            @RequestParam(defaultValue = "0") int trang,
            HttpSession session,
            Model model
    ) {
        if (hoaDon != null && !hoaDon.isBlank()) {
            String digits = hoaDon.replaceAll("\\D", "");
            if (digits.isEmpty() || digits.length() > 18) {
                model.addAttribute("errorMessage", "Mã hóa đơn chỉ gồm chữ số, ví dụ 125.");
            } else {
                return "redirect:/hoa-don/" + Long.parseLong(digits) + "/tra-hang";
            }
        }
        SessionUser user = currentUser(session);
        boolean seeAll = user != null && (user.isAdmin() || user.isManager());
        Page<TraHang> page = traHangService.history(seeAll ? null : (user == null ? -1L : user.id()),
                PageRequest.of(Math.max(0, trang), PAGE_SIZE));
        model.addAttribute("returns", page);
        model.addAttribute("seeAll", seeAll);
        model.addAttribute("hoaDon", hoaDon);
        return "trahang/danhsach";
    }

    @GetMapping("/tra-hang/{id:\\d+}")
    @Transactional(readOnly = true)
    public String chiTiet(@PathVariable Long id, HttpSession session, Model model,
                          RedirectAttributes redirectAttributes) {
        TraHang traHang = traHangRepository.findById(id).orElse(null);
        SessionUser user = currentUser(session);
        if (traHang == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy phiếu trả hàng.");
            return "redirect:/tra-hang";
        }
        boolean seeAll = user != null && (user.isAdmin() || user.isManager());
        if (!seeAll && (user == null || !traHang.getCreatedBy().getId().equals(user.id()))) {
            return "redirect:/khong-co-quyen";
        }
        traHang.getLines().forEach(line -> line.getProduct().getTenMatHang());
        traHang.getInvoice().getMaHoaDon();
        if (traHang.getExchangeInvoice() != null) {
            traHang.getExchangeInvoice().getTongTien();
        }
        traHang.getCreatedBy().getFullName();
        if (traHang.getApprovedBy() != null) {
            traHang.getApprovedBy().getFullName();
        }
        model.addAttribute("traHang", traHang);
        return "trahang/chitiet";
    }

    @GetMapping("/hoa-don/{id:\\d+}/tra-hang")
    public String form(@PathVariable Long id, HttpSession session, Model model,
                       RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("view", traHangService.view(id));
            model.addAttribute("needApproval", duyetTraHangService.isRequired(currentUser(session)));
            return "trahang/form";
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/tra-hang";
        }
    }

    @PostMapping("/hoa-don/{id:\\d+}/tra-hang")
    public String luu(
            @PathVariable Long id,
            @RequestParam Map<String, String> params,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Map<Long, Integer> quantities = readReturnQuantities(traHangService, id, params);
            SessionUser user = currentUser(session);
            var approver = duyetTraHangService.approve(user, params.get("nguoiDuyet"), params.get("matKhauDuyet"));
            TraHang saved = traHangService.createReturn(id, quantities, params.get("lyDo"),
                    user == null ? "" : user.username(), approver);
            auditService.log("Trả hàng", "HĐ " + id + " · phiếu TH" + saved.getId(),
                    "Hoàn " + com.vuhuutuan.Project.service.AuditService.vnd(saved.getRefundTotal())
                            + (saved.getTruNo() > 0 ? ", trong đó trừ nợ "
                            + com.vuhuutuan.Project.service.AuditService.vnd(saved.getTruNo()) : "")
                            + " (" + saved.getRefundMethod().getDisplayName() + "), " + saved.getLines().size()

                            + " mặt hàng. Lý do: " + saved.getReason()
                            + (approver == null ? "" : ". Duyệt: " + approver.getUsername()));
            String debt = saved.getTruNo() > 0 ? " Trừ vào nợ của khách "
                    + com.vuhuutuan.Project.service.AuditService.vnd(saved.getTruNo()) + "." : "";
            redirectAttributes.addFlashAttribute("successMessage", "Đã nhận lại hàng và nhập lại kho." + debt
                    + (!debt.isEmpty() && saved.getPaidOut() < 1 ? " Không phải trả tiền cho khách."
                    : " Hoàn cho khách " + com.vuhuutuan.Project.service.AuditService.vnd(saved.getPaidOut()) + " ("
                    + saved.getRefundMethod().getDisplayName() + ")."));
            return "redirect:/tra-hang/" + saved.getId();
        } catch (IllegalArgumentException | IllegalStateException exception) {
            model.addAttribute("errorMessage", exception.getMessage());
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/tra-hang";
        }
        model.addAttribute("view", traHangService.view(id));
        model.addAttribute("needApproval", duyetTraHangService.isRequired(currentUser(session)));
        model.addAttribute("entered", withoutPassword(params));
        return "trahang/form";
    }

    /** Khi hiện lại biểu mẫu thì không gửi mật khẩu của quản lý về trang. */
    static Map<String, String> withoutPassword(Map<String, String> params) {
        Map<String, String> result = new LinkedHashMap<>(params);
        result.remove("matKhauDuyet");
        return result;
    }

    /** Đọc số lượng trả từ các ô "tra_{mã dòng}". Hàng cân ký nhập theo kg, quy về gam như khi bán. */
    static Map<Long, Integer> readReturnQuantities(TraHangService service, Long invoiceId, Map<String, String> params) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        Map<Long, com.vuhuutuan.Project.model.MatHang> productsByLine = new java.util.HashMap<>();
        service.view(invoiceId).lines().forEach(l -> productsByLine.put(l.line().getId(), l.line().getMatHang()));
        params.forEach((name, value) -> {
            if (name.startsWith("tra_") && value != null && !value.isBlank()) {
                long lineId;
                try {
                    lineId = Long.parseLong(name.substring(4));
                } catch (NumberFormatException exception) {
                    throw new IllegalArgumentException("Dòng hàng trả không hợp lệ.");
                }
                var product = productsByLine.get(lineId);
                if (product == null) {
                    throw new IllegalArgumentException("Dòng hàng trả không thuộc hóa đơn này.");
                }
                try {
                    quantities.put(lineId, product.parseSoLuong(value, false));
                } catch (ArithmeticException exception) {
                    throw new IllegalArgumentException("Số lượng trả quá lớn.");
                }
            }
        });
        return quantities;
    }

    private static SessionUser currentUser(HttpSession session) {
        return (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
    }
}
