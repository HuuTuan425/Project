package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.DanhMuc;
import com.vuhuutuan.Project.repository.DanhMucRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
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
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;

@Controller
@RequestMapping("/mat-hang")
public class MatHangController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AuditService auditService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AnhMatHangService anhMatHangService;

    private final MatHangService matHangService;
    private final DanhMucRepository danhMucRepository;
    private final ProductBatchRepository productBatchRepository;

    public MatHangController(MatHangService matHangService, DanhMucRepository danhMucRepository,
                             ProductBatchRepository productBatchRepository) {
        this.matHangService = matHangService;
        this.danhMucRepository = danhMucRepository;
        this.productBatchRepository = productBatchRepository;
    }

    // Thiết lập giá: sửa giá bán và khuyến mãi của nhiều mặt hàng trên một trang
    @GetMapping("/thiet-lap-gia")
    public String thietLapGia(@RequestParam(name = "dm", required = false) Long categoryId, Model model) {
        List<MatHang> products = matHangService.searchProducts(null, null);
        if (categoryId != null) {
            products = products.stream()
                    .filter(product -> product.getDanhMuc() != null
                            && categoryId.equals(product.getDanhMuc().getMaDanhMuc()))
                    .toList();
        }
        Map<Long, Double> latestCosts = new java.util.HashMap<>();
        for (Object[] row : productBatchRepository.findLatestUnitCosts()) {
            latestCosts.put((Long) row[0], ((Number) row[1]).doubleValue());
        }
        model.addAttribute("products", products);
        model.addAttribute("latestCosts", latestCosts);
        model.addAttribute("danhMucs", danhMucRepository.findAllByOrderByTenDanhMucAsc());
        model.addAttribute("dm", categoryId);
        return "mathang/thietlapgia";
    }

    @PostMapping("/thiet-lap-gia")
    public String luuThietLapGia(
            @RequestParam Map<String, String> params,
            RedirectAttributes redirectAttributes
    ) {
        String back = "redirect:/mat-hang/thiet-lap-gia"
                + (params.get("dm") == null || params.get("dm").isBlank() ? "" : "?dm=" + params.get("dm"));
        List<MatHang> changed = new java.util.ArrayList<>();
        List<String> priceChanges = new java.util.ArrayList<>();
        try {
            for (String key : params.keySet()) {
                if (!key.startsWith("gia_")) {
                    continue;
                }
                Long id = Long.valueOf(key.substring("gia_".length()));
                MatHang product = matHangService.findById(id);
                Double price = parseMoney(params.get("gia_" + id));
                Double promo = parseMoney(params.get("km_" + id));
                LocalDateTime promoFrom = parseDateTime(params.get("kmTu_" + id));
                LocalDateTime promoUntil = parseDateTime(params.get("kmDen_" + id));
                if (price == null || price <= 0) {
                    throw new IllegalArgumentException("Giá bán của \"" + product.getTenMatHang() + "\" phải lớn hơn 0.");
                }
                if (promo != null && (promo <= 0 || promo > price)) {
                    throw new IllegalArgumentException("Giá khuyến mãi của \"" + product.getTenMatHang()
                            + "\" phải lớn hơn 0 và không vượt giá bán.");
                }
                if (promoFrom != null && promoUntil != null && promoFrom.isAfter(promoUntil)) {
                    throw new IllegalArgumentException("Thời gian khuyến mãi của \"" + product.getTenMatHang()
                            + "\" không hợp lệ: ngày kết thúc phải sau ngày bắt đầu.");
                }
                boolean same = java.util.Objects.equals(price, product.getGiaBanGoc())
                        && java.util.Objects.equals(promo, product.getGiaKhuyenMai())
                        && java.util.Objects.equals(promoFrom, product.getThoiGianBatDauKM())
                        && java.util.Objects.equals(promoUntil, product.getThoiGianKetThucKM());
                if (same) {
                    continue;
                }
                priceChanges.add(product.getTenMatHang() + ": " + com.vuhuutuan.Project.service.AuditService.vnd(product.getGiaBanGoc())
                        + " → " + com.vuhuutuan.Project.service.AuditService.vnd(price)
                        + (promo != null ? " (KM " + com.vuhuutuan.Project.service.AuditService.vnd(promo) + ")" : ""));
                product.setGiaBanGoc(price);
                product.setGiaKhuyenMai(promo);
                product.setThoiGianBatDauKM(promo == null ? null : promoFrom);
                product.setThoiGianKetThucKM(promo == null ? null : promoUntil);
                changed.add(product);
            }
        } catch (NumberFormatException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", "Giá nhập vào không hợp lệ.");
            return back;
        } catch (IllegalArgumentException | NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return back;
        }
        changed.forEach(matHangService::save);
        if (!changed.isEmpty()) {
            auditService.log("Thiết lập giá", changed.size() + " mặt hàng", String.join("; ", priceChanges));
        }
        redirectAttributes.addFlashAttribute(changed.isEmpty() ? "errorMessage" : "successMessage",
                changed.isEmpty() ? "Không có giá nào thay đổi." : "Đã cập nhật giá cho " + changed.size() + " mặt hàng.");
        return back;
    }

    private static Double parseMoney(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        double parsed = Double.parseDouble(value.trim());
        if (!Double.isFinite(parsed)) {
            throw new NumberFormatException();
        }
        return parsed;
    }

    private static LocalDateTime parseDateTime(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.trim());
        } catch (java.time.format.DateTimeParseException exception) {
            throw new IllegalArgumentException("Thời gian khuyến mãi không hợp lệ.");
        }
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
            case "sap-het" -> product.isSapHetHang();
            case "con-du" -> stock > product.getTonKhoToiThieuCoSo();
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
        model.addAttribute("anhMatHang", anhMatHangService.urls());
        model.addAttribute("nearestExpiry", nearestExpiry);
        model.addAttribute("q", search);
        model.addAttribute("loc", activeFilter);
        model.addAttribute("dm", categoryId);
        model.addAttribute("danhMucs", danhMucRepository.findAllByOrderByTenDanhMucAsc());
        model.addAttribute("stockFilters", STOCK_FILTERS);
        model.addAttribute("stockFilterCounts", filterCounts);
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
            @RequestParam(name = "anh", required = false) org.springframework.web.multipart.MultipartFile imageFile,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        boolean fromPurchase = "nhap-hang".equals(from);
        validateVat(matHang, bindingResult);
        byte[] image = readImage(imageFile, bindingResult);
        resolveCategory(matHang, danhMucId, bindingResult);
        validatePromotion(matHang, bindingResult);
        validateBarcode(matHang, bindingResult);
        validateUnits(matHang, bindingResult);
        if (bindingResult.hasErrors()) {
            model.addAttribute("from", fromPurchase ? from : null);
            addFormOptions(model);
            return "mathang/form";
        }

        matHang.setQuantityInStock(0);
        matHangService.save(matHang);
        if (image != null) {
            anhMatHangService.save(matHang.getMaMatHang(), image);
        }
        auditService.log("Thêm mặt hàng", "MH " + matHang.getMaMatHang() + " · " + matHang.getTenMatHang(),
                "Giá bán " + com.vuhuutuan.Project.service.AuditService.vnd(matHang.getGiaBanGoc()) + "/" + matHang.getDonViGia());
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
            @RequestParam(name = "anh", required = false) org.springframework.web.multipart.MultipartFile imageFile,
            @RequestParam(name = "xoaAnh", required = false) String removeImage,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        validateVat(matHang, bindingResult);
        byte[] image = readImage(imageFile, bindingResult);
        if (matHang.getMaMatHang() != null && !id.equals(matHang.getMaMatHang())) {
            bindingResult.reject("matHang", "Mã mặt hàng không hợp lệ.");
        }
        MatHang persisted;
        try {
            persisted = matHangService.findById(id);
        } catch (NoSuchElementException exception) {
            return "redirect:/mat-hang";
        }
        Double persistedPrice = persisted.getGiaBanGoc();
        matHang.setMaMatHang(id);
        matHang.setQuantityInStock(persisted.getQuantityInStock());
        resolveCategory(matHang, danhMucId, bindingResult);
        validatePromotion(matHang, bindingResult);
        validateBarcode(matHang, bindingResult);
        validateUnits(matHang, bindingResult);
        if (bindingResult.hasErrors()) {
            addFormOptions(model);
            model.addAttribute("anhHienTai", anhMatHangService.urls().get(id));
            return "mathang/form";
        }

        String oldPrice = com.vuhuutuan.Project.service.AuditService.vnd(persistedPrice);
        matHangService.save(matHang);
        if (image != null) {
            anhMatHangService.save(id, image);
        } else if (removeImage != null) {
            anhMatHangService.delete(id);
        }
        auditService.log("Sửa mặt hàng", "MH " + id + " · " + matHang.getTenMatHang(),
                java.util.Objects.equals(persistedPrice, matHang.getGiaBanGoc()) ? "Không đổi giá bán"
                        : "Giá bán " + oldPrice + " → " + com.vuhuutuan.Project.service.AuditService.vnd(matHang.getGiaBanGoc()));
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật mặt hàng.");
        return "redirect:/mat-hang";
    }

    @PostMapping("/xoa/{id}")
    public String xoa(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            matHangService.deleteById(id);
            auditService.log("Xóa mặt hàng", "MH " + id, null);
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

    private static void validateVat(MatHang matHang, BindingResult bindingResult) {
        if (!com.vuhuutuan.Project.service.ThueGtgt.isValidRate(matHang.getThueSuat())) {
            bindingResult.rejectValue("thueSuat", "invalid", "Thuế suất chỉ nhận 0%, 5%, 8% hoặc 10%.");
        }
    }

    private static byte[] readImage(org.springframework.web.multipart.MultipartFile file, BindingResult bindingResult) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        try {
            return com.vuhuutuan.Project.service.AnhMatHangService.normalize(file.getBytes());
        } catch (IllegalArgumentException exception) {
            bindingResult.reject("anh", exception.getMessage());
        } catch (java.io.IOException exception) {
            bindingResult.reject("anh", "Không nhận được ảnh. Hãy chọn lại ảnh.");
        }
        return null;
    }

    private void validateUnits(MatHang matHang, BindingResult bindingResult) {
        if (matHang.isBanTheoCan()) {
            matHang.setDonViTinh("kg");
            matHang.setDonViLon(null);
            matHang.setHeSoQuyDoi(null);
        } else if (matHang.getDonViLon() != null || matHang.getHeSoQuyDoi() != null) {
            if (matHang.getDonViLon() == null) {
                bindingResult.rejectValue("donViLon", "required", "Nhập tên đơn vị lớn, ví dụ: thùng.");
            } else if (matHang.getDonViLon().equalsIgnoreCase(matHang.getDonViTinh())) {
                bindingResult.rejectValue("donViLon", "same", "Đơn vị lớn phải khác đơn vị tính.");
            }
            if (matHang.getHeSoQuyDoi() == null || matHang.getHeSoQuyDoi() < 2 || matHang.getHeSoQuyDoi() > 10000) {
                bindingResult.rejectValue("heSoQuyDoi", "range", "Số lượng quy đổi phải từ 2 đến 10.000.");
            }
        }
        if (matHang.getMaMatHang() != null) {
            // Đổi giữa hàng cân ký (lưu theo gam) và hàng đếm cái làm sai số lượng đã có trong kho.
            MatHang persisted = matHangService.findById(matHang.getMaMatHang());
            if (persisted.isBanTheoCan() != matHang.isBanTheoCan() && matHangService.hasStockHistory(persisted)) {
                bindingResult.rejectValue("banTheoCan", "locked",
                        "Mặt hàng đã có nhập hàng hoặc tồn kho nên không thể đổi giữa bán theo cân và bán theo cái.");
            }
        }
    }

    private void validateBarcode(MatHang matHang, BindingResult bindingResult) {
        if (matHangService.barcodeTaken(matHang.getMaVach(), matHang.getMaMatHang())) {
            bindingResult.rejectValue("maVach", "duplicate", "Mã vạch này đã được gán cho mặt hàng khác.");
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
