package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.DanhMuc;
import com.vuhuutuan.Project.repository.DanhMucRepository;
import com.vuhuutuan.Project.model.SessionUser;
import jakarta.servlet.http.HttpSession;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.service.MatHangService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;

@Controller
@RequestMapping("/mat-hang")
public class MatHangController {
    private final MatHangService matHangService;
    private final DanhMucRepository danhMucRepository;

    public MatHangController(MatHangService matHangService, DanhMucRepository danhMucRepository) {
        this.matHangService = matHangService;
        this.danhMucRepository = danhMucRepository;
    }

    /** Các nhóm lọc tồn kho: khóa trên URL -> nhãn hiển thị. */
    private static final Map<String, String> STOCK_FILTERS = new LinkedHashMap<>();

    static {
        STOCK_FILTERS.put("tat-ca", "Tất cả mặt hàng");
        STOCK_FILTERS.put("sap-het", "Sắp hết hàng");
        STOCK_FILTERS.put("con-du", "Còn đủ hàng");
        STOCK_FILTERS.put("het-hang", "Hết hàng");
        STOCK_FILTERS.put("can-han", "Cận hạn dùng");
    }

    private static boolean matchesStockFilter(
            MatHang product,
            String filter,
            Map<Long, MatHangService.ExpiryInfo> nearestExpiry
    ) {
        int stock = product.getQuantityInStock() == null ? 0 : product.getQuantityInStock();
        return switch (filter) {
            case "sap-het" -> stock > 0 && stock <= DashboardController.LOW_STOCK_THRESHOLD;
            case "con-du" -> stock > DashboardController.LOW_STOCK_THRESHOLD;
            case "het-hang" -> stock == 0;
            case "can-han" -> {
                MatHangService.ExpiryInfo expiry = nearestExpiry.get(product.getMaMatHang());
                yield stock > 0 && expiry != null && expiry.daysRemaining() >= 0
                        && expiry.daysRemaining() <= DashboardController.EXPIRY_WARNING_DAYS;
            }
            default -> true;
        };
    }

    @GetMapping
    public String danhSach(
            @RequestParam(required = false) String q,
            @RequestParam(name = "loc", defaultValue = "tat-ca") String filter,
            @RequestParam(name = "dm", required = false) Long categoryId,
            Model model,
            HttpSession session
    ) {
        // Thủ kho (và quản trị viên) được thêm, sửa, xóa; nhân viên mua hàng chỉ xem
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        model.addAttribute("canManageProducts", user != null && (user.isAdmin() || user.isWarehouse()));
        // Nhân viên mua hàng cũng được tạo mặt hàng mới để đặt hàng nhà cung cấp
        model.addAttribute("canCreateProducts", user != null
                && (user.isAdmin() || user.isWarehouse() || user.isPurchasing()));
        String search = q == null ? "" : q.trim();
        Long productId = null;
        if (!search.isEmpty()) {
            try {
                productId = Long.valueOf(search);
            } catch (NumberFormatException ignored) {
                // Non-numeric searches are matched against product and manufacturer names.
            }
        }
        String query = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT) + "%";
        List<MatHang> allMatches = matHangService.searchProducts(productId, query);
        if (categoryId != null) {
            allMatches = allMatches.stream()
                    .filter(product -> product.getDanhMuc() != null
                            && categoryId.equals(product.getDanhMuc().getMaDanhMuc()))
                    .toList();
        }
        Map<Long, MatHangService.ExpiryInfo> nearestExpiry =
                matHangService.nearestExpiryDates(allMatches, LocalDate.now());

        // Lọc tồn kho: đếm số mặt hàng của từng nhóm để hiện trên nút lọc.
        Map<String, Long> filterCounts = new LinkedHashMap<>();
        for (String key : STOCK_FILTERS.keySet()) {
            filterCounts.put(key, allMatches.stream()
                    .filter(product -> matchesStockFilter(product, key, nearestExpiry)).count());
        }
        String activeFilter = STOCK_FILTERS.containsKey(filter) ? filter : "tat-ca";
        List<MatHang> products = allMatches.stream()
                .filter(product -> matchesStockFilter(product, activeFilter, nearestExpiry))
                .toList();

