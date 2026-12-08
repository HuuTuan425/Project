package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.KhuyenMai;
import com.vuhuutuan.Project.model.LoaiKhuyenMai;
import com.vuhuutuan.Project.service.AuditService;
import com.vuhuutuan.Project.service.KhuyenMaiService;
import com.vuhuutuan.Project.service.MatHangService;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Quản lý chương trình khuyến mãi: mua X tặng Y, combo, giảm % / giảm tiền hóa đơn, mã giảm giá. */
@Controller
@RequestMapping("/khuyen-mai")
public class KhuyenMaiController {
    private final KhuyenMaiService khuyenMaiService;
    private final MatHangService matHangService;
    private final AuditService auditService;

    public KhuyenMaiController(KhuyenMaiService khuyenMaiService, MatHangService matHangService,
                               AuditService auditService) {
        this.khuyenMaiService = khuyenMaiService;
        this.matHangService = matHangService;
        this.auditService = auditService;
    }

    @InitBinder("khuyenMai")
    void allowFields(WebDataBinder binder) {
        // Không cho gửi kèm số lượt đã dùng, trạng thái hay mặt hàng (mặt hàng chọn qua productId riêng).
        binder.setAllowedFields("id", "name", "type", "buyQuantity", "freeQuantity", "value",
                "minimumOrder", "maximumDiscount", "code", "startsAt", "endsAt", "usageLimit");
    }

    @GetMapping
    public String danhSach(Model model) {
        List<KhuyenMai> promotions = khuyenMaiService.findAll();
        LocalDateTime now = LocalDateTime.now();
        model.addAttribute("promotions", promotions);
        model.addAttribute("runningCount", promotions.stream().filter(p -> p.isRunning(now)).count());
        model.addAttribute("voucherCount", promotions.stream().filter(p -> p.getCode() != null).count());
        model.addAttribute("totalUses", promotions.stream().mapToLong(p -> p.getUsageCount() == null ? 0 : p.getUsageCount()).sum());
        return "khuyenmai/danhsach";
    }

    @GetMapping("/them")
    public String them(@RequestParam(required = false) LoaiKhuyenMai loai, Model model) {
        KhuyenMai promo = new KhuyenMai();
        promo.setType(loai == null ? LoaiKhuyenMai.MUA_TANG : loai);
        return form(promo, null, null, model);
    }

    @GetMapping("/{id}/sua")
    public String sua(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            KhuyenMai promo = khuyenMaiService.findById(id);
            return form(promo,
                    promo.getProduct() == null ? null : promo.getProduct().getMaMatHang(),
                    promo.getProduct2() == null ? null : promo.getProduct2().getMaMatHang(), model);
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/khuyen-mai";
        }
    }

    @PostMapping("/luu")
    public String luu(
            @ModelAttribute("khuyenMai") KhuyenMai promo,
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long product2Id,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        boolean isNew = promo.getId() == null;
        List<String> errors;
        try {
            errors = khuyenMaiService.save(promo, productId, product2Id);
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/khuyen-mai";
        }
        if (!errors.isEmpty()) {
            model.addAttribute("errors", errors);
            return form(promo, productId, product2Id, model);
        }
        auditService.log(isNew ? "Tạo khuyến mãi" : "Sửa khuyến mãi", "KM " + promo.getId() + " · " + promo.getName(),
                promo.getSummary() + (promo.getCode() != null ? " · mã " + promo.getCode() : ""));
        redirectAttributes.addFlashAttribute("successMessage",
                (isNew ? "Đã tạo" : "Đã cập nhật") + " chương trình \"" + promo.getName() + "\".");
        return "redirect:/khuyen-mai";
    }

    @PostMapping("/{id}/bat-tat")
    public String batTat(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            KhuyenMai promo = khuyenMaiService.toggle(id);
            auditService.log(promo.isActive() ? "Bật khuyến mãi" : "Tắt khuyến mãi",
                    "KM " + promo.getId() + " · " + promo.getName(), null);
            redirectAttributes.addFlashAttribute("successMessage",
                    (promo.isActive() ? "Đã bật" : "Đã tắt") + " chương trình \"" + promo.getName() + "\".");
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/khuyen-mai";
    }

    private String form(KhuyenMai promo, Long productId, Long product2Id, Model model) {
        model.addAttribute("khuyenMai", promo);
        model.addAttribute("productId", productId);
        model.addAttribute("product2Id", product2Id);
        model.addAttribute("types", Arrays.asList(LoaiKhuyenMai.values()));
        model.addAttribute("matHangs", matHangService.findAll());
        return "khuyenmai/form";
    }
}
