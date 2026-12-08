package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.DanhMuc;
import com.vuhuutuan.Project.repository.DanhMucRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.Map;

/** Quản lý danh mục mặt hàng: thêm, đổi tên, xóa danh mục chưa có mặt hàng. */
@Controller
@RequestMapping("/mat-hang/danh-muc")
public class DanhMucController {
    private static final int MAX_NAME_LENGTH = 80;
    private static final int MAX_DESCRIPTION_LENGTH = 255;

    private final DanhMucRepository danhMucRepository;
    private final MatHangRepository matHangRepository;

    public DanhMucController(DanhMucRepository danhMucRepository, MatHangRepository matHangRepository) {
        this.danhMucRepository = danhMucRepository;
        this.matHangRepository = matHangRepository;
    }

    @GetMapping
    public String danhSach(@RequestParam(name = "sua", required = false) Long editingId, Model model) {
        Map<Long, Long> productCounts = new HashMap<>();
        for (Object[] row : matHangRepository.countActiveProductsByCategory()) {
            productCounts.put((Long) row[0], (Long) row[1]);
        }
        model.addAttribute("danhMucs", danhMucRepository.findAllByOrderByTenDanhMucAsc());
        model.addAttribute("productCounts", productCounts);
        model.addAttribute("editingId", editingId);
        return "mathang/danhmuc";
    }

    @PostMapping
    public String them(
            @RequestParam(defaultValue = "") String tenDanhMuc,
            @RequestParam(defaultValue = "") String moTa,
            RedirectAttributes redirectAttributes
    ) {
        String name = tenDanhMuc.trim();
        String error = validate(name, moTa.trim(), null);
        if (error != null) {
            redirectAttributes.addFlashAttribute("errorMessage", error);
            redirectAttributes.addFlashAttribute("draftName", name);
            redirectAttributes.addFlashAttribute("draftDescription", moTa.trim());
            return "redirect:/mat-hang/danh-muc";
        }
        DanhMuc danhMuc = new DanhMuc();
        danhMuc.setTenDanhMuc(name);
        danhMuc.setMoTa(moTa.isBlank() ? null : moTa.trim());
        danhMucRepository.save(danhMuc);
        redirectAttributes.addFlashAttribute("successMessage", "Đã thêm danh mục \"" + name + "\".");
        return "redirect:/mat-hang/danh-muc";
    }

    @PostMapping("/{id}/sua")
    public String sua(
            @PathVariable Long id,
            @RequestParam(defaultValue = "") String tenDanhMuc,
            @RequestParam(defaultValue = "") String moTa,
            RedirectAttributes redirectAttributes
    ) {
        DanhMuc danhMuc = danhMucRepository.findById(id).orElse(null);
        if (danhMuc == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy danh mục.");
            return "redirect:/mat-hang/danh-muc";
        }
        String name = tenDanhMuc.trim();
        String error = validate(name, moTa.trim(), id);
        if (error != null) {
            redirectAttributes.addFlashAttribute("errorMessage", error);
            return "redirect:/mat-hang/danh-muc?sua=" + id;
        }
        danhMuc.setTenDanhMuc(name);
        danhMuc.setMoTa(moTa.isBlank() ? null : moTa.trim());
        danhMucRepository.save(danhMuc);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật danh mục \"" + name + "\".");
        return "redirect:/mat-hang/danh-muc";
    }

    @PostMapping("/{id}/xoa")
    @Transactional
    public String xoa(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        DanhMuc danhMuc = danhMucRepository.findById(id).orElse(null);
        if (danhMuc == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy danh mục.");
            return "redirect:/mat-hang/danh-muc";
        }
        long activeProducts = matHangRepository.countByDanhMucAndDeletedAtIsNull(danhMuc);
        if (activeProducts > 0) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Danh mục \"" + danhMuc.getTenDanhMuc() + "\" đang có " + activeProducts
                            + " mặt hàng. Hãy chuyển các mặt hàng sang danh mục khác trước khi xóa.");
            return "redirect:/mat-hang/danh-muc";
        }
        // Mặt hàng đã ẩn (xóa mềm) vẫn có thể trỏ tới danh mục này: bỏ liên kết trước khi xóa.
        matHangRepository.detachCategory(danhMuc);
        danhMucRepository.delete(danhMuc);
        redirectAttributes.addFlashAttribute("successMessage", "Đã xóa danh mục \"" + danhMuc.getTenDanhMuc() + "\".");
        return "redirect:/mat-hang/danh-muc";
    }

    private String validate(String name, String description, Long currentId) {
        if (name.isEmpty()) {
            return "Tên danh mục không được để trống.";
        }
        if (name.length() > MAX_NAME_LENGTH) {
            return "Tên danh mục tối đa " + MAX_NAME_LENGTH + " ký tự.";
        }
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            return "Mô tả tối đa " + MAX_DESCRIPTION_LENGTH + " ký tự.";
        }
        boolean duplicate = currentId == null
                ? danhMucRepository.existsByTenDanhMucIgnoreCase(name)
                : danhMucRepository.existsByTenDanhMucIgnoreCaseAndMaDanhMucNot(name, currentId);
        return duplicate ? "Danh mục \"" + name + "\" đã có." : null;
    }
}