        model.addAttribute("dsMatHang", products);
        model.addAttribute("nearestExpiry", nearestExpiry);
        model.addAttribute("q", search);
        model.addAttribute("loc", activeFilter);
        model.addAttribute("dm", categoryId);
        model.addAttribute("danhMucs", danhMucRepository.findAllByOrderByTenDanhMucAsc());
        model.addAttribute("stockFilters", STOCK_FILTERS);
        model.addAttribute("stockFilterCounts", filterCounts);
        model.addAttribute("lowStockThreshold", DashboardController.LOW_STOCK_THRESHOLD);
        model.addAttribute("expiryWarningDays", DashboardController.EXPIRY_WARNING_DAYS);
        model.addAttribute("totalMatHang", products.size());
        return "mathang/danhsach";
    }

    @GetMapping("/tim-kiem")
    @ResponseBody
    public List<ProductSearchResult> timKiem(@RequestParam(defaultValue = "") String q) {
        return matHangService.searchAvailable(q).stream()
                .map(product -> new ProductSearchResult(
                        product.getMaMatHang(),
                        product.getTenMatHang(),
                        product.getGiaApDung(java.time.LocalDateTime.now()),
                        product.getQuantityInStock()
                ))
                .toList();
    }

    @GetMapping("/them")
    public String formThem(Model model, @RequestParam(required = false) String from) {
        model.addAttribute("matHang", new MatHang());
        model.addAttribute("from", "nhap-hang".equals(from) ? from : null);
        addFormOptions(model);
        return "mathang/form";
    }

    @PostMapping("/them")
    public String them(
            @Valid @ModelAttribute("matHang") MatHang matHang,
            BindingResult bindingResult,
            @RequestParam(required = false) Long danhMucId,
            @RequestParam(required = false) String from,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        boolean fromPurchase = "nhap-hang".equals(from);
        resolveCategory(matHang, danhMucId, bindingResult);
        validatePromotion(matHang, bindingResult);
        if (bindingResult.hasErrors()) {
            model.addAttribute("from", fromPurchase ? from : null);
            addFormOptions(model);
            return "mathang/form";
        }

        matHang.setQuantityInStock(0);
        matHangService.save(matHang);
        if (fromPurchase) {
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã thêm mặt hàng \"" + matHang.getTenMatHang() + "\". Bạn có thể chọn mặt hàng này trong đơn đặt hàng.");
            return "redirect:/nhap-hang/tao";
        }
        redirectAttributes.addFlashAttribute("successMessage", "Đã thêm mặt hàng.");
        return "redirect:/mat-hang";
    }

    @GetMapping("/sua/{id}")
    public String formSua(@PathVariable Long id, Model model) {
        try {
            model.addAttribute("matHang", matHangService.findById(id));
        } catch (NoSuchElementException exception) {
            return "redirect:/mat-hang";
        }
        addFormOptions(model);
        return "mathang/form";
    }

    @PostMapping("/sua/{id}")
    public String sua(
            @PathVariable Long id,
            @Valid @ModelAttribute("matHang") MatHang matHang,
            BindingResult bindingResult,
            @RequestParam(required = false) Long danhMucId,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        if (matHang.getMaMatHang() != null && !id.equals(matHang.getMaMatHang())) {
            bindingResult.reject("matHang", "Mã mặt hàng không hợp lệ.");
        }
        MatHang persisted;
        try {
            persisted = matHangService.findById(id);
        } catch (NoSuchElementException exception) {
            return "redirect:/mat-hang";
        }
        matHang.setMaMatHang(id);
        matHang.setQuantityInStock(persisted.getQuantityInStock());
        resolveCategory(matHang, danhMucId, bindingResult);
        validatePromotion(matHang, bindingResult);
        if (bindingResult.hasErrors()) {
            addFormOptions(model);
            return "mathang/form";
        }

        matHangService.save(matHang);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật mặt hàng.");
        return "redirect:/mat-hang";
    }

    @PostMapping("/xoa/{id}")
    public String xoa(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            matHangService.deleteById(id);
            redirectAttributes.addFlashAttribute(
                    "successMessage", "Đã ẩn mặt hàng khỏi danh sách; lịch sử giao dịch được giữ nguyên.");
        } catch (IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/mat-hang";
    }

    private void addFormOptions(Model model) {
        model.addAttribute("danhMucs", danhMucRepository.findAllByOrderByTenDanhMucAsc());
    }

    private void resolveCategory(MatHang matHang, Long danhMucId, BindingResult bindingResult) {
        DanhMuc danhMuc = danhMucId == null ? null : danhMucRepository.findById(danhMucId).orElse(null);
        matHang.setDanhMuc(danhMuc);
        if (danhMuc == null) {
            bindingResult.rejectValue("danhMuc", "required", "Vui lòng chọn danh mục.");
        }
    }

    private void validatePromotion(MatHang matHang, BindingResult bindingResult) {
        if (matHang.getGiaKhuyenMai() != null && matHang.getGiaBanGoc() != null
                && (!Double.isFinite(matHang.getGiaKhuyenMai()) || matHang.getGiaKhuyenMai() <= 0
                || matHang.getGiaKhuyenMai() > matHang.getGiaBanGoc())) {
            bindingResult.rejectValue("giaKhuyenMai", "invalid", "Giá khuyến mãi phải lớn hơn 0 và không vượt giá gốc.");
        }
        if (matHang.getGiaBanGoc() != null && !Double.isFinite(matHang.getGiaBanGoc())) {
            bindingResult.rejectValue("giaBanGoc", "invalid", "Giá bán không hợp lệ.");
        }
        if (matHang.getThoiGianBatDauKM() != null && matHang.getThoiGianKetThucKM() != null
                && matHang.getThoiGianBatDauKM().isAfter(matHang.getThoiGianKetThucKM())) {
            bindingResult.rejectValue("thoiGianKetThucKM", "invalid", "Thời gian kết thúc phải sau thời gian bắt đầu.");
        }
    }

    public record ProductSearchResult(Long id, String name, Double price, Integer quantityInStock) {
    }
}
