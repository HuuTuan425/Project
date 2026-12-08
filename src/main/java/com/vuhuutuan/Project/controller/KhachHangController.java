package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.KhachHang;
import com.vuhuutuan.Project.repository.ChiTietHoaDonRepository;
import com.vuhuutuan.Project.repository.HoaDonRepository;
import com.vuhuutuan.Project.model.LoaiKhachHang;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.service.KhachHangService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.validation.BindingResult;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/khach-hang")
public class KhachHangController {
    private static final int CUSTOMER_PAGE_SIZE = 10;
    static final int REGULAR_MIN_INVOICES = 3;
    static final int REGULAR_WINDOW_DAYS = 90;
    static final int NEW_CUSTOMER_DAYS = 30;
    static final int INACTIVE_DAYS = 60;
    static final Map<String, String> CUSTOMER_SEGMENTS = new LinkedHashMap<>();

    static {
        CUSTOMER_SEGMENTS.put("tat-ca", "Tất cả khách");
        CUSTOMER_SEGMENTS.put("khach-quen", "Khách quen");
        CUSTOMER_SEGMENTS.put("khach-moi", "Khách mới");
        CUSTOMER_SEGMENTS.put("thinh-thoang", "Thỉnh thoảng");
        CUSTOMER_SEGMENTS.put("lau-chua-mua", "Lâu chưa quay lại");
    }

    @Autowired
    private KhachHangService khachHangService;

    @Autowired
    private HoaDonRepository hoaDonRepository;

    @Autowired
    private ChiTietHoaDonRepository chiTietHoaDonRepository;

    // Hiển thị danh sách, có phân nhóm khách theo tần suất mua
    @GetMapping
    public String danhSach(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(name = "nhom", defaultValue = "tat-ca") String segment,
            Model model
    ) {
        String search = q == null ? "" : q.trim();
        String searchPattern = search.isEmpty()
                ? null : "%" + search.toLowerCase(java.util.Locale.ROOT) + "%";
        if (!CUSTOMER_SEGMENTS.containsKey(segment)) {
            segment = "tat-ca";
        }
        List<KhachHang> customers = khachHangService.searchCustomers(
                searchPattern,
                PageRequest.of(0, Integer.MAX_VALUE, Sort.by(Sort.Direction.ASC, "maKhachHang"))
        ).getContent();
        Map<Long, CustomerInsight> insights = buildInsights();
        Map<String, Long> segmentCounts = new LinkedHashMap<>();
        CUSTOMER_SEGMENTS.keySet().forEach(key -> segmentCounts.put(key, 0L));
        segmentCounts.put("tat-ca", (long) customers.size());
        for (KhachHang customer : customers) {
            String key = insightOf(insights, customer).segment();
            segmentCounts.merge(key, 1L, Long::sum);
        }
        String selectedSegment = segment;
        List<KhachHang> filtered = "tat-ca".equals(segment) ? customers : customers.stream()
                .filter(customer -> selectedSegment.equals(insightOf(insights, customer).segment()))
                .toList();

        long totalCustomers = filtered.size();
        int totalPages = Math.max(1, (int) Math.ceil(totalCustomers / (double) CUSTOMER_PAGE_SIZE));
        int currentPage = Math.min(Math.max(0, page), totalPages - 1);
        int fromIndex = Math.min(currentPage * CUSTOMER_PAGE_SIZE, filtered.size());
        int toIndex = Math.min(fromIndex + CUSTOMER_PAGE_SIZE, filtered.size());
        List<KhachHang> pageContent = filtered.subList(fromIndex, toIndex);
        Map<Long, CustomerInsight> pageInsights = new LinkedHashMap<>();
        pageContent.forEach(customer -> pageInsights.put(customer.getMaKhachHang(), insightOf(insights, customer)));

        int pageStart = totalCustomers == 0 ? 0 : fromIndex + 1;
        model.addAttribute("dsKhachHang", pageContent);
        model.addAttribute("insights", pageInsights);
        model.addAttribute("q", search);
        model.addAttribute("nhom", segment);
        model.addAttribute("customerSegments", CUSTOMER_SEGMENTS);
        model.addAttribute("segmentCounts", segmentCounts);
        model.addAttribute("currentPage", currentPage);
        model.addAttribute("totalPages", totalPages);
        model.addAttribute("totalCustomers", totalCustomers);
        model.addAttribute("pageStart", pageStart);
        model.addAttribute("pageEnd", toIndex);
        model.addAttribute("regularMinInvoices", REGULAR_MIN_INVOICES);
        model.addAttribute("regularWindowDays", REGULAR_WINDOW_DAYS);
        model.addAttribute("newCustomerDays", NEW_CUSTOMER_DAYS);
        model.addAttribute("inactiveDays", INACTIVE_DAYS);
        return "khachhang/danhsach";
    }

