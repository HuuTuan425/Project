package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.PurchaseOrderStatus;
import com.vuhuutuan.Project.repository.HoaDonRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
import com.vuhuutuan.Project.repository.PurchaseOrderRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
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

    public DashboardController(
            HoaDonRepository hoaDonRepository,
            MatHangRepository matHangRepository,
            ProductBatchRepository productBatchRepository,
            PurchaseOrderRepository purchaseOrderRepository
    ) {
        this.hoaDonRepository = hoaDonRepository;
        this.matHangRepository = matHangRepository;
        this.productBatchRepository = productBatchRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
    }

    public record DayRevenue(String label, double amount, int percent) {
    }

    @GetMapping("/tong-quan")
    public String dashboard(Model model) {
        LocalDate today = LocalDate.now();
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
}
