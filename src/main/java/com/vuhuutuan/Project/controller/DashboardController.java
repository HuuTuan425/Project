package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.PurchaseOrderStatus;
import com.vuhuutuan.Project.repository.ChiTietHoaDonRepository;
import com.vuhuutuan.Project.repository.HoaDonRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
import com.vuhuutuan.Project.repository.PurchaseOrderRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Trang tổng quan cho quản trị viên và quản lý siêu thị. */
@Controller
public class DashboardController {
    static final int LOW_STOCK_THRESHOLD = 10;
    static final int EXPIRY_WARNING_DAYS = 7;
    private static final int CHART_DAYS = 7;

    private final HoaDonRepository hoaDonRepository;
    private final MatHangRepository matHangRepository;
    private final ProductBatchRepository productBatchRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ChiTietHoaDonRepository chiTietHoaDonRepository;

    public DashboardController(
            ChiTietHoaDonRepository chiTietHoaDonRepository,
            HoaDonRepository hoaDonRepository,
            MatHangRepository matHangRepository,
            ProductBatchRepository productBatchRepository,
            PurchaseOrderRepository purchaseOrderRepository
    ) {
        this.hoaDonRepository = hoaDonRepository;
        this.matHangRepository = matHangRepository;
        this.productBatchRepository = productBatchRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.chiTietHoaDonRepository = chiTietHoaDonRepository;
    }

    /** Khoảng thời gian chọn cho các bảng xếp hạng: khóa trên URL -> nhãn. */
    static final Map<String, String> PERIODS = new LinkedHashMap<>();

    static {
        PERIODS.put("hom-nay", "Hôm nay");
        PERIODS.put("7-ngay", "7 ngày qua");
        PERIODS.put("thang-nay", "Tháng này");
        PERIODS.put("thang-truoc", "Tháng trước");
    }

    /** Trả về [từ, đến) của khoảng thời gian. */
    static LocalDateTime[] periodRange(String key, LocalDate today) {
        return switch (key) {
            case "hom-nay" -> new LocalDateTime[]{today.atStartOfDay(), today.plusDays(1).atStartOfDay()};
            case "7-ngay" -> new LocalDateTime[]{today.minusDays(6).atStartOfDay(), today.plusDays(1).atStartOfDay()};
            case "thang-truoc" -> new LocalDateTime[]{
                    today.withDayOfMonth(1).minusMonths(1).atStartOfDay(), today.withDayOfMonth(1).atStartOfDay()};
            default -> new LocalDateTime[]{today.withDayOfMonth(1).atStartOfDay(), today.plusDays(1).atStartOfDay()};
        };
    }

    public record RankRow(Long id, String name, String sub, double value, String valueText, int percent) {
    }

    private static String shortMoney(double amount) {
        if (amount >= 1_000_000) {
            return String.format(java.util.Locale.ROOT, "%.1f", amount / 1_000_000).replace('.', ',') + " tr";
        }
        if (amount >= 1_000) {
            return Math.round(amount / 1_000) + "k";
        }
        return Math.round(amount) + " đ";
    }

    private static List<RankRow> withPercent(List<RankRow> rows) {
        double max = rows.stream().mapToDouble(RankRow::value).max().orElse(0);
        return rows.stream().map(row -> new RankRow(row.id(), row.name(), row.sub(), row.value(), row.valueText(),
                max <= 0 ? 0 : (int) Math.max(3, Math.round(row.value() * 100 / max)))).toList();
    }

    public record DayRevenue(String label, double amount, int percent) {
    }