    // Lịch sử mua hàng của một khách thành viên
    @GetMapping("/{id}/lich-su")
    public String lichSu(@PathVariable("id") Long id, Model model, RedirectAttributes redirectAttributes) {
        KhachHang customer = khachHangService.findById(id);
        if (customer == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy khách hàng.");
            return "redirect:/khach-hang";
        }
        List<HoaDon> invoices = hoaDonRepository.findByKhachHangOrderByThoiGianThanhToanDesc(customer);
        List<HoaDon> paidInvoices = invoices.stream().filter(invoice -> !invoice.isCancelled()).toList();
        double totalSpent = paidInvoices.stream()
                .mapToDouble(invoice -> invoice.getTongTien() == null ? 0 : invoice.getTongTien())
                .sum();
        model.addAttribute("khachHang", customer);
        model.addAttribute("insight", buildInsights().getOrDefault(customer.getMaKhachHang(), CustomerInsight.EMPTY));
        model.addAttribute("invoices", invoices);
        model.addAttribute("paidInvoiceCount", paidInvoices.size());
        model.addAttribute("totalSpent", totalSpent);
        model.addAttribute("averageSpent", paidInvoices.isEmpty() ? 0 : totalSpent / paidInvoices.size());
        model.addAttribute("products", chiTietHoaDonRepository.findProductSalesByCustomer(customer.getMaKhachHang()));
        return "khachhang/lichsu";
    }

    /**
     * Nhóm khách:
     * - Khách quen: từ 3 hóa đơn trở lên trong 90 ngày gần nhất.
     * - Khách mới: chưa mua lần nào hoặc lần mua đầu tiên trong 30 ngày gần nhất.
     * - Lâu chưa quay lại: lần mua gần nhất cách đây hơn 60 ngày.
     * - Thỉnh thoảng: các khách còn lại.
     */
    private Map<Long, CustomerInsight> buildInsights() {
        LocalDateTime now = LocalDateTime.now();
        Map<Long, CustomerInsight> result = new HashMap<>();
        for (HoaDonRepository.CustomerPurchaseStats stats
                : hoaDonRepository.findCustomerPurchaseStats(now.minusDays(REGULAR_WINDOW_DAYS))) {
            long recent = stats.getRecentInvoiceCount() == null ? 0 : stats.getRecentInvoiceCount();
            String segment;
            if (recent >= REGULAR_MIN_INVOICES) {
                segment = "khach-quen";
            } else if (stats.getFirstPurchase() != null
                    && stats.getFirstPurchase().isAfter(now.minusDays(NEW_CUSTOMER_DAYS))) {
                segment = "khach-moi";
            } else if (stats.getLastPurchase() != null
                    && stats.getLastPurchase().isBefore(now.minusDays(INACTIVE_DAYS))) {
                segment = "lau-chua-mua";
            } else {
                segment = "thinh-thoang";
            }
            result.put(stats.getCustomerId(), new CustomerInsight(
                    segment,
                    CUSTOMER_SEGMENTS.get(segment),
                    stats.getInvoiceCount() == null ? 0 : stats.getInvoiceCount(),
                    recent,
                    stats.getTotalSpent() == null ? 0 : stats.getTotalSpent(),
                    stats.getLastPurchase()
            ));
        }
        return result;
    }

