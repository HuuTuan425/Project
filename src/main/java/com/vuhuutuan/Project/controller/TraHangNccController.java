package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.model.TraHangNcc;
import com.vuhuutuan.Project.service.AuditService;
import com.vuhuutuan.Project.service.CongNoService;
import com.vuhuutuan.Project.service.TraHangNccService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;

/** Trả hàng cho nhà cung cấp: thủ kho, nhân viên mua hàng và quản lý lập phiếu. */
@Controller
@RequestMapping("/nhap-hang/tra-hang")
public class TraHangNccController {
    private static final int PAGE_SIZE = 20;

    private final TraHangNccService service;
    private final CongNoService congNoService;
    private final AuditService auditService;

    public TraHangNccController(TraHangNccService service, CongNoService congNoService, AuditService auditService) {
        this.service = service;
        this.congNoService = congNoService;
        this.auditService = auditService;
    }

    @GetMapping
    public String list(@RequestParam(defaultValue = "0") int trang, Model model) {
        model.addAttribute("returns", service.history(trang, PAGE_SIZE));
        return "nhaphang/trahangncc";
    }

    @GetMapping("/lap")
    public String form(@RequestParam(required = false) Long ncc, Model model) {
        addOptions(ncc, model);
        return "nhaphang/laptrahangncc";
    }

    @PostMapping("/lap")
    public String save(@RequestParam Long ncc, @RequestParam Map<String, String> params, HttpSession session,
                       Model model, RedirectAttributes redirectAttributes) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        try {
            TraHangNcc saved = service.create(ncc, readQuantities(params), params.get("lyDo"), user.id());
            auditService.log("Trả hàng NCC", "TN" + saved.getId() + " · " + saved.getSupplier().getName(),
                    saved.getLines().size() + " lô hàng, " + AuditService.vnd(saved.getTotal())
                            + ". Lý do: " + saved.getReason());
            redirectAttributes.addFlashAttribute("successMessage", "Đã lập phiếu trả hàng, trừ kho và trừ "
                    + AuditService.vnd(saved.getTotal()) + " vào tiền còn nợ nhà cung cấp.");
            return "redirect:/nhap-hang/tra-hang/" + saved.getId();
        } catch (IllegalArgumentException exception) {
            model.addAttribute("errorMessage", exception.getMessage());
            model.addAttribute("entered", params);
            addOptions(ncc, model);
            return "nhaphang/laptrahangncc";
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/nhap-hang/tra-hang";
        }
    }

    @GetMapping("/{id:\\d+}")
    public String detail(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("phieu", service.detail(id));
            return "nhaphang/chitiettrahangncc";
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/nhap-hang/tra-hang";
        }
    }

    private void addOptions(Long supplierId, Model model) {
        var rows = congNoService.rows();
        model.addAttribute("suppliers", rows.stream().map(CongNoService.DebtRow::supplier).toList());
        var selected = rows.stream().filter(row -> row.supplier().getId().equals(supplierId)).findFirst().orElse(null);
        model.addAttribute("selected", selected);
        if (selected != null) {
            model.addAttribute("batches", service.returnableBatches(supplierId));
        }
    }

    /** Các ô lo_{mã lô}; ô trống hoặc bằng 0 là không trả lô đó. */
    private static Map<Long, String> readQuantities(Map<String, String> params) {
        Map<Long, String> result = new LinkedHashMap<>();
        params.forEach((name, value) -> {
            if (!name.matches("lo_\\d{1,18}") || value.isBlank()) {
                return;
            }
            try {
                if (new BigDecimal(value.trim().replace(',', '.')).signum() == 0) {
                    return;
                }
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Số lượng trả \"" + value.trim() + "\" không hợp lệ.");
            }
            result.put(Long.valueOf(name.substring(3)), value);
        });
        return result;
    }
}