    @GetMapping("/tong-quan")
    public String dashboard(
            @RequestParam(name = "topTheo", defaultValue = "so-luong") String topBy,
            @RequestParam(name = "topKy", defaultValue = "thang-nay") String topPeriod,
            @RequestParam(name = "khachKy", defaultValue = "thang-nay") String customerPeriod,
            Model model
    ) {
        LocalDate today = LocalDate.now();
        if (!PERIODS.containsKey(topPeriod)) {
            topPeriod = "thang-nay";
        }
        if (!PERIODS.containsKey(customerPeriod)) {
            customerPeriod = "thang-nay";
        }
        boolean byRevenue = "doanh-thu".equals(topBy);

        // Top 10 hàng bán chạy
        LocalDateTime[] productRange = periodRange(topPeriod, today);
        List<ChiTietHoaDonRepository.ProductSales> productSales =
                chiTietHoaDonRepository.findProductSales(productRange[0], productRange[1]);
        // Hàng cân ký lưu theo gam: xếp hạng và hiển thị theo kg cho dễ so với hàng đếm cái.
        Map<Long, com.vuhuutuan.Project.model.MatHang> soldProducts = new java.util.HashMap<>();
        matHangRepository.findAllById(productSales.stream().map(ChiTietHoaDonRepository.ProductSales::getProductId).toList())
                .forEach(product -> soldProducts.put(product.getMaMatHang(), product));
        List<RankRow> topProducts = productSales.stream()
                .sorted(Comparator.comparingDouble((ChiTietHoaDonRepository.ProductSales row) -> byRevenue
                        ? (row.getRevenue() == null ? 0 : row.getRevenue())
                        : displayQuantity(row, soldProducts)).reversed())
                .limit(10)
                .map(row -> {
                    double quantity = displayQuantity(row, soldProducts);
                    double revenue = row.getRevenue() == null ? 0 : row.getRevenue();
                    var product = soldProducts.get(row.getProductId());
                    String quantityText = product == null ? String.valueOf(Math.round(quantity))
                            : product.formatSoLuong(row.getQuantity() == null ? 0 : row.getQuantity().intValue());
                    return byRevenue
                            ? new RankRow(row.getProductId(), row.getProductName(),
                                    "Đã bán " + quantityText, revenue, shortMoney(revenue), 0)
                            : new RankRow(row.getProductId(), row.getProductName(),
                                    "Doanh thu " + shortMoney(revenue), quantity, quantityText, 0);
                })
                .toList();

        // Top 10 khách mua nhiều nhất
        LocalDateTime[] customerRange = periodRange(customerPeriod, today);
        List<RankRow> topCustomers = hoaDonRepository.findTopCustomers(customerRange[0], customerRange[1]).stream()
                .limit(10)
                .map(row -> {
                    double spent = row.getTotalSpent() == null ? 0 : row.getTotalSpent();
                    String phone = row.getPhone() == null || row.getPhone().isBlank() ? "" : " · " + row.getPhone();
                    return new RankRow(row.getCustomerId(), row.getCustomerName(),
                            row.getInvoiceCount() + " hóa đơn" + phone, spent, shortMoney(spent), 0);
                })
                .toList();
        model.addAttribute("periods", PERIODS);
        model.addAttribute("topTheo", byRevenue ? "doanh-thu" : "so-luong");
        model.addAttribute("topKy", topPeriod);
        model.addAttribute("khachKy", customerPeriod);
        model.addAttribute("topProducts", withPercent(topProducts));
        model.addAttribute("topCustomers", withPercent(topCustomers));
        LocalDateTime startOfTomorrow = today.plusDays(1).atStartOfDay();

        // Doanh thu 7 ngày gần nhất (gồm hôm nay), dùng cho thẻ "hôm nay" và biểu đồ cột.
        LocalDate chartStart = today.minusDays(CHART_DAYS - 1L);
        Map<LocalDate, Double> revenueByDay = new LinkedHashMap<>();
        for (int i = 0; i < CHART_DAYS; i++) {
            revenueByDay.put(chartStart.plusDays(i), 0.0);
        }
        long invoicesToday = 0;
        for (HoaDon invoice : hoaDonRepository
                .findByCancelledFalseAndThoiGianThanhToanGreaterThanEqual(chartStart.atStartOfDay())) {
            if (invoice.getThoiGianThanhToan() == null || invoice.getTongTien() == null) {
                continue;
            }
            LocalDate day = invoice.getThoiGianThanhToan().toLocalDate();
            revenueByDay.computeIfPresent(day, (key, sum) -> sum + invoice.getTongTien());
            if (day.equals(today)) {
                invoicesToday++;
            }
        }
        double maxRevenue = revenueByDay.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        DateTimeFormatter dayFormat = DateTimeFormatter.ofPattern("dd/MM");
        List<DayRevenue> chart = new ArrayList<>();
        revenueByDay.forEach((day, amount) -> chart.add(new DayRevenue(
                day.equals(today) ? "Hôm nay" : day.format(dayFormat),
                amount,
                maxRevenue <= 0 ? 0 : (int) Math.max(2, Math.round(amount * 100 / maxRevenue)))));

        LocalDateTime startOfMonth = today.withDayOfMonth(1).atStartOfDay();
        Double revenueThisMonth = hoaDonRepository.sumRevenue(startOfMonth, startOfTomorrow);

        LocalDate expiryLimit = today.plusDays(EXPIRY_WARNING_DAYS);
        model.addAttribute("revenueToday", revenueByDay.getOrDefault(today, 0.0));
        model.addAttribute("invoicesToday", invoicesToday);
        model.addAttribute("revenueThisMonth", revenueThisMonth == null ? 0.0 : revenueThisMonth);
        model.addAttribute("revenueChart", chart);
        model.addAttribute("chartHasData", maxRevenue > 0);
        model.addAttribute("pendingPurchaseOrders", purchaseOrderRepository.countByStatusIn(
                List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.PARTIALLY_RECEIVED)));
        model.addAttribute("expiringCount", productBatchRepository
                .countByRemainingQuantityGreaterThanAndExpiryDateBetween(0, today, expiryLimit));
        model.addAttribute("expiringBatches", productBatchRepository
                .findTop6ByRemainingQuantityGreaterThanAndExpiryDateBetweenOrderByExpiryDateAscIdAsc(
                        0, today, expiryLimit));
        model.addAttribute("lowStockCount", matHangRepository
                .countByDeletedAtIsNullAndQuantityInStockLessThanEqual(LOW_STOCK_THRESHOLD));
        model.addAttribute("lowStockProducts", matHangRepository
                .findTop6ByDeletedAtIsNullAndQuantityInStockLessThanEqualOrderByQuantityInStockAscTenMatHangAsc(
                        LOW_STOCK_THRESHOLD));
        model.addAttribute("recentInvoices", hoaDonRepository.findTop6ByOrderByThoiGianThanhToanDesc());
        model.addAttribute("today", today);
        model.addAttribute("lowStockThreshold", LOW_STOCK_THRESHOLD);
        model.addAttribute("expiryWarningDays", EXPIRY_WARNING_DAYS);
        return "tongquan";
    }

    private static double displayQuantity(ChiTietHoaDonRepository.ProductSales row,
                                          Map<Long, com.vuhuutuan.Project.model.MatHang> products) {
        double quantity = row.getQuantity() == null ? 0 : row.getQuantity();
        var product = products.get(row.getProductId());
        return product == null ? quantity : quantity / product.getHeSoGia();
    }
}
