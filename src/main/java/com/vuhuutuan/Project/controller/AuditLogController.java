package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.AuditLog;
import com.vuhuutuan.Project.service.AuditLogService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.Locale;

@Controller
public class AuditLogController {
    private static final int PAGE_SIZE = 20;

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping("/nhat-ky")
    public String danhSach(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String chucNang,
            @RequestParam(required = false) LocalDate tuNgay,
            @RequestParam(required = false) LocalDate denNgay,
            @RequestParam(defaultValue = "0") int page,
            Model model
    ) {
        String search = q == null ? "" : q.trim();
        String module = chucNang == null || chucNang.isBlank() ? null : chucNang.trim();
        model.addAttribute("q", search);
        model.addAttribute("chucNang", module == null ? "" : module);
        model.addAttribute("tuNgay", tuNgay);
        model.addAttribute("denNgay", denNgay);
        model.addAttribute("modules", auditLogService.modules());

        if (tuNgay != null && denNgay != null && tuNgay.isAfter(denNgay)) {
            model.addAttribute("errorMessage", "Từ ngày phải trước hoặc bằng đến ngày.");
            model.addAttribute("logs", Page.empty());
            model.addAttribute("currentPage", 0);
            model.addAttribute("totalPages", 1);
            return "nhatky/danhsach";
        }

        String keyword = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT) + "%";
        Page<AuditLog> logs = auditLogService.search(
                keyword,
                module,
                tuNgay == null ? null : tuNgay.atStartOfDay(),
                denNgay == null ? null : denNgay.plusDays(1).atStartOfDay(),
                PageRequest.of(Math.max(0, page), PAGE_SIZE)
        );
        model.addAttribute("logs", logs);
        model.addAttribute("currentPage", logs.getNumber());
        model.addAttribute("totalPages", Math.max(1, logs.getTotalPages()));
        return "nhatky/danhsach";
    }
}