    private static CustomerInsight insightOf(Map<Long, CustomerInsight> insights, KhachHang customer) {
        return insights.getOrDefault(customer.getMaKhachHang(), CustomerInsight.EMPTY);
    }

    public record CustomerInsight(String segment, String label, long invoiceCount, long recentInvoiceCount,
                                  double totalSpent, LocalDateTime lastPurchase) {
        static final CustomerInsight EMPTY = new CustomerInsight("khach-moi", "Khách mới", 0, 0, 0, null);
    }

    //  Mở form Thêm mới
    @GetMapping("/them")
    public String formThem(Model model, @RequestParam(required = false) String from) {
        KhachHang khachHang = new KhachHang();
        khachHang.setDiemThuong(0);
        model.addAttribute("khachHang", khachHang);
        model.addAttribute("loaiKhachHangs", Arrays.asList(LoaiKhachHang.values()));
        model.addAttribute("fromSale", "sale".equals(from));
        return "khachhang/form";
    }

    //  lưu Thêm mới
    @PostMapping("/them")
    public String them(
            @Valid @ModelAttribute("khachHang") KhachHang khachHang,
            BindingResult bindingResult,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        validatePhone(khachHang, bindingResult);
        if (bindingResult.hasErrors()) {
            model.addAttribute("loaiKhachHangs", Arrays.asList(LoaiKhachHang.values()));
            model.addAttribute("fromSale", isCashier(session));
            return "khachhang/form";
        }
        khachHang.setMaKhachHang(null);
        khachHang.setDiemThuong(0);
        khachHangService.save(khachHang);
        redirectAttributes.addFlashAttribute("successMessage", "Đã thêm khách hàng.");
        if (isCashier(session)) {
            return "redirect:/hoa-don/lap?khachHangId=" + khachHang.getMaKhachHang();
        }
        return "redirect:/khach-hang";
    }

    //  form Sửa
    @GetMapping("/sua/{id}")
    public String formSua(@PathVariable("id") Long id, Model model) {
        model.addAttribute("khachHang", khachHangService.findById(id));
        model.addAttribute("loaiKhachHangs", Arrays.asList(LoaiKhachHang.values()));
        model.addAttribute("fromSale", false);
        return "khachhang/form";
    }

    // Xử lý lưu Sửa
    @PostMapping("/sua")
    public String sua(
            @Valid @ModelAttribute("khachHang") KhachHang khachHang,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        if (khachHang.getMaKhachHang() == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy khách hàng.");
            return "redirect:/khach-hang";
        }
        validatePhone(khachHang, bindingResult);
        if (bindingResult.hasErrors()) {
            model.addAttribute("loaiKhachHangs", Arrays.asList(LoaiKhachHang.values()));
            model.addAttribute("fromSale", false);
            return "khachhang/form";
        }
        try {
            khachHangService.updateCustomer(khachHang.getMaKhachHang(), khachHang);
            redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật khách hàng.");
        } catch (IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/khach-hang";
    }

    //  Xử lý Xóa
    @PostMapping("/xoa/{id}")
    public String xoa(@PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        try {
            khachHangService.deleteById(id);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã xóa mềm khách hàng; lịch sử hóa đơn vẫn được giữ.");
        } catch (IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/khach-hang";
    }

    // Kiểm tra ở controller thay vì trên entity, để khách hàng cũ chưa có số điện thoại
    // vẫn lập hóa đơn và cộng điểm được bình thường.
    private void validatePhone(KhachHang khachHang, BindingResult bindingResult) {
        if (khachHang.getSoDienThoai() == null || khachHang.getSoDienThoai().isBlank()) {
            bindingResult.rejectValue("soDienThoai", "required", "Số điện thoại không được để trống.");
        }
    }

    private boolean isCashier(HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        return user != null && user.isCashier();
    }
}