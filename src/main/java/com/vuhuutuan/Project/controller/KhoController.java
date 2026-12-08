package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.PhieuKho;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.model.StockDocumentType;
import com.vuhuutuan.Project.repository.DanhMucRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.PhieuKhoRepository;
import com.vuhuutuan.Project.service.KhoService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Kho hàng: phiếu kho, kiểm kho, xuất hủy, xuất dùng nội bộ. */
@Controller
@RequestMapping("/kho")
public class KhoController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AuditService auditService;

    private final KhoService khoService;
    private final PhieuKhoRepository phieuKhoRepository;
    private final MatHangRepository matHangRepository;
    private final DanhMucRepository danhMucRepository;

    public KhoController(
            KhoService khoService,
            PhieuKhoRepository phieuKhoRepository,
            MatHangRepository matHangRepository,
            DanhMucRepository danhMucRepository
    ) {
        this.khoService = khoService;
        this.phieuKhoRepository = phieuKhoRepository;
        this.matHangRepository = matHangRepository;
        this.danhMucRepository = danhMucRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public String danhSach(@RequestParam(name = "loai", required = false) String typeSlug, Model model) {
        StockDocumentType type = StockDocumentType.fromSlug(typeSlug);
        List<PhieuKho> documents = type == null
                ? phieuKhoRepository.findAllByOrderByCreatedAtDescIdDesc()
                : phieuKhoRepository.findByTypeOrderByCreatedAtDescIdDesc(type);
        // Đọc trước tên người tạo và số dòng để template không phải mở phiên lazy
        documents.forEach(document -> {
            if (document.getCreatedBy() != null) {
                document.getCreatedBy().getUsername();
            }
            document.getLines().size();
        });
        model.addAttribute("documents", documents);
        model.addAttribute("types", StockDocumentType.values());
        model.addAttribute("loai", type == null ? null : type.getSlug());
        return "kho/danhsach";
    }

    @GetMapping("/{id:\\d+}")
    @Transactional(readOnly = true)
    public String chiTiet(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        PhieuKho document = phieuKhoRepository.findById(id).orElse(null);
        if (document == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy phiếu kho.");
            return "redirect:/kho";
        }
        if (document.getCreatedBy() != null) {
            document.getCreatedBy().getUsername();
        }
        document.getLines().forEach(line -> line.getProduct().getTenMatHang());
        model.addAttribute("document", document);
        return "kho/chitiet";
    }

    @GetMapping("/kiem-kho")
    public String formKiemKho(Model model) {
        model.addAttribute("products", matHangRepository.findByDeletedAtIsNullOrderByTenMatHangAsc());
        model.addAttribute("danhMucs", danhMucRepository.findAllByOrderByTenDanhMucAsc());
        return "kho/kiemkho";
    }

    @PostMapping("/kiem-kho")
    public String kiemKho(
            @RequestParam Map<String, String> params,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        // Các ô số lượng thực tế có tên thucTe_<mã mặt hàng>; ô bỏ trống nghĩa là không kiểm mặt hàng đó
        Map<Long, Integer> actual = new LinkedHashMap<>();
        try {
            for (Map.Entry<String, String> entry : params.entrySet()) {
                if (!entry.getKey().startsWith("thucTe_") || entry.getValue() == null || entry.getValue().isBlank()) {
                    continue;
                }
                Long productId = Long.valueOf(entry.getKey().substring("thucTe_".length()));
                MatHang product = matHangRepository.findById(productId)
                        .orElseThrow(() -> new IllegalArgumentException("Có mặt hàng không còn tồn tại."));
                actual.put(productId, product.parseSoLuong(entry.getValue(), false));
            }
        } catch (NumberFormatException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", "Số lượng thực tế không hợp lệ.");
            return "redirect:/kho/kiem-kho";
        } catch (IllegalArgumentException | ArithmeticException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception instanceof ArithmeticException
                    ? "Số lượng thực tế quá lớn." : exception.getMessage());
            return "redirect:/kho/kiem-kho";
        }
        if (actual.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Hãy nhập số lượng thực tế cho ít nhất một mặt hàng.");
            return "redirect:/kho/kiem-kho";
        }
        try {
            PhieuKho document = khoService.stockTake(actual, params.get("ghiChu"), currentUserId(session));
            auditService.log("Kiểm kho", "Phiếu kho " + document.getId(),
                    "Cân bằng " + document.getLines().size() + " mặt hàng có chênh lệch");
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã cân bằng kho cho " + document.getLines().size() + " mặt hàng có chênh lệch.");
            return "redirect:/kho/" + document.getId();
        } catch (IllegalArgumentException | IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/kho/kiem-kho";
        }
    }

    @GetMapping("/xuat")
    public String formXuat(@RequestParam(name = "loai", defaultValue = "xuat-huy") String typeSlug, Model model) {
        StockDocumentType type = StockDocumentType.fromSlug(typeSlug);
        if (type == null || type == StockDocumentType.KIEM_KHO) {
            type = StockDocumentType.XUAT_HUY;
        }
        List<MatHang> inStock = new ArrayList<>(matHangRepository.findByDeletedAtIsNullOrderByTenMatHangAsc());
        inStock.removeIf(product -> product.getQuantityInStock() == null || product.getQuantityInStock() <= 0);
        model.addAttribute("type", type);
        model.addAttribute("products", inStock);
        return "kho/xuat";
    }

    @PostMapping("/xuat")
    public String xuat(
            @RequestParam(name = "loai", defaultValue = "xuat-huy") String typeSlug,
            @RequestParam(name = "productId", required = false) List<Long> productIds,
            @RequestParam(name = "quantity", required = false) List<String> quantities,
            @RequestParam(name = "ghiChu", required = false) String note,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        StockDocumentType type = StockDocumentType.fromSlug(typeSlug);
        if (type == null || type == StockDocumentType.KIEM_KHO) {
            type = StockDocumentType.XUAT_HUY;
        }
        Map<Long, Integer> lines = new LinkedHashMap<>();
        if (productIds != null) {
            for (int i = 0; i < productIds.size(); i++) {
                Long productId = productIds.get(i);
                String quantityText = quantities != null && i < quantities.size() ? quantities.get(i) : null;
                if (productId == null) {
                    continue;
                }
                if (quantityText == null || quantityText.isBlank()) {
                    redirectAttributes.addFlashAttribute("errorMessage", "Vui lòng nhập số lượng cho mọi dòng hàng.");
                    return "redirect:/kho/xuat?loai=" + type.getSlug();
                }
                MatHang product = matHangRepository.findById(productId).orElse(null);
                if (product == null) {
                    continue;
                }
                try {
                    lines.merge(productId, product.parseSoLuong(quantityText, false), Integer::sum);
                } catch (IllegalArgumentException | ArithmeticException exception) {
                    redirectAttributes.addFlashAttribute("errorMessage", exception instanceof ArithmeticException
                            ? "Số lượng quá lớn." : exception.getMessage());
                    return "redirect:/kho/xuat?loai=" + type.getSlug();
                }
            }
        }
        try {
            PhieuKho document = khoService.exportStock(type, lines, note, currentUserId(session));
            auditService.log("Xuất kho", "Phiếu kho " + document.getId(),
                    type.getDisplayName() + ", " + document.getLines().size() + " mặt hàng"
                            + (document.getTotalValue() == null ? "" : ", giá trị "
                            + com.vuhuutuan.Project.service.AuditService.vnd(document.getTotalValue()))
                            + (note == null || note.isBlank() ? "" : ". Ghi chú: " + note));
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã lập phiếu " + type.getDisplayName().toLowerCase() + " và trừ tồn kho.");
            return "redirect:/kho/" + document.getId();
        } catch (IllegalArgumentException | IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/kho/xuat?loai=" + type.getSlug();
        }
    }

    private static Long currentUserId(HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        return user == null ? null : user.id();
    }
}
