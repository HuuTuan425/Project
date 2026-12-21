package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.service.AuditService;
import com.vuhuutuan.Project.service.CaiDatService;
import com.vuhuutuan.Project.service.KhachNoService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Cài đặt cửa hàng; chỉ quản trị viên (SessionAuthInterceptor chặn các vai trò khác). */
@Controller
@RequestMapping("/cai-dat")
public class CaiDatController {
    private final CaiDatService caiDatService;
    private final AuditService auditService;
    private final KhachNoService khachNoService;

    public CaiDatController(CaiDatService caiDatService, AuditService auditService,
                            KhachNoService khachNoService) {
        this.khachNoService = khachNoService;
        this.caiDatService = caiDatService;
        this.auditService = auditService;
    }

    @GetMapping
    public String form(Model model) {
        model.addAttribute("store", caiDatService.store());
        model.addAttribute("banks", CaiDatService.BANKS);
        return "caidat";
    }

    @PostMapping
    public String save(@RequestParam(defaultValue = "") String ten, @RequestParam(defaultValue = "") String diaChi,
                       @RequestParam(defaultValue = "") String dienThoai,
                       @RequestParam(defaultValue = "") String maSoThue,
                       @RequestParam(defaultValue = "") String loiCamOn,
                       @RequestParam(defaultValue = "") String nganHang,
                       @RequestParam(defaultValue = "") String soTaiKhoan,
                       @RequestParam(defaultValue = "") String chuTaiKhoan,
                       @RequestParam(defaultValue = "false") boolean choNo,
                       @RequestParam(defaultValue = "false") boolean duyetTra,
                       Model model, RedirectAttributes redirectAttributes) {
        CaiDatService.Store before = caiDatService.store();
        try {
            CaiDatService.Store after = caiDatService.save(ten, diaChi, dienThoai, maSoThue, loiCamOn, nganHang,
                    soTaiKhoan, chuTaiKhoan, choNo, duyetTra);
            khachNoService.refreshMenu();
            // Đổi tài khoản nhận tiền là việc cần tra lại được, nên ghi rõ tài khoản cũ và mới.
            auditService.log("Cài đặt cửa hàng", after.name(), before.bankAccount().equals(after.bankAccount())
                    && before.bankBin().equals(after.bankBin()) ? "Sửa thông tin cửa hàng"
                    : "Đổi tài khoản nhận tiền: " + account(before) + " → " + account(after));
            if (before.allowDebt() != after.allowDebt()) {
                auditService.log("Cài đặt cửa hàng", after.name(),
                        after.allowDebt() ? "Bật cho khách mua nợ" : "Tắt cho khách mua nợ");
            }
            if (before.approveReturns() != after.approveReturns()) {
                auditService.log("Cài đặt cửa hàng", after.name(), after.approveReturns()
                        ? "Bật quản lý duyệt khi trả, đổi hàng" : "Tắt quản lý duyệt khi trả, đổi hàng");
            }
            redirectAttributes.addFlashAttribute("successMessage", "Đã lưu cài đặt cửa hàng.");
            return "redirect:/cai-dat";
        } catch (IllegalArgumentException exception) {
            model.addAttribute("errorMessage", exception.getMessage());
            model.addAttribute("store", new CaiDatService.Store(ten, diaChi, dienThoai, maSoThue, loiCamOn, nganHang,
                    soTaiKhoan, chuTaiKhoan, choNo, duyetTra));
            model.addAttribute("banks", CaiDatService.BANKS);
            return "caidat";
        }
    }

    private static String account(CaiDatService.Store store) {
        return store.hasBank() ? store.bankName() + " " + store.bankAccount() + " " + store.bankOwner() : "chưa có";
    }
}
