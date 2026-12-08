package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.NhatKy;
import com.vuhuutuan.Project.service.AuditService;
import java.time.LocalDate;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Nhật ký thao tác: quản lý xem ai đã hủy hóa đơn, đổi giá, kiểm kho... */
@Controller
@RequestMapping("/nhat-ky")
public class NhatKyController {
    private static final int PAGE_SIZE = 30;

    private final AuditService auditService;

    public NhatKyController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    public String danhSach(
            @RequestParam(required = false) LocalDate tuNgay,
            @RequestParam(required = false) LocalDate denNgay,
            @RequestParam(required = false) String nguoi,
            @RequestParam(required = false) String hanhDong,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            Model model
    ) {
        if (tuNgay != null && denNgay != null && tuNgay.isAfter(denNgay)) {
            model.addAttribute("errorMessage", "Từ ngày phải trước hoặc bằng đến ngày.");
            denNgay = tuNgay;
        }
        Page<NhatKy> result = auditService.search(
                tuNgay == null ? null : tuNgay.atStartOfDay(),
                denNgay == null ? null : denNgay.plusDays(1).atStartOfDay(),
                nguoi, hanhDong, q, page, PAGE_SIZE);
        if (page > 0 && page >= result.getTotalPages() && result.getTotalPages() > 0) {
            result = auditService.search(
                    tuNgay == null ? null : tuNgay.atStartOfDay(),
                    denNgay == null ? null : denNgay.plusDays(1).atStartOfDay(),
                    nguoi, hanhDong, q, result.getTotalPages() - 1, PAGE_SIZE);
        }
        model.addAttribute("entries", result.getContent());
        model.addAttribute("currentPage", result.getNumber());
        model.addAttribute("totalPages", Math.max(1, result.getTotalPages()));
        model.addAttribute("totalEntries", result.getTotalElements());
        model.addAttribute("tuNgay", tuNgay);
        model.addAttribute("denNgay", denNgay);
        model.addAttribute("nguoi", nguoi == null ? "" : nguoi);
        model.addAttribute("hanhDong", hanhDong == null ? "" : hanhDong);
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("actions", auditService.actions());
        model.addAttribute("usernames", auditService.usernames());
        return "nhatky/danhsach";
    }
}
